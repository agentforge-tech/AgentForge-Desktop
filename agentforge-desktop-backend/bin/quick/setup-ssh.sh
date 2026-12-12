#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
# shellcheck source=common.sh
source "$SCRIPT_DIR/common.sh"
load_deploy_conf

if [ -z "${SSH_KEY_FILE:-}" ]; then
    if [ -f "$HOME/.ssh/id_ed25519.pub" ]; then
        SSH_KEY_FILE="$HOME/.ssh/id_ed25519"
    elif [ -f "$HOME/.ssh/id_rsa.pub" ]; then
        SSH_KEY_FILE="$HOME/.ssh/id_rsa"
    else
        SSH_KEY_FILE="$HOME/.ssh/id_ed25519"
    fi
fi

command -v ssh-keygen >/dev/null 2>&1 || { error "未找到 ssh-keygen"; exit 1; }
command -v ssh-copy-id >/dev/null 2>&1 || { error "未找到 ssh-copy-id"; exit 1; }

if [ ! -f "$SSH_KEY_FILE" ]; then
    info "生成 SSH 密钥: $SSH_KEY_FILE"
    mkdir -p "$(dirname "$SSH_KEY_FILE")"
    chmod 700 "$(dirname "$SSH_KEY_FILE")"
    ssh-keygen -t ed25519 -f "$SSH_KEY_FILE" -N ""
else
    info "使用已有 SSH 密钥: $SSH_KEY_FILE"
fi

info "复制公钥到 ${SERVER_USER}@${SERVER_IP}（可能需要输入一次服务器密码）"
ssh-copy-id -o StrictHostKeyChecking=accept-new -i "$SSH_KEY_FILE.pub" -p "$SERVER_SSH_PORT" "$SERVER_USER@$SERVER_IP"

info "验证免密登录"
ssh -i "$SSH_KEY_FILE" -p "$SERVER_SSH_PORT" -o BatchMode=yes -o ConnectTimeout=8 -o StrictHostKeyChecking=accept-new \
    "$SERVER_USER@$SERVER_IP" "echo 'SSH 免密登录验证成功'"
success "SSH 免密登录配置完成"
