-- 005_grants.sql — table privileges for the app roles.
--
-- Root cause of "permission denied for table groups" (Dec 9, 2026): the
-- RLS policies in 002_rls.sql exist, but no migration ever GRANTed table
-- privileges to the authenticated/anon roles. With RLS on and no GRANT,
-- PostgREST returns 42501 for every table read/write from the app — not
-- just groups. The SECURITY DEFINER helpers (is_group_member /
-- is_group_admin) let the policies evaluate; the grants let the query
-- touch the tables at all.
--
-- anon gets no table grants on purpose: the only anon path is the
-- group_invite_preview() RPC, which is SECURITY DEFINER.

grant usage on schema public to authenticated, anon;

grant select, insert, update, delete
  on all tables in schema public
  to authenticated;

-- New tables created later get the same grants automatically.
alter default privileges in schema public
  grant select, insert, update, delete on tables to authenticated;
