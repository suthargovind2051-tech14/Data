-- CricFy database. From section 15 of the specification, with the extra columns the rules need.

create extension if not exists citext;
create extension if not exists pg_trgm;

create table users (
  id             uuid primary key default gen_random_uuid(),
  username       citext not null unique check (username ~ '^[a-z][a-z0-9_]{2,19}$'),
  name           text not null check (char_length(name) between 2 and 40),
  age            smallint check (age between 18 and 100),
  phone          text check (phone ~ '^\+91[6-9][0-9]{9}$'),
  upi_id         text,
  avatar_path    text,
  password_hash  text,
  recovery_hash  text,
  quiet_hours    boolean not null default true,
  created_at     timestamptz not null default now(),
  age_checked_at timestamptz not null default now(),
  deleted_at     timestamptz,
  check (deleted_at is not null or (age is not null and phone is not null and upi_id is not null
         and password_hash is not null and recovery_hash is not null))
);
create index users_name_trgm on users using gin (name gin_trgm_ops);

create table sessions (
  id           uuid primary key default gen_random_uuid(),
  user_id      uuid not null references users(id) on delete cascade,
  token_hash   bytea not null unique,           -- SHA-256 of the token, never the token
  device_name  text,
  push_token   text,                            -- FCM registration token or installation ID
  last_seen_at timestamptz not null default now(),
  expires_at   timestamptz not null
);

create table friendships (                      -- one row for each pair of people
  user_low      uuid not null references users(id) on delete cascade,
  user_high     uuid not null references users(id) on delete cascade,
  requested_by  uuid not null references users(id) on delete cascade,
  status        text not null check (status in ('pending','accepted','declined')),
  created_at    timestamptz not null default now(),
  responded_at  timestamptz,
  hidden        boolean not null default false,  -- the asker took back a request that was quietly declined
  primary key (user_low, user_high),
  check (user_low < user_high),
  check (requested_by in (user_low, user_high))
);
create index friendships_high on friendships (user_high);

create table blocks (
  blocker_id uuid not null references users(id) on delete cascade,
  blocked_id uuid not null references users(id) on delete cascade,
  primary key (blocker_id, blocked_id)
);

create table venues (
  id         uuid primary key default gen_random_uuid(),
  owner_id   uuid not null references users(id),
  name       text not null check (char_length(name) between 2 and 60),
  map_url    text,
  phone      text check (phone ~ '^\+91[0-9]{10}$'),
  notes      text check (char_length(notes) <= 200),
  rate_mon   int check (rate_mon between 0 and 50000),
  rate_tue   int check (rate_tue between 0 and 50000),
  rate_wed   int check (rate_wed between 0 and 50000),
  rate_thu   int check (rate_thu between 0 and 50000),
  rate_fri   int check (rate_fri between 0 and 50000),
  rate_sat   int check (rate_sat between 0 and 50000),
  rate_sun   int check (rate_sun between 0 and 50000),
  created_at timestamptz not null default now(),
  deleted_at timestamptz
);

create table matches (
  id             uuid primary key default gen_random_uuid(),
  host_id        uuid not null references users(id),
  venue_id       uuid references venues(id),
  venue_name     text not null,                 -- copied, so later venue edits don't change it
  venue_map_url  text,
  est_rate       int,                           -- copied price per hour for the start day
  start_at       timestamptz not null,
  end_at         timestamptz not null,
  ended_early_at timestamptz,
  note           text check (char_length(note) <= 200),
  status         text not null default 'open'
                 check (status in ('open','cancelled','settling','settled')),
  cancel_reason  text,
  version        int not null default 1,        -- goes up with every edit
  time_version   int not null default 1,        -- goes up only when the time changes, for reminder keys
  time_set_at    timestamptz not null default now(),
  nudged_at      timestamptz,
  cancelled_at   timestamptz,                   -- stays set when a cancellation charge is split
  settled_at     timestamptz,
  created_at     timestamptz not null default now(),
  check (end_at >= start_at + interval '30 minutes'
     and end_at <= start_at + interval '12 hours')
);
create index matches_start on matches (start_at) where status = 'open';

create table match_people (                     -- players and guests
  id            uuid primary key default gen_random_uuid(),
  match_id      uuid not null references matches(id) on delete cascade,
  user_id       uuid references users(id),      -- null for a guest
  guest_name    text check (char_length(guest_name) between 1 and 40),
  guest_phone   text check (guest_phone ~ '^\+91[6-9][0-9]{9}$'),
  payer_id      uuid references match_people(id), -- guest only: the player who pays for them
  vote          text not null default 'pending' check (vote in ('pending','in','out')),
  voted_at      timestamptz,
  added_at      timestamptz not null default now(),
  check ((user_id is null) <> (guest_name is null)),
  check (user_id is not null or vote = 'in'),
  check (payer_id is null or user_id is null),
  unique (match_id, user_id)
);

create table bills (
  match_id        uuid primary key references matches(id) on delete cascade,
  start_at        timestamptz not null,
  end_at          timestamptz not null,
  rate_per_hour   int,                          -- null when the total was typed by hand
  box_total       int not null check (box_total >= 0),
  extras          jsonb not null default '[]',  -- [{"label":"Balls","amount":120}]
  total           int not null check (total between 1 and 1000000),
  host_upi_id     text not null,                -- see 14.6
  upi_changed_at  timestamptz,                  -- shown on the pay screen for 7 days
  posted_at       timestamptz not null default now(),
  updated_at      timestamptz not null default now()
);

create table shares (                           -- one for each person who played
  match_id   uuid not null references bills(match_id) on delete cascade,
  person_id  uuid not null references match_people(id),
  amount     int not null check (amount >= 0),
  adjusted   boolean not null default false,
  primary key (match_id, person_id)
);

create table dues (                             -- one for each payer, never for the host
  id               uuid primary key default gen_random_uuid(),
  match_id         uuid not null references bills(match_id) on delete cascade,
  payer_person_id  uuid not null references match_people(id),
  amount           int not null check (amount >= 0),
  confirmed_amount int not null default 0 check (confirmed_amount >= 0),
  returned_amount  int not null default 0 check (returned_amount >= 0),
  status           text not null default 'due'
                   check (status in ('due','submitted','confirmed','rejected')),
  next_reminder_at timestamptz,                 -- null when reminders are off
  reminders_paused boolean not null default false,
  unique (match_id, payer_person_id)
);
create index dues_reminders on dues (next_reminder_at) where next_reminder_at is not null;

create table proofs (                           -- every attempt is kept
  id            uuid primary key default gen_random_uuid(),
  due_id        uuid not null references dues(id) on delete cascade,
  method        text not null check (method in ('upi','cash')),
  amount        int not null check (amount > 0),
  image_path    text,                           -- private storage path
  reference_no  text check (char_length(reference_no) <= 40),
  submitted_by  uuid not null references users(id),
  submitted_at  timestamptz not null default now(),
  decision      text check (decision in ('approved','rejected','replaced')),
  reason        text check (char_length(reason) <= 120),
  decided_at    timestamptz,
  notify_after  timestamptz                     -- decided_at + 10 seconds, for Undo
);
create unique index one_open_proof on proofs (due_id) where decision is null;

create table events (                           -- the Activity list and the push queue
  id          bigint generated always as identity primary key,
  user_id     uuid not null references users(id) on delete cascade,
  type        text not null,                    -- the codes in section 13.3
  match_id    uuid references matches(id) on delete cascade,
  actor_id    uuid references users(id),
  data        jsonb not null default '{}',
  dedupe_key  text not null unique,             -- stops a reminder from going out twice
  created_at  timestamptz not null default now(),
  send_after  timestamptz not null default now(),
  next_try_at timestamptz not null default now(),
  attempts    int not null default 0,
  pushed_at   timestamptz,                      -- sent, or given up on
  read_at     timestamptz
);
create index events_queue on events (next_try_at) where pushed_at is null;
create index events_user on events (user_id, id desc);

create table match_history (
  id        bigint generated always as identity primary key,
  match_id  uuid not null references matches(id) on delete cascade,
  actor_id  uuid references users(id),
  action    text not null,
  before    jsonb,
  after     jsonb,
  at        timestamptz not null default now()
);

create table idempotency_keys (
  user_id    uuid not null references users(id) on delete cascade,
  key        uuid not null,
  response   jsonb not null,
  created_at timestamptz not null default now(),
  primary key (user_id, key)
);

create table rate_limits (
  key       text primary key,
  count     int not null,
  resets_at timestamptz not null
);

create table files (                            -- pictures, when FILES=db. Never public.
  path         text primary key,
  content_type text not null,
  bytes        bytea not null,
  created_at   timestamptz not null default now()
);

create index sessions_user on sessions (user_id);
create index matches_host on matches (host_id);
create index match_people_user on match_people (user_id);
create index venues_owner on venues (owner_id);
create index match_history_match on match_history (match_id);
