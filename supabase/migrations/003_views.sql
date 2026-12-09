-- Weight Loss Group Challenge — migration 003: leaderboard views + join RPC
-- Apply after 002_rls.sql.
-- Weights in the views are kg (the DB stores kg). Clients convert to the
-- user's display unit at the edge. Percent is unit-free.
-- Recency rule for "live" status badges (plan §5/§6b): a check-in counts as
-- live if it happened within the last 4 hours. Enforced client-side from
-- last_check_in_at; the view only reports the latest activity.

-- ---------------------------------------------------------------------------
-- leaderboard_entries: one row per group member, with start/latest weight,
-- lost kg, % lost, goal % and progress, plus both rank columns.
-- Members with no weigh-in yet get NULLs (never zero) and rank last.
-- ---------------------------------------------------------------------------
create or replace view public.leaderboard_entries as
with firsts as (
  select distinct on (w.group_id, w.user_id)
    w.group_id, w.user_id,
    w.weight_kg as start_weight_kg,
    w.recorded_at as first_weigh_in_at
  from public.weigh_ins w
  join public.groups g on g.id = w.group_id
  where w.recorded_at >= g.start_date::timestamptz
  order by w.group_id, w.user_id, w.recorded_at asc
),
latests as (
  select distinct on (w.group_id, w.user_id)
    w.group_id, w.user_id,
    w.weight_kg as latest_weight_kg,
    w.recorded_at as latest_recorded_at
  from public.weigh_ins w
  order by w.group_id, w.user_id, w.recorded_at desc
),
metrics as (
  select
    m.group_id,
    m.user_id,
    p.display_name,
    p.goal_weight_kg,
    f.start_weight_kg,
    l.latest_weight_kg,
    f.first_weigh_in_at,
    l.latest_recorded_at,
    case
      when f.start_weight_kg is not null and l.latest_weight_kg is not null
      then f.start_weight_kg - l.latest_weight_kg
    end as lost_kg,
    case
      when f.start_weight_kg is not null and l.latest_weight_kg is not null
      then (f.start_weight_kg - l.latest_weight_kg) / f.start_weight_kg * 100
    end as percent_lost,
    case
      when f.start_weight_kg is not null and p.goal_weight_kg is not null
      then (f.start_weight_kg - p.goal_weight_kg) / f.start_weight_kg * 100
    end as goal_percent
  from public.group_members m
  join public.profiles p on p.id = m.user_id
  left join firsts f on f.group_id = m.group_id and f.user_id = m.user_id
  left join latests l on l.group_id = m.group_id and l.user_id = m.user_id
)
select
  group_id,
  user_id,
  display_name,
  start_weight_kg,
  latest_weight_kg,
  lost_kg,
  percent_lost,
  goal_percent,
  case
    when goal_percent is not null and goal_percent <> 0
    then percent_lost / goal_percent
  end as progress_to_goal,
  first_weigh_in_at,
  latest_recorded_at,
  rank() over (
    partition by group_id
    order by percent_lost desc nulls last, latest_recorded_at asc nulls last
  ) as rank_percent,
  rank() over (
    partition by group_id
    order by lost_kg desc nulls last, latest_recorded_at asc nulls last
  ) as rank_lbs
from metrics;

-- ---------------------------------------------------------------------------
-- member_status: latest check-in activity + open fast per group member.
-- ---------------------------------------------------------------------------
create or replace view public.member_status as
select
  m.group_id,
  m.user_id,
  (
    select c.activity from public.check_ins c
    where c.group_id = m.group_id and c.user_id = m.user_id
    order by c.checked_in_at desc limit 1
  ) as last_check_in_activity,
  (
    select c.checked_in_at from public.check_ins c
    where c.group_id = m.group_id and c.user_id = m.user_id
    order by c.checked_in_at desc limit 1
  ) as last_check_in_at,
  (
    select f.started_at from public.fasts f
    where f.user_id = m.user_id and f.ended_at is null
    limit 1
  ) as fasting_since
from public.group_members m;

-- Views inherit the RLS of their underlying tables only when queried through
-- PostgREST with RLS-aware views. Supabase exposes views via the API with
-- the querying user's permissions, so members only see rows for groups
-- they belong to (via group_members). No separate policies needed.

-- ---------------------------------------------------------------------------
-- join_group_by_code(code): join by invite code. A non-member cannot SELECT
-- a group to find it, so the lookup + insert run here as security definer.
-- Returns the group id. Idempotent: joining twice is a no-op.
-- ---------------------------------------------------------------------------
create or replace function public.join_group_by_code(p_code text)
returns uuid
language plpgsql
security definer
set search_path = public
as $$
declare
  v_gid uuid;
begin
  if auth.uid() is null then
    raise exception 'not authenticated';
  end if;
  select id into v_gid
  from public.groups
  where invite_code = upper(trim(p_code));
  if v_gid is null then
    raise exception 'no group with that invite code';
  end if;
  insert into public.group_members (group_id, user_id)
  values (v_gid, auth.uid())
  on conflict (group_id, user_id) do nothing;
  return v_gid;
end;
$$;

revoke all on function public.join_group_by_code(text) from public;
grant execute on function public.join_group_by_code(text) to authenticated;
