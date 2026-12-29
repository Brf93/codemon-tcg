#!/bin/sh
# El compose de servidor no arranca con credenciales vacías ni con las de ejemplo del
# repositorio. Lo corre el servicio check_credentials antes que la base, MinIO y Grafana.
fail=0
for name in DB_PASSWORD MINIO_PASSWORD GRAFANA_PASSWORD; do
  eval "value=\${$name:-}"
  case "$value" in
    '' | codemon_pass | codemon123 | admin)
      echo "$name está vacía o es un valor de ejemplo del repositorio: definí una propia en .env.server." >&2
      fail=1 ;;
  esac
done
exit $fail
