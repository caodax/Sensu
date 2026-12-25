#!/bin/sh
# Gradle Wrapper 启动脚本（POSIX sh，适用于 Linux / macOS / Git Bash）
# 使用者无需安装 Gradle，脚本会自动下载 gradle-wrapper.properties 中指定的 Gradle 版本。

set -e

APP_HOME=$(cd "$(dirname "$0")" && pwd)
CLASSPATH="$APP_HOME/gradle/wrapper/gradle-wrapper.jar"
WRAPPER_MAIN="org.gradle.wrapper.GradleWrapperMain"

# 定位 Java
if [ -n "$JAVA_HOME" ]; then
    JAVACMD="$JAVA_HOME/bin/java"
else
    JAVACMD=$(command -v java || true)
fi

if [ -z "$JAVACMD" ] || [ ! -x "$JAVACMD" ]; then
    echo "找不到 Java 运行环境，请在构建机上配置 JAVA_HOME 或安装 JDK 17。" >&2
    exit 1
fi

# 兼容含空格的路径与 Windows 路径（Git Bash）
case "$(uname -s)" in
    MINGW*|MSYS*|CYGWIN*)
        if [ -n "$JAVA_HOME" ]; then
            JAVACMD=$(cygpath -u "$JAVA_HOME")/bin/java
        fi
        CLASSPATH=$(cygpath -w "$CLASSPATH")
        ;;
esac

exec "$JAVACMD" \
    -Dorg.gradle.appname="$(basename "$0")" \
    -classpath "$CLASSPATH" \
    "$WRAPPER_MAIN" "$@"
