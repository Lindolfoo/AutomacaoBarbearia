#!/usr/bin/env bash
# Restaura um backup, SUBSTITUINDO o banco atual. Uso: scripts/restaurar.sh backups/barbearia-2026-12-10-0300.dump
set -euo pipefail
arquivo=$(realpath "${1:?informe o arquivo .dump}")
cd "$(dirname "$0")/.."
read -r -p "Isto apaga os dados atuais e restaura $arquivo. Digite RESTAURAR para continuar: " resposta
[[ "$resposta" == "RESTAURAR" ]] || { echo "Cancelado."; exit 1; }
compose="docker compose -f docker-compose.prod.yml"
$compose stop app
$compose exec -T postgres pg_restore -U barbearia -d barbearia --clean --if-exists --single-transaction < "$arquivo"
$compose start app
echo "Restaurado."
