#!/usr/bin/env sh
set -eu

PID_FILE=${PID_FILE:-"/tmp/mysql-cds-proxy.pid"}

if [ ! -f "$PID_FILE" ]; then
  echo "pid file not found: $PID_FILE"
  exit 0
fi

kill "$(cat "$PID_FILE")"
rm -f "$PID_FILE"
