-- 014_custom_checkin.sql — drop 'sport', add 'custom' check-in with a
-- free-text label, and expose the label on member_status so leaderboard
-- badges show the user's own words.
--
-- Matt, Dec 10, 2026: "Played sport" sounds funny — drop sport entirely.
-- A custom button lets anyone type any activity (e.g. "playing water polo");
-- the Feed shows it in their own words. Check-ins stay one-tap, no
-- check-out. The old check_ins table (001) is superseded and unused, so
-- its constraint is left alone.

alter table public.profile_check_ins add column if not exists custom_label text;

-- Drop the old constraint BEFORE converting the live 'sport' row — the
-- old list doesn't allow 'custom', so the update would fail against it.
alter table public.profile_check_ins drop constraint if exists profile_check_ins_activity_check;

-- One live 'sport' row exists (Dec 9 test check-in). Keep it — it becomes
-- a custom check-in reading "Played sport", props and timestamp intact.
update public.profile_check_ins
set activity = 'custom', custom_label = 'Played sport'
where activity = 'sport';

alter table public.profile_check_ins add constraint profile_check_ins_activity_check
  check (activity in ('gym', 'walk', 'run', 'swim', 'bike', 'hike', 'yoga', 'custom'));

-- New column goes LAST: CREATE OR REPLACE VIEW can't rename/reorder
-- existing columns (it maps by position), so appending keeps
-- last_check_in_activity / last_check_in_at / fasting_since untouched.
create or replace view public.member_status as
select
  m.group_id,
  m.user_id,
  (
    select c.activity from public.profile_check_ins c
    where c.user_id = m.user_id
    order by c.checked_in_at desc limit 1
  ) as last_check_in_activity,
  (
    select c.checked_in_at from public.profile_check_ins c
    where c.user_id = m.user_id
    order by c.checked_in_at desc limit 1
  ) as last_check_in_at,
  (
    select f.started_at from public.fasts f
    where f.user_id = m.user_id and f.ended_at is null
    limit 1
  ) as fasting_since,
  (
    select c.custom_label from public.profile_check_ins c
    where c.user_id = m.user_id
    order by c.checked_in_at desc limit 1
  ) as last_check_in_custom_label
from public.group_members m;
