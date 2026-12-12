-- Nocturne social: profiles, friends, sharing, friend activity, music DNA.
-- Run once in Supabase: SQL Editor -> New query -> paste -> Run. Safe to re-run.

create extension if not exists citext;

-- Public card: anyone signed in can find people by name.
create table if not exists public.profiles (
  id uuid primary key references auth.users on delete cascade,
  username citext unique not null check (username ~ '^[a-zA-Z0-9_.]{3,24}$'),
  display_name text check (char_length(display_name) <= 40),
  avatar_url text check (char_length(avatar_url) <= 500),
  bio text check (char_length(bio) <= 160),
  created_at timestamptz not null default now()
);

-- Private side: what you play and your taste. Friends only, and only if you allow it.
create table if not exists public.activity (
  user_id uuid primary key references public.profiles on delete cascade,
  share_listening boolean not null default true,
  share_library boolean not null default true,
  now_playing jsonb check (pg_column_size(now_playing) < 8000),
  now_playing_at timestamptz,
  recent jsonb not null default '[]' check (pg_column_size(recent) < 60000),
  dna jsonb check (pg_column_size(dna) < 30000),
  updated_at timestamptz not null default now()
);

create table if not exists public.friendships (
  requester uuid not null references public.profiles on delete cascade,
  addressee uuid not null references public.profiles on delete cascade,
  status text not null default 'pending' check (status in ('pending', 'accepted')),
  created_at timestamptz not null default now(),
  primary key (requester, addressee),
  check (requester <> addressee)
);
create unique index if not exists friendships_pair on public.friendships (least(requester, addressee), greatest(requester, addressee));

create table if not exists public.shares (
  id bigint generated always as identity primary key,
  sender uuid not null references public.profiles on delete cascade,
  recipient uuid not null references public.profiles on delete cascade,
  kind text not null check (kind in ('track', 'playlist')),
  payload jsonb not null check (pg_column_size(payload) < 200000),
  message text check (char_length(message) <= 300),
  seen boolean not null default false,
  created_at timestamptz not null default now()
);
create index if not exists shares_inbox on public.shares (recipient, created_at desc);

create table if not exists public.playlists (
  id uuid primary key default gen_random_uuid(),
  owner uuid not null references public.profiles on delete cascade,
  local_id text not null,
  title text not null check (char_length(title) <= 120),
  artwork_url text check (char_length(artwork_url) <= 500),
  tracks jsonb not null default '[]' check (pg_column_size(tracks) < 900000),
  visibility text not null default 'friends' check (visibility in ('private', 'friends', 'public')),
  updated_at timestamptz not null default now(),
  unique (owner, local_id)
);

create or replace function public.are_friends(a uuid, b uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from friendships
    where status = 'accepted'
      and ((requester = a and addressee = b) or (requester = b and addressee = a))
  );
$$;

-- New account -> profile with a temporary name, plus its activity row.
create or replace function public.on_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into profiles (id, username) values (new.id, 'user_' || substr(replace(new.id::text, '-', ''), 1, 10))
  on conflict (id) do nothing;
  insert into activity (user_id) values (new.id) on conflict (user_id) do nothing;
  return new;
end;
$$;
drop trigger if exists on_auth_user_created on auth.users;
drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created after insert on auth.users for each row execute function public.on_new_user();

alter table public.profiles enable row level security;
alter table public.activity enable row level security;
alter table public.friendships enable row level security;
alter table public.shares enable row level security;
alter table public.playlists enable row level security;

drop policy if exists "profiles read" on public.profiles;
drop policy if exists "profiles edit own" on public.profiles;
create policy "profiles read" on public.profiles for select to authenticated using (true);
create policy "profiles edit own" on public.profiles for update to authenticated using (id = auth.uid()) with check (id = auth.uid());

drop policy if exists "activity read" on public.activity;
drop policy if exists "activity edit own" on public.activity;
create policy "activity read" on public.activity for select to authenticated
  using (user_id = auth.uid() or (share_listening and public.are_friends(user_id, auth.uid())));
create policy "activity edit own" on public.activity for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

drop policy if exists "friends read" on public.friendships;
drop policy if exists "friends ask" on public.friendships;
drop policy if exists "friends accept" on public.friendships;
drop policy if exists "friends remove" on public.friendships;
create policy "friends read" on public.friendships for select to authenticated using (auth.uid() in (requester, addressee));
create policy "friends ask" on public.friendships for insert to authenticated with check (requester = auth.uid() and status = 'pending');
create policy "friends accept" on public.friendships for update to authenticated using (addressee = auth.uid()) with check (addressee = auth.uid());
create policy "friends remove" on public.friendships for delete to authenticated using (auth.uid() in (requester, addressee));

drop policy if exists "shares read" on public.shares;
drop policy if exists "shares send" on public.shares;
drop policy if exists "shares seen" on public.shares;
drop policy if exists "shares remove" on public.shares;
create policy "shares read" on public.shares for select to authenticated using (auth.uid() in (sender, recipient));
create policy "shares send" on public.shares for insert to authenticated with check (sender = auth.uid() and public.are_friends(sender, recipient));
create policy "shares seen" on public.shares for update to authenticated using (recipient = auth.uid()) with check (recipient = auth.uid());
create policy "shares remove" on public.shares for delete to authenticated using (auth.uid() in (sender, recipient));

drop policy if exists "playlists read" on public.playlists;
drop policy if exists "playlists write own" on public.playlists;
create policy "playlists read" on public.playlists for select to authenticated using (
  owner = auth.uid()
  or visibility = 'public'
  or (visibility = 'friends' and public.are_friends(owner, auth.uid())
      and exists (select 1 from public.activity a where a.user_id = owner and a.share_library))
);
create policy "playlists write own" on public.playlists for all to authenticated using (owner = auth.uid()) with check (owner = auth.uid());

-- The accepting side can only flip the status, nothing else.
create or replace function public.friendship_guard() returns trigger language plpgsql set search_path = public as $$
begin
  if new.requester <> old.requester or new.addressee <> old.addressee then
    raise exception 'friendship pair is fixed';
  end if;
  return new;
end;
$$;
drop trigger if exists friendship_guard on public.friendships;
create trigger friendship_guard before update on public.friendships for each row execute function public.friendship_guard();

-- Live inbox and friend requests.
do $$ begin
  alter publication supabase_realtime add table public.shares, public.friendships;
exception when duplicate_object then null; end $$;

-- Hardening (advisor): extension out of public, helper functions out of the API.
create schema if not exists extensions;
create schema if not exists private;
grant usage on schema private to authenticated;
do $$ begin
  if exists (select 1 from pg_extension e join pg_namespace n on n.oid = e.extnamespace where e.extname = 'citext' and n.nspname = 'public') then
    alter extension citext set schema extensions;
  end if;
end $$;
do $$ begin
  if exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where p.proname = 'are_friends' and n.nspname = 'public') then
    if exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where p.proname = 'are_friends' and n.nspname = 'private') then
      drop function private.are_friends(uuid, uuid) cascade;
    end if;
    alter function public.are_friends(uuid, uuid) set schema private;
  end if;
  if exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where p.proname = 'on_new_user' and n.nspname = 'public') then
    if exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where p.proname = 'on_new_user' and n.nspname = 'private') then
      drop function private.on_new_user() cascade;
    end if;
    alter function public.on_new_user() set schema private;
  end if;
  if exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where p.proname = 'friendship_guard' and n.nspname = 'public') then
    if exists (select 1 from pg_proc p join pg_namespace n on n.oid = p.pronamespace where p.proname = 'friendship_guard' and n.nspname = 'private') then
      drop function private.friendship_guard() cascade;
    end if;
    alter function public.friendship_guard() set schema private;
  end if;
end $$;
alter function private.are_friends(uuid, uuid) set search_path = public, extensions;
alter function private.on_new_user() set search_path = public, extensions;
alter function private.friendship_guard() set search_path = public;
revoke all on function private.are_friends(uuid, uuid) from public, anon;
grant execute on function private.are_friends(uuid, uuid) to authenticated;
revoke all on function private.on_new_user() from public, anon, authenticated;
revoke all on function private.friendship_guard() from public, anon, authenticated;
