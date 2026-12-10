-- Weight Loss Group Challenge — migration 012: "already in this group"
-- Apply after 011_glp1.sql.
--
-- Problem: both join RPCs were silently idempotent for existing members
-- (on conflict do nothing, return success), so re-joining a group you are
-- already in said "Joined". And the invite-code field sends the whole
-- pasted string as the code, so a pasted full invite link never matched
-- and reported "no group with that invite code" even for your own group.
-- The UI fix (web MyGroups.tsx + Android GroupsScreen.kt) now extracts
-- the token from a pasted link; this migration makes the RPCs raise a
-- plain "You're already in this group" for existing members instead of
-- silently succeeding. Everything else is identical: same lookup, same
-- not-found messages, same grants. The on-conflict guard stays as a
-- race guard.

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
  if exists (
    select 1 from public.group_members
    where group_id = v_gid and user_id = auth.uid()
  ) then
    raise exception 'You''re already in this group';
  end if;
  insert into public.group_members (group_id, user_id)
  values (v_gid, auth.uid())
  on conflict (group_id, user_id) do nothing;
  return v_gid;
end;
$$;

revoke all on function public.join_group_by_code(text) from public;
grant execute on function public.join_group_by_code(text) to authenticated;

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
  if exists (
    select 1 from public.group_members
    where group_id = v_gid and user_id = auth.uid()
  ) then
    raise exception 'You''re already in this group';
  end if;
  insert into public.group_members (group_id, user_id)
  values (v_gid, auth.uid())
  on conflict (group_id, user_id) do nothing;
  return v_gid;
end;
$$;

revoke all on function public.join_group_by_token(text) from public;
grant execute on function public.join_group_by_token(text) to authenticated;
