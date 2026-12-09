-- Weight Loss Group Challenge — migration 004: invite-link tokens
-- Apply after 003_views.sql.
-- Adds groups.invite_token (long random token for /join/<token> links),
-- a regenerate function (admin only), a join-by-token RPC and a small
-- invite preview function. The short invite_code flow from 001-003 is
-- untouched. Rate limiting of join attempts is NOT in this migration;
-- it needs an edge function and is a follow-up.

create or replace function public.generate_invite_token()
returns text
language sql
as $$
  select replace(gen_random_uuid()::text, '-', '');
$$;

alter table public.groups add column if not exists invite_token text;

update public.groups
set invite_token = public.generate_invite_token()
where invite_token is null;

alter table public.groups alter column invite_token set not null;
create unique index if not exists groups_invite_token_idx
  on public.groups (invite_token);
alter table public.groups
  alter column invite_token set default public.generate_invite_token();

-- Regenerate the invite link. Only the group admin may call it.
-- The old link stops working immediately.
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
  if not exists (
    select 1 from public.groups
    where id = p_group_id and admin_id = auth.uid()
  ) then
    raise exception 'only the group admin can regenerate the invite link';
  end if;
  v_token := public.generate_invite_token();
  update public.groups set invite_token = v_token where id = p_group_id;
  return v_token;
end;
$$;

revoke all on function public.regenerate_group_invite_token(uuid) from public;
grant execute on function public.regenerate_group_invite_token(uuid) to authenticated;

-- Join by invite token. A non-member cannot SELECT a group to find it,
-- so the lookup + insert run here as security definer.
-- Returns the group id. Idempotent: joining twice is a no-op.
create or replace function public.join_group_by_token(p_token text)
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
  where invite_token = trim(p_token);
  if v_gid is null then
    raise exception 'no group with that invite link';
  end if;
  insert into public.group_members (group_id, user_id)
  values (v_gid, auth.uid())
  on conflict (group_id, user_id) do nothing;
  return v_gid;
end;
$$;

revoke all on function public.join_group_by_token(text) from public;
grant execute on function public.join_group_by_token(text) to authenticated;

-- Minimal invite preview for the /join/<token> page: group name and
-- member count only, so the page can say what you are joining.
create or replace function public.group_invite_preview(p_token text)
returns table (group_name text, member_count bigint)
language sql
security definer
set search_path = public
as $$
  select g.name, count(m.user_id)
  from public.groups g
  left join public.group_members m on m.group_id = g.id
  where g.invite_token = trim(p_token)
  group by g.name;
$$;

revoke all on function public.group_invite_preview(text) from public;
grant execute on function public.group_invite_preview(text) to anon, authenticated;
