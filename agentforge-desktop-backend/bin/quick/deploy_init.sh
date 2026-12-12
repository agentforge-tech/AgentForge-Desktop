#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"
load_deploy_conf

info "检查服务器连接: $SERVER_USER@$SERVER_IP:$SERVER_SSH_PORT"
ssh_remote "true"

info "初始化远端目录: $SERVER_DEPLOY_DIR"
ssh_remote "mkdir -p '$SERVER_DEPLOY_DIR'/business '$SERVER_DEPLOY_DIR'/lib '$SERVER_DEPLOY_DIR'/conf/static '$SERVER_DEPLOY_DIR'/bin '$SERVER_DEPLOY_DIR'/logs '$SERVER_DEPLOY_DIR'/run '$SERVER_DEPLOY_DIR'/backup"

info "检查远端 Java 17"
REMOTE_JAVA="${JAVA_HOME:+$JAVA_HOME/bin/}java"
if ! ssh_remote "test -x '$REMOTE_JAVA' && '$REMOTE_JAVA' -version 2>&1 | head -1 | grep -q '17'"; then
    error "远端未检测到 Java 17，请先安装 JDK 17 后重试"
    exit 1
fi

info "上传配置和服务管理脚本"
rsync_remote "$PROJECT_ROOT/conf/application.yaml" "$PROJECT_ROOT/conf/logback.xml" \
    "$SERVER_USER@$SERVER_IP:$SERVER_DEPLOY_DIR/conf/"
rsync_remote "$SCRIPT_DIR/service.sh" "$SERVER_USER@$SERVER_IP:$SERVER_DEPLOY_DIR/bin/agentforge-desktop-backend-server.sh"
ssh_remote "chmod +x '$SERVER_DEPLOY_DIR/bin/agentforge-desktop-backend-server.sh'; printf '%s\n' 'JAVA_HOME=${JAVA_HOME:-}' 'SERVER_PORT=$SERVICE_PORT' > '$SERVER_DEPLOY_DIR/conf/service.env'"

success "服务器初始化完成"
echo "下一步: $SCRIPT_DIR/deploy.sh"
