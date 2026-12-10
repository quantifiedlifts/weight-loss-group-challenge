-- Weight Loss Group Challenge — migration 010: transfer_admin RPC
-- Apply after 009_create_group_rpc.sql.
--
-- Why an RPC (Dec 9, 2026): the groups UPDATE policy's WITH CHECK is
-- is_group_admin(id), so the current admin cannot directly UPDATE
-- admin_id to someone else — the check would fail on the new row
-- (the new admin is not the caller). Passing admin on therefore has to
-- happen server-side, as SECURITY DEFINER: verify the caller is the
-- current admin, verify the new admin is a member of the group, then
-- set groups.admin_id. Used by "Pass admin to..." and by the admin
-- leave flow (transfer first, then remove the old admin's membership).
-- No RLS policy changes.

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

  update public.groups set admin_id = p_new_admin_id where id = p_group_id;
end;
$$;

revoke all on function public.transfer_admin(uuid, uuid) from public;
grant execute on function public.transfer_admin(uuid, uuid) to authenticated;
