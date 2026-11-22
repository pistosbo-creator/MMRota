#!/usr/bin/env bash
# Monitor ao vivo do MMRota em um celular conectado por USB.
#
# Lê o log de diagnóstico do app (files/mmrota_diagnostic.log) e imprime só as
# linhas novas, com um resumo do que está acontecendo: app em foco, OCR, ofertas
# lidas e decisões observadas. Funciona sem root, exige apenas o APK de debug.
#
# Uso:
#   SERIAL=RQCX505C1TD ./tools/monitor_celular.sh
#   SERIAL=RQCX505C1TD ./tools/monitor_celular.sh --resumo   (só o painel de 30 s)

set -uo pipefail

SERIAL=${SERIAL:-$(adb devices | awk 'NR>1 && $2=="device" && $1 !~ /^emulator/ {print $1; exit}')}
INTERVAL=${INTERVAL:-2}
MODE=${1:-}

if [ -z "${SERIAL}" ]; then
  echo "Nenhum celular conectado. Ligue o USB e autorize a depuração." >&2
  exit 1
fi

STATE=$(mktemp)
OUT=$(mktemp)
trap 'rm -f "$STATE" "$OUT"' EXIT
: > "$STATE"

echo "Monitorando ${SERIAL} — Ctrl+C para parar"
echo "Dica: abra o app da plataforma e deixe uma oferta aparecer."
echo

fetch() {
  adb -s "$SERIAL" exec-out run-as com.mmrota cat files/mmrota_diagnostic.log 2>/dev/null
}

# Painel: últimas 60 linhas com os eventos que importam.
panel() {
  fetch | tail -80 \
    | grep -aE "scan foco|OCR|oferta|Oferta|decid|Decis|OVERLAY|Card|card|Falha|falhou|Erro|erro" \
    | tail -12 | cut -c1-165
}

if [ "$MODE" = "--resumo" ]; then
  panel
  exit 0
fi

while true; do
  fetch > "$OUT"
  total=$(wc -l < "$OUT" | tr -d ' ')
  seen=$(cat "$STATE")
  if [ "${total:-0}" -gt "${seen:-0}" ]; then
    tail -n "+$((seen + 1))" "$OUT" | grep -a "MMRota" | cut -c1-165
    echo "$total" > "$STATE"
  fi
  sleep "$INTERVAL"
done
