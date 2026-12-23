-- 每个外键都有以它开头的索引（新表加外键时记得一起建索引）
do $$
declare missing text;
begin
  select string_agg(format('%s(%s)', c.conrelid::regclass, c.conname), ', ') into missing
  from pg_constraint c join pg_namespace n on n.oid = c.connamespace
  where c.contype = 'f' and n.nspname = 'public'
    and not exists (
      select 1 from pg_index i
      where i.indrelid = c.conrelid and (i.indkey::int2[])[0:array_length(c.conkey, 1) - 1] @> c.conkey
    );
  if missing is not null then raise exception '外键缺少索引：%', missing; end if;
end $$;

select 'FK INDEX TESTS PASSED' as result;
