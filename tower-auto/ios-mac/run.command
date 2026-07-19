#!/bin/bash
#
# 시험의 탑 자동진행 - 매일 실행용. Finder 에서 더블클릭하세요.
#
#   1) 아이폰에 WebDriverAgent 를 켜고
#   2) 맥 <-> 아이폰 연결(포트 8100)을 열고
#   3) 자동진행 프로그램을 실행합니다.
#
# 처음이라면 먼저 setup_mac.command 를 한 번 실행해야 합니다.

set -u
cd "$(dirname "$0")"
SCRIPT_DIR="$(pwd)"
CONF="$HOME/.tower-auto/config.env"
LOG="$HOME/.tower-auto/wda.log"

b()   { printf "\n\033[1;36m%s\033[0m\n" "$*"; }
ok()  { printf "  \033[1;32m✔\033[0m %s\n" "$*"; }
warn(){ printf "  \033[1;33m!\033[0m %s\n" "$*"; }
die() { printf "\n  \033[1;31m[오류] %s\033[0m\n" "$*"; read -r -p "엔터를 누르면 창이 닫힙니다..." _; exit 1; }

[ -f "$CONF" ] || die "설정이 없습니다. 먼저 setup_mac.command 를 더블클릭해 세팅하세요."
# shellcheck disable=SC1090
source "$CONF"

WDA_PID=""
IPROXY_PID=""
cleanup() {
  b "정리 중..."
  [ -n "$IPROXY_PID" ] && kill "$IPROXY_PID" 2>/dev/null
  [ -n "$WDA_PID" ] && kill "$WDA_PID" 2>/dev/null
  ok "종료되었습니다. 창을 닫아도 됩니다."
}
trap cleanup EXIT INT TERM

b "═══ 시험의 탑 자동진행 시작 ═══"

# ── 아이폰 연결 확인 (iOS 17+ 는 xcrun 우선) ───────────────
detect_udid() {
  local u
  u="$(xcrun xctrace list devices 2>/dev/null | sed '/== Simulators ==/q' \
       | grep -Eo '\(([0-9A-Fa-f]{8}-[0-9A-Fa-f]{16}|[0-9A-Fa-f]{40})\)' \
       | tr -d '()' | head -n1)"
  [ -z "$u" ] && u="$(idevice_id -l 2>/dev/null | head -n1)"
  printf '%s' "$u"
}
UDID_NOW="$(detect_udid)"
[ -n "$UDID_NOW" ] || die "아이폰이 연결돼 있지 않습니다. USB로 연결(잠금 해제) 후 다시 실행하세요."
ok "아이폰 연결 확인"

# ── WebDriverAgent 기동 (백그라운드) ───────────────────────
b "아이폰에서 WebDriverAgent 켜는 중..."
: > "$LOG"
# 서명은 Xcode(GUI)에서 프로젝트에 저장된 설정을 그대로 사용한다.
# (DEVELOPMENT_TEAM/PRODUCT_BUNDLE_IDENTIFIER 를 강제 지정하지 않음)
xcodebuild \
  -project "$WDA_PROJ" \
  -scheme WebDriverAgentRunner \
  -destination "id=$UDID_NOW" \
  -allowProvisioningUpdates \
  test >>"$LOG" 2>&1 &
WDA_PID=$!

# ── 포트포워딩 (localhost:8100 -> 아이폰) ──────────────────
# iOS 17+ 에서 안정적인 pymobiledevice3 우선, 없으면 iproxy 폴백.
if python3 -c "import pymobiledevice3" >/dev/null 2>&1; then
  python3 -m pymobiledevice3 usbmux forward 8100 8100 >/dev/null 2>&1 &
else
  iproxy 8100 8100 >/dev/null 2>&1 &
fi
IPROXY_PID=$!

# ── WDA 준비될 때까지 대기 ─────────────────────────────────
echo "  연결을 기다리는 중 (최대 90초)..."
READY=""
for i in $(seq 1 90); do
  if curl -s --max-time 2 http://localhost:8100/status 2>/dev/null | grep -q '"state"'; then
    READY=1; break
  fi
  # WDA 프로세스가 죽었으면 조기 종료
  if ! kill -0 "$WDA_PID" 2>/dev/null; then
    warn "WebDriverAgent 가 예기치 않게 종료됨. 최근 로그:"
    tail -n 25 "$LOG"
    die "WDA 실행 실패. 아이폰에서 '설정 > 일반 > VPN 및 기기 관리' 에서 앱을 신뢰했는지 확인하세요."
  fi
  sleep 1
done
[ -n "$READY" ] || { tail -n 25 "$LOG"; die "연결 시간 초과. setup_mac.command 를 다시 실행해보세요."; }
ok "WebDriverAgent 연결됨 (http://localhost:8100)"

# ── 자동진행 실행 ──────────────────────────────────────────
b "자동진행 실행! (게임을 '시험의 탑' 화면에 두세요)"
echo "  멈추려면 이 창에서 Control+C 를 누르거나 창을 닫으세요."
echo ""
python3 "$SCRIPT_DIR/autotouch.py" "$@"
