#!/usr/bin/env bash

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"

case "${1:-}" in
    -f|--frontend) "$SCRIPT_DIR/build.sh" -f && "$SCRIPT_DIR/push.sh" -f ;;
    -b|--backend) "$SCRIPT_DIR/build.sh" -b && "$SCRIPT_DIR/push.sh" -b ;;
    -h|--help)
        echo "用法: ./deploy.sh [--frontend|--backend]"
        echo "无参数时构建并部署前端和后端。"
        ;;
    "") "$SCRIPT_DIR/build.sh" && "$SCRIPT_DIR/push.sh" ;;
    *) echo "未知参数: $1" >&2; exit 1 ;;
esac

