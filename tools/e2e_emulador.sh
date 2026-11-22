#!/usr/bin/env bash
# Teste ponta a ponta do MMRota num emulador Android, usando o app de teste
# (fakeapp/) que imita o cartão de oferta do Uber Driver.
#
# O MMRota não aceita nem recusa nada: ele mostra o card com os números e
# OBSERVA o que o motorista toca no app da plataforma. Este roteiro prova isso.
#
# Uso:
#   ./tools/e2e_emulador.sh
#   SERIAL=emulator-5554 ./tools/e2e_emulador.sh
#
# Pré-requisitos: emulador ligado e APKs compilados:
#   ./gradlew :app:assembleDebug :fakeapp:assembleDebug
set -u

SERIAL="${SERIAL:-emulator-5554}"
ADB_BIN="${ADB_BIN:-${ANDROID_HOME:-$HOME/Android/Sdk}/platform-tools/adb}"
ADB="${ADB_BIN} -s ${SERIAL}"
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
APK_APP="${ROOT}/app/build/outputs/apk/debug/app-debug.apk"
APK_FAKE="${ROOT}/fakeapp/build/outputs/apk/debug/fakeapp-debug.apk"
LOG="${LOG:-/tmp/mmrota_e2e.log}"
PKG_APP="com.mmrota"
PKG_FAKE="com.ubercab.driver.fake"
TAGS="MMRotaAccess:V MMRotaOverlay:V MMRotaProcessor:V MMRotaNotif:V FakeUber:V"

# Botões do cartão do app de teste (1080x1920 @420dpi).
ACCEPT_X=637; ACCEPT_Y=1725
REJECT_X=174; REJECT_Y=1725

fail() { echo "FAIL: $*"; exit 1; }

[ -f "${APK_APP}" ] || fail "APK do MMRota não encontrado (${APK_APP})"
[ -f "${APK_FAKE}" ] || fail "APK de teste não encontrado (${APK_FAKE})"
${ADB} wait-for-device || fail "emulador indisponível"

${ADB} shell wm size 1080x1920 >/dev/null
${ADB} shell wm density 420 >/dev/null

${ADB} shell pm grant "${PKG_APP}" android.permission.POST_NOTIFICATIONS 2>/dev/null
${ADB} shell pm grant "${PKG_FAKE}" android.permission.POST_NOTIFICATIONS 2>/dev/null
${ADB} shell appops set "${PKG_APP}" SYSTEM_ALERT_WINDOW allow
${ADB} shell cmd notification allow_listener \
  "${PKG_APP}/com.mmrota.service.RideNotificationListener"
ID="${PKG_APP}/com.mmrota.service.OfferAccessibilityService"
CURRENT=$(${ADB} shell settings get secure enabled_accessibility_services | tr -d '\r')
case "${CURRENT}" in
  *"${ID}"*) ;;
  "null"|"") ${ADB} shell settings put secure enabled_accessibility_services "${ID}" ;;
  *) ${ADB} shell settings put secure enabled_accessibility_services "${CURRENT}:${ID}" ;;
esac
${ADB} shell settings put secure accessibility_enabled 1

${ADB} install -r -g "${APK_APP}" >/dev/null || fail "instalação do MMRota"
${ADB} install -r -g "${APK_FAKE}" >/dev/null || fail "instalação do app de teste"
sleep 3

start_case() {
  ${ADB} shell am force-stop "${PKG_FAKE}"
  sleep 2            # o cartão precisa ter saído da tela para valer como novo
  ${ADB} logcat -c
  ${ADB} logcat -s ${TAGS} > "${LOG}" 2>&1 &
  LOGCAT_PID=$!
  sleep 1
}

stop_case() { kill "${LOGCAT_PID}" 2>/dev/null; }

# ── 1) Oferta: detectar e mostrar o card ─────────────────────────
start_case
${ADB} shell am start -n "${PKG_FAKE}/.FakeDriverActivity" --es screen offer --ez notify true >/dev/null
sleep 6
stop_case
grep -q "🎯 OFERTA" "${LOG}"      || fail "oferta não detectada (log: ${LOG})"
grep -q "Overlay exibido" "${LOG}" || fail "card não exibido (log: ${LOG})"
grep -q "leitura→card" "${LOG}"    || fail "sem medição de atraso (log: ${LOG})"
echo "OK  detecção + card  $(grep -o 'leitura→card [0-9]* ms' "${LOG}" | head -1)"

# ── 2) Nenhum botão de aceitar/recusar no card do MMRota ─────────
# (o card é só informativo: quem responde é o app da plataforma)
if grep -qE "Resposta (true|false)|Aceite enviado|Recusa enviada" "${LOG}"; then
  fail "o MMRota ainda tentou responder pela plataforma"
fi
echo "OK  card sem botões (só informativo)"

# ── 3) Aceite dado no app da plataforma é observado ──────────────
# Valor/km diferentes por caso: duas ofertas com os MESMOS números em
# sequência seriam (corretamente) tratadas como a mesma oferta.
start_case
${ADB} shell am start -n "${PKG_FAKE}/.FakeDriverActivity" --es screen offer \
  --es valor "18,90" --es km "7,1" >/dev/null
sleep 5
${ADB} shell input tap ${ACCEPT_X} ${ACCEPT_Y}
sleep 3
stop_case
grep -q "AÇÃO: ACEITAR" "${LOG}"     || fail "toque no Aceitar não chegou ao app de teste"
grep -qi "ACEITAR" "${LOG}"          || fail "clique de aceite não observado"
grep -q "ACEITA (observado" "${LOG}" || fail "aceite não registrado no banco (log: ${LOG})"
echo "OK  aceite observado"

# ── 4) Recusa dada no app da plataforma é observada ──────────────
start_case
${ADB} shell am start -n "${PKG_FAKE}/.FakeDriverActivity" --es screen offer \
  --es valor "22,30" --es km "9,4" >/dev/null
sleep 5
${ADB} shell input tap ${REJECT_X} ${REJECT_Y}
sleep 3
stop_case
grep -q "AÇÃO: RECUSAR" "${LOG}"       || fail "toque no Recusar não chegou ao app de teste"
grep -q "RECUSADA (observado" "${LOG}" || fail "recusa não registrada no banco (log: ${LOG})"
echo "OK  recusa observada"

# ── 5) Viagem em andamento não pode virar oferta ─────────────────
start_case
${ADB} shell am start -n "${PKG_FAKE}/.FakeDriverActivity" --es screen trip >/dev/null
sleep 8
stop_case
if grep -qE "Overlay exibido" "${LOG}"; then
  fail "tela de viagem virou oferta (falso positivo)"
fi
echo "OK  sem falso positivo da viagem"

# ── 6) A viagem anterior não pode "aceitar" a próxima oferta ─────
# A tela de viagem é vista a cada varredura; se ela deixasse uma aceite
# guardado, a oferta seguinte nasceria decidida sem o motorista tocar.
start_case
${ADB} shell am start -n "${PKG_FAKE}/.FakeDriverActivity" --es screen offer \
  --es valor "27,40" --es km "8,8" >/dev/null
sleep 7
stop_case
grep -q "🎯 OFERTA" "${LOG}" || fail "oferta após viagem não detectada (log: ${LOG})"
OUTCOME=$(${ADB} shell "run-as ${PKG_APP} sqlite3 databases/mmrota_db \
  \"select outcome from ride_offers where estimatedEarnings = 27.4 order by timestamp desc limit 1;\"" | tr -d '\r')
[ "${OUTCOME}" = "pendente" ] || fail "oferta nasceu decidida (${OUTCOME}) sem o motorista responder"
echo "OK  oferta após viagem continua pendente"

echo "PASS (log completo: ${LOG})"
