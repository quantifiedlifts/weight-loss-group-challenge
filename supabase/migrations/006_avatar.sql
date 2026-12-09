-- 006_avatar.sql — profile picture (photo upload, initials fallback).
--
-- Cost: $0 on the Supabase free tier. Avatars are capped at 200 KB each
-- (bucket file_size_limit); 1 GB free storage holds ~5,000 avatars, and
-- 5 GB free egress covers leaderboard loads many times over. No paid
-- tier needed at this scale.
--
-- 1. profiles.avatar_url: public URL of the uploaded photo, or NULL
--    (UI falls back to initials).
-- 2. leaderboard_entries gains avatar_url so rows can show the picture.
-- 3. Storage bucket 'avatars' (public) + policies: anyone can read,
--    each user can only write their own <uid>/avatar.jpg.

alter table public.profiles
  add column if not exists avatar_url text;

-- ---------------------------------------------------------------------------
-- leaderboard_entries with avatar_url (same definition as 003, plus the
-- new column in the metrics CTE and the outer select).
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
-- Storage bucket 'avatars'.
-- ---------------------------------------------------------------------------
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('avatars', 'avatars', true, 204800, '{image/jpeg,image/png,image/webp}')
on conflict (id) do nothing;

create policy "avatars are publicly readable"
  on storage.objects for select
  using (bucket_id = 'avatars');

create policy "users can upload their own avatar"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

create policy "users can replace their own avatar"
  on storage.objects for update to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  )
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );

create policy "users can remove their own avatar"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = auth.uid()::text
  );
