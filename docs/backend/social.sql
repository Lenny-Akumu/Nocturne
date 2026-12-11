-- Nocturne social layer: friend codes, friends, now listening, Music DNA, chat.
-- Run the whole file once in the SQL editor of the account project. Running it again is safe.
-- The app talks to these through PostgREST with the signed-in user's token; it never stores email here.

-- ---------- helpers ----------

create or replace function public.social_now_ms() returns bigint
language sql volatile as $$ select (extract(epoch from clock_timestamp()) * 1000)::bigint $$;

-- 8 characters, no look-alikes (no 0/O, 1/I)
create or replace function public.social_new_code() returns text
language plpgsql volatile security definer set search_path = public as $$
declare
  alphabet constant text := 'ABCDEFGHJKLMNPQRSTUVWXYZ23456789';
  b bytea;
  c text;
begin
  loop
    b := decode(md5(gen_random_uuid()::text), 'hex');
    c := '';
    for i in 0..7 loop
      c := c || substr(alphabet, (get_byte(b, i) % 32) + 1, 1);
    end loop;
    exit when not exists (select 1 from public.social_profiles where friend_code = c);
  end loop;
  return c;
end $$;

-- ---------- tables ----------

create table if not exists public.social_profiles (
  user_id      uuid primary key references auth.users(id) on delete cascade,
  friend_code  text not null unique,
  handle       text not null default '' check (char_length(handle) <= 24),
  display_name text check (char_length(display_name) <= 40),
  avatar_url   text check (char_length(avatar_url) <= 500),
  updated_ms   bigint not null default public.social_now_ms()
);
alter table public.social_profiles alter column friend_code set default public.social_new_code();
create index if not exists social_profiles_handle on public.social_profiles (lower(handle));

create table if not exists public.friendships (
  requester  uuid not null references auth.users(id) on delete cascade,
  addressee  uuid not null references auth.users(id) on delete cascade,
  status     text not null default 'pending' check (status in ('pending', 'accepted')),
  created_ms bigint not null default public.social_now_ms(),
  primary key (requester, addressee),
  check (requester <> addressee)
);
create unique index if not exists friendships_pair on public.friendships (least(requester, addressee), greatest(requester, addressee));
create index if not exists friendships_addressee on public.friendships (addressee);

create table if not exists public.now_playing (
  user_id    uuid primary key references auth.users(id) on delete cascade,
  track      jsonb not null check (octet_length(track::text) < 4000),
  playing    boolean not null default true,
  updated_ms bigint not null default public.social_now_ms()
);

create table if not exists public.music_dna (
  user_id    uuid primary key references auth.users(id) on delete cascade,
  data       jsonb not null check (octet_length(data::text) < 32000),
  updated_ms bigint not null default public.social_now_ms()
);

create table if not exists public.messages (
  id         bigint generated always as identity primary key,
  sender     uuid not null default auth.uid() references auth.users(id) on delete cascade,
  recipient  uuid not null references auth.users(id) on delete cascade,
  kind       text not null default 'text' check (kind in ('text', 'track', 'blend')),
  body       text not null default '' check (char_length(body) <= 2000),
  track      jsonb check (track is null or octet_length(track::text) < 4000),
  created_ms bigint not null default public.social_now_ms(),
  read_ms    bigint,
  check (sender <> recipient)
);
create index if not exists messages_pair on public.messages (sender, recipient, id desc);
create index if not exists messages_unread on public.messages (recipient) where read_ms is null;

-- ---------- who may see whom ----------

create or replace function public.are_friends(a uuid, b uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from friendships
    where status = 'accepted' and ((requester = a and addressee = b) or (requester = b and addressee = a))
  )
$$;

-- friends, or a request either way (so the name shows on the request)
create or replace function public.social_linked(a uuid, b uuid) returns boolean
language sql stable security definer set search_path = public as $$
  select exists (
    select 1 from friendships
    where (requester = a and addressee = b) or (requester = b and addressee = a)
  )
$$;

-- ---------- write guards ----------

-- server time stamps, and at most one now-playing write every 5 s
create or replace function public.now_playing_guard() returns trigger
language plpgsql as $$
begin
  if tg_op = 'UPDATE' and old.updated_ms > public.social_now_ms() - 5000 then
    raise exception 'too many updates' using errcode = 'P0001';
  end if;
  new.updated_ms := public.social_now_ms();
  return new;
end $$;
drop trigger if exists now_playing_guard on public.now_playing;
create trigger now_playing_guard before insert or update on public.now_playing
  for each row execute function public.now_playing_guard();

create or replace function public.music_dna_guard() returns trigger
language plpgsql as $$
begin
  if tg_op = 'UPDATE' and old.updated_ms > public.social_now_ms() - 60000 then
    raise exception 'too many updates' using errcode = 'P0001';
  end if;
  new.updated_ms := public.social_now_ms();
  return new;
end $$;
drop trigger if exists music_dna_guard on public.music_dna;
create trigger music_dna_guard before insert or update on public.music_dna
  for each row execute function public.music_dna_guard();

-- at most 30 messages a minute per sender
create or replace function public.messages_guard() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  if (select count(*) from messages where sender = new.sender and created_ms > public.social_now_ms() - 60000) >= 30 then
    raise exception 'slow down' using errcode = 'P0001';
  end if;
  new.created_ms := public.social_now_ms();
  new.read_ms := null;
  return new;
end $$;
drop trigger if exists messages_guard on public.messages;
create trigger messages_guard before insert on public.messages
  for each row execute function public.messages_guard();

-- ---------- row level security ----------

alter table public.social_profiles enable row level security;
alter table public.friendships     enable row level security;
alter table public.now_playing     enable row level security;
alter table public.music_dna       enable row level security;
alter table public.messages        enable row level security;

drop policy if exists "own or linked" on public.social_profiles;
create policy "own or linked" on public.social_profiles for select to authenticated
  using (user_id = auth.uid() or public.social_linked(auth.uid(), user_id));
drop policy if exists "insert own" on public.social_profiles;
create policy "insert own" on public.social_profiles for insert to authenticated with check (user_id = auth.uid());
drop policy if exists "update own" on public.social_profiles;
create policy "update own" on public.social_profiles for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists "delete own" on public.social_profiles;
create policy "delete own" on public.social_profiles for delete to authenticated using (user_id = auth.uid());

-- friendships change only through the functions below
drop policy if exists "mine" on public.friendships;
create policy "mine" on public.friendships for select to authenticated using (auth.uid() in (requester, addressee));

drop policy if exists "own or friend" on public.now_playing;
create policy "own or friend" on public.now_playing for select to authenticated
  using (user_id = auth.uid() or public.are_friends(auth.uid(), user_id));
drop policy if exists "insert own" on public.now_playing;
create policy "insert own" on public.now_playing for insert to authenticated with check (user_id = auth.uid());
drop policy if exists "update own" on public.now_playing;
create policy "update own" on public.now_playing for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists "delete own" on public.now_playing;
create policy "delete own" on public.now_playing for delete to authenticated using (user_id = auth.uid());

drop policy if exists "own or friend" on public.music_dna;
create policy "own or friend" on public.music_dna for select to authenticated
  using (user_id = auth.uid() or public.are_friends(auth.uid(), user_id));
drop policy if exists "insert own" on public.music_dna;
create policy "insert own" on public.music_dna for insert to authenticated with check (user_id = auth.uid());
drop policy if exists "update own" on public.music_dna;
create policy "update own" on public.music_dna for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists "delete own" on public.music_dna;
create policy "delete own" on public.music_dna for delete to authenticated using (user_id = auth.uid());

drop policy if exists "participants" on public.messages;
create policy "participants" on public.messages for select to authenticated using (auth.uid() in (sender, recipient));
drop policy if exists "send to friends" on public.messages;
create policy "send to friends" on public.messages for insert to authenticated
  with check (sender = auth.uid() and public.are_friends(sender, recipient));
drop policy if exists "delete own" on public.messages;
create policy "delete own" on public.messages for delete to authenticated using (sender = auth.uid());

-- ---------- column rights (nobody but the server picks codes, times or read marks) ----------
-- upserts send user_id again, so it's in the update lists; the policies keep it your own

revoke all on public.social_profiles, public.friendships, public.now_playing, public.music_dna, public.messages from anon, authenticated;

grant select, delete on public.social_profiles to authenticated;
grant insert (user_id, handle, display_name, avatar_url), update (user_id, handle, display_name, avatar_url) on public.social_profiles to authenticated;
grant select on public.friendships to authenticated;
grant select, delete on public.now_playing to authenticated;
grant insert (user_id, track, playing), update (user_id, track, playing) on public.now_playing to authenticated;
grant select, delete on public.music_dna to authenticated;
grant insert (user_id, data), update (user_id, data) on public.music_dna to authenticated;
grant select, delete on public.messages to authenticated;
grant insert (recipient, kind, body, track) on public.messages to authenticated;

-- ---------- functions the app calls ----------

-- find people by friend code or exact @handle; shows only name and photo
create or replace function public.social_find(q text)
returns table (user_id uuid, handle text, display_name text, avatar_url text)
language sql stable security definer set search_path = public as $$
  select p.user_id, p.handle, p.display_name, p.avatar_url
  from social_profiles p
  where auth.uid() is not null
    and p.user_id <> auth.uid()
    and char_length(trim(q)) >= 3
    and (p.friend_code = upper(trim(q)) or (p.handle <> '' and lower(p.handle) = lower(trim(leading '@' from trim(q)))))
  limit 5
$$;

-- returns 'sent', 'pending', 'accepted' (they had asked us) or 'friends'
create or replace function public.social_request(target uuid) returns text
language plpgsql security definer set search_path = public as $$
declare
  me uuid := auth.uid();
  f friendships;
begin
  if me is null or target is null or target = me then raise exception 'bad request' using errcode = '22023'; end if;
  if not exists (select 1 from social_profiles where user_id = target) then raise exception 'not found' using errcode = '22023'; end if;
  select * into f from friendships
    where (requester = me and addressee = target) or (requester = target and addressee = me);
  if found then
    if f.status = 'accepted' then return 'friends'; end if;
    if f.requester = target then
      update friendships set status = 'accepted' where requester = target and addressee = me;
      return 'accepted';
    end if;
    return 'pending';
  end if;
  if (select count(*) from friendships where requester = me and status = 'pending') >= 50 then
    raise exception 'too many open requests' using errcode = 'P0001';
  end if;
  insert into friendships (requester, addressee) values (me, target);
  return 'sent';
end $$;

create or replace function public.social_respond(other uuid, accept boolean) returns void
language plpgsql security definer set search_path = public as $$
begin
  if accept then
    update friendships set status = 'accepted' where requester = other and addressee = auth.uid() and status = 'pending';
  else
    delete from friendships where requester = other and addressee = auth.uid() and status = 'pending';
  end if;
end $$;

-- unfriend, or take back a request
create or replace function public.social_remove(other uuid) returns void
language sql security definer set search_path = public as $$
  delete from friendships
  where (requester = auth.uid() and addressee = other) or (requester = other and addressee = auth.uid())
$$;

create or replace function public.social_mark_read(other uuid) returns void
language sql security definer set search_path = public as $$
  update messages set read_ms = public.social_now_ms()
  where recipient = auth.uid() and sender = other and read_ms is null
$$;

create or replace function public.social_reset_code() returns text
language plpgsql security definer set search_path = public as $$
declare c text := public.social_new_code();
begin
  update social_profiles set friend_code = c, updated_ms = public.social_now_ms() where user_id = auth.uid();
  return c;
end $$;

revoke execute on function public.social_find(text), public.social_request(uuid), public.social_respond(uuid, boolean),
  public.social_remove(uuid), public.social_mark_read(uuid), public.social_reset_code(),
  public.are_friends(uuid, uuid), public.social_linked(uuid, uuid) from public, anon;
grant execute on function public.social_find(text), public.social_request(uuid), public.social_respond(uuid, boolean),
  public.social_remove(uuid), public.social_mark_read(uuid), public.social_reset_code(),
  public.are_friends(uuid, uuid), public.social_linked(uuid, uuid) to authenticated;

-- PostgREST picks up the new tables and functions
notify pgrst, 'reload schema';

-- The app polls (chat every 4 s while open, the rest every 45 s), so realtime is not needed.
-- To try realtime later: alter publication supabase_realtime add table public.messages, public.now_playing;
