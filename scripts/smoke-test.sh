#!/usr/bin/env bash
# Checks a cluster made by up.sh from the outside: health, web app, a signup that writes to PostgreSQL, and that
# Prometheus is reading metrics from both API pods and has loaded the alert rules.
set -euo pipefail
APP=http://localhost:8088
PROMETHEUS=http://prometheus.localhost:8088

fail() { echo "FAILED: $*" >&2; exit 1; }
# --resolve, because not every system resolves *.localhost names.
get() { curl -sS --max-time 10 --resolve prometheus.localhost:8088:127.0.0.1 "$@"; }

for path in /actuator/health /actuator/health/readiness /; do
  code=$(get -o /dev/null -w '%{http_code}' --retry 10 --retry-all-errors --fail "$APP$path") || fail "$path: $code"
  echo "ok   $path"
done

code=$(get -o /dev/null -w '%{http_code}' -H 'Content-Type: application/json' "$APP/api/auth/signup" \
  -d "{\"email\":\"smoke-$(date +%s)@example.com\",\"password\":\"smoke-test-password\",\"fullName\":\"Smoke Test\"}")
[ "$code" = 201 ] || fail "signup returned $code"
echo "ok   signup"

# The Ingress sends unknown paths to the web app, which answers with its HTML page. Metrics must not appear here.
page=$(get "$APP/actuator/prometheus")
if [[ $page == *jvm_* ]]; then fail "metrics are reachable from outside"; fi
echo "ok   metrics are not public"

# A new target shows up after Prometheus reloads its configuration, which can take a minute.
for _ in $(seq 24); do
  up=$(get -G "$PROMETHEUS/api/v1/query" --data-urlencode 'query=sum(up{job="classsync-backend"})' || true)
  rules=$(get "$PROMETHEUS/api/v1/rules" || true)
  if [[ $up == *',"2"]'* && $rules == *ClassSyncHighErrorRate* ]]; then
    echo "ok   Prometheus reads both API pods and has the alert rules"
    exit 0
  fi
  sleep 5
done
fail "Prometheus is missing targets or rules: $up"
