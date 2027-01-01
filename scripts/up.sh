#!/usr/bin/env bash
# Creates the local cluster and installs everything. Safe to run again: it updates whatever changed.
#   MONITORING=0 scripts/up.sh    skips Prometheus and Grafana, to save about 1 GB of memory
set -euo pipefail
cd "$(dirname "$0")/.."

. scripts/lib.sh
TRAEFIK_VERSION=43.4.0
MONITORING_VERSION=97.3.1
MONITORING="${MONITORING:-1}"

step() { printf '\n==> %s\n' "$*"; }

for tool in docker kind kubectl helm; do
  command -v "$tool" >/dev/null || { echo "$tool is not installed. See the README." >&2; exit 1; }
done
docker info >/dev/null 2>&1 || { echo "Docker is not running. Start Docker Desktop first." >&2; exit 1; }

helm_install() { helm upgrade --install --create-namespace --wait --timeout 10m "$@"; }

step "Cluster"
if grep -qx "$CLUSTER" <<< "$(kind get clusters 2>/dev/null)"; then
  echo "already exists"
else
  kind create cluster --name "$CLUSTER" --config deploy/kind/cluster.yaml --wait 2m
fi

ca=$(ca_file)
if [ -n "$ca" ]; then
  step "Trusting $ca inside the node, so it can download images"
  docker exec -i "$CLUSTER-control-plane" sh -c '
    cat > /usr/local/share/ca-certificates/extra-ca.crt
    update-ca-certificates >/dev/null 2>&1
    systemctl restart containerd' < "$ca"
  sleep 3
fi
connect
kubectl wait --for=condition=Ready node --all --timeout=2m

step "Building the images and copying them into the cluster"
docker compose build backend frontend
# The tag is the image's own ID, so a changed image causes a rollout and an unchanged one does not.
tag_of() { docker image inspect -f '{{.Id}}' "$1:latest" | cut -d: -f2 | cut -c1-12; }
backend_tag=$(tag_of classsync-backend)
frontend_tag=$(tag_of classsync-frontend)
docker tag classsync-backend:latest "classsync-backend:$backend_tag"
docker tag classsync-frontend:latest "classsync-frontend:$frontend_tag"
kind load docker-image --name "$CLUSTER" "classsync-backend:$backend_tag" "classsync-frontend:$frontend_tag"

step "Ingress controller (Traefik)"
helm_install traefik traefik --repo https://traefik.github.io/charts --version "$TRAEFIK_VERSION" \
  --namespace traefik --values deploy/kind/traefik-values.yaml >/dev/null

if [ "$MONITORING" = 1 ]; then
  step "Prometheus, Alertmanager and Grafana (a few minutes the first time)"
  helm_install monitoring kube-prometheus-stack --repo https://prometheus-community.github.io/helm-charts \
    --version "$MONITORING_VERSION" --namespace monitoring --values deploy/monitoring/values.yaml >/dev/null
fi

step "ClassSync"
helm_install classsync deploy/helm/classsync --namespace classsync \
  --set backend.image.tag="$backend_tag" --set frontend.image.tag="$frontend_tag" \
  --set monitoring.enabled="$([ "$MONITORING" = 1 ] && echo true || echo false)" >/dev/null
kubectl -n classsync get pods

cat <<'TXT'

App            http://localhost:8088
Grafana        http://grafana.localhost:8088/d/classsync   (admin / admin-local, or just look around)
Prometheus     http://prometheus.localhost:8088/alerts
Alertmanager   http://alertmanager.localhost:8088
TXT
