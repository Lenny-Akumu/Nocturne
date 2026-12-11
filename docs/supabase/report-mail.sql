-- Bug and crash reports go to your email too (via Resend).
-- Before running: put two secrets in Vault (Integrations -> Vault -> Add new secret):
--   resend_key    your Resend API key (re_...)
--   report_email  where the reports should go
-- Then: SQL Editor -> New query -> paste -> Run. Safe to re-run. Needs v2.sql first.

create extension if not exists pg_net;
create schema if not exists private;

create or replace function private.mail_report() returns trigger
language plpgsql security definer set search_path = public, extensions as $$
declare
  k text;
  dest text;
begin
  select decrypted_secret into k from vault.decrypted_secrets where name = 'resend_key';
  select decrypted_secret into dest from vault.decrypted_secrets where name = 'report_email';
  if k is null or dest is null then return new; end if;

  -- anyone can send a report, so keep the inbox (and the free quota) safe
  if (select count(*) from public.reports where created_at > now() - interval '1 hour') > 30 then
    return new;
  end if;
  -- the same crash from many people: one mail per 30 min
  if exists (select 1 from public.reports
             where id <> new.id and kind = new.kind and title = new.title
               and created_at > now() - interval '30 minutes') then
    return new;
  end if;

  perform net.http_post(
    url := 'https://api.resend.com/emails',
    headers := jsonb_build_object('Authorization', 'Bearer ' || k, 'Content-Type', 'application/json'),
    body := jsonb_build_object(
      'from', 'Nocturne reports <onboarding@resend.dev>',
      'to', jsonb_build_array(dest),
      'subject', '[' || new.kind || '] ' || left(new.title, 150),
      'text', concat_ws(E'\n\n',
        'Report #' || new.id || ' · ' || to_char(new.created_at, 'YYYY-MM-DD HH24:MI TZ'),
        'App: ' || coalesce(new.app, '?'),
        'Note:' || E'\n' || coalesce(new.note, '-'),
        'Details:' || E'\n' || coalesce(left(new.details, 8000), '-'),
        'Log (last part):' || E'\n' || coalesce(right(new.log, 8000), '-'))
    )
  );
  return new;
exception when others then
  return new; -- a mail problem never blocks the report itself
end $$;

revoke all on function private.mail_report() from public, anon, authenticated;

drop trigger if exists reports_mail on public.reports;
create trigger reports_mail after insert on public.reports
  for each row execute function private.mail_report();
