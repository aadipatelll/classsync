# shellcheck shell=bash
# shellcheck disable=SC2329 # the functions are used by the scripts that load this file
# Shared by the other scripts. Sets up kubectl and helm so that they can only reach the local cluster.
CLUSTER=classsync
TOOLS=classsync-tools
TOOLS_IMAGE=alpine/k8s:1.37.4

# The optional root certificate for networks that inspect HTTPS. See "Behind antivirus or a proxy" in the README.
ca_file() {
  local file="${EXTRA_CA_FILE:-}"
  if [ -z "$file" ] && [ -f .env ]; then file=$(sed -n 's/^EXTRA_CA_FILE=//p' .env | tr -d '\r'); fi
  if [ -s "$file" ]; then echo "$file"; fi
}

# Some antivirus programs re-sign connections to 127.0.0.1 as well. kubectl rightly refuses those. In that case, run
# the tools in a container on the cluster's own network, which the antivirus does not touch.
connect() {
  export HELM_KUBECONTEXT="kind-$CLUSTER"
  if command kubectl --context "kind-$CLUSTER" get nodes >/dev/null 2>&1; then
    kubectl() { command kubectl --context "kind-$CLUSTER" "$@"; }
    return
  fi
  echo "No trusted connection from this computer, so kubectl and helm will run in a container."
  if [ -z "$(docker ps -q --filter "name=^$TOOLS\$")" ]; then
    docker rm -f "$TOOLS" >/dev/null 2>&1 || true
    MSYS_NO_PATHCONV=1 docker run -d --name "$TOOLS" --network kind -w /work \
      -v "$(pwd -W 2>/dev/null || pwd):/work:ro" "$TOOLS_IMAGE" sleep infinity >/dev/null
    local ca
    ca=$(ca_file)
    if [ -n "$ca" ]; then docker exec -i "$TOOLS" sh -c 'cat >> /etc/ssl/certs/ca-certificates.crt' < "$ca"; fi
  fi
  kind get kubeconfig --internal --name "$CLUSTER" |
    docker exec -i "$TOOLS" sh -c 'mkdir -p ~/.kube && umask 077 && cat > ~/.kube/config'
  kubectl() { MSYS_NO_PATHCONV=1 docker exec -i "$TOOLS" kubectl "$@"; }
  helm() { MSYS_NO_PATHCONV=1 docker exec -i "$TOOLS" helm "$@"; }
}
