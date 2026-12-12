#!/bin/bash
source /etc/profile
unset CDPATH
export basedir=$(cd `dirname $0`/..; pwd)
mkdir -p $basedir/logs
mkdir -p $basedir/run

# 指定jdk17
/opt/tools/ai-chat/jdk/jdk-17.0.10+7/bin/java \
-Xdebug \
-Xrunjdwp:server=y,transport=dt_socket,address=*:43897,suspend=n \
-cp /opt/tools/agentforge-desktop-backend-server/lib/*:/opt/tools/agentforge-desktop-backend-server/business/* \
com.agentforge.backend.AgentForgeBackendServerApplication
