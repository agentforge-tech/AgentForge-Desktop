#!/usr/bin/env bash

set -o pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "$SCRIPT_DIR/../.." && pwd)"
DEPLOY_CONF="$SCRIPT_DIR/deploy.conf"

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
BLUE='\033[0;34m'
NC='\033[0m'

info() { echo -e "${BLUE}[INFO]${NC} $*"; }
success() { echo -e "${GREEN}[SUCCESS]${NC} $*"; }
warning() { echo -e "${YELLOW}[WARNING]${NC} $*"; }
error() { echo -e "${RED}[ERROR]${NC} $*" >&2; }

load_deploy_conf() {
    if [ ! -f "$DEPLOY_CONF" ]; then
        error "部署配置不存在: $DEPLOY_CONF"
        echo "请执行: cp '$SCRIPT_DIR/deploy.conf.example' '$DEPLOY_CONF'"
        return 1
    fi

    # shellcheck source=/dev/null
    source "$DEPLOY_CONF"
    : "${SERVER_IP:?deploy.conf 中必须配置 SERVER_IP}"
    : "${SERVER_USER:?deploy.conf 中必须配置 SERVER_USER}"
    : "${SERVER_DEPLOY_DIR:?deploy.conf 中必须配置 SERVER_DEPLOY_DIR}"
    SERVER_SSH_PORT="${SERVER_SSH_PORT:-22}"
    SERVICE_PORT="${SERVICE_PORT:-17543}"
}

ssh_remote() {
    ssh -p "$SERVER_SSH_PORT" -o StrictHostKeyChecking=accept-new "$SERVER_USER@$SERVER_IP" "$@"
}

rsync_remote() {
    rsync -az --progress -e "ssh -p $SERVER_SSH_PORT -o StrictHostKeyChecking=accept-new" "$@"
}
