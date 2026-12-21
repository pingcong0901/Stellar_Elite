#!/usr/bin/env bash
# 开发值班：找出带「待开发」「返工」或「待上线」标签、还没有开发会话接手的 Issue。
# 用法：
#   scripts/sts-dev-dispatch.sh list               每行输出：<编号> <标签> <事件时间>（按时间先后）
#   scripts/sts-dev-dispatch.sh claim <编号>       留「【开发】接手」记录；同时有多个会话抢时只有最早的成功，
#                                                  其余输出「已被其他开发会话接手」并以退出码 3 结束
# 仓库默认取当前 git 仓库的 origin，可用 STS_REPO=owner/name 覆盖。
set -euo pipefail
REPO=${STS_REPO:-$(git remote get-url origin | sed -E 's#(\.git)?$##; s#.*github\.com[:/]##; s#^.*/git/##')}

event_time() {  # 最后一次加上「待开发」「返工」「待上线」标签的时间
  gh api "repos/$REPO/issues/$1/events?per_page=100" \
    --jq '[.[]|select(.event=="labeled" and (.label.name=="待开发" or .label.name=="返工" or .label.name=="待上线"))|.created_at]|max // empty'
}

claimed_after() {  # 事件之后的「【开发】」接手留言 id（升序）
  gh api "repos/$REPO/issues/$1/comments?per_page=100" \
    --jq "[.[]|select(.body|startswith(\"【开发】接手\"))|select(.created_at>=\"$2\")|.id]|sort|.[]"
}

list() {
  for lbl in 待开发 返工 待上线; do
    st=open; [ "$lbl" = 待上线 ] && st=all   # PR 合并时 Issue 可能已被自动关闭
    gh api -X GET "repos/$REPO/issues" -f state=$st -f labels="$lbl" -f per_page=100 \
      --jq '.[]|select(.pull_request|not)|.number' | while read -r n; do
      ev=$(event_time "$n"); [ -z "$ev" ] && continue
      [ -n "$(claimed_after "$n" "$ev")" ] && continue
      echo "$n $lbl $ev"
    done
  done | sort -k3
}

case "${1:-list}" in
  list) list ;;
  claim)
    [ $# -eq 2 ] || { echo "用法：$0 claim <编号>" >&2; exit 2; }
    ev=$(event_time "$2"); [ -n "$ev" ] || { echo "#$2 没有待开发/返工/待上线标签事件" >&2; exit 2; }
    mine=$(gh api -X POST "repos/$REPO/issues/$2/comments" \
      -f body="【开发】接手（$(date -u +%FT%TZ)）" --jq .id)
    sleep 5
    first=$(claimed_after "$2" "$ev" | head -1)
    if [ "$first" = "$mine" ]; then echo "接手成功：#$2"
    else
      gh api -X DELETE "repos/$REPO/issues/comments/$mine" >/dev/null || true
      echo "已被其他开发会话接手：跳过 #$2，不要处理"; exit 3
    fi ;;
  *) echo "用法：$0 list | claim <编号>" >&2; exit 2 ;;
esac
