-- Lets people delete their own Nocturne account from the app (everything linked goes with it).
-- Run once: SQL Editor -> New query -> paste -> Run.

create or replace function public.delete_me() returns void
language plpgsql security definer set search_path = public as $$
begin
  delete from auth.users where id = auth.uid();
end;
$$;

revoke all on function public.delete_me() from public, anon;
grant execute on function public.delete_me() to authenticated;
