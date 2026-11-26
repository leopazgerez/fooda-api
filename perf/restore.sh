#!/usr/bin/env bash
# Uso: perf/restore.sh <nombre>  -> recrea la base desde perf/snapshots/<nombre>.dump. Con la API detenida.
# Por defecto usa el servicio `db` de docker compose; PG_CONTAINER=<contenedor> usa `docker exec` en su lugar.
set -euo pipefail
name=${1:?uso: restore.sh <nombre>}
cd "$(dirname "$0")/.."
DB=${PG_DB:-fooda}; USER_=${PG_USER:-fooda}
[ -f "perf/snapshots/$name.dump" ] || { echo "no existe perf/snapshots/$name.dump" >&2; exit 1; }
if [ -n "${PG_CONTAINER:-}" ]; then run() { docker exec -i "$PG_CONTAINER" "$@"; }; else run() { docker compose exec -T db "$@"; }; fi
run psql -U "$USER_" -d postgres -v ON_ERROR_STOP=1 -c "DROP DATABASE IF EXISTS \"$DB\" WITH (FORCE)" -c "CREATE DATABASE \"$DB\" OWNER \"$USER_\""
run pg_restore -U "$USER_" -d "$DB" --no-owner < "perf/snapshots/$name.dump"
echo "restaurada $DB desde $name"
