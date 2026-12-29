#!/usr/bin/env bash
# ═══════════════════════════════════════════════════════════════════
# Levanta el stack completo de Codemon para evaluación / demo local.
#
# Requisitos:
#   - Docker Desktop instalado y corriendo.
#   - (Opcional) Un archivo .env con credenciales propias. Si no existe,
#     el script lo genera automáticamente desde .env.example con valores
#     de demo que funcionan sin configuración adicional.
#
# Uso:
#   ./start-demo.sh
#
# Eso es todo. El script genera el .env si falta, construye y levanta
# api · front · postgres · redis · minio · correo de prueba · monitoreo.
# ═══════════════════════════════════════════════════════════════════
set -euo pipefail

cd "$(dirname "$0")"

# ── 1. Asegurar que exista el .env ──
if [[ ! -f .env ]]; then
  if [[ -f .env.example ]]; then
    cp .env.example .env
    echo "▶ .env creado automáticamente desde .env.example con los valores por defecto."
    echo "  (login con Google y Mercado Pago son opcionales: la app funciona sin ellos)"
  else
    echo "✖ No se encontró el archivo .env ni .env.example en $(pwd)"
    echo "  Volvé a clonar el repositorio: el archivo .env.example viene incluido."
    exit 1
  fi
fi

# Clave propia para firmar las sesiones: cada instalación genera la suya. El servidor no
# arranca sin ella, ni con una corta o de ejemplo (un .env anterior puede tenerla).
current="$(sed -n 's/^JWT_SECRET=//p' .env | tail -n1 | tr -d "\r\"' ")"
case "$current" in
  dev_secret_cambiar_en_prod_min32chars | CHANGE_ME_RANDOM_SECRET_MIN_32_CHARS | TODO_cambiar_por_secreto_aleatorio_min32chars)
    current="" ;;
esac
if [[ ${#current} -lt 32 ]]; then
  secret="$(LC_ALL=C tr -dc 'a-f0-9' < /dev/urandom | head -c 64 || true)"
  if grep -q '^JWT_SECRET=' .env; then
    sed -i.bak "s/^JWT_SECRET=.*/JWT_SECRET=${secret}/" .env && rm -f .env.bak
  else
    printf '\nJWT_SECRET=%s\n' "$secret" >> .env
  fi
  echo "▶ Se generó una clave de sesiones propia en el .env."
fi

# ── 2. Verificar que Docker esté corriendo ──
if ! docker info >/dev/null 2>&1; then
  echo "✖ Docker no está corriendo. Abrí Docker Desktop y reintentá."
  exit 1
fi

COMPOSE=(docker compose -f docker-compose.yml -f docker-compose.demo.yml --env-file .env)

echo "▶ Construyendo y levantando el stack..."
"${COMPOSE[@]}" up -d --build

echo
echo "✔ Contenedores iniciados."
echo
echo "  ⚠  PRIMERA CORRIDA: la API descarga las imágenes de las cartas (~292 archivos)"
echo "     y las sube a MinIO local. Tarda uno o más minutos, según la conexión."
echo "     Las corridas siguientes ya las tienen guardadas."
echo
echo "  Podés ver el progreso con:"
echo "    docker compose -f docker-compose.yml -f docker-compose.demo.yml logs -f api"
echo "  La app está lista cuando aparezca: 'X cards loaded successfully'"
echo
echo "  App:        http://localhost:8088"
echo "  Correo:     http://localhost:8025  (acá llegan los códigos de acceso)"
echo "  Swagger:    http://localhost:8088/swagger-ui.html"
echo "  Grafana:    http://localhost:3000  (admin / admin)"
echo "  Prometheus: http://localhost:9090"
echo
echo "  Para entrar: usuario master, clave master1234, y el código que llega al correo."
echo "  También podés registrarte: el mail de verificación llega al mismo buzón."
echo
echo "  Estado:  docker compose -f docker-compose.yml -f docker-compose.demo.yml ps"
echo "  Parar:   docker compose -f docker-compose.yml -f docker-compose.demo.yml down"
