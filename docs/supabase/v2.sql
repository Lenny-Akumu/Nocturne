-- Nocturne 2.0: account deletion from the app + error reports.
-- Run once: SQL Editor -> New query -> paste -> Run. Safe to re-run.

-- People delete their own account (everything linked goes with it).
create or replace function public.delete_me() returns void
language plpgsql security definer set search_path = public as $$
begin
  delete from auth.users where id = auth.uid();
end;
$$;
revoke all on function public.delete_me() from public, anon;
grant execute on function public.delete_me() to authenticated;

-- Bug and crash reports from the app. Anyone can send, nobody can read them through the API:
-- you read them in Table Editor -> reports.
create table if not exists public.reports (
  id bigint generated always as identity primary key,
  created_at timestamptz not null default now(),
  kind text not null check (kind in ('bug', 'crash', 'error')),
  title text not null check (char_length(title) <= 200),
  note text check (char_length(note) <= 4000),
  details text check (char_length(details) <= 20000),
  log text check (char_length(log) <= 40000),
  app text check (char_length(app) <= 300),
  user_id uuid references auth.users on delete set null,
  done boolean not null default false
);
alter table public.reports enable row level security;
drop policy if exists "reports send" on public.reports;
create policy "reports send" on public.reports for insert to anon, authenticated
  with check (done = false and (user_id is null or user_id = auth.uid()));
