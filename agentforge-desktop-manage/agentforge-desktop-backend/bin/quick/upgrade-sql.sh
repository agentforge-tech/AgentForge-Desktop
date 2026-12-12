#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"
load_deploy_conf

DRY_RUN=false

usage() {
    cat <<'EOF'
用法: ./upgrade-sql.sh [--dry-run]

  --dry-run    只列出尚未归档的 SQL，不连接或修改数据库
  -h, --help   显示帮助
EOF
}

if [ $# -gt 1 ]; then usage; exit 1; fi
case "${1:-}" in
    --dry-run) DRY_RUN=true ;;
    -h|--help) usage; exit 0 ;;
    "") ;;
    *) error "未知参数: $1"; usage; exit 1 ;;
esac

: "${DB_HOST:?deploy.conf 中必须配置 DB_HOST}"
: "${DB_PORT:?deploy.conf 中必须配置 DB_PORT}"
: "${DB_USER:?deploy.conf 中必须配置 DB_USER}"
: "${DB_NAME:?deploy.conf 中必须配置 DB_NAME}"
[[ "$DB_NAME" =~ ^[A-Za-z0-9_-]+$ ]] || { error "数据库名称仅允许字母、数字、下划线和连字符: $DB_NAME"; exit 1; }

SQL_DIR="${LOCAL_SQL_DIR:-$PROJECT_ROOT/sql/increment}"
REMOTE_SQL_DIR="$SERVER_DEPLOY_DIR/sql"
REMOTE_WORK_DIR="$SERVER_DEPLOY_DIR/upgrade/sql"

if [ ! -d "$SQL_DIR" ]; then
    error "增量 SQL 目录不存在: $SQL_DIR"
    exit 1
fi

mapfile_compat() {
    while IFS= read -r line; do SQL_FILES+=("$line"); done
}

SQL_FILES=()
mapfile_compat < <(find "$SQL_DIR" -type f -name '*.sql' | sort)
if [ "${#SQL_FILES[@]}" -eq 0 ]; then
    warning "没有待检查的 SQL 文件: $SQL_DIR"
    exit 0
fi

PENDING_FILES=()
for sql_file in "${SQL_FILES[@]}"; do
    relative_path="${sql_file#$SQL_DIR/}"
    if ssh_remote "test -f '$REMOTE_SQL_DIR/$relative_path'"; then
        info "跳过已执行: $relative_path"
    else
        PENDING_FILES+=("$sql_file")
    fi
done

if [ "${#PENDING_FILES[@]}" -eq 0 ]; then
    success "没有需要执行的增量 SQL，数据库已是最新版本"
    exit 0
fi

echo "待执行 SQL（共 ${#PENDING_FILES[@]} 个）："
for sql_file in "${PENDING_FILES[@]}"; do
    echo "  - ${sql_file#$SQL_DIR/}"
done

if $DRY_RUN; then
    warning "dry-run 模式：未连接数据库，也未创建或修改远端 SQL 文件"
    exit 0
fi

info "准备远端 SQL 目录"
ssh_remote "command -v mysql >/dev/null 2>&1 && mkdir -p '$REMOTE_SQL_DIR' '$REMOTE_WORK_DIR'"

REMOTE_CNF="$REMOTE_WORK_DIR/.mysql-client-$$.cnf"
cleanup() {
    ssh_remote "rm -f '$REMOTE_CNF'" >/dev/null 2>&1 || true
}
trap cleanup EXIT

if [ -n "${DB_PASSWORD:-}" ]; then
    printf '[client]\npassword=%s\n' "$DB_PASSWORD" | \
        ssh -p "$SERVER_SSH_PORT" -o StrictHostKeyChecking=accept-new "$SERVER_USER@$SERVER_IP" "umask 077; cat > '$REMOTE_CNF'"
else
    error "请通过 deploy.conf 或环境变量配置 DB_PASSWORD"
    exit 1
fi

applied=0
for sql_file in "${PENDING_FILES[@]}"; do
    relative_path="${sql_file#$SQL_DIR/}"
    remote_applied="$REMOTE_SQL_DIR/$relative_path"
    remote_tmp="$REMOTE_WORK_DIR/$(basename "$sql_file").$$"

    info "执行: $relative_path"
    ssh_remote "mkdir -p '$(dirname "$remote_applied")'"
    rsync_remote "$sql_file" "$SERVER_USER@$SERVER_IP:$remote_tmp"
    if ssh_remote "mysql --defaults-extra-file='$REMOTE_CNF' -h '$DB_HOST' -P '$DB_PORT' -u '$DB_USER' --default-character-set=utf8mb4 '$DB_NAME' < '$remote_tmp'"; then
        ssh_remote "mv '$remote_tmp' '$remote_applied'"
        applied=$((applied + 1))
        success "执行成功: $relative_path"
    else
        error "执行失败: $relative_path；文件保留在 $remote_tmp"
        exit 1
    fi
done

success "数据库升级完成，本次执行 $applied 个文件"
