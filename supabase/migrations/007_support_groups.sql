-- 007_support_groups.sql — open support groups + profile-linked logging.
--
-- Matt, Dec 9, 2026: groups should not always be a competition with an
-- end date. Two kinds of group:
--   competition — start/end dates, pot, winner (as before).
--   support     — no end date, no pot, no winner. Friends staying
--                 accountable: weigh in whenever, check in, keep the
--                 weight off.
-- At the end of a competition the admin picks: keep the group open as a
-- support group, or close it for good (status 'closed' — archived,
-- read-only, history kept). A finished group can start a new competition
-- in the same group: new dates, same members, pot reset to unpaid.
--
-- Profile-linked logging (same day): a member's weight lives on their
-- profile (solo_weigh_ins, one per day) and every group they are in
-- reads it — one weigh-in counts everywhere. Same for gym/walk/run
-- check-ins (new profile_check_ins). Fasting already lived on the
-- profile. Each group's starting weight is the member's first weigh-in
-- on/after that group's start date, so competitions starting on
-- different days still measure correctly.
--
-- Old weigh_ins / check_ins tables are superseded (0 rows in prod) and
-- left in place, unused. No production data exists to migrate
-- (0 groups, 0 weigh-ins as of Dec 9, 2026).

-- ---------------------------------------------------------------------------
-- 1. groups.kind + nullable end_date + 'closed' status.
-- ---------------------------------------------------------------------------
alter table public.groups
  add column if not exists kind text not null default 'competition'
    check (kind in ('competition', 'support'));

alter table public.groups alter column end_date drop not null;

alter table public.groups drop constraint if exists groups_status_check;
alter table public.groups add constraint groups_status_check
  check (status in ('upcoming', 'active', 'finished', 'closed'));

-- ---------------------------------------------------------------------------
-- 2. Group locks: starting a new competition in a finished group
--    (finished -> active) bypasses the start/cadence/ranking/buy-in locks.
--    Closing for good (finished -> closed) only touches status/winner,
--    which the locks never restricted.
-- ---------------------------------------------------------------------------
create or replace function public.enforce_group_locks()
returns trigger
language plpgsql
as $$
begin
  if old.status = 'finished' and new.status = 'active' then
    return new;
  end if;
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

-- ---------------------------------------------------------------------------
-- 3. profile_check_ins: check-ins live on the profile.
-- ---------------------------------------------------------------------------
create table if not exists public.profile_check_ins (
  id            uuid primary key default gen_random_uuid(),
  user_id       uuid not null references public.profiles (id) on delete cascade,
  activity      text not null default 'gym' check (activity in ('gym', 'walk', 'run')),
  gym_name      text,
  checked_in_at timestamptz not null default now()
);

create index if not exists profile_check_ins_user_idx
  on public.profile_check_ins (user_id, checked_in_at desc);

alter table public.profile_check_ins enable row level security;

create policy "profile check-ins readable by owner and fellow members"
  on public.profile_check_ins for select to authenticated
  using (user_id = auth.uid() or exists (
    select 1 from public.group_members a
    join public.group_members b on b.group_id = a.group_id
    where a.user_id = auth.uid() and b.user_id = profile_check_ins.user_id
  ));

create policy "profile check-ins insertable by owner"
  on public.profile_check_ins for insert to authenticated
  with check (user_id = auth.uid());

grant select, insert on public.profile_check_ins to authenticated;

-- Solo weigh-ins readable by fellow group members (writes stay owner-only).
create policy "solo weigh-ins readable by fellow group members"
  on public.solo_weigh_ins for select to authenticated
  using (exists (
    select 1 from public.group_members a
    join public.group_members b on b.group_id = a.group_id
    where a.user_id = auth.uid() and b.user_id = solo_weigh_ins.user_id
  ));

-- Props now point at profile check-ins (0 rows in prod).
alter table public.check_in_props drop constraint if exists check_in_props_check_in_id_fkey;
alter table public.check_in_props
  add constraint check_in_props_check_in_id_fkey
  foreign key (check_in_id) references public.profile_check_ins (id) on delete cascade;

-- ---------------------------------------------------------------------------
-- 4. leaderboard_entries reads profile weigh-ins (same columns as 006,
--    plus the same avatar_url). Start weight = first weigh-in on/after
--    the group start date; latest = most recent weigh-in since then.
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
  avatar_url
from metrics;

-- ---------------------------------------------------------------------------
-- 5. member_status reads profile check-ins (fasting already profile-level).
-- ---------------------------------------------------------------------------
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
  ) as fasting_since
from public.group_members m;
