#!/usr/bin/env bash
# kubectl for the local cluster, also where antivirus software gets in the way. For example:
#   scripts/kubectl.sh -n classsync get pods
set -euo pipefail
cd "$(dirname "$0")/.."
. scripts/lib.sh
connect >&2
kubectl "$@"
