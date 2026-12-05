-- Nocturne cloud: library, settings, history and the encrypted service vault per account.
-- Run once after schema.sql: SQL Editor -> New query -> paste -> Run.

create table if not exists public.cloud (
  user_id uuid not null references public.profiles on delete cascade,
  kind text not null check (kind in ('library', 'settings', 'history', 'vault')),
  data text not null check (octet_length(data) < 3000000),
  rev bigint not null default 1,
  device text check (char_length(device) <= 80),
  updated_at timestamptz not null default now(),
  primary key (user_id, kind)
);

alter table public.cloud enable row level security;

drop policy if exists "cloud own" on public.cloud;
create policy "cloud own" on public.cloud for all to authenticated
  using (user_id = auth.uid()) with check (user_id = auth.uid());

-- Live updates from your other devices.
do $$ begin
  alter publication supabase_realtime add table public.cloud;
exception when duplicate_object then null; end $$;
