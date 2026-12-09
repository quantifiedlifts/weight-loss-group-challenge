-- Weight Loss Group Challenge — migration 001: schema
-- Apply in the Supabase SQL editor (or `supabase db push`).
-- Tables per v1-plan.md §4. No media storage in v1.
-- Units: kg in the DB. Display conversion happens at the edge only.

create extension if not exists "pgcrypto";

-- ---------------------------------------------------------------------------
-- profiles: one row per auth user. Created automatically by the trigger below.
-- ---------------------------------------------------------------------------
create table if not exists public.profiles (
  id             uuid primary key references auth.users (id) on delete cascade,
  display_name   text not null,
  height_cm      numeric(5,1),
  goal_weight_kg numeric(5,2),
  unit_pref      text not null default 'lbs' check (unit_pref in ('lbs', 'kg')),
  created_at     timestamptz not null default now()
);

-- Auto-create a profile row when a user signs up.
create or replace function public.handle_new_user()
returns trigger
language plpgsql
security definer
set search_path = public
as $$
declare
  v_name text;
begin
  v_name := nullif(new.raw_user_meta_data ->> 'display_name', '');
  if v_name is null then
    v_name := split_part(new.email, '@', 1);
  end if;
  insert into public.profiles (id, display_name)
  values (new.id, v_name)
  on conflict (id) do nothing;
  return new;
end;
$$;

drop trigger if exists on_auth_user_created on auth.users;
create trigger on_auth_user_created
  after insert on auth.users
  for each row execute function public.handle_new_user();

-- ---------------------------------------------------------------------------
-- groups
-- ---------------------------------------------------------------------------
create or replace function public.generate_invite_code()
returns text
language plpgsql
as $$
declare
  v_code text;
begin
  loop
    -- 6 chars, unambiguous alphabet (no 0/O, 1/I/l)
    v_code := upper(substr(md5(random()::text), 1, 6));
    v_code := translate(v_code, '01IO', 'ABCDEFGH');
    exit when not exists (select 1 from public.groups where invite_code = v_code);
  end loop;
  return v_code;
end;
$$;

create table if not exists public.groups (
  id               uuid primary key default gen_random_uuid(),
  name             text not null,
  admin_id         uuid not null references public.profiles (id),
  invite_code      text not null unique default public.generate_invite_code(),
  status           text not null default 'upcoming'
                   check (status in ('upcoming', 'active', 'finished')),
  start_date       date not null,
  end_date         date not null,
  cadence          text not null default 'weekly'
                   check (cadence in ('daily', 'weekly', 'biweekly', 'monthly')),
  ranking_metric   text not null default 'percent'
                   check (ranking_metric in ('percent', 'lbs')),
  buy_in_cents     int not null default 0 check (buy_in_cents >= 0),
  group_chat_link  text not null default '',
  pot_account_note text not null default '',
  referral_link    text not null default '',
  winner_id        uuid references public.profiles (id),
  created_at       timestamptz not null default now(),
  check (end_date >= start_date)
);

create index if not exists groups_invite_code_idx on public.groups (invite_code);
create index if not exists groups_admin_idx on public.groups (admin_id);

-- Setting locks (plan §3): once the start date has passed, cadence,
-- ranking metric and start date are frozen. The end date can be extended
-- but never shortened past today. The buy-in is frozen after the first
-- pot payment is marked paid.
create or replace function public.enforce_group_locks()
returns trigger
language plpgsql
as $$
begin
  if old.start_date <= current_date then
    if new.cadence <> old.cadence then
      raise exception 'cadence is locked after the start date';
    end if;
    if new.ranking_metric <> old.ranking_metric then
      raise exception 'ranking metric is locked after the start date';
    end if;
    if new.start_date <> old.start_date then
      raise exception 'start date is locked after the start date';
    end if;
  end if;
  if new.end_date < old.end_date and new.end_date < current_date then
    raise exception 'end date can be extended, never shortened past today';
  end if;
  if new.buy_in_cents <> old.buy_in_cents
     and exists (select 1 from public.pot_payments
                 where group_id = old.id and status = 'paid') then
    raise exception 'buy-in is locked after the first payment';
  end if;
  return new;
end;
$$;

drop trigger if exists group_locks on public.groups;
create trigger group_locks
  before update on public.groups
  for each row execute function public.enforce_group_locks();

-- ---------------------------------------------------------------------------
-- group_members
-- ---------------------------------------------------------------------------
create table if not exists public.group_members (
  group_id  uuid not null references public.groups (id) on delete cascade,
  user_id   uuid not null references public.profiles (id) on delete cascade,
  joined_at timestamptz not null default now(),
  primary key (group_id, user_id)
);

create index if not exists group_members_user_idx on public.group_members (user_id);

-- ---------------------------------------------------------------------------
-- weigh_ins: one per member per cadence period. Proof lives in the group
-- chat, not here — no media columns in v1.
-- ---------------------------------------------------------------------------
create table if not exists public.weigh_ins (
  id           uuid primary key default gen_random_uuid(),
  group_id     uuid not null references public.groups (id) on delete cascade,
  user_id      uuid not null references public.profiles (id) on delete cascade,
  period_start date not null,
  weight_kg    numeric(5,2) not null check (weight_kg > 0),
  recorded_at  timestamptz not null default now(),
  unique (group_id, user_id, period_start)
);

create index if not exists weigh_ins_group_user_idx
  on public.weigh_ins (group_id, user_id, recorded_at desc);

-- ---------------------------------------------------------------------------
-- measurements: all nullable — log only what you measure.
-- ---------------------------------------------------------------------------
create table if not exists public.measurements (
  id          uuid primary key default gen_random_uuid(),
  group_id    uuid not null references public.groups (id) on delete cascade,
  user_id     uuid not null references public.profiles (id) on delete cascade,
  recorded_at timestamptz not null default now(),
  waist_cm    numeric(5,1),
  chest_cm    numeric(5,1),
  hips_cm     numeric(5,1),
  arm_cm      numeric(5,1),
  thigh_cm    numeric(5,1),
  neck_cm     numeric(5,1)
);

create index if not exists measurements_group_user_idx
  on public.measurements (group_id, user_id, recorded_at desc);

-- ---------------------------------------------------------------------------
-- pot_payments: the app tracks who paid. Money itself never touches the app.
-- ---------------------------------------------------------------------------
create table if not exists public.pot_payments (
  id           uuid primary key default gen_random_uuid(),
  group_id     uuid not null references public.groups (id) on delete cascade,
  user_id      uuid not null references public.profiles (id) on delete cascade,
  amount_cents int not null check (amount_cents >= 0),
  status       text not null default 'unpaid' check (status in ('unpaid', 'paid')),
  marked_by    uuid references public.profiles (id),
  marked_at    timestamptz,
  unique (group_id, user_id)
);

-- ---------------------------------------------------------------------------
-- check_ins: gym / walk / run. Self-reported in v1, no GPS.
-- ---------------------------------------------------------------------------
create table if not exists public.check_ins (
  id            uuid primary key default gen_random_uuid(),
  group_id      uuid not null references public.groups (id) on delete cascade,
  user_id       uuid not null references public.profiles (id) on delete cascade,
  activity      text not null default 'gym' check (activity in ('gym', 'walk', 'run')),
  gym_name      text,
  checked_in_at timestamptz not null default now()
);

create index if not exists check_ins_group_idx
  on public.check_ins (group_id, checked_in_at desc);

-- ---------------------------------------------------------------------------
-- fasts: one open fast per user at a time (partial unique index).
-- ---------------------------------------------------------------------------
create table if not exists public.fasts (
  id         uuid primary key default gen_random_uuid(),
  user_id    uuid not null references public.profiles (id) on delete cascade,
  started_at timestamptz not null default now(),
  ended_at   timestamptz,
  check (ended_at is null or ended_at > started_at)
);

create unique index if not exists fasts_one_open_per_user_idx
  on public.fasts (user_id) where ended_at is null;
create index if not exists fasts_user_idx on public.fasts (user_id, started_at desc);

-- ---------------------------------------------------------------------------
-- check_in_props: one 💪 per member per check-in.
-- ---------------------------------------------------------------------------
create table if not exists public.check_in_props (
  check_in_id uuid not null references public.check_ins (id) on delete cascade,
  user_id     uuid not null references public.profiles (id) on delete cascade,
  created_at  timestamptz not null default now(),
  primary key (check_in_id, user_id)
);
