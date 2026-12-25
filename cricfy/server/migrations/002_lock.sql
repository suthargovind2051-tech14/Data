-- Some hosts, Supabase among them, put a public web address in front of every table.
-- This server connects as the owner and isn't affected. Everyone else gets nothing.
do $$
declare t record;
begin
  for t in select tablename from pg_tables where schemaname = 'public' and tableowner = current_user loop
    execute format('alter table public.%I enable row level security', t.tablename);
  end loop;
  if exists (select from pg_roles where rolname = 'anon') then
    revoke all on all tables in schema public from anon, authenticated;
    revoke all on all sequences in schema public from anon, authenticated;
    revoke all on all functions in schema public from anon, authenticated;
    alter default privileges in schema public revoke all on tables from anon, authenticated;
  end if;
end $$;
