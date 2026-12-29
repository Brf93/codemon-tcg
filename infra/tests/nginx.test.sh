#!/usr/bin/env bash
# Comportamiento de las configuraciones de Nginx: qué deja pasar /minio/, cabeceras de
# seguridad y rutas cerradas. Usa un contenedor descartable de nginx:1.27-alpine (ya
# descargado), sin red ni puertos publicados; la API y MinIO se simulan adentro.
#   bash infra/tests/nginx.test.sh
set -euo pipefail
root="$(cd "$(dirname "$0")/../.." && pwd)"
work="$(mktemp -d "${TMPDIR:-/tmp}/codemon-nginx.XXXXXX")"
trap 'rm -rf "$work"' EXIT
openssl req -x509 -newkey rsa:2048 -nodes -days 1 -subj /CN=localhost \
  -keyout "$work/privkey.pem" -out "$work/fullchain.pem" 2>/dev/null
chmod 644 "$work"/*.pem

# La API simulada manda las cabeceras que agrega Spring Security.
cat > "$work/stub.conf" <<'STUB'
server {
    listen 8080;
    add_header X-Frame-Options DENY;
    add_header X-Content-Type-Options nosniff;
    location / { return 200 "api $request_uri\n"; }
}
server {
    listen 9000;
    location / { return 200 "minio $request_method $request_uri auth=$http_authorization\n"; }
}
STUB

cat > "$work/check.sh" <<'CHECK'
set -u
conf=$1
cp /work/stub.conf /etc/nginx/conf.d/zz-stub.conf
cp "/fe/$conf" /etc/nginx/conf.d/default.conf
mkdir -p /etc/nginx/certs && cp /work/*.pem /etc/nginx/certs/
for f in a.js a.png; do echo x > /usr/share/nginx/html/$f; done
nginx -t 2>&1 || exit 1
nginx || exit 1
base=http://127.0.0.1
[ "$conf" = nginx.prod.conf ] && base=https://127.0.0.1
fail=0
req() { curl -sk --path-as-is -o /tmp/body -D /tmp/head -w '%{http_code}' "$@"; }
ok() { if [ "$1" = 0 ]; then echo "ok   $2"; else echo "FAIL $2"; fail=1; fi; }
status() { # $1 = esperado (regex), resto = pedido
  want=$1; shift; got=$(req "$@")
  echo "$got" | grep -qxE "$want"; ok $? "$* -> $got"
}
reaches_minio() { grep -q '^minio ' /tmp/body; }

img=/minio/codemon-cards/xy1/small/xy1-1.png
status 200 "$base$img"
grep -qx 'minio GET /codemon-cards/xy1/small/xy1-1.png auth=' /tmp/body; ok $? "la imagen llega a MinIO"
grep -qi '^cache-control: .*max-age=31536000' /tmp/head; ok $? "la imagen se cachea"
status 200 -I "$base$img"
status 200 -H 'Authorization: AWS4-HMAC-SHA256 x' "$base$img?list-type=2"
grep -qx 'minio GET /codemon-cards/xy1/small/xy1-1.png auth=' /tmp/body; ok $? "sin parámetros ni credenciales hacia MinIO"

for method in PUT POST DELETE PATCH OPTIONS; do
  status 403 -X $method "$base$img"
  ! reaches_minio; ok $? "$method no llega a MinIO"
done
for path in /minio/ /minio/codemon-cards /minio/codemon-cards/ '/minio/codemon-cards/?list-type=2' \
            /minio/codemon-cards/xy1/ /minio/otro-bucket/a.png /minio/minio/health/live \
            /minio/minio/admin/v3/info /minio/codemon-cards/../otro-bucket/a.png \
            /minio/codemon-cards/%2e%2e/otro-bucket/a.png; do
  got=$(req "$base$path"); ! reaches_minio; ok $? "$path no llega a MinIO ($got)"
done

headers() { # $1 = ruta
  req "$base$1" >/dev/null
  for h in 'x-content-type-options: nosniff' 'x-frame-options: SAMEORIGIN' \
           'referrer-policy: strict-origin-when-cross-origin'; do
    name=${h%%:*}
    [ "$(grep -ci "^$name:" /tmp/head)" = 1 ] && grep -qi "^$h" /tmp/head
    ok $? "$1 manda una sola $name"
  done
}
for path in / /index.html /lobby /a.js "$img" /api/cards /actuator/health /actuator/prometheus /minio/x; do
  headers "$path"
done
[ "$conf" = nginx.server.conf ] || [ "$conf" = nginx.prod.conf ] && headers /a.png

if [ "$conf" = nginx.prod.conf ]; then
  # Configuración solo de servidor: la documentación de la API no se publica.
  for path in /swagger-ui.html /swagger-ui/index.html /swagger-ui/swagger-ui-bundle.js \
              /v3/api-docs /v3/api-docs/swagger-config; do
    status 404 "$base$path"
  done
  req "$base/" >/dev/null; grep -qi '^strict-transport-security:' /tmp/head; ok $? "/ mantiene HSTS"
else
  status 200 "$base/swagger-ui.html"
  status 200 "$base/v3/api-docs"
fi
exit $fail
CHECK

fail=0
for conf in nginx.conf nginx.server.conf nginx.prod.conf; do
  echo "== $conf"
  docker run --rm --pull=never --network none \
    --add-host api:127.0.0.1 --add-host minio:127.0.0.1 --add-host host.docker.internal:127.0.0.1 \
    -v "$root/FE:/fe:ro" -v "$work:/work:ro" \
    nginx:1.27-alpine sh /work/check.sh "$conf" || fail=1
done
exit $fail
