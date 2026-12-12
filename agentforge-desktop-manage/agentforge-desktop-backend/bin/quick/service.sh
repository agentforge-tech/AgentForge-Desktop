#!/usr/bin/env bash

set -euo pipefail

SERVICE_HOME="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
PID_FILE="$SERVICE_HOME/run/agentforge-desktop-backend-server.pid"
LOG_FILE="$SERVICE_HOME/logs/agentforge-desktop-backend-server.log"
MAIN_CLASS="com.agentforge.backend.AgentForgeBackendServerApplication"

mkdir -p "$SERVICE_HOME/run" "$SERVICE_HOME/logs"

if [ -f "$SERVICE_HOME/conf/service.env" ]; then
    # shellcheck source=/dev/null
    source "$SERVICE_HOME/conf/service.env"
fi
[ -z "${SERVER_PORT:-}" ] || export SERVER_PORT

find_java() {
    if [ -n "${JAVA_HOME:-}" ] && [ -x "$JAVA_HOME/bin/java" ]; then
        echo "$JAVA_HOME/bin/java"
    elif command -v java >/dev/null 2>&1; then
        command -v java
    else
        echo "未找到 Java，请安装 JDK 17 或配置 JAVA_HOME" >&2
        return 1
    fi
}

is_running() {
    [ -f "$PID_FILE" ] && kill -0 "$(cat "$PID_FILE")" 2>/dev/null
}

start() {
    if is_running; then
        echo "服务已运行，PID: $(cat "$PID_FILE")"
        return 0
    fi
    rm -f "$PID_FILE"
    local java_bin
    java_bin="$(find_java)"
    cd "$SERVICE_HOME"
    nohup "$java_bin" ${JAVA_OPTS:--Xms128m -Xmx512m} \
        -cp "$SERVICE_HOME/business/*:$SERVICE_HOME/lib/*" \
        "$MAIN_CLASS" >>"$LOG_FILE" 2>&1 &
    echo $! >"$PID_FILE"
    # 给 Spring Boot 留出完成上下文初始化的时间，避免刚拉起即退出时误报成功。
    sleep 5
    if is_running; then
        echo "服务启动成功，PID: $(cat "$PID_FILE")，日志: $LOG_FILE"
    else
        echo "服务启动失败，请查看日志: $LOG_FILE" >&2
        tail -n 50 "$LOG_FILE" >&2 || true
        return 1
    fi
}

stop() {
    if ! is_running; then
        echo "服务未运行"
        rm -f "$PID_FILE"
        return 0
    fi
    local pid
    pid="$(cat "$PID_FILE")"
    kill "$pid"
    for _ in {1..30}; do
        kill -0 "$pid" 2>/dev/null || { rm -f "$PID_FILE"; echo "服务已停止"; return 0; }
        sleep 1
    done
    echo "服务在 30 秒内未停止，PID: $pid" >&2
    return 1
}

status() {
    if is_running; then
        echo "服务正在运行，PID: $(cat "$PID_FILE")"
    else
        echo "服务未运行"
        return 1
    fi
}

case "${1:-}" in
    start) start ;;
    stop) stop ;;
    restart) stop && start ;;
    status) status ;;
    *) echo "用法: $0 {start|stop|restart|status}" >&2; exit 1 ;;
esac
