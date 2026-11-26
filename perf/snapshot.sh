#!/usr/bin/env bash
# Uso: perf/snapshot.sh <nombre>  -> perf/snapshots/<nombre>.dump (pg_dump -Fc). Con la API detenida.
# Por defecto usa el servicio `db` de docker compose; PG_CONTAINER=<contenedor> usa `docker exec` en su lugar.
set -euo pipefail
name=${1:?uso: snapshot.sh <nombre>}
cd "$(dirname "$0")/.."
DB=${PG_DB:-fooda}; USER_=${PG_USER:-fooda}
if [ -n "${PG_CONTAINER:-}" ]; then run() { docker exec -i "$PG_CONTAINER" "$@"; }; else run() { docker compose exec -T db "$@"; }; fi
mkdir -p perf/snapshots
run pg_dump -U "$USER_" -Fc "$DB" > "perf/snapshots/$name.dump"
ls -lh "perf/snapshots/$name.dump"
