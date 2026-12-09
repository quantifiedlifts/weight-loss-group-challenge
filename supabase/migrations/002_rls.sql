-- Weight Loss Group Challenge — migration 002: Row Level Security
-- Apply after 001_schema.sql.
-- Rules (plan §4): members read their groups' data; only the admin writes
-- group settings / pot / membership changes; weigh-ins and measurements are
-- self-only. Joining by invite code goes through join_group_by_code() below,
-- because a non-member cannot SELECT a group to find it.

-- Helpers (security definer so policies can call them without recursing
-- into group_members RLS).
create or replace function public.is_group_member(gid uuid)
returns boolean
language sql stable security definer
set search_path = public
as $$
  select exists (
    select 1 from public.group_members
    where group_id = gid and user_id = auth.uid()
  );
$$;

create or replace function public.is_group_admin(gid uuid)
returns boolean
language sql stable security definer
set search_path = public
as $$
  select exists (
    select 1 from public.groups
    where id = gid and admin_id = auth.uid()
  );
$$;

create or replace function public.shares_group_with(uid uuid)
returns boolean
language sql stable security definer
set search_path = public
as $$
  select exists (
    select 1
    from public.group_members m1
    join public.group_members m2 on m2.group_id = m1.group_id
    where m1.user_id = auth.uid() and m2.user_id = uid
  );
$$;

-- ---------------------------------------------------------------------------
-- profiles
-- ---------------------------------------------------------------------------
alter table public.profiles enable row level security;

create policy "profiles readable by authenticated users"
  on public.profiles for select to authenticated using (true);

create policy "profiles updatable by owner"
  on public.profiles for update to authenticated
  using (id = auth.uid()) with check (id = auth.uid());

create policy "profiles insertable by owner"
  on public.profiles for insert to authenticated
  with check (id = auth.uid());

-- ---------------------------------------------------------------------------
-- groups
-- ---------------------------------------------------------------------------
alter table public.groups enable row level security;

create policy "groups readable by members"
  on public.groups for select to authenticated
  using (public.is_group_member(id));

create policy "groups insertable by creator as admin"
  on public.groups for insert to authenticated
  with check (admin_id = auth.uid());

create policy "groups updatable by admin"
  on public.groups for update to authenticated
  using (public.is_group_admin(id))
  with check (public.is_group_admin(id));

-- No delete policy: groups are closed (status = 'finished'), never deleted.

-- ---------------------------------------------------------------------------
-- group_members
-- ---------------------------------------------------------------------------
alter table public.group_members enable row level security;

create policy "members readable by members"
  on public.group_members for select to authenticated
  using (public.is_group_member(group_id));

-- Joining happens through join_group_by_code(); direct insert is still
-- allowed for the joining user so clients can retry idempotently.
create policy "members insertable by self"
  on public.group_members for insert to authenticated
  with check (user_id = auth.uid());

create policy "members deletable by self or admin"
  on public.group_members for delete to authenticated
  using (user_id = auth.uid() or public.is_group_admin(group_id));

-- ---------------------------------------------------------------------------
-- weigh_ins
-- ---------------------------------------------------------------------------
alter table public.weigh_ins enable row level security;

create policy "weigh-ins readable by members"
  on public.weigh_ins for select to authenticated
  using (public.is_group_member(group_id));

create policy "weigh-ins insertable by self in own groups"
  on public.weigh_ins for insert to authenticated
  with check (user_id = auth.uid() and public.is_group_member(group_id));

create policy "weigh-ins updatable by self"
  on public.weigh_ins for update to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid() and public.is_group_member(group_id));

create policy "weigh-ins deletable by self"
  on public.weigh_ins for delete to authenticated
  using (user_id = auth.uid());

-- ---------------------------------------------------------------------------
-- measurements
-- ---------------------------------------------------------------------------
alter table public.measurements enable row level security;

create policy "measurements readable by members"
  on public.measurements for select to authenticated
  using (public.is_group_member(group_id));

create policy "measurements insertable by self in own groups"
  on public.measurements for insert to authenticated
  with check (user_id = auth.uid() and public.is_group_member(group_id));

create policy "measurements updatable by self"
  on public.measurements for update to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid() and public.is_group_member(group_id));

create policy "measurements deletable by self"
  on public.measurements for delete to authenticated
  using (user_id = auth.uid());

-- ---------------------------------------------------------------------------
-- pot_payments
-- ---------------------------------------------------------------------------
alter table public.pot_payments enable row level security;

create policy "pot readable by members"
  on public.pot_payments for select to authenticated
  using (public.is_group_member(group_id));

create policy "pot writable by admin only"
  on public.pot_payments for insert to authenticated
  with check (public.is_group_admin(group_id));

create policy "pot updatable by admin only"
  on public.pot_payments for update to authenticated
  using (public.is_group_admin(group_id))
  with check (public.is_group_admin(group_id));

-- ---------------------------------------------------------------------------
-- check_ins
-- ---------------------------------------------------------------------------
alter table public.check_ins enable row level security;

create policy "check-ins readable by members"
  on public.check_ins for select to authenticated
  using (public.is_group_member(group_id));

create policy "check-ins insertable by self in own groups"
  on public.check_ins for insert to authenticated
  with check (user_id = auth.uid() and public.is_group_member(group_id));

create policy "check-ins deletable by self"
  on public.check_ins for delete to authenticated
  using (user_id = auth.uid());

-- ---------------------------------------------------------------------------
-- check_in_props
-- ---------------------------------------------------------------------------
alter table public.check_in_props enable row level security;

create policy "props readable by members"
  on public.check_in_props for select to authenticated
  using (
    exists (
      select 1 from public.check_ins c
      where c.id = check_in_id and public.is_group_member(c.group_id)
    )
  );

create policy "props insertable by self in own groups"
  on public.check_in_props for insert to authenticated
  with check (
    user_id = auth.uid()
    and exists (
      select 1 from public.check_ins c
      where c.id = check_in_id and public.is_group_member(c.group_id)
    )
  );

create policy "props deletable by self"
  on public.check_in_props for delete to authenticated
  using (user_id = auth.uid());

-- ---------------------------------------------------------------------------
-- fasts: own fasts, plus visible to people who share a group with you
-- (so the leaderboard can show the fasting badge).
-- ---------------------------------------------------------------------------
alter table public.fasts enable row level security;

create policy "fasts readable by owner or group-mates"
  on public.fasts for select to authenticated
  using (user_id = auth.uid() or public.shares_group_with(user_id));

create policy "fasts insertable by self"
  on public.fasts for insert to authenticated
  with check (user_id = auth.uid());

create policy "fasts updatable by self"
  on public.fasts for update to authenticated
  using (user_id = auth.uid())
  with check (user_id = auth.uid());

create policy "fasts deletable by self"
  on public.fasts for delete to authenticated
  using (user_id = auth.uid());
