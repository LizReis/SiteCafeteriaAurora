#!/usr/bin/env bash
set -euo pipefail

# Executar somente em CI/local contra PostgreSQL descartável e dedicado.
: "${CAFE_SMOKE_DB_URL:?Informe a URL JDBC de um banco descartável}"
: "${CAFE_SMOKE_DB_USER:?Informe o usuário de teste}"
: "${CAFE_SMOKE_DB_PASSWORD:?Informe a senha de teste}"
image="${CAFE_SMOKE_IMAGE:-cafe-aurora:ci}"
name="aurora-demo-smoke-$$"
port=18080
base="http://127.0.0.1:$port"
cleanup() {
  local code=$?
  if (( code != 0 )); then
    docker logs "$name" 2>&1 || true
    docker inspect --format 'OOMKilled={{.State.OOMKilled}} ExitCode={{.State.ExitCode}}' "$name" || true
  fi
  docker rm -f "$name" >/dev/null 2>&1 || true
}
trap cleanup EXIT
docker run -d --name "$name" --network host --memory 512m --memory-swap 512m \
  -e PORT="$port" -e CAFE_DB_URL="$CAFE_SMOKE_DB_URL" \
  -e CAFE_DB_USER="$CAFE_SMOKE_DB_USER" -e CAFE_DB_PASSWORD="$CAFE_SMOKE_DB_PASSWORD" \
  -e CAFE_ADMIN_PASSWORD=senha-ficticia-ci-smoke-2026 "$image" >/dev/null

ready=false
for i in $(seq 1 90); do
  if curl -fsS --max-time 3 "$base/healthz" | grep -q '"status":"UP"'; then
    ready=true; break
  fi
  if [[ "$(docker inspect --format '{{.State.Running}}' "$name")" != true ]]; then
    echo "Contêiner terminou antes de ficar disponível"; exit 1
  fi
  sleep 1
done
[[ "$ready" == true ]]
[[ "$(docker exec "$name" id -u)" == 10001 ]]
# O healthcheck não consulta o banco: estas páginas verificam também acesso real ao PostgreSQL.
curl -fsS --max-time 20 "$base/" -o /tmp/aurora-home-smoke.html
grep -q 'Café Aurora' /tmp/aurora-home-smoke.html
curl -fsS --max-time 20 "$base/cardapio-cafe" -o /tmp/aurora-cardapio-smoke.html
grep -q 'data-product-id=' /tmp/aurora-cardapio-smoke.html
curl -fsS --max-time 20 "$base/finalizar-pedido" -o /tmp/aurora-checkout-smoke.html
grep -q 'cliente@example.invalid' /tmp/aurora-checkout-smoke.html
grep -q 'Pix demonstrativo' /tmp/aurora-checkout-smoke.html
status=$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/admin")
[[ "$status" == 302 || "$status" == 303 ]]
status=$(curl -sS --max-time 10 -o /dev/null -w '%{http_code}' "$base/api/admin/produtos")
[[ "$status" == 401 ]]
echo "Docker demo: inicialização, catálogo, checkout, Pix, usuário sem root e proteção administrativa aprovados."
docker stats --no-stream "$name"
