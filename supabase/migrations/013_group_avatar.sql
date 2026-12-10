-- 013_group_avatar.sql — group picture, like the profile pic.
--
-- 1. groups.avatar_url: public URL of the uploaded photo, or NULL
--    (UI falls back to group-name initials).
-- 2. Storage policies for group pictures under groups/<groupId>/avatar.jpg
--    in the existing public 'avatars' bucket (no new bucket). Only the
--    group's admin may write; anyone may read (public bucket). The
--    existing profile policies don't match this prefix (their first folder
--    segment must be the uploader's uid), so these are separate.
--    The groups UPDATE itself is already admin-gated by RLS
--    (is_group_admin), so a non-admin can't point a group at a photo
--    they uploaded some other way either.

alter table public.groups
  add column if not exists avatar_url text;

create policy "group admins can upload group pictures"
  on storage.objects for insert to authenticated
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and exists (
      select 1 from public.groups
      where id = (storage.foldername(name))[2]::uuid
        and admin_id = auth.uid()
    )
  );

create policy "group admins can replace group pictures"
  on storage.objects for update to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and exists (
      select 1 from public.groups
      where id = (storage.foldername(name))[2]::uuid
        and admin_id = auth.uid()
    )
  )
  with check (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and exists (
      select 1 from public.groups
      where id = (storage.foldername(name))[2]::uuid
        and admin_id = auth.uid()
    )
  );

create policy "group admins can remove group pictures"
  on storage.objects for delete to authenticated
  using (
    bucket_id = 'avatars'
    and (storage.foldername(name))[1] = 'groups'
    and (storage.foldername(name))[2] ~ '^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$'
    and exists (
      select 1 from public.groups
      where id = (storage.foldername(name))[2]::uuid
        and admin_id = auth.uid()
    )
  );
