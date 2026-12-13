-- Nocturne social layer: friend codes, friends, blocks, now listening, Music DNA, chat.
-- Run the whole file in the SQL editor of the account project (after docs/supabase/schema.sql). Running it again is safe.
-- The app talks to these through PostgREST with the signed-in user's token; it never stores email here.
-- Helpers, counters and the block list live in the "private" schema, which PostgREST doesn't expose.
-- After re-running this, run docs/supabase/v3-security.sql again: it adds daily caps (social_find included).

create schema if not exists private;
revoke all on schema private from public, anon;
-- policies call two checks in here, so signed-in users need to reach the schema (not the API)
grant usage on schema private to authenticated;

-- ---------- helpers ----------

create or replace function private.social_now_ms() returns bigint
language sql volatile set search_path = '' as $$ select (extract(epoch from clock_timestamp()) * 1000)::bigint $$;

-- 8 characters, no look-alikes (no 0/O, 1/I)
create or replace function private.social_new_code() returns text
language plpgsql volatile security definer set search_path = '' as $$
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

-- the first draft of this file kept these in public; nothing outside this file used them
drop function if exists public.social_now_ms() cascade;
drop function if exists public.social_new_code() cascade;
drop function if exists public.social_linked(uuid, uuid) cascade;
-- schema.sql moves its are_friends into private already; if an old public one is still around, do the same
do $$ begin
  if to_regprocedure('public.are_friends(uuid, uuid)') is not null then
    if to_regprocedure('private.are_friends(uuid, uuid)') is null then
      alter function public.are_friends(uuid, uuid) set schema private;
    else
      begin
        drop function public.are_friends(uuid, uuid);
      exception when dependent_objects_still_exist then
        revoke all on function public.are_friends(uuid, uuid) from public, anon;
      end;
    end if;
  end if;
  if to_regprocedure('private.are_friends(uuid, uuid)') is not null then
    revoke all on function private.are_friends(uuid, uuid) from public, anon;
    grant execute on function private.are_friends(uuid, uuid) to authenticated;
  end if;
end $$;

-- ---------- tables ----------

create table if not exists public.social_profiles (
  user_id      uuid primary key references auth.users(id) on delete cascade,
  friend_code  text not null unique,
  handle       text not null default '',
  display_name text,
  avatar_url   text,
  updated_ms   bigint not null
);
alter table public.social_profiles alter column friend_code set default private.social_new_code();
alter table public.social_profiles alter column updated_ms set default private.social_now_ms();

-- schema.sql may have made this table already (with created_at); the columns below are added if missing
create table if not exists public.friendships (
  requester  uuid not null references auth.users(id) on delete cascade,
  addressee  uuid not null references auth.users(id) on delete cascade,
  status     text not null default 'pending' check (status in ('pending', 'accepted')),
  primary key (requester, addressee),
  check (requester <> addressee)
);
alter table public.friendships add column if not exists created_ms bigint;
update public.friendships set created_ms = private.social_now_ms() where created_ms is null;
alter table public.friendships alter column created_ms set default private.social_now_ms();
alter table public.friendships alter column created_ms set not null;
create unique index if not exists friendships_pair on public.friendships (least(requester, addressee), greatest(requester, addressee));
create index if not exists friendships_addressee on public.friendships (addressee);

create table if not exists public.now_playing (
  user_id    uuid primary key references auth.users(id) on delete cascade,
  track      jsonb not null,
  playing    boolean not null default true,
  updated_ms bigint not null
);
alter table public.now_playing add column if not exists device text;
alter table public.now_playing alter column updated_ms drop default;

create table if not exists public.music_dna (
  user_id    uuid primary key references auth.users(id) on delete cascade,
  data       jsonb not null,
  updated_ms bigint not null
);
alter table public.music_dna alter column updated_ms drop default;

create table if not exists public.messages (
  id         bigint generated always as identity primary key,
  sender     uuid not null default auth.uid() references auth.users(id) on delete cascade,
  recipient  uuid not null references auth.users(id) on delete cascade,
  kind       text not null default 'text',
  body       text not null default '',
  track      jsonb,
  created_ms bigint not null,
  read_ms    bigint,
  check (sender <> recipient)
);
alter table public.messages alter column created_ms drop default;
create index if not exists messages_pair on public.messages (sender, recipient, id desc);
create index if not exists messages_in on public.messages (recipient, sender, id desc);
create index if not exists messages_unread on public.messages (recipient) where read_ms is null;

-- who blocked whom; read only through social_blocked()
create table if not exists private.social_blocks (
  blocker    uuid not null references auth.users(id) on delete cascade,
  blocked    uuid not null references auth.users(id) on delete cascade,
  created_ms bigint not null default private.social_now_ms(),
  primary key (blocker, blocked),
  check (blocker <> blocked)
);
create index if not exists social_blocks_blocked on private.social_blocks (blocked);

-- after a decline, a taken-back request or an unfriend: no new request for a day
create table if not exists private.social_cooldowns (
  requester uuid not null references auth.users(id) on delete cascade,
  addressee uuid not null references auth.users(id) on delete cascade,
  until_ms  bigint not null,
  primary key (requester, addressee)
);

-- rate limit counters; people can't delete these, unlike their own messages
create table if not exists private.social_hits (
  user_id uuid not null references auth.users(id) on delete cascade,
  kind    text not null,
  at_ms   bigint not null
);
create index if not exists social_hits_key on private.social_hits (user_id, kind, at_ms);

revoke all on private.social_blocks, private.social_cooldowns, private.social_hits from public, anon, authenticated;

-- ---------- private helpers ----------

-- one-argument checks against the caller, for policies; not reachable through the API
create or replace function private.social_is_friend(other uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.friendships
    where status = 'accepted'
      and ((requester = auth.uid() and addressee = other) or (requester = other and addressee = auth.uid()))
  )
$$;

-- friends, or a request either way (so the name shows on the request)
create or replace function private.social_is_linked(other uuid) returns boolean
language sql stable security definer set search_path = '' as $$
  select exists (
    select 1 from public.friendships
    where (requester = auth.uid() and addressee = other) or (requester = other and addressee = auth.uid())
  )
$$;

-- at most max_hits of one kind per window, per person
create or replace function private.social_throttle(who uuid, what text, max_hits int, window_ms bigint) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare now_ms bigint := private.social_now_ms();
begin
  perform pg_advisory_xact_lock(hashtext(who::text || what));
  delete from private.social_hits where user_id = who and kind = what and at_ms <= now_ms - window_ms;
  if (select count(*) from private.social_hits where user_id = who and kind = what) >= max_hits then
    raise exception 'slow down' using errcode = 'P0001';
  end if;
  insert into private.social_hits (user_id, kind, at_ms) values (who, what, now_ms);
end $$;

create or replace function private.social_cool(a uuid, b uuid) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare now_ms bigint := private.social_now_ms();
begin
  delete from private.social_cooldowns where until_ms < now_ms;
  insert into private.social_cooldowns (requester, addressee, until_ms) values (a, b, now_ms + 24 * 3600000)
  on conflict (requester, addressee) do update set until_ms = excluded.until_ms;
end $$;

-- the handle is the account's unique username (public.profiles), never something the app picks
create or replace function private.social_handle_for(uid uuid) returns text
language plpgsql stable security definer set search_path = '' as $$
declare h text;
begin
  begin
    execute 'select lower(username::text) from public.profiles where id = $1' into h using uid;
  exception when undefined_table or undefined_column then
    return '';
  end;
  if h is null or h !~ '^[a-z0-9_.]{3,24}$' then return ''; end if;
  -- a stale row still holding it: stay without a handle, the friend code still works
  if exists (select 1 from public.social_profiles s where s.handle = h and s.user_id <> uid) then return ''; end if;
  return h;
end $$;

-- ---------- write guards ----------

create or replace function private.social_profiles_guard() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  new.handle := private.social_handle_for(new.user_id);
  new.display_name := nullif(left(trim(coalesce(new.display_name, '')), 40), '');
  if new.avatar_url is not null and (new.avatar_url !~ '^https://' or char_length(new.avatar_url) > 500) then
    new.avatar_url := null;
  end if;
  new.updated_ms := private.social_now_ms();
  return new;
end $$;
drop trigger if exists social_profiles_guard on public.social_profiles;
create trigger social_profiles_guard before insert or update on public.social_profiles
  for each row execute function private.social_profiles_guard();

-- a renamed account takes its new handle along
create or replace function private.social_handle_sync() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  -- anyone still holding the new name gets theirs recomputed first
  update public.social_profiles set updated_ms = 0 where handle = lower(new.username::text) and user_id <> new.id;
  update public.social_profiles set updated_ms = 0 where user_id = new.id;
  return null;
end $$;
do $$ begin
  if to_regclass('public.profiles') is not null then
    drop trigger if exists social_handle_sync on public.profiles;
    create trigger social_handle_sync after update of username on public.profiles
      for each row execute function private.social_handle_sync();
  end if;
end $$;

-- server time stamps, at most one write every 5 s, and a paused device doesn't hide one that's playing
create or replace function private.now_playing_guard() returns trigger
language plpgsql security definer set search_path = '' as $$
declare now_ms bigint := private.social_now_ms();
begin
  if tg_op = 'UPDATE' then
    if not new.playing and old.playing and old.device is distinct from new.device and old.updated_ms > now_ms - 7 * 60000 then
      return null;
    end if;
    if old.updated_ms > now_ms - 5000 then
      raise exception 'slow down' using errcode = 'P0001';
    end if;
  end if;
  new.updated_ms := now_ms;
  return new;
end $$;
drop trigger if exists now_playing_guard on public.now_playing;
create trigger now_playing_guard before insert or update on public.now_playing
  for each row execute function private.now_playing_guard();

create or replace function private.music_dna_guard() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  if tg_op = 'UPDATE' and old.updated_ms > private.social_now_ms() - 60000 then
    raise exception 'slow down' using errcode = 'P0001';
  end if;
  new.updated_ms := private.social_now_ms();
  return new;
end $$;
drop trigger if exists music_dna_guard on public.music_dna;
create trigger music_dna_guard before insert or update on public.music_dna
  for each row execute function private.music_dna_guard();

-- at most 30 messages a minute per sender, counted where deleting a message doesn't undo it
create or replace function private.messages_guard() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  perform private.social_throttle(new.sender, 'message', 30, 60000);
  new.created_ms := private.social_now_ms();
  new.read_ms := null;
  return new;
end $$;
drop trigger if exists messages_guard on public.messages;
create trigger messages_guard before insert on public.messages
  for each row execute function private.messages_guard();

-- the old public trigger functions from the first draft
drop function if exists public.now_playing_guard() cascade;
drop function if exists public.music_dna_guard() cascade;
drop function if exists public.messages_guard() cascade;

-- ---------- checks (rows that break them are fixed first, so this runs again cleanly) ----------

update public.social_profiles set updated_ms = 0;  -- the guard recomputes handles, names and photos
drop index if exists public.social_profiles_handle;
create unique index if not exists social_profiles_handle_unique on public.social_profiles (handle) where handle <> '';

alter table public.social_profiles drop constraint if exists social_profiles_handle_check;
alter table public.social_profiles add constraint social_profiles_handle_check check (handle = '' or handle ~ '^[a-z0-9_.]{3,24}$');
alter table public.social_profiles drop constraint if exists social_profiles_display_name_check;
alter table public.social_profiles add constraint social_profiles_display_name_check check (char_length(display_name) <= 40);
alter table public.social_profiles drop constraint if exists social_profiles_avatar_url_check;
alter table public.social_profiles add constraint social_profiles_avatar_url_check
  check (avatar_url is null or (avatar_url ~ '^https://' and char_length(avatar_url) <= 500));

-- links inside a shared song: https only, and a song on someone's device carries no path
-- (the same test runs on the song list inside Music DNA)
delete from public.now_playing where octet_length(track::text) >= 4000 or jsonb_path_exists(track,
  '$ ? ((@.artworkUrl.type() == "string" && !(@.artworkUrl starts with "https://")) || (@.url.type() == "string" && !(@.url starts with "https://")) || (@.source == "LOCAL" && @.id.type() == "string" && @.id != "" && !(@.id starts with "https://")))');
alter table public.now_playing drop constraint if exists now_playing_track_check;
alter table public.now_playing add constraint now_playing_track_check check (
  octet_length(track::text) < 4000 and jsonb_typeof(track) = 'object' and not jsonb_path_exists(track,
  '$ ? ((@.artworkUrl.type() == "string" && !(@.artworkUrl starts with "https://")) || (@.url.type() == "string" && !(@.url starts with "https://")) || (@.source == "LOCAL" && @.id.type() == "string" && @.id != "" && !(@.id starts with "https://")))'));
alter table public.now_playing drop constraint if exists now_playing_device_check;
alter table public.now_playing add constraint now_playing_device_check check (char_length(device) <= 40);

delete from public.music_dna where octet_length(data::text) >= 32000 or jsonb_path_exists(data,
  '$.tracks[*] ? ((@.artworkUrl.type() == "string" && !(@.artworkUrl starts with "https://")) || (@.url.type() == "string" && !(@.url starts with "https://")) || (@.source == "LOCAL" && @.id.type() == "string" && @.id != "" && !(@.id starts with "https://")))');
alter table public.music_dna drop constraint if exists music_dna_data_check;
alter table public.music_dna add constraint music_dna_data_check check (
  octet_length(data::text) < 32000 and not jsonb_path_exists(data,
  '$.tracks[*] ? ((@.artworkUrl.type() == "string" && !(@.artworkUrl starts with "https://")) || (@.url.type() == "string" && !(@.url starts with "https://")) || (@.source == "LOCAL" && @.id.type() == "string" && @.id != "" && !(@.id starts with "https://")))'));

update public.messages set track = null where track is not null and (octet_length(track::text) >= 4000 or jsonb_path_exists(track,
  '$ ? ((@.artworkUrl.type() == "string" && !(@.artworkUrl starts with "https://")) || (@.url.type() == "string" && !(@.url starts with "https://")) || (@.source == "LOCAL" && @.id.type() == "string" && @.id != "" && !(@.id starts with "https://")))'));
alter table public.messages drop constraint if exists messages_kind_check;
alter table public.messages add constraint messages_kind_check check (kind in ('text', 'track', 'blend'));
alter table public.messages drop constraint if exists messages_body_check;
alter table public.messages add constraint messages_body_check check (char_length(body) <= 2000);
alter table public.messages drop constraint if exists messages_track_check;
alter table public.messages add constraint messages_track_check check (track is null or (
  octet_length(track::text) < 4000 and jsonb_typeof(track) = 'object' and not jsonb_path_exists(track,
  '$ ? ((@.artworkUrl.type() == "string" && !(@.artworkUrl starts with "https://")) || (@.url.type() == "string" && !(@.url starts with "https://")) || (@.source == "LOCAL" && @.id.type() == "string" && @.id != "" && !(@.id starts with "https://")))')));

-- ---------- row level security ----------

alter table public.social_profiles enable row level security;
alter table public.friendships     enable row level security;
alter table public.now_playing     enable row level security;
alter table public.music_dna       enable row level security;
alter table public.messages        enable row level security;
-- private tables aren't reachable through the API; RLS on with no policies just to be safe
alter table private.social_blocks    enable row level security;
alter table private.social_cooldowns enable row level security;
alter table private.social_hits      enable row level security;

drop policy if exists "own or linked" on public.social_profiles;
create policy "own or linked" on public.social_profiles for select to authenticated
  using (user_id = auth.uid() or private.social_is_linked(user_id));
-- profiles are written only through social_ensure_profile()
drop policy if exists "insert own" on public.social_profiles;
drop policy if exists "update own" on public.social_profiles;
drop policy if exists "delete own" on public.social_profiles;
create policy "delete own" on public.social_profiles for delete to authenticated using (user_id = auth.uid());

-- friendships change only through the functions below (schema.sql's direct-write policies go)
drop policy if exists "friends ask" on public.friendships;
drop policy if exists "friends accept" on public.friendships;
drop policy if exists "friends remove" on public.friendships;
drop policy if exists "friends read" on public.friendships;
drop policy if exists "mine" on public.friendships;
create policy "mine" on public.friendships for select to authenticated using (auth.uid() in (requester, addressee));

drop policy if exists "own or friend" on public.now_playing;
create policy "own or friend" on public.now_playing for select to authenticated
  using (user_id = auth.uid() or private.social_is_friend(user_id));
drop policy if exists "insert own" on public.now_playing;
create policy "insert own" on public.now_playing for insert to authenticated with check (user_id = auth.uid());
drop policy if exists "update own" on public.now_playing;
create policy "update own" on public.now_playing for update to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());
drop policy if exists "delete own" on public.now_playing;
create policy "delete own" on public.now_playing for delete to authenticated using (user_id = auth.uid());

drop policy if exists "own or friend" on public.music_dna;
create policy "own or friend" on public.music_dna for select to authenticated
  using (user_id = auth.uid() or private.social_is_friend(user_id));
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
  with check (sender = auth.uid() and private.social_is_friend(recipient));
drop policy if exists "delete own" on public.messages;
create policy "delete own" on public.messages for delete to authenticated using (sender = auth.uid());

-- ---------- column rights (nobody but the server picks codes, handles, times or read marks) ----------
-- upserts send user_id again, so it's in the update lists; the policies keep it your own.
-- This also takes away the direct writes schema.sql's default grants allowed on friendships.

revoke all on public.social_profiles, public.friendships, public.now_playing, public.music_dna, public.messages from public, anon, authenticated;

-- no friend_code here: only its owner gets it, from social_ensure_profile()
grant select (user_id, handle, display_name, avatar_url, updated_ms), delete on public.social_profiles to authenticated;
grant select on public.friendships to authenticated;
grant select, delete on public.now_playing to authenticated;
grant insert (user_id, track, playing, device), update (user_id, track, playing, device) on public.now_playing to authenticated;
grant select, delete on public.music_dna to authenticated;
grant insert (user_id, data), update (user_id, data) on public.music_dna to authenticated;
grant select, delete on public.messages to authenticated;
grant insert (recipient, kind, body, track) on public.messages to authenticated;

-- ---------- functions the app calls ----------

-- makes or updates my card; returns my code and the handle the server gave me
drop function if exists public.social_ensure_profile(text, text);
create function public.social_ensure_profile(p_name text, p_avatar text)
returns table (friend_code text, handle text)
language plpgsql volatile security definer set search_path = '' as $$
#variable_conflict use_column
declare me uuid := auth.uid();
begin
  if me is null then raise exception 'not signed in' using errcode = '42501'; end if;
  insert into public.social_profiles as s (user_id, display_name, avatar_url) values (me, p_name, p_avatar)
  on conflict (user_id) do update set display_name = excluded.display_name, avatar_url = excluded.avatar_url;
  return query select s.friend_code, s.handle from public.social_profiles s where s.user_id = me;
end $$;

-- find people by friend code or exact @handle; shows only name and photo. 30 lookups per 10 min.
drop function if exists public.social_find(text);
create function public.social_find(q text)
returns table (user_id uuid, handle text, display_name text, avatar_url text)
language plpgsql volatile security definer set search_path = '' as $$
#variable_conflict use_column
declare
  me uuid := auth.uid();
  s text := trim(coalesce(q, ''));
begin
  if me is null or char_length(s) < 3 or char_length(s) > 40 then return; end if;
  perform private.social_throttle(me, 'find', 30, 600000);
  return query
    select p.user_id, p.handle, p.display_name, p.avatar_url
    from public.social_profiles p
    where p.user_id <> me
      and (p.friend_code = upper(s) or (p.handle <> '' and p.handle = lower(ltrim(s, '@'))))
      -- blocked either way: as if they weren't there
      and not exists (select 1 from private.social_blocks b
        where (b.blocker = p.user_id and b.blocked = me) or (b.blocker = me and b.blocked = p.user_id))
    limit 5;
end $$;

-- returns 'sent', 'pending', 'accepted' (they had asked us) or 'friends'. 20 new requests an hour.
create or replace function public.social_request(target uuid) returns text
language plpgsql volatile security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  f public.friendships;
begin
  if me is null or target is null or target = me then raise exception 'bad request' using errcode = '22023'; end if;
  if not exists (select 1 from public.social_profiles where user_id = target)
     or exists (select 1 from private.social_blocks where blocker = target and blocked = me) then
    raise exception 'not found' using errcode = '22023';
  end if;
  if exists (select 1 from private.social_blocks where blocker = me and blocked = target) then
    raise exception 'blocked' using errcode = 'P0001';
  end if;
  select * into f from public.friendships
    where (requester = me and addressee = target) or (requester = target and addressee = me);
  if found then
    if f.status = 'accepted' then return 'friends'; end if;
    if f.requester = target then
      update public.friendships set status = 'accepted' where requester = target and addressee = me;
      return 'accepted';
    end if;
    return 'pending';
  end if;
  if exists (select 1 from private.social_cooldowns where requester = me and addressee = target and until_ms > private.social_now_ms()) then
    raise exception 'request cooldown' using errcode = 'P0001';
  end if;
  if (select count(*) from public.friendships where requester = me and status = 'pending') >= 50 then
    raise exception 'too many open requests' using errcode = 'P0001';
  end if;
  perform private.social_throttle(me, 'request', 20, 3600000);
  insert into public.friendships (requester, addressee, created_ms) values (me, target, private.social_now_ms());
  return 'sent';
end $$;

create or replace function public.social_respond(other uuid, accept boolean) returns void
language plpgsql volatile security definer set search_path = '' as $$
begin
  if accept then
    update public.friendships set status = 'accepted' where requester = other and addressee = auth.uid() and status = 'pending';
  else
    delete from public.friendships where requester = other and addressee = auth.uid() and status = 'pending';
    if found then perform private.social_cool(other, auth.uid()); end if;
  end if;
end $$;

-- unfriend, or take back a request; either way no new request from me for a day
create or replace function public.social_remove(other uuid) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare
  me uuid := auth.uid();
  f public.friendships;
begin
  delete from public.friendships
    where (requester = me and addressee = other) or (requester = other and addressee = me)
    returning * into f;
  if not found then return; end if;
  if f.status = 'pending' and f.requester = other then
    perform private.social_cool(other, me);  -- same as declining
  else
    perform private.social_cool(me, other);
  end if;
end $$;

-- ends the friendship and any request, and stops requests and messages both ways
create or replace function public.social_block(other uuid) returns void
language plpgsql volatile security definer set search_path = '' as $$
declare me uuid := auth.uid();
begin
  if me is null or other is null or other = me then raise exception 'bad request' using errcode = '22023'; end if;
  delete from public.friendships where (requester = me and addressee = other) or (requester = other and addressee = me);
  insert into private.social_blocks (blocker, blocked) values (me, other) on conflict do nothing;
end $$;

create or replace function public.social_unblock(other uuid) returns void
language sql volatile security definer set search_path = '' as $$
  delete from private.social_blocks where blocker = auth.uid() and blocked = other
$$;

-- the people I blocked, so they can be unblocked
drop function if exists public.social_blocked();
create function public.social_blocked()
returns table (user_id uuid, handle text, display_name text, avatar_url text)
language sql stable security definer set search_path = '' as $$
  select b.blocked, coalesce(p.handle, ''), p.display_name, p.avatar_url
  from private.social_blocks b left join public.social_profiles p on p.user_id = b.blocked
  where b.blocker = auth.uid()
  order by b.created_ms desc
$$;

create or replace function public.social_mark_read(other uuid) returns void
language sql volatile security definer set search_path = '' as $$
  update public.messages set read_ms = private.social_now_ms()
  where recipient = auth.uid() and sender = other and read_ms is null
$$;

-- newest message with each person, plus how many of theirs I haven't read
drop function if exists public.social_last_messages();
create function public.social_last_messages()
returns table (other uuid, id bigint, sender uuid, recipient uuid, kind text, body text, track jsonb, created_ms bigint, read_ms bigint, unread int)
language sql stable security definer set search_path = '' as $$
  with last as (
    select distinct on (o) case when m.sender = auth.uid() then m.recipient else m.sender end as o,
      m.id, m.sender, m.recipient, m.kind, m.body, m.track, m.created_ms, m.read_ms
    from public.messages m
    where m.sender = auth.uid() or m.recipient = auth.uid()
    order by o, m.id desc
  ), unread as (
    select m.sender as o, count(*)::int as n
    from public.messages m
    where m.recipient = auth.uid() and m.read_ms is null
    group by m.sender
  )
  select l.o, l.id, l.sender, l.recipient, l.kind, l.body, l.track, l.created_ms, l.read_ms, coalesce(u.n, 0)
  from last l left join unread u on u.o = l.o
$$;

create or replace function public.social_reset_code() returns text
language plpgsql volatile security definer set search_path = '' as $$
declare c text := private.social_new_code();
begin
  if auth.uid() is null then raise exception 'not signed in' using errcode = '42501'; end if;
  perform private.social_throttle(auth.uid(), 'code', 10, 3600000);
  update public.social_profiles set friend_code = c where user_id = auth.uid();
  return c;
end $$;

-- ---------- who may run what ----------

revoke all on function
  private.social_now_ms(), private.social_new_code(), private.social_throttle(uuid, text, int, bigint),
  private.social_cool(uuid, uuid), private.social_handle_for(uuid),
  private.social_profiles_guard(), private.social_handle_sync(), private.now_playing_guard(),
  private.music_dna_guard(), private.messages_guard(),
  private.social_is_friend(uuid), private.social_is_linked(uuid)
  from public, anon, authenticated;
-- the policies run these as the signed-in user; they only ever look at the caller's own links
grant execute on function private.social_is_friend(uuid), private.social_is_linked(uuid) to authenticated;

revoke all on function
  public.social_ensure_profile(text, text), public.social_find(text), public.social_request(uuid),
  public.social_respond(uuid, boolean), public.social_remove(uuid), public.social_block(uuid),
  public.social_unblock(uuid), public.social_blocked(), public.social_mark_read(uuid),
  public.social_last_messages(), public.social_reset_code()
  from public, anon;
grant execute on function
  public.social_ensure_profile(text, text), public.social_find(text), public.social_request(uuid),
  public.social_respond(uuid, boolean), public.social_remove(uuid), public.social_block(uuid),
  public.social_unblock(uuid), public.social_blocked(), public.social_mark_read(uuid),
  public.social_last_messages(), public.social_reset_code()
  to authenticated;

-- PostgREST picks up the new tables and functions
notify pgrst, 'reload schema';

-- The app polls (chat every few seconds while open and on screen, the rest every 45 s to a few minutes),
-- so realtime is not needed. To try it later: alter publication supabase_realtime add table public.messages, public.now_playing;
