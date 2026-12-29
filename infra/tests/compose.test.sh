#!/usr/bin/env bash
# Valida cada combinación de compose sin levantar nada (solo `config`).
#   bash infra/tests/compose.test.sh
set -uo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
work="$(mktemp -d "${TMPDIR:-/tmp}/codemon-compose.XXXXXX")"
trap 'rm -rf "$work"' EXIT
fail=0
ok() { if [ "$1" = 0 ]; then echo "ok   $2"; else echo "FAIL $2"; fail=1; fi; }
unset JWT_SECRET DB_PASSWORD MINIO_PASSWORD GRAFANA_PASSWORD DEMO_MASTER_ACCOUNT

: > "$work/empty.env"
printf 'JWT_SECRET=%s\nDB_PASSWORD=%s\nMINIO_PASSWORD=%s\nGRAFANA_PASSWORD=%s\n' \
  "clave-de-prueba-de-mas-de-32-caracteres" prueba-db prueba-minio prueba-grafana > "$work/test.env"

compose() { # $1 = env, $2 = archivos separados por espacio, resto = argumentos
  local env=$1 files=() f
  for f in $2; do files+=(-f "$root/$f"); done
  shift 2
  docker compose "${files[@]}" --env-file "$env" "$@"
}
base=docker-compose.yml
demo="$base docker-compose.demo.yml"
e2e="$demo docker-compose.e2e.yml"
server="$base docker-compose.server.yml"
reference=docs/07-infraestructura/docker-compose.yml

for files in "$base" "$demo" "$e2e" "$server" "$reference"; do
  compose "$work/test.env" "$files" config -q; ok $? "config -q: $files"
done

for files in "$base" "$demo" "$e2e" "$reference"; do
  compose "$work/empty.env" "$files" config -q; ok $? "sin variables sigue valiendo: $files"
  compose "$work/empty.env" "$files" config | grep -qE 'JWT_SECRET: ""$'
  ok $? "sin clave de sesiones por defecto: $files"
done

for files in "$demo" "$e2e"; do
  compose "$work/test.env" "$files" config | grep -q 'DEMO_MASTER_ACCOUNT: "true"'
  ok $? "habilita la cuenta master: $files"
done
for files in "$base" "$server" "$reference"; do
  ! compose "$work/test.env" "$files" config | grep -q DEMO_MASTER_ACCOUNT
  ok $? "no habilita cuentas de prueba: $files"
done

# ── Servidor ──
! compose "$work/empty.env" "$server" config -q 2>/dev/null; ok $? "servidor: sin credenciales no arranca"
compose "$work/test.env" "$server" config > "$work/server.yml"
for line in 'SPRINGDOC_API_DOCS_ENABLED: "false"' 'SPRINGDOC_SWAGGER_UI_ENABLED: "false"' \
            'MANAGEMENT_ENDPOINT_HEALTH_SHOW_DETAILS: never'; do
  grep -q "$line" "$work/server.yml"; ok $? "servidor: $line"
  ! compose "$work/test.env" "$demo" config | grep -q "${line%%:*}"; ok $? "demo: sin ${line%%:*}"
done
! grep -qE 'codemon_pass|codemon123' "$work/server.yml"; ok $? "servidor: ninguna credencial por defecto"
for service in api postgres minio minio_setup grafana postgres_exporter; do
  compose "$work/test.env" "$server" config "$service" 2>/dev/null \
    | grep -A2 '^      check_credentials:' | grep -q service_completed_successfully
  ok $? "servidor: $service espera el control de credenciales"
done

guard="$root/infra/check-server-credentials.sh"
good=(DB_PASSWORD=prueba-db MINIO_PASSWORD=prueba-minio GRAFANA_PASSWORD=prueba-grafana)
env "${good[@]}" sh "$guard" >/dev/null 2>&1; ok $? "control: acepta credenciales propias"
for name in DB_PASSWORD MINIO_PASSWORD GRAFANA_PASSWORD; do
  # Los valores de .env.example, los por defecto de los compose y vacío.
  example="$(sed -n "s/^$name=//p" "$root/.env.example")"
  for value in "$example" codemon_pass codemon123 admin ""; do
    [ -f "$guard" ] && ! env "${good[@]}" "$name=$value" sh "$guard" >/dev/null 2>&1
    ok $? "control: rechaza $name por defecto o vacía"
  done
done
exit $fail
