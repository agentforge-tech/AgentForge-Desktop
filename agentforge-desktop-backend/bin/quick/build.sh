#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"

BUILD_FRONTEND=true
BUILD_BACKEND=true

usage() {
    cat <<'EOF'
用法: ./build.sh [选项]

  -f, --frontend  仅打包前端
  -b, --backend   仅打包后端（拆分为 business 与 lib）
  -h, --help      显示帮助
EOF
}

if [ $# -gt 1 ]; then
    usage
    exit 1
fi

case "${1:-}" in
    -f|--frontend) BUILD_BACKEND=false ;;
    -b|--backend) BUILD_FRONTEND=false ;;
    -h|--help) usage; exit 0 ;;
    "") ;;
    *) error "未知参数: $1"; usage; exit 1 ;;
esac

build_backend() {
    command -v java >/dev/null 2>&1 || { error "未找到 Java"; return 1; }
    command -v mvn >/dev/null 2>&1 || { error "未找到 Maven，请先安装 Maven 3.x"; return 1; }
    java -version 2>&1 | head -1 | grep -q '17' || {
        error "后端必须使用 JDK 17，当前版本: $(java -version 2>&1 | head -1)"
        return 1
    }

    info "开始打包后端"
    (cd "$PROJECT_ROOT/agentforge-desktop-backend-server" && mvn clean package -Dmaven.test.skip=true)

    local package_dir="$PROJECT_ROOT/agentforge-desktop-backend-server/target/agentforge-desktop-backend-server/agentforge-desktop-backend-server"
    [ -d "$package_dir/business" ] || { error "后端业务包不存在: $package_dir/business"; return 1; }
    [ -d "$package_dir/lib" ] || { error "后端依赖目录不存在: $package_dir/lib"; return 1; }
    success "后端打包完成: $package_dir"
}

build_frontend() {
    command -v npm >/dev/null 2>&1 || { error "未找到 npm"; return 1; }
    info "开始打包前端"
    if [ ! -d "$PROJECT_ROOT/agentforge-desktop-backend-ui/node_modules" ]; then
        (cd "$PROJECT_ROOT/agentforge-desktop-backend-ui" && npm ci)
    fi
    (cd "$PROJECT_ROOT/agentforge-desktop-backend-ui" && npm run build:prod)
    [ -f "$PROJECT_ROOT/agentforge-desktop-backend-ui/dist/index.html" ] || { error "前端产物不存在"; return 1; }
    success "前端打包完成: $PROJECT_ROOT/agentforge-desktop-backend-ui/dist"
}

$BUILD_BACKEND && build_backend
$BUILD_FRONTEND && build_frontend
success "构建任务完成"

