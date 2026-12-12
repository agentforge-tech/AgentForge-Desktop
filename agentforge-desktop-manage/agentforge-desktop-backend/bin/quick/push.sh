#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"
load_deploy_conf

DEPLOY_FRONTEND=true
DEPLOY_BACKEND=true
RESTART=false

usage() {
    cat <<'EOF'
用法: ./push.sh [选项]

  -f, --frontend  仅推送前端
  -b, --backend   仅推送后端 business 与 lib
  -r, --restart   仅重启后端服务
  -h, --help      显示帮助
EOF
}

if [ $# -gt 1 ]; then usage; exit 1; fi
case "${1:-}" in
    -f|--frontend) DEPLOY_BACKEND=false ;;
    -b|--backend) DEPLOY_FRONTEND=false ;;
    -r|--restart) DEPLOY_FRONTEND=false; DEPLOY_BACKEND=false; RESTART=true ;;
    -h|--help) usage; exit 0 ;;
    "") ;;
    *) error "未知参数: $1"; usage; exit 1 ;;
esac

ssh_remote "test -x '$SERVER_DEPLOY_DIR/bin/agentforge-desktop-backend-server.sh'" || {
    error "服务器尚未初始化，请先执行 ./deploy_init.sh"
    exit 1
}

deploy_backend() {
    local package_dir="$PROJECT_ROOT/agentforge-desktop-backend-server/target/agentforge-desktop-backend-server/agentforge-desktop-backend-server"
    [ -d "$package_dir/business" ] || { error "找不到后端 business 产物，请先执行 ./build.sh -b"; return 1; }
    [ -d "$package_dir/lib" ] || { error "找不到后端 lib 产物，请先执行 ./build.sh -b"; return 1; }
    local timestamp
    timestamp="$(date +%Y%m%d_%H%M%S)"

    info "停止远端后端服务并备份现有业务包"
    ssh_remote "'$SERVER_DEPLOY_DIR/bin/agentforge-desktop-backend-server.sh' stop || true; mkdir -p '$SERVER_DEPLOY_DIR/backup/$timestamp'; if find '$SERVER_DEPLOY_DIR/business' -mindepth 1 -maxdepth 1 | grep -q .; then cp -a '$SERVER_DEPLOY_DIR/business' '$SERVER_DEPLOY_DIR/backup/$timestamp/'; fi"

    info "推送后端 business 与 lib"
    rsync_remote --delete "$package_dir/business/" "$SERVER_USER@$SERVER_IP:$SERVER_DEPLOY_DIR/business/"
    rsync_remote --delete "$package_dir/lib/" "$SERVER_USER@$SERVER_IP:$SERVER_DEPLOY_DIR/lib/"
    rsync_remote "$PROJECT_ROOT/conf/application.yaml" "$PROJECT_ROOT/conf/logback.xml" \
        "$SERVER_USER@$SERVER_IP:$SERVER_DEPLOY_DIR/conf/"
    success "后端推送完成"
}

deploy_frontend() {
    local dist_dir="$PROJECT_ROOT/../agentforge-desktop-backend-ui/dist"
    [ -f "$dist_dir/index.html" ] || { error "找不到前端产物，请先执行 ./build.sh -f"; return 1; }
    info "推送前端静态文件"
    rsync_remote --delete "$dist_dir/" "$SERVER_USER@$SERVER_IP:$SERVER_DEPLOY_DIR/conf/static/"
    success "前端推送完成"
}

$DEPLOY_BACKEND && deploy_backend
$DEPLOY_FRONTEND && deploy_frontend

if $RESTART; then
    info "重启后端服务"
    ssh_remote "'$SERVER_DEPLOY_DIR/bin/agentforge-desktop-backend-server.sh' restart"
elif $DEPLOY_BACKEND; then
    info "启动后端服务"
    ssh_remote "'$SERVER_DEPLOY_DIR/bin/agentforge-desktop-backend-server.sh' start"
fi

success "部署任务完成"

