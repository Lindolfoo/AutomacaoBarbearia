#!/usr/bin/env bash
# Restaura um backup, SUBSTITUINDO o banco atual. Uso: scripts/restaurar.sh backups/barbearia-2026-12-10-0300.dump
set -euo pipefail
arquivo=$(realpath "${1:?informe o arquivo .dump}")
cd "$(dirname "$0")/.."
read -r -p "Isto apaga os dados atuais e restaura $arquivo. Digite RESTAURAR para continuar: " resposta
[[ "$resposta" == "RESTAURAR" ]] || { echo "Cancelado."; exit 1; }
compose="docker compose -f docker-compose.prod.yml"
umask 077
mkdir -p backups
# Lê o backup inteiro antes de mexer em qualquer coisa: um arquivo corrompido para aqui.
sql=$(mktemp)
trap 'rm -f "$sql"' EXIT
{
    # Esvazia o banco: o pg_restore --clean não apagaria tabelas criadas depois do backup.
    echo "DROP SCHEMA public CASCADE; CREATE SCHEMA public AUTHORIZATION pg_database_owner; GRANT USAGE ON SCHEMA public TO PUBLIC;"
    $compose exec -T postgres pg_restore -f - < "$arquivo"
} > "$sql"
# A aplicação volta mesmo se a restauração falhar; nesse caso o banco continua como estava.
trap 'rm -f "$sql"; $compose start app' EXIT
$compose stop app
seguranca="backups/antes-de-restaurar-$(date +%F-%H%M%S).dump"
$compose exec -T postgres pg_dump -U barbearia -Fc barbearia > "$seguranca"
echo "Cópia do estado atual: $seguranca"
$compose exec -T postgres psql -q -U barbearia -d barbearia -v ON_ERROR_STOP=1 --single-transaction < "$sql" > /dev/null
echo "Restaurado."
