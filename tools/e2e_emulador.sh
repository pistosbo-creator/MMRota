#!/usr/bin/env bash
# Teste ponta a ponta do MMRota num emulador Android, usando o app de teste
# (fakeapp/) que imita o cartão de oferta do Uber Driver.
#
# Uso:
#   ./tools/e2e_emulador.sh                # roda tudo
#   SERIAL=emulator-5554 ./tools/e2e_emulador.sh
#
# Pré-requisitos: emulador ligado (adb devices), APKs já compilados:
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
TAGS="MMRotaAccess:V MMRotaAction:V MMRotaOverlay:V MMRotaProcessor:V MMRotaNotif:V FakeUber:V"

fail() { echo "FAIL: $*"; exit 1; }

[ -f "${APK_APP}" ] || fail "APK do MMRota não encontrado (${APK_APP})"
[ -f "${APK_FAKE}" ] || fail "APK de teste não encontrado (${APK_FAKE})"

${ADB} wait-for-device || fail "emulador indisponível"

# Tela no tamanho de um celular comum (o AVD costuma subir 320x640).
${ADB} shell wm size 1080x1920 >/dev/null
${ADB} shell wm density 420 >/dev/null

${ADB} install -r -g "${APK_APP}" >/dev/null || fail "instalação do MMRota"
${ADB} install -r -g "${APK_FAKE}" >/dev/null || fail "instalação do app de teste"

${ADB} shell pm grant "${PKG_APP}" android.permission.POST_NOTIFICATIONS
${ADB} shell pm grant "${PKG_FAKE}" android.permission.POST_NOTIFICATIONS
${ADB} shell appops set "${PKG_APP}" SYSTEM_ALERT_WINDOW allow
${ADB} shell cmd notification allow_listener \
  "${PKG_APP}/com.mmrota.service.RideNotificationListener"
CURRENT=$(${ADB} shell settings get secure enabled_accessibility_services | tr -d '\r')
ID="${PKG_APP}/com.mmrota.service.OfferAccessibilityService"
case "${CURRENT}" in
  *"${ID}"*) ;;
  "null"|"") ${ADB} shell settings put secure enabled_accessibility_services "${ID}" ;;
  *) ${ADB} shell settings put secure enabled_accessibility_services "${CURRENT}:${ID}" ;;
esac
${ADB} shell settings put secure accessibility_enabled 1
sleep 2

start_case() {
  ${ADB} shell am force-stop "${PKG_FAKE}"
  sleep 1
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
grep -q "🎯 OFERTA" "${LOG}"   || fail "oferta não detectada (log: ${LOG})"
grep -q "showOverlay" "${LOG}" || fail "card não exibido (log: ${LOG})"
echo "OK  detecção + card"

# ── 2) Recusar: o X sem texto precisa ser acertado ───────────────
start_case
${ADB} shell am start -n "${PKG_FAKE}/.FakeDriverActivity" --es screen offer >/dev/null
sleep 5
# Botão "Recusar" do card do MMRota (topo da tela).
${ADB} shell input tap 290 537
sleep 3
stop_case
grep -q "AÇÃO: RECUSAR" "${LOG}" || fail "recusar não chegou ao app de teste (log: ${LOG})"
echo "OK  recusar"

# ── 3) Viagem em andamento: não pode virar oferta ────────────────
sleep 13   # sai da janela de deduplicação
start_case
${ADB} shell am start -n "${PKG_FAKE}/.FakeDriverActivity" --es screen trip >/dev/null
sleep 8
stop_case
if grep -qE "🎯 OFERTA|showOverlay" "${LOG}"; then
  fail "tela de viagem virou oferta (falso positivo)"
fi
grep -q "viagem em andamento" "${LOG}" || echo "AVISO: veto não registrado no log"
echo "OK  sem falso positivo da viagem"

echo "PASS (log completo: ${LOG})"
