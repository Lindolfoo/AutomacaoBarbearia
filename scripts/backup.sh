#!/usr/bin/env bash
# Backup diário do banco, guardado por 7 dias fora do servidor.
# Cron: 0 3 * * * /opt/barbearia/scripts/backup.sh >> /opt/barbearia/backups/backup.log 2>&1
set -euo pipefail
cd "$(dirname "$0")/.."

destino=$(sed -n 's/^BACKUP_DESTINO=\([^ #]*\).*/\1/p' .env)
if [[ -z "$destino" ]]; then
    echo "$(date -Is) BACKUP_DESTINO não configurado no .env" >&2
    exit 1
fi

umask 077
mkdir -p backups
arquivo="backups/barbearia-$(date +%F-%H%M).dump"
# Só vira .dump se terminar bem: um backup pela metade não pode parecer válido.
docker compose -f docker-compose.prod.yml exec -T postgres pg_dump -U barbearia -Fc barbearia > "$arquivo.parcial"
mv "$arquivo.parcial" "$arquivo"

rclone copy "$arquivo" "$destino"
rclone delete --min-age 7d --include 'barbearia-*.dump' "$destino"
find backups -name 'barbearia-*.dump*' -mtime +2 -delete
find backups -name 'antes-de-restaurar-*.dump' -mtime +7 -delete
echo "$(date -Is) backup enviado: $arquivo"
