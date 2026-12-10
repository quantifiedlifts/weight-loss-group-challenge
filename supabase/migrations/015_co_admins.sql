-- Weight Loss Group Challenge — migration 015: co-admins
-- Apply after 014_custom_checkin.sql.
--
-- Design (Dec 10, 2026): groups.admin_id stays the PRIMARY admin
-- (original admin; the transfer_admin target). group_admins holds EVERY
-- admin — primary plus co-admins — so there is one admin check for the
-- whole app. The composite FK to group_members(group_id, user_id)
-- ON DELETE CASCADE means removing a membership automatically removes
-- that person's admin row (leave / remove-member need no extra cleanup).
--
-- is_group_admin now checks group_admins, so every existing RLS policy
-- that calls it (groups UPDATE, pot_payments, group_members, solo
-- weigh-ins etc.) admits co-admins with no per-policy edits. The three
-- storage policies from 013 and regenerate_group_invite_token from 004
-- checked admin_id directly — they are redefined here to use
-- is_group_admin so co-admins can upload the group picture and
-- regenerate the invite link too.
--
-- Rules enforced server-side:
-- * transfer_admin: only the PRIMARY admin can pass the primary role
--   on. The new primary becomes an admin; the old primary steps down
--   to plain member (same meaning as v1.0.17 "Pass admin to…").
-- * promote_admin: any admin can promote a member to co-admin.
-- * demote_admin: any admin can demote a co-admin, but never the
--   primary admin (use transfer_admin for that) and never the last
--   admin — at least one admin always remains.
-- * create_group: the creator is inserted into group_admins too.

create table if not exists public.group_admins (
  group_id   uuid not null,
  user_id    uuid not null,
  created_at timestamptz not null default now(),
  primary key (group_id, user_id),
  foreign key (group_id, user_id)
    references public.group_members (group_id, user_id) on delete cascade
);

create index if not exists group_admins_user_idx
  on public.group_admins (user_id);

-- Backfill: every current primary admin is an admin.
insert into public.group_admins (group_id, user_id)
select id, admin_id from public.groups
on conflict do nothing;

alter table public.group_admins enable row level security;

-- Members can see who the admins are (clients need the list to gate
-- Settings / the gear / admin badges). Writes go through the
-- SECURITY DEFINER RPCs below only — no insert/update/delete policy.
create policy "group_admins readable by members"
  on public.group_admins for select to authenticated
  using (public.is_group_member(group_id));

-- is_group_admin now means "in group_admins".
create or replace function public.is_group_admin(gid uuid)
returns boolean
language sql stable security definer
set search_path = public
as $$
  select exists (
    select 1 from public.group_admins
    where group_id = gid and user_id = auth.uid()
  );
$$;

-- create_group (009, redefined): creator is an admin as well as a member.
create or replace function public.create_group(
  p_name text,
  p_kind text,
  p_start_date date,
  p_end_date date,
  p_cadence text,
  p_ranking_metric text,
  p_buy_in_cents int,
  p_group_chat_link text,
  p_pot_account_note text,
  p_referral_link text
)
returns table (id uuid, invite_code text)
language plpgsql
security definer
set search_path = public
as $$
declare
  v_id uuid;
  v_code text;
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;

  insert into public.groups (
    name, admin_id, kind, start_date, end_date,
    cadence, ranking_metric, buy_in_cents,
    group_chat_link, pot_account_note, referral_link
  ) values (
    p_name, auth.uid(), p_kind, p_start_date, p_end_date,
    p_cadence, p_ranking_metric, p_buy_in_cents,
    p_group_chat_link, p_pot_account_note, p_referral_link
  )
  returning groups.id, groups.invite_code into v_id, v_code;

  -- Creator joins their own group in the same transaction, so the
  -- member-read policies see them immediately.
  insert into public.group_members (group_id, user_id)
  values (v_id, auth.uid());

  -- Creator is the primary admin — and therefore an admin.
  insert into public.group_admins (group_id, user_id)
  values (v_id, auth.uid());

  return query select v_id, v_code;
end;
$$;

-- transfer_admin (010, redefined): only the PRIMARY admin can pass the
-- primary role on. New primary becomes an admin; old primary steps
-- down to plain member.
create or replace function public.transfer_admin(
  p_group_id uuid,
  p_new_admin_id uuid
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;

  if p_new_admin_id = auth.uid() then
    raise exception 'you are already the admin';
  end if;

  if not exists (
    select 1 from public.groups
    where id = p_group_id and admin_id = auth.uid()
  ) then
    raise exception 'only the admin can pass admin on';
  end if;

  if not exists (
    select 1 from public.group_members
    where group_id = p_group_id and user_id = p_new_admin_id
  ) then
    raise exception 'the new admin must be a member of the group';
  end if;

  insert into public.group_admins (group_id, user_id)
  values (p_group_id, p_new_admin_id)
  on conflict do nothing;

  -- Old primary steps down to plain member.
  delete from public.group_admins
  where group_id = p_group_id and user_id = auth.uid();

  update public.groups set admin_id = p_new_admin_id where id = p_group_id;
end;
$$;

-- promote_admin: any admin can promote a member to co-admin.
create or replace function public.promote_admin(
  p_group_id uuid,
  p_user_id uuid
)
returns void
language plpgsql
security definer
set search_path = public
as $$
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;

  if not public.is_group_admin(p_group_id) then
    raise exception 'only an admin can promote members';
  end if;

  if not exists (
    select 1 from public.group_members
    where group_id = p_group_id and user_id = p_user_id
  ) then
    raise exception 'the new admin must be a member of the group';
  end if;

  insert into public.group_admins (group_id, user_id)
  values (p_group_id, p_user_id)
  on conflict do nothing;
end;
$$;

revoke all on function public.promote_admin(uuid, uuid) from public;
grant execute on function public.promote_admin(uuid, uuid) to authenticated;

-- demote_admin: any admin can demote a co-admin. The primary admin can
-- never be demoted this way (pass admin on first), and the last admin
-- can never be demoted — at least one admin always remains.
create or replace function public.demote_admin(
  p_group_id uuid,
  p_user_id uuid
)
returns void
language plpgsql
security definer
set search_path = public
as $$
declare
  v_primary uuid;
  v_count int;
begin
  if auth.uid() is null then
    raise exception 'not signed in';
  end if;

  if not public.is_group_admin(p_group_id) then
    raise exception 'only an admin can demote admins';
  end if;

  select admin_id into v_primary from public.groups where id = p_group_id;

  if p_user_id = v_primary then
    raise exception 'the primary admin cannot be demoted — pass admin on first';
  end if;

  if not exists (
    select 1 from public.group_admins
    where group_id = p_group_id and user_id = p_user_id
  ) then
    raise exception 'that member is not an admin';
  end if;

  select count(*) into v_count from public.group_admins
  where group_id = p_group_id;
  if v_count <= 1 then
    raise exception 'at least one admin must remain';
  end if;

  delete from public.group_admins
  where group_id = p_group_id and user_id = p_user_id;
end;
$$;

revoke all on function public.demote_admin(uuid, uuid) from public;
grant execute on function public.demote_admin(uuid, uuid) to authenticated;

-- regenerate_group_invite_token (004, redefined): any admin may
-- regenerate the invite link, not just the primary admin.
create or replace function public.regenerate_group_invite_token(p_group_id uuid)
returns text
language plpgsql
security definer
set search_path = public
as $$
declare
  v_token text;
begin
  if auth.uid() is null then
    raise exception 'not authenticated';
  end if;
  if not public.is_group_admin(p_group_id) then
    raise exception 'only the group admin can regenerate the invite link';
  end if;
  v_token := public.generate_invite_token();
  update public.groups set invite_token = v_token
  where id = p_group_id;
  return v_token;
end;
$$;

-- Group-picture storage policies (013, redefined): any admin may
-- upload / replace / remove the group picture, not just the primary.
drop policy if exists "group admins can upload group pictures" on storage.objects;
create policy "group admins can upload group pictures"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and public.is_group_admin((storage.foldername(name))[2]::uuid)
  );

drop policy if exists "group admins can replace group pictures" on storage.objects;
create policy "group admins can replace group pictures"
  on storage.objects for update to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and public.is_group_admin((storage.foldername(name))[2]::uuid)
  )
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and public.is_group_admin((storage.foldername(name))[2]::uuid)
  );

drop policy if exists "group admins can remove group pictures" on storage.objects;
create policy "group admins can remove group pictures"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and public.is_group_admin((storage.foldername(name))[2]::uuid)
  );
