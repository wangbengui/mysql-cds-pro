#!/usr/bin/env sh
set -eu

BASE_DIR=$(CDPATH= cd -- "$(dirname -- "$0")/.." && pwd)
JAVA_OPTS=${JAVA_OPTS:-"-Xms512m -Xmx1024m"}
CONFIG_PATH=${CONFIG_PATH:-"$BASE_DIR/conf/proxy.yaml"}

exec java $JAVA_OPTS \
  -Djava.util.logging.config.file="$BASE_DIR/conf/logging.properties" \
  -jar "$BASE_DIR/target/mysql-cds-proxy-0.1.0-SNAPSHOT.jar" \
  "$CONFIG_PATH"
