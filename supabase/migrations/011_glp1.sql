-- Weight Loss Group Challenge — migration 011: GLP-1 on profile
-- Apply after 010_transfer_admin.sql.
--
-- Optional, opt-in label on a member's profile: which GLP-1 / fat-loss
-- peptide they are on, if any. Label only — no dose, no schedule, no
-- free-text dosage anywhere. NULL means "not on one" (the default).
-- Visible wherever a profile is already visible (own profile,
-- leaderboard rows, followed people) — never public.
--
-- 1. profiles.glp1_medication with a CHECK limiting it to the option
--    list (NULL = none).
-- 2. leaderboard_entries gains glp1_medication so rows can show it
--    (same pattern as 006_avatar.sql did for avatar_url: the 007
--    definition plus the new column in the metrics CTE and outer
--    select).

alter table public.profiles
  add column if not exists glp1_medication text;

alter table public.profiles
  add constraint profiles_glp1_medication_check
  check (glp1_medication is null or glp1_medication in (
    'Ozempic', 'Wegovy', 'Mounjaro', 'Zepbound', 'Rybelsus',
    'Other GLP-1', 'Other fat-loss peptide'
  ));

-- ---------------------------------------------------------------------------
-- leaderboard_entries with glp1_medication (007 definition + new column).
-- ---------------------------------------------------------------------------
create or replace view public.leaderboard_entries as
with firsts as (
  select distinct on (gm.group_id, s.user_id)
    gm.group_id, s.user_id,
    s.weight_kg as start_weight_kg,
    s.weighed_on::timestamptz as first_weigh_in_at
  from public.group_members gm
  join public.solo_weigh_ins s on s.user_id = gm.user_id
  join public.groups g on g.id = gm.group_id
  where s.weighed_on >= g.start_date
  order by gm.group_id, s.user_id, s.weighed_on asc, s.recorded_at asc
),
latests as (
  select distinct on (gm.group_id, s.user_id)
    gm.group_id, s.user_id,
    s.weight_kg as latest_weight_kg,
    s.recorded_at as latest_recorded_at
  from public.group_members gm
  join public.solo_weigh_ins s on s.user_id = gm.user_id
  join public.groups g on g.id = gm.group_id
  where s.weighed_on >= g.start_date
  order by gm.group_id, s.user_id, s.weighed_on desc, s.recorded_at desc
),
metrics as (
  select
    m.group_id,
    m.user_id,
    p.display_name,
    p.avatar_url,
    p.glp1_medication,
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
  ) as rank_lbs,
  avatar_url,
  glp1_medication
from metrics;
