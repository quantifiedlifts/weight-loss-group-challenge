-- 008_checkin_activities.sql — five more check-in activities.
--
-- Matt, Dec 9, 2026: check-ins were gym / walk / run only. Add swim,
-- bike, hike, yoga and sport — same fixed list for everyone, web and
-- Android. The old check_ins table (001) is superseded and unused, so
-- its constraint is left alone.

alter table public.profile_check_ins drop constraint if exists profile_check_ins_activity_check;
alter table public.profile_check_ins add constraint profile_check_ins_activity_check
  check (activity in ('gym', 'walk', 'run', 'swim', 'bike', 'hike', 'yoga', 'sport'));
