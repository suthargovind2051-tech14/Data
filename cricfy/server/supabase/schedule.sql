-- Runs the reminder job every minute. Replace the two values in <angle brackets> before running.
create extension if not exists pg_cron;
create extension if not exists pg_net;
select vault.create_secret('<JOB_SECRET>', 'cricfy_job_secret');
select cron.schedule('cricfy-every-minute', '* * * * *', $$
  select net.http_post(
    url := 'https://<PROJECT_REF>.supabase.co/functions/v1/api/v1/jobs/tick',
    headers := jsonb_build_object('x-job-secret', (select decrypted_secret from vault.decrypted_secrets where name = 'cricfy_job_secret')),
    timeout_milliseconds := 30000)
$$);
-- pg_cron keeps a row for every run. Keep one day.
select cron.schedule('cricfy-tidy-cron', '17 21 * * *', $$ delete from cron.job_run_details where end_time < now() - interval '1 day' $$);
