-- 006_solo.sql — solo tracking: log weight + measurements without a group.
--
-- Matt, Dec 9, 2026 (voice call): when someone makes a profile they should
-- be able to start logging their weight weekly without even being in a
-- group — use the app solo. Measurements are optional (starting weight is
-- the only required bit for a challenge) and stay to the standard six —
-- waist, chest, hips, arm, thigh, neck — the same six the group
-- measurements table already has. No 17-field deep list.
--
-- One set per day max (unique per user+day); delete + re-log to fix a typo.
-- RLS is owner-only: nobody else's solo rows are readable, and solo rows
-- never appear on any group leaderboard.

create table if not exists public.solo_weigh_ins (
  id           uuid primary key default gen_random_uuid(),
  user_id      uuid not null references public.profiles (id) on delete cascade,
  weighed_on   date not null,
  weight_kg    numeric(5,2) not null check (weight_kg > 0),
  recorded_at  timestamptz not null default now(),
  unique (user_id, weighed_on)
);

create index if not exists solo_weigh_ins_user_idx
  on public.solo_weigh_ins (user_id, weighed_on desc);

create table if not exists public.solo_measurements (
  id           uuid primary key default gen_random_uuid(),
  user_id      uuid not null references public.profiles (id) on delete cascade,
  measured_on  date not null,
  waist_cm     numeric(5,1),
  chest_cm     numeric(5,1),
  hips_cm      numeric(5,1),
  arm_cm       numeric(5,1),
  thigh_cm     numeric(5,1),
  neck_cm      numeric(5,1),
  recorded_at  timestamptz not null default now(),
  unique (user_id, measured_on)
);

create index if not exists solo_measurements_user_idx
  on public.solo_measurements (user_id, measured_on desc);

alter table public.solo_weigh_ins enable row level security;
alter table public.solo_measurements enable row level security;

create policy "solo weigh-ins readable by owner"
  on public.solo_weigh_ins for select to authenticated
  using (user_id = auth.uid());

create policy "solo weigh-ins insertable by owner"
  on public.solo_weigh_ins for insert to authenticated
  with check (user_id = auth.uid());

create policy "solo weigh-ins deletable by owner"
  on public.solo_weigh_ins for delete to authenticated
  using (user_id = auth.uid());

create policy "solo measurements readable by owner"
  on public.solo_measurements for select to authenticated
  using (user_id = auth.uid());

create policy "solo measurements insertable by owner"
  on public.solo_measurements for insert to authenticated
  with check (user_id = auth.uid());

create policy "solo measurements deletable by owner"
  on public.solo_measurements for delete to authenticated
  using (user_id = auth.uid());

-- Explicit grants too (005's default privileges cover future tables, but
-- the 42501 lesson from Dec 9 says: never assume the grant is there).
grant select, insert, delete on public.solo_weigh_ins to authenticated;
grant select, insert, delete on public.solo_measurements to authenticated;
