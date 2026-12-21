-- 星域臻旅 Stellar Elite · M1 Storage：费用凭证（私有 bucket se_receipts）
-- 对象路径约定：<司机 uid>/<文件名>
-- 本迁移无删除类操作。

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('se_receipts', 'se_receipts', false, 10485760,
        array['image/jpeg', 'image/png', 'image/heic', 'image/webp', 'application/pdf'])
on conflict (id) do nothing;

-- 司机上传到自己的目录
create policy se_receipts_insert_driver on storage.objects
  for insert to authenticated
  with check (
    bucket_id = 'se_receipts'
    and public.se_has_role('driver')
    and (storage.foldername(name))[1] = auth.uid()::text
  );

-- 司机读自己的凭证
create policy se_receipts_select_driver on storage.objects
  for select to authenticated
  using (
    bucket_id = 'se_receipts'
    and public.se_has_role('driver')
    and (storage.foldername(name))[1] = auth.uid()::text
  );

-- 后台（管理员、调度、财务）可读全部凭证
create policy se_receipts_select_staff on storage.objects
  for select to authenticated
  using (bucket_id = 'se_receipts' and public.se_is_staff());
