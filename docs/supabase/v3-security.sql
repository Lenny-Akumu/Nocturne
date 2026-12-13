-- Nocturne v3: security fixes, rate limits for reports and social, crash grouping.
--
-- Run order (SQL Editor -> New query -> paste -> Run), each once, all safe to re-run:
--   1. docs/supabase/schema.sql
--   2. docs/backend/social.sql
--   3. docs/supabase/cloud.sql
--   4. docs/supabase/v2.sql
--   5. docs/supabase/report-mail.sql   (optional, mails reports)
--   6. docs/supabase/v3-security.sql   (this file; run it again after re-running any of the above)
--
-- What it does:
--   * profiles: you only read your own row (it held every account's real name and photo, readable by any account)
--   * column rights: clients write only the columns the app sends; nobody picks created_at, done, ids
--   * reports: insert-only for clients, server time stamps, rate limits per account / per IP / overall
--   * social: daily caps on messages, friend requests and lookups on top of social.sql's per-minute ones;
--     caps on the unused shares/playlists tables so they can't be used as free storage
--   * API roles can't TRUNCATE, add triggers or create objects in public; delete_me gets an empty search_path
--   * reports.sig groups crashes across versions (filled in here when an older app doesn't send it)
--   * view public.reports_top for the dashboard (owner only, not reachable through the API)
--
-- Over-limit writes fail with "slow down": HTTP 429 (code PT429) for reports, P0001 for social (what the app maps).
--
-- Dashboard queries:
--
--   -- top crashes in the latest version
--   select sig, reports, users, done, first_seen, last_seen, example_id, example_title
--   from public.reports_top
--   where version_key = (select max(version_key) from public.reports_top)
--   order by reports desc limit 20;
--
--   -- did crash X stop after version Y? (no rows after Y = fixed)
--   select version, reports, users, last_seen
--   from public.reports_top
--   where sig = 'IllegalStateException|ui.screens.HomeKt.Home'
--     and version_key > string_to_array('2.1.1', '.')::numeric[]
--   order by version_key;
--
--   -- the whole story of one crash, all versions
--   select version, reports, first_seen, last_seen, example_id from public.reports_top
--   where sig = '...' order by version_key;
--
--   -- mark a group done once fixed
--   update public.reports set done = true where sig = '...';

create schema if not exists private;
revoke all on schema private from public, anon;
grant usage on schema private to authenticated;

-- ---------- rate limit helper ----------

-- one row per accepted write; rejected ones roll back with their statement
create table if not exists private.rate_hits (
  bucket text not null,
  at     timestamptz not null default clock_timestamp()
);
create index if not exists rate_hits_key on private.rate_hits (bucket, at);
create index if not exists rate_hits_at on private.rate_hits (at);
alter table private.rate_hits enable row level security;
revoke all on private.rate_hits from public, anon, authenticated;

-- records a hit and returns true while the bucket has room in its window
create or replace function private.rate_take(p_bucket text, p_max int, p_window interval) returns boolean
language plpgsql volatile security definer set search_path = '' as $$
begin
  perform pg_advisory_xact_lock(hashtextextended('rate:' || p_bucket, 0));
  delete from private.rate_hits where bucket = p_bucket and at <= clock_timestamp() - p_window;
  if (select count(*) from private.rate_hits where bucket = p_bucket) >= p_max then
    return false;
  end if;
  insert into private.rate_hits (bucket) values (p_bucket);
  -- now and then drop what no window looks at any more
  if random() < 0.01 then
    delete from private.rate_hits where at < clock_timestamp() - interval '2 days';
  end if;
  return true;
end $$;

-- 'anon', 'authenticated', or null outside the API (SQL editor, dashboard)
create or replace function private.api_role() returns text
language plpgsql stable set search_path = '' as $$
declare r text := nullif(current_setting('request.jwt.claim.role', true), '');
begin
  if r is null then
    begin
      r := nullif(current_setting('request.jwt.claims', true), '')::jsonb ->> 'role';
    exception when others then r := null;
    end;
  end if;
  return r;
end $$;

-- the caller's IP as PostgREST passes it in request.headers; null when there is none.
-- cf-connecting-ip is set by Cloudflare; x-forwarded-for can be faked, so the global cap stays the backstop.
create or replace function private.client_ip() returns text
language plpgsql stable set search_path = '' as $$
declare
  h jsonb;
  ip text;
begin
  begin
    h := nullif(current_setting('request.headers', true), '')::jsonb;
  exception when others then
    return null;
  end;
  if h is null or jsonb_typeof(h) <> 'object' then return null; end if;
  ip := coalesce(nullif(trim(h ->> 'cf-connecting-ip'), ''), nullif(trim(h ->> 'x-real-ip'), ''),
                 nullif(trim(split_part(h ->> 'x-forwarded-for', ',', 1)), ''));
  return left(ip, 64);
end $$;

-- ---------- profiles: own row only ----------
-- The app reads and edits only its own row (Cloud.loadProfile / updateProfile). Friends see each other
-- through social_profiles, which has its own policy. Before this, any account could list every
-- username, real name (from Google) and photo.

drop policy if exists "profiles read" on public.profiles;
drop policy if exists "profiles read own" on public.profiles;
create policy "profiles read own" on public.profiles for select to authenticated using (id = auth.uid());

revoke all on public.profiles from public, anon, authenticated;
grant select (id, username, display_name, avatar_url, bio, created_at) on public.profiles to authenticated;
grant update (username, display_name, avatar_url, bio) on public.profiles to authenticated;

-- ---------- activity (unused by the app since social.sql) ----------

revoke all on public.activity from public, anon, authenticated;
grant select on public.activity to authenticated;
grant update (share_listening, share_library, now_playing, now_playing_at, recent, dna, updated_at) on public.activity to authenticated;

-- ---------- shares (unused by the app): recipient flips "seen" only, senders are throttled ----------

revoke all on public.shares from public, anon, authenticated;
grant select, delete on public.shares to authenticated;
grant insert (recipient, kind, payload, message) on public.shares to authenticated;
grant update (seen) on public.shares to authenticated;
alter table public.shares alter column sender set default auth.uid();

create or replace function private.shares_limits() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  new.created_at := now();
  new.seen := false;
  if not private.rate_take('share:m:' || new.sender, 30, interval '1 minute')
     or not private.rate_take('share:d:' || new.sender, 300, interval '1 day') then
    raise exception 'slow down' using errcode = 'P0001';
  end if;
  return new;
end $$;
drop trigger if exists shares_limits on public.shares;
create trigger shares_limits before insert on public.shares for each row execute function private.shares_limits();

-- ---------- playlists (unused by the app): at most 200 per account ----------

revoke all on public.playlists from public, anon, authenticated;
grant select, delete on public.playlists to authenticated;
grant insert (owner, local_id, title, artwork_url, tracks, visibility),
      update (owner, local_id, title, artwork_url, tracks, visibility) on public.playlists to authenticated;

create or replace function private.playlists_limits() returns trigger
language plpgsql security definer set search_path = '' as $$
begin
  new.updated_at := now();
  if tg_op = 'INSERT' then
    perform pg_advisory_xact_lock(hashtextextended('playlists:' || new.owner, 0));
    if (select count(*) from public.playlists where owner = new.owner) >= 200 then
      raise exception 'slow down: too many playlists' using errcode = 'P0001';
    end if;
  end if;
  if not private.rate_take('playlist:m:' || new.owner, 60, interval '1 minute') then
    raise exception 'slow down' using errcode = 'P0001';
  end if;
  return new;
end $$;
drop trigger if exists playlists_limits on public.playlists;
create trigger playlists_limits before insert or update on public.playlists for each row execute function private.playlists_limits();

-- ---------- cloud: signed-in owner only (the policy already says so; anon loses the grant) ----------

revoke all on public.cloud from public, anon;
grant select, insert, update, delete on public.cloud to authenticated;

-- ---------- social: daily caps on top of social.sql's per-minute/hour throttles ----------
-- social.sql: 30 messages a minute, 20 friend requests an hour, 50 open requests, 30 lookups per 10 min.

do $$ begin
  if to_regclass('public.messages') is not null then
    create or replace function private.messages_limits() returns trigger
    language plpgsql security definer set search_path = '' as $f$
    begin
      if not private.rate_take('msg:d:' || new.sender, 1000, interval '1 day') then
        raise exception 'slow down' using errcode = 'P0001';
      end if;
      return new;
    end $f$;
    drop trigger if exists messages_limits on public.messages;
    create trigger messages_limits before insert on public.messages for each row execute function private.messages_limits();
  end if;

  -- friend requests are only inserted by social_request(); this counts the new ones per day
  if to_regclass('public.friendships') is not null then
    create or replace function private.friendships_limits() returns trigger
    language plpgsql security definer set search_path = '' as $f$
    begin
      if not private.rate_take('freq:d:' || new.requester, 60, interval '1 day') then
        raise exception 'slow down' using errcode = 'P0001';
      end if;
      return new;
    end $f$;
    drop trigger if exists friendships_limits on public.friendships;
    create trigger friendships_limits before insert on public.friendships for each row execute function private.friendships_limits();
  end if;
end $$;

-- the same lookup as social.sql, plus a daily cap so nobody walks through guessable @names
do $$ begin
  if to_regclass('public.social_profiles') is not null and to_regprocedure('private.social_throttle(uuid, text, int, bigint)') is not null then
    drop function if exists public.social_find(text);
    create function public.social_find(q text)
    returns table (user_id uuid, handle text, display_name text, avatar_url text)
    language plpgsql volatile security definer set search_path = '' as $f$
    #variable_conflict use_column
    declare
      me uuid := auth.uid();
      s text := trim(coalesce(q, ''));
    begin
      if me is null or char_length(s) < 3 or char_length(s) > 40 then return; end if;
      perform private.social_throttle(me, 'find', 30, 600000);
      if not private.rate_take('find:d:' || me, 200, interval '1 day') then
        raise exception 'slow down' using errcode = 'P0001';
      end if;
      return query
        select p.user_id, p.handle, p.display_name, p.avatar_url
        from public.social_profiles p
        where p.user_id <> me
          and (p.friend_code = upper(s) or (p.handle <> '' and p.handle = lower(ltrim(s, '@'))))
          and not exists (select 1 from private.social_blocks b
            where (b.blocker = p.user_id and b.blocked = me) or (b.blocker = me and b.blocked = p.user_id))
        limit 5;
    end $f$;
    revoke all on function public.social_find(text) from public, anon;
    grant execute on function public.social_find(text) to authenticated;
  end if;
end $$;

-- ---------- reports: insert-only, limited, grouped ----------

alter table public.reports add column if not exists sig text;
alter table public.reports drop constraint if exists reports_sig_check;
alter table public.reports add constraint reports_sig_check check (char_length(sig) <= 200);
create index if not exists reports_sig on public.reports (sig, created_at desc);

-- Same rule as Errors.signature() in the app: "Class|first.app.frame", no line numbers or lambda numbers;
-- bugs and anything without a class: "kind|title" with digits as #.
create or replace function private.report_sig(p_kind text, p_title text, p_details text) returns text
language sql immutable set search_path = '' as $$
  select left(
    case when x.cls is not null and x.cls <> 'null'
      then x.cls || '|' || coalesce(regexp_replace(substring(p_details from 'at app\.nocturne\.([A-Za-z0-9_$.]+)'), '\$[0-9]+', '', 'g'), '')
      else coalesce(p_kind, '') || '|' || regexp_replace(left(coalesce(p_title, ''), 120), '[0-9]+', '#', 'g')
    end, 200)
  from (select case when p_kind = 'bug' then null else substring(p_title from '^([A-Za-z_$][A-Za-z0-9_$]*):') end as cls) x
$$;

-- Limits: signed in 10 an hour / 30 a day per account; anonymous 5 an hour per IP and 60 an hour together;
-- everything together 300 an hour / 1500 a day. Writes from the SQL editor and service_role skip them.
create or replace function private.reports_guard() returns trigger
language plpgsql security definer set search_path = '' as $$
declare
  who  uuid := auth.uid();
  r    text := private.api_role();
  ip   text;
begin
  new.created_at := now();
  new.done := false;
  -- through the API (PostgREST connects as "authenticator"), whatever the token says, except the service key
  if coalesce(r, '') <> 'service_role' and (r in ('anon', 'authenticated') or session_user = 'authenticator') then
    if who is not null then
      if not private.rate_take('report:u:' || who, 10, interval '1 hour')
         or not private.rate_take('report:ud:' || who, 30, interval '1 day') then
        raise exception 'slow down: too many reports' using errcode = 'PT429';
      end if;
    else
      ip := private.client_ip();
      if ip is not null and not private.rate_take('report:ip:' || md5(ip), 5, interval '1 hour') then
        raise exception 'slow down: too many reports' using errcode = 'PT429';
      end if;
      if not private.rate_take('report:anon', 60, interval '1 hour') then
        raise exception 'slow down: too many reports' using errcode = 'PT429';
      end if;
    end if;
    if not private.rate_take('report:all', 300, interval '1 hour')
       or not private.rate_take('report:all:d', 1500, interval '1 day') then
      raise exception 'slow down: too many reports' using errcode = 'PT429';
    end if;
  end if;
  new.sig := nullif(left(btrim(coalesce(new.sig, '')), 200), '');
  if new.sig is null then
    new.sig := private.report_sig(new.kind, new.title, new.details);
  end if;
  return new;
end $$;
drop trigger if exists reports_guard on public.reports;
create trigger reports_guard before insert on public.reports for each row execute function private.reports_guard();

-- older rows get theirs too
update public.reports set sig = private.report_sig(kind, title, details) where sig is null;

-- clients insert, nothing else; the policy (v2.sql) keeps done = false and user_id = you or null
revoke all on public.reports from public, anon, authenticated;
grant insert (kind, title, note, details, log, app, user_id, sig) on public.reports to anon, authenticated;
drop policy if exists "reports send" on public.reports;
create policy "reports send" on public.reports for insert to anon, authenticated
  with check (done = false and (user_id is null or user_id = auth.uid()));

-- Per crash group and app version. security_invoker + no grants: only the owner (dashboard, SQL editor) reads it.
drop view if exists public.reports_top;
create view public.reports_top with (security_invoker = true) as
select
  r.sig,
  r.version,
  string_to_array(r.version, '.')::numeric[] as version_key,
  string_agg(distinct r.kind, ',') as kinds,
  count(*) as reports,
  count(distinct r.user_id) as users,
  count(*) filter (where r.done) as done,
  min(r.created_at) as first_seen,
  max(r.created_at) as last_seen,
  max(r.id) as example_id,
  (array_agg(r.title order by r.id desc))[1] as example_title
from (
  select rr.*, coalesce(substring(rr.app from 'Nocturne ([0-9]+(?:\.[0-9]+)*)'), '0') as version
  from public.reports rr
) r
group by r.sig, r.version;
revoke all on public.reports_top from public, anon, authenticated;

-- ---------- general hardening ----------

-- PostgREST never needs these, and TRUNCATE ignores row level security
do $$
declare t record;
begin
  for t in select schemaname, tablename from pg_tables where schemaname = 'public' loop
    execute format('revoke truncate, references, trigger on %I.%I from public, anon, authenticated', t.schemaname, t.tablename);
  end loop;
end $$;
revoke create on schema public from public, anon, authenticated;

-- empty search_path like the rest; every name in it is schema-qualified
alter function public.delete_me() set search_path = '';
revoke all on function public.delete_me() from public, anon;
grant execute on function public.delete_me() to authenticated;

revoke all on function
  private.rate_take(text, int, interval), private.api_role(), private.client_ip(),
  private.report_sig(text, text, text), private.reports_guard(),
  private.shares_limits(), private.playlists_limits()
  from public, anon, authenticated;
do $$ begin
  if to_regprocedure('private.messages_limits()') is not null then
    revoke all on function private.messages_limits() from public, anon, authenticated;
  end if;
  if to_regprocedure('private.friendships_limits()') is not null then
    revoke all on function private.friendships_limits() from public, anon, authenticated;
  end if;
end $$;

notify pgrst, 'reload schema';
