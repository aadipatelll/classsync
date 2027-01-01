#!/usr/bin/env bash
# Sends realistic traffic, so the Grafana dashboard has something to show.
#   scripts/load-test.sh [duration] [users]     for example: scripts/load-test.sh 5m 20
set -euo pipefail
cd "$(dirname "$0")"

# k6 runs in a container on the cluster's own Docker network and uses the same Ingress as a browser.
docker run --rm -i --network kind \
  -e BASE_URL=http://classsync-control-plane -e DURATION="${1:-3m}" -e USERS="${2:-10}" \
  grafana/k6:2.4.0 run --quiet - < load-test.js
