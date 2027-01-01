#!/usr/bin/env bash
# Breaks one thing on purpose and prints, every 15 seconds, what users, Prometheus and Kubernetes see.
#   scripts/drill.sh pod|redis|postgres
# Start scripts/load-test.sh 12m in another window first, so there is traffic to measure.
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/lib.sh
drill="${1:-}"
OUTAGE="${OUTAGE:-240}"   # seconds that Redis or PostgreSQL stay down
RECOVERY="${RECOVERY:-180}"
connect

k() { kubectl -n classsync "$@"; }
# One number from Prometheus, or "-" when there is no data.
ask() {
  local out
  out=$(curl -s -G --max-time 5 --resolve prometheus.localhost:8088:127.0.0.1 \
    http://prometheus.localhost:8088/api/v1/query --data-urlencode "query=$1" || true)
  if [[ $out =~ \"value\":\[[0-9.]+,\"([^\"]+)\" ]]; then printf '%.3f' "${BASH_REMATCH[1]}" 2>/dev/null || echo "${BASH_REMATCH[1]}"; else echo -; fi
}
alerts() {
  curl -s --max-time 5 --resolve prometheus.localhost:8088:127.0.0.1 http://prometheus.localhost:8088/api/v1/alerts |
    grep -oE '"alertname":"ClassSync[A-Za-z]+"|"state":"(pending|firing)"' | cut -d'"' -f4 | paste -sd' ' || true
}

API='application="classsync",uri!~"/actuator.*"'
start=$SECONDS
watch_for() {
  local end=$((SECONDS + $1))
  while [ $SECONDS -lt $end ]; do
    printf '%5ss  req/s=%s  5xx=%s  p95=%ss  cache_hits=%s  ready=%s  restarts=%s  alerts=[%s]\n' "$((SECONDS - start))" \
      "$(ask "sum(rate(http_server_requests_seconds_count{$API}[1m]))")" \
      "$(ask "(sum(rate(http_server_requests_seconds_count{$API,status=~\"5..\"}[1m])) or vector(0)) / sum(rate(http_server_requests_seconds_count{$API}[1m]))")" \
      "$(ask "histogram_quantile(0.95, sum by (le) (rate(http_server_requests_seconds_bucket{$API}[1m])))")" \
      "$(ask 'sum(rate(classsync_schedule_cache_lookups_total{result="hit"}[1m])) / sum(rate(classsync_schedule_cache_lookups_total[1m]))')" \
      "$(ask 'sum(kube_deployment_status_replicas_ready{namespace="classsync",deployment="classsync-backend"})')" \
      "$(ask 'sum(kube_pod_container_status_restarts_total{container="classsync-backend"})')" \
      "$(alerts)"
    sleep 15
  done
}

echo "before"
watch_for 30
case "$drill" in
  pod)
    pod=$(k get pods -l app.kubernetes.io/name=backend -o jsonpath='{.items[0].metadata.name}')
    echo "killing $pod without warning"
    k delete pod "$pod" --grace-period=0 --force
    watch_for "$RECOVERY" ;;
  redis | postgres)
    kind=$([ "$drill" = redis ] && echo deployment || echo statefulset)
    # If this script is stopped half way, still start the service again.
    trap 'k scale "$kind/classsync-$drill" --replicas=1' EXIT
    echo "stopping $drill"
    k scale "$kind/classsync-$drill" --replicas=0
    watch_for "$OUTAGE"
    echo "starting $drill"
    k scale "$kind/classsync-$drill" --replicas=1
    watch_for "$RECOVERY" ;;
  *) echo "usage: scripts/drill.sh pod|redis|postgres" >&2; exit 2 ;;
esac
