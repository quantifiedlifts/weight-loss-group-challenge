-- Weight Loss Group Challenge — migration 009: create_group RPC
-- Apply after 008_follows.sql.
--
-- Why this exists (Dec 9, 2026): group creation failed on BOTH the website
-- and the Android app with "new row violates row-level security policy for
-- table groups", even though the INSERT policy itself is correct. The
-- direct-insert + read-back pattern is the problem: both clients inserted
-- with a client-supplied admin_id and then read the row back with
-- .single(), but the SELECT policy ("groups readable by members") blocks
-- the creator from reading the group until they are a member — and the
-- member insert happened after the read. The client-supplied admin_id was
-- also a drift risk (the app once sent a stale id).
--
-- This function does the whole creation server-side, in one transaction,
-- as SECURITY DEFINER: admin_id always comes from auth.uid() (never from
-- the client), the creator is inserted into group_members in the same
-- transaction, and the new id + invite_code are returned so the client
-- never needs a read-back. The RLS policies on groups are untouched and
-- remain correct.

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

  return query select v_id, v_code;
end;
$$;

revoke all on function public.create_group(text, text, date, date, text, text, int, text, text, text) from public;
grant execute on function public.create_group(text, text, date, date, text, text, int, text, text, text) to authenticated;
