#!/usr/bin/env bash
# Deletes the local cluster and everything in it, including its database. Docker Compose data is not touched.
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/lib.sh
docker rm -f "$TOOLS" >/dev/null 2>&1 || true
kind delete cluster --name "$CLUSTER"
