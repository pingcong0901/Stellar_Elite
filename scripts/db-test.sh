#!/usr/bin/env bash
# 数据库测试：在本机临时起一个 Postgres，依次执行
#   supabase/tests/_local_supabase_stub.sql（模拟 Supabase 的 auth / storage / 角色）
#   supabase/migrations/*.sql（按文件名顺序）
#   supabase/tests/se_*_test.sql
# 任何一步失败返回非 0。不会连接任何线上数据库。
# 需要：Postgres 15+ 的 initdb / pg_ctl / psql（可用 PG_BIN 指定 bin 目录）。
set -euo pipefail
ROOT=$(cd "$(dirname "$0")/.." && pwd)
PG_BIN=${PG_BIN:-$(ls -d /usr/lib/postgresql/*/bin 2>/dev/null | sort -V | tail -1)}
PATH="$PG_BIN:$PATH"
TMP=$(mktemp -d)
PORT=${SE_TEST_PG_PORT:-54329}
cleanup() { pg_ctl -D "$TMP/data" -m immediate stop >/dev/null 2>&1 || true; rm -rf "$TMP"; }
trap cleanup EXIT

# initdb 不能以 root 运行：root 时切到 postgres 用户
RUN=()
if [ "$(id -u)" = 0 ]; then chown -R postgres "$TMP"; RUN=(runuser -u postgres --); fi

"${RUN[@]}" initdb -D "$TMP/data" -U postgres -A trust >/dev/null
"${RUN[@]}" pg_ctl -D "$TMP/data" -o "-p $PORT -k $TMP -c listen_addresses=''" -l "$TMP/pg.log" -w start >/dev/null

PSQL=(psql -h "$TMP" -p "$PORT" -U postgres -d postgres -v ON_ERROR_STOP=1 -q)
"${PSQL[@]}" -f "$ROOT/supabase/tests/_local_supabase_stub.sql"
for f in "$ROOT"/supabase/migrations/*.sql; do
  echo "== 迁移 $(basename "$f")"
  "${PSQL[@]}" -f "$f"
done
for f in "$ROOT"/supabase/tests/se_*_test.sql; do
  echo "== 测试 $(basename "$f")"
  "${PSQL[@]}" -f "$f" 2>&1 | sed -E 's/^psql:[^ ]+ NOTICE:  //'
  [ "${PIPESTATUS[0]}" = 0 ] || exit 1
done
echo "数据库测试全部通过"
