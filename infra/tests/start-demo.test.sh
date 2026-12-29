#!/usr/bin/env bash
# start-demo.sh tiene que dejar siempre una clave de sesiones que el servidor acepte.
# No usa Docker: pone un `docker` falso en el PATH y corre el script en una copia.
#   bash infra/tests/start-demo.test.sh
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
work="$(mktemp -d "${TMPDIR:-/tmp}/codemon-start-demo.XXXXXX")"
trap 'rm -rf "$work"' EXIT
mkdir "$work/bin"
printf '#!/bin/sh\nexit 0\n' > "$work/bin/docker"
chmod +x "$work/bin/docker"
fail=0

run() { # $1 = contenido inicial del .env ("-" = sin .env)
  rm -rf "$work/repo"; mkdir "$work/repo"
  cp "$root/start-demo.sh" "$root/.env.example" "$work/repo/"
  [[ "$1" == "-" ]] || printf '%b' "$1" > "$work/repo/.env"
  PATH="$work/bin:$PATH" bash "$work/repo/start-demo.sh" > /dev/null
}
secret() { grep '^JWT_SECRET=' "$work/repo/.env" | tail -n1 | cut -d= -f2-; }
check() { if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; fail=1; fi; }
generated='[[ "$(secret)" =~ ^[a-f0-9]{64}$ ]]'

run -
check "máquina nueva: genera una clave" "$generated"

run 'DB_NAME=x\nJWT_SECRET=dev_secret_cambiar_en_prod_min32chars\n'
check ".env viejo con la clave de ejemplo: la reemplaza" "$generated"
check ".env viejo: conserva lo demás" 'grep -qx "DB_NAME=x" "$work/repo/.env"'

run 'JWT_SECRET=CHANGE_ME_RANDOM_SECRET_MIN_32_CHARS\r\n'
check "otro valor de ejemplo, con fin de línea de Windows: lo reemplaza" "$generated"

run 'JWT_SECRET="corta"\n'
check "clave corta: la reemplaza" "$generated"

run 'DB_NAME=x'
check ".env sin la línea y sin salto final: la agrega" "$generated"
check ".env sin salto final: no pega las líneas" 'grep -qx "DB_NAME=x" "$work/repo/.env"'

own=una_clave_propia_bien_larga_de_mas_de_32_caracteres
run "JWT_SECRET=$own\n"
check "clave propia: no la toca" '[[ "$(secret)" == "$own" ]]'

exit $fail
