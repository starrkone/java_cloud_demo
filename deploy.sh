#!/usr/bin/env bash
# 一键部署 cloud-demo 到本地 k8s（Docker Desktop）
# 用法：./deploy.sh [all|build|deploy|verify|clean]
set -euo pipefail

NAMESPACE="cloud-demo"
TAG="0.0.1"
ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
SERVICES=("user-service" "order-service" "gateway")

log() { printf '\033[32m[%s]\033[0m %s\n' "$(date +%H:%M:%S)" "$*"; }
err() { printf '\033[31m[ERROR]\033[0m %s\n' "$*" >&2; }

preflight() {
  for cmd in kubectl docker mvn curl; do
    command -v "$cmd" >/dev/null || { err "缺少命令：$cmd"; exit 1; }
  done
  kubectl get nodes >/dev/null 2>&1 \
    || { err "k8s 集群不可用，请先在 Docker Desktop 勾选 Enable Kubernetes"; exit 1; }
  if docker compose -f "$ROOT_DIR/docker-compose.yml" ps -q 2>/dev/null | grep -q .; then
    err "docker-compose 仍在运行，会占用 8848/8858 端口，请先执行 docker compose down"
    exit 1
  fi
  log "环境检查通过，当前集群：$(kubectl config current-context)"
}

build_jars() {
  cd "$ROOT_DIR"
  for svc in "${SERVICES[@]}"; do
    log "打包 $svc"
    mvn -q -f "$svc/pom.xml" clean package -DskipTests
  done
}

build_images() {
  cd "$ROOT_DIR"
  for svc in "${SERVICES[@]}"; do
    log "构建镜像 cloud-demo/$svc:$TAG"
    docker build -f Dockerfile \
      --build-arg "JAR_FILE=$svc/target/$svc-$TAG-SNAPSHOT.jar" \
      -t "cloud-demo/$svc:$TAG" .
  done
}

rollback() {
  err "部署失败，开始回滚"
  for svc in "${SERVICES[@]}"; do
    kubectl -n "$NAMESPACE" rollout undo "deploy/$svc" >/dev/null 2>&1 || true
  done
  kubectl -n "$NAMESPACE" get pods || true
  kubectl -n "$NAMESPACE" logs -l app=order-service --tail=50 || true
}

deploy() {
  log "创建命名空间"
  kubectl apply -f "$ROOT_DIR/k8s/00-namespace.yaml"

  log "部署 Nacos + Sentinel Dashboard"
  kubectl apply -f "$ROOT_DIR/k8s/10-infra.yaml"
  kubectl -n "$NAMESPACE" rollout status deploy/nacos --timeout=180s
  kubectl -n "$NAMESPACE" rollout status deploy/sentinel-dashboard --timeout=120s \
    || log "Dashboard 未就绪（amd64 镜像需开启 Rosetta），不阻塞主流程"

  log "部署业务服务"
  kubectl apply -f "$ROOT_DIR/k8s/20-apps.yaml"
  trap rollback ERR
  for svc in "${SERVICES[@]}"; do
    kubectl -n "$NAMESPACE" rollout status "deploy/$svc" --timeout=180s
  done
  trap - ERR
  log "全部就绪"
}

verify() {
  kubectl -n "$NAMESPACE" get pods -o wide
  log "等待网关 NodePort 30900 就绪"
  for _ in $(seq 1 30); do
    curl -sf http://localhost:30900/actuator/health >/dev/null 2>&1 && break
    sleep 2
  done
  log "单次调用"
  curl -s http://localhost:30900/api/order/1 | (command -v jq >/dev/null && jq . || cat)
  log "抽样 6 次，观察两层负载均衡（order Pod -> user Pod）"
  for _ in $(seq 1 6); do
    curl -s http://localhost:30900/api/order/1 \
      | jq -r '.servedBy + " -> " + .user.servedBy' 2>/dev/null || true
  done
  echo
  log "控制台入口（另开终端执行）："
  echo "  kubectl -n $NAMESPACE port-forward svc/nacos 18848:8848"
  echo "  kubectl -n $NAMESPACE port-forward svc/sentinel-dashboard 18858:8858"
}

clean() {
  log "删除命名空间 $NAMESPACE"
  kubectl delete namespace "$NAMESPACE" --ignore-not-found
}

case "${1:-all}" in
  all)    preflight; build_jars; build_images; deploy; verify ;;
  build)  preflight; build_jars; build_images ;;
  deploy) preflight; deploy; verify ;;
  verify) verify ;;
  clean)  clean ;;
  *)      err "用法：$0 [all|build|deploy|verify|clean]"; exit 1 ;;
esac