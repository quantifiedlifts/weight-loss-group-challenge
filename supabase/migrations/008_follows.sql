-- 008_follows.sql — follow people without being in a group together.
--
-- Matt, Dec 9, 2026 (voice call): you, me and Joe losing weight solo
-- should be able to follow each other's profiles and check in on how
-- each other is doing — no group needed. Privacy is accept-first: a
-- follow is a request until the followed person accepts. No public
-- directory of names: discovery is by follow code, like group invite
-- codes — each profile gets a unique 6-char code to share.
--
-- An accepted follower can read the followed person's weight
-- (solo_weigh_ins), check-ins (profile_check_ins) and fasts, so the
-- Following list can show the same leaderboard-style rows as a group.
-- Measurements (solo_measurements) stay owner-only.

-- ---------------------------------------------------------------------------
-- 1. profiles.follow_code — unique 6-char code, same alphabet as the
--    group invite codes (001). generate_invite_code() checks the groups
--    table for collisions, so this is a separate function that checks
--    profiles instead.
-- ---------------------------------------------------------------------------
create or replace function public.generate_follow_code()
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
    exit when not exists (select 1 from public.profiles where follow_code = v_code);
  end loop;
  return v_code;
end;
$$;

-- NOTE: the column is added WITHOUT a default first. A volatile
-- default on ADD COLUMN forces a table rewrite, and the default
-- function reads this same table — that combination failed on apply
-- with "could not read blocks ... in file base/5/17969". Adding the
-- column bare, backfilling, then setting the default avoids it.
alter table public.profiles
  add column if not exists follow_code text;

-- Backfill existing rows (table is stable now, so the function can
-- safely read it for collision checks).
update public.profiles
set follow_code = public.generate_follow_code()
where follow_code is null;

alter table public.profiles alter column follow_code set not null;
alter table public.profiles
  alter column follow_code set default public.generate_follow_code();
create unique index if not exists profiles_follow_code_idx
  on public.profiles (follow_code);

-- ---------------------------------------------------------------------------
-- 2. follows table.
-- ---------------------------------------------------------------------------
create table if not exists public.follows (
  id           uuid primary key default gen_random_uuid(),
  follower_id  uuid not null references public.profiles (id) on delete cascade,
  following_id uuid not null references public.profiles (id) on delete cascade,
  status       text not null default 'pending' check (status in ('pending', 'accepted')),
  created_at   timestamptz not null default now(),
  unique (follower_id, following_id),
  check (follower_id <> following_id)
);

create index if not exists follows_follower_idx
  on public.follows (follower_id, status);
create index if not exists follows_following_idx
  on public.follows (following_id, status);

alter table public.follows enable row level security;

-- Either party can see the row (so both sides can list requests/follows).
create policy "follows readable by either party"
  on public.follows for select to authenticated
  using (follower_id = auth.uid() or following_id = auth.uid());

-- Send a request: only as yourself, and only as pending.
create policy "follows insertable by follower as pending"
  on public.follows for insert to authenticated
  with check (follower_id = auth.uid() and status = 'pending');

-- Accept / decline: only the followed person may change the status.
create policy "follows updatable by followed person"
  on public.follows for update to authenticated
  using (following_id = auth.uid())
  with check (following_id = auth.uid() and status in ('pending', 'accepted'));

-- Unfollow (follower) or remove a follower (followed person).
create policy "follows deletable by either party"
  on public.follows for delete to authenticated
  using (follower_id = auth.uid() or following_id = auth.uid());

grant select, insert, update, delete on public.follows to authenticated;

-- ---------------------------------------------------------------------------
-- 3. Accepted followers can read the followed person's profile data.
--    (Fellow-group-member policies from 002/007 stay intact — these are
--    additional policies; RLS ORs them.)
-- ---------------------------------------------------------------------------
create or replace function public.is_accepted_follower(uid uuid)
returns boolean
language sql stable security definer
set search_path = public
as $$
  select exists (
    select 1 from public.follows
    where follower_id = auth.uid()
      and following_id = uid
      and status = 'accepted'
  );
$$;

create policy "solo weigh-ins readable by accepted followers"
  on public.solo_weigh_ins for select to authenticated
  using (public.is_accepted_follower(user_id));

create policy "profile check-ins readable by accepted followers"
  on public.profile_check_ins for select to authenticated
  using (public.is_accepted_follower(user_id));

create policy "fasts readable by accepted followers"
  on public.fasts for select to authenticated
  using (public.is_accepted_follower(user_id));

-- profiles is already readable by all authenticated users (002), so no
-- new policy is needed there; the follow code lookup works on it.
