#!/bin/sh
set -eu

ENV_FILE="/app/.env"

if [ -f "$ENV_FILE" ]; then
    set -a
    . "$ENV_FILE"
    set +a
else
    echo "Utilizando configuracoes do ambiente."
fi

echo "Iniciando MeuFinanceiro API..."

exec java \
    -XX:MaxRAMPercentage=70.0 \
    -XX:+UseG1GC \
    ${JAVA_OPTS:-} \
#    -Dserver.port=8082 \
    -jar /app/app.jar