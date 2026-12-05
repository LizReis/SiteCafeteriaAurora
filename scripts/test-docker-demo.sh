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

fail() { echo "::error::$*" >&2; exit 1; }
check_html() {
  local path="$1" marker="$2" description="$3" file
  file=$(mktemp)
  if ! curl -fsS --max-time 20 "$base$path" -o "$file"; then
    rm -f "$file"; fail "$description: falha HTTP em $path"
  fi
  if ! grep -Fq -- "$marker" "$file"; then
    rm -f "$file"; fail "$description: marcador esperado ausente: $marker"
  fi
  rm -f "$file"
  echo "OK: $description"
}
ready=false
echo "Aguardando prontidão do Spring, incluindo carga inicial..."
for i in $(seq 1 90); do
  if body=$(curl -fs --max-time 3 "$base/healthz") && [[ "$body" == *'"status":"UP"'* ]]; then
    ready=true; break
  fi
  if [[ "$(docker inspect --format '{{.State.Running}}' "$name")" != true ]]; then
    fail "Contêiner terminou antes de ficar disponível"
  fi
  sleep 1
done
[[ "$ready" == true ]] || fail "Prazo de prontidão excedido"
echo "OK: healthz"
[[ "$(docker exec "$name" id -u)" == 10001 ]] || fail "UID de execução diferente de 10001"
echo "OK: usuário sem root"
check_html "/" 'id="logo-aurora"' "Página inicial"
check_html "/cardapio-cafe" 'data-product-id=' "Catálogo inicial renderizado"
check_html "/finalizar-pedido" 'cliente@example.invalid' "Checkout com dados fictícios"
check_html "/finalizar-pedido" 'Pix demonstrativo' "Pix disponível"
# Reproduz navegação HTML, como AdminIntegracaoTests: curl envia Accept: */* por padrão.
redirect=$(curl -sS --max-time 10 -H 'Accept: text/html' -o /dev/null -w '%{http_code} %{redirect_url}' "$base/admin")
status=${redirect%% *}
location=${redirect#* }
[[ "$status" == 302 || "$status" == 303 ]] || fail "Área administrativa: HTTP $status, esperado redirecionamento HTML"
[[ "$location" == "$base/admin/login" || "$location" == "/admin/login" ]] || fail "Área administrativa: destino de redirecionamento inesperado: $location"
echo "OK: área administrativa redireciona ao login"
status=$(curl -sS --max-time 10 -H 'Accept: application/json' -o /dev/null -w '%{http_code}' "$base/api/admin/produtos")
[[ "$status" == 401 ]] || fail "API administrativa: HTTP $status, esperado 401"
echo "OK: API administrativa protegida"
echo "Docker demo: inicialização, catálogo, checkout, Pix, usuário sem root e proteção administrativa aprovados."
docker stats --no-stream "$name"
