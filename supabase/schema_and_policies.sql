-- ChatMate Supabase Storage setup (private bucket + Firebase third-party auth policies)
-- Replace YOUR_FIRST_USER_FIREBASE_UID and YOUR_SECOND_USER_FIREBASE_UID before running
-- in Supabase SQL Editor. Never commit real UIDs to Git.

-- 1. Create private bucket (25 MB per-file limit, encrypted binary blobs only)
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values (
  'chatmate-media',
  'chatmate-media',
  false,
  26214400,
  array['application/octet-stream']
)
on conflict (id) do update set
  public = false,
  file_size_limit = 26214400,
  allowed_mime_types = array['application/octet-stream'];

-- 2. Helper: check Firebase Auth UID claim (auth.jwt()->>'sub') against the two allowed UIDs
create or replace function public.is_chatmate_allowed_user()
returns boolean
language sql
stable
as $$
  select coalesce(auth.jwt() ->> 'sub', '') in (
    'YOUR_FIRST_USER_FIREBASE_UID',
    'YOUR_SECOND_USER_FIREBASE_UID'
  )
  and coalesce(auth.jwt() ->> 'role', '') = 'authenticated';
$$;

-- 3. Drop old policies if re-running
drop policy if exists "chatmate_upload_own_folder" on storage.objects;
drop policy if exists "chatmate_read_allowed" on storage.objects;
drop policy if exists "chatmate_delete_allowed" on storage.objects;

-- 4. Only the two allowed users may upload, strictly under their own UID prefix ({uid}/{messageId}.enc)
create policy "chatmate_upload_own_folder"
on storage.objects for insert
to authenticated
with check (
  bucket_id = 'chatmate-media'
  and public.is_chatmate_allowed_user()
  and (storage.foldername(name))[1] = (auth.jwt() ->> 'sub')
);

-- 5. Only the two allowed users may generate signed URLs / download objects
create policy "chatmate_read_allowed"
on storage.objects for select
to authenticated
using (
  bucket_id = 'chatmate-media'
  and public.is_chatmate_allowed_user()
);

-- 6. Only the two allowed users may delete relayed objects after saving locally
create policy "chatmate_delete_allowed"
on storage.objects for delete
to authenticated
using (
  bucket_id = 'chatmate-media'
  and public.is_chatmate_allowed_user()
);
