#!/bin/bash
#
# 시험의 탑 자동진행 - 아이폰(맥) 1회용 자동 세팅 스크립트.
# Finder 에서 이 파일을 더블클릭하면 실행됩니다.
#
# 하는 일:
#   1) Homebrew / 필요한 도구 설치
#   2) 파이썬 라이브러리 설치
#   3) 아이폰 감지 + Apple 개발팀(Team ID) 감지
#   4) WebDriverAgent 내려받아 아이폰에 빌드·설치 (서명 자동)
#   5) 설정을 ~/.tower-auto/config.env 에 저장 (다음부터 run.command 만 쓰면 됨)
#
# ※ 이 스크립트 전에 사용자가 딱 두 가지만 미리 해두세요(자동화 불가, README 참고):
#    - Xcode > Settings > Accounts 에 Apple ID 로그인
#    - 아이폰: 설정 > 개인정보보호 및 보안 > 개발자 모드 켜기 (+ 재시동)

set -u
cd "$(dirname "$0")"
SCRIPT_DIR="$(pwd)"
CONF_DIR="$HOME/.tower-auto"
CONF="$CONF_DIR/config.env"
WDA_DIR="$CONF_DIR/WebDriverAgent"
mkdir -p "$CONF_DIR"

# ── 예쁜 출력 ──────────────────────────────────────────────
b() { printf "\n\033[1;36m%s\033[0m\n" "$*"; }
ok() { printf "  \033[1;32m✔\033[0m %s\n" "$*"; }
warn() { printf "  \033[1;33m!\033[0m %s\n" "$*"; }
die() { printf "\n  \033[1;31m[오류] %s\033[0m\n\n스크립트를 종료합니다. 위 메시지를 저에게 알려주시면 도와드릴게요.\n" "$*"; read -r -p "엔터를 누르면 창이 닫힙니다..." _; exit 1; }

b "═══ 시험의 탑 자동진행 · 아이폰 세팅 시작 ═══"

# ── 0. macOS/Xcode 확인 ────────────────────────────────────
b "[1/6] Xcode 확인"
if ! xcode-select -p >/dev/null 2>&1; then
  die "Xcode 명령줄 도구가 없습니다. 터미널에서  xcode-select --install  실행 후 다시 시도하세요."
fi
sudo xcodebuild -runFirstLaunch >/dev/null 2>&1 || true
sudo xcodebuild -license accept   >/dev/null 2>&1 || true
ok "Xcode 확인됨"

# ── 1. Homebrew ────────────────────────────────────────────
b "[2/6] Homebrew(맥용 설치 도구) 확인"
if ! command -v brew >/dev/null 2>&1; then
  warn "Homebrew 가 없어 설치합니다 (몇 분 걸릴 수 있어요, 암호를 물어볼 수 있습니다)"
  /bin/bash -c "$(curl -fsSL https://raw.githubusercontent.com/Homebrew/install/HEAD/install.sh)" || die "Homebrew 설치 실패"
  # 애플실리콘/인텔 경로 모두 시도
  eval "$(/opt/homebrew/bin/brew shellenv 2>/dev/null)" || true
  eval "$(/usr/local/bin/brew shellenv 2>/dev/null)" || true
fi
command -v brew >/dev/null 2>&1 || die "Homebrew 를 찾을 수 없습니다. 맥을 재시작 후 다시 시도하세요."
ok "Homebrew 준비됨"

# ── 2. libimobiledevice (idevice_id, iproxy) ───────────────
b "[3/6] 기기 연결 도구 설치 (libimobiledevice)"
brew list libimobiledevice >/dev/null 2>&1 || brew install libimobiledevice || die "libimobiledevice 설치 실패"
# iproxy 는 최신 brew 에서 libusbmuxd 에 포함
command -v iproxy >/dev/null 2>&1 || brew install libusbmuxd >/dev/null 2>&1 || true
ok "설치됨"

# ── 3. 파이썬 라이브러리 ───────────────────────────────────
b "[4/6] 파이썬 라이브러리 설치 (opencv, facebook-wda 등)"
PY=python3
command -v $PY >/dev/null 2>&1 || die "python3 가 없습니다. https://www.python.org 에서 설치 후 다시 시도하세요."
$PY -m pip install --user -q -r "$SCRIPT_DIR/requirements.txt" || $PY -m pip install --user --break-system-packages -q -r "$SCRIPT_DIR/requirements.txt" || die "파이썬 라이브러리 설치 실패"
ok "파이썬 라이브러리 준비됨"

# ── 4. 아이폰 감지 ─────────────────────────────────────────
# iOS 17+ 는 구버전 libimobiledevice 가 인식 못 하므로 애플 자체 도구(xcrun)를 우선 사용.
detect_udid() {
  local u
  # 1) Xcode 스택 (iOS 17/18 확실)
  u="$(xcrun xctrace list devices 2>/dev/null | sed '/== Simulators ==/q' \
       | grep -Eo '\(([0-9A-Fa-f]{8}-[0-9A-Fa-f]{16}|[0-9A-Fa-f]{40})\)' \
       | tr -d '()' | head -n1)"
  # 2) 폴백: libimobiledevice
  [ -z "$u" ] && u="$(idevice_id -l 2>/dev/null | head -n1)"
  printf '%s' "$u"
}
detect_name() {
  xcrun xctrace list devices 2>/dev/null | sed '/== Simulators ==/q' \
    | grep -E '\(([0-9A-Fa-f]{8}-[0-9A-Fa-f]{16}|[0-9A-Fa-f]{40})\)' \
    | head -n1 | sed -E 's/ \([^()]*\) \([^()]*\)[[:space:]]*$//' | sed -E 's/^[[:space:]]+//'
}

b "[5/6] 아이폰 연결 확인"
echo "  아이폰을 USB로 맥에 연결하고, 아이폰 화면의 '이 컴퓨터를 신뢰' 를 눌러주세요."
echo "  (아이폰 잠금은 풀어두세요)"
UDID=""
for i in $(seq 1 30); do
  UDID="$(detect_udid)"
  [ -n "$UDID" ] && break
  sleep 1
done
[ -n "$UDID" ] || die "아이폰을 못 찾았습니다.
  - USB 케이블이 '데이터 전송용'인지, 아이폰 잠금이 풀렸는지, '이 컴퓨터를 신뢰'를 눌렀는지 확인하세요.
  - 터미널에서  xcrun xctrace list devices  를 쳐서 아이폰이 보이는지 확인해보세요."
DEVNAME="$(detect_name)"; [ -n "$DEVNAME" ] || DEVNAME="아이폰"
ok "연결됨: $DEVNAME  (UDID: $UDID)"

# ── 5. WebDriverAgent 내려받기 ─────────────────────────────
b "[6/6] WebDriverAgent 준비 & 서명"
if [ ! -d "$WDA_DIR/.git" ]; then
  rm -rf "$WDA_DIR"
  git clone --depth 1 https://github.com/appium/WebDriverAgent "$WDA_DIR" || die "WebDriverAgent 다운로드 실패(인터넷 확인)"
  ok "WebDriverAgent 내려받음"
else
  ok "WebDriverAgent 이미 받아둠 (건너뜀)"
fi
WDA_PROJ="$WDA_DIR/WebDriverAgent.xcodeproj"
[ -d "$WDA_PROJ" ] || die "WebDriverAgent 프로젝트를 찾을 수 없습니다: $WDA_PROJ"

# 추천 번들ID (유니크하게)
SUGGEST_BUNDLE="com.$(id -un | tr -dc 'a-z0-9').wda.tower$((RANDOM%9000+1000))"

# ── 설정 저장 (서명은 Xcode GUI에 맡기므로 TEAM/BUNDLE 강제 안 함) ──
cat > "$CONF" <<EOF
# 시험의 탑 자동진행 설정 (setup_mac.command 이 생성)
UDID="$UDID"
WDA_DIR="$WDA_DIR"
WDA_PROJ="$WDA_PROJ"
SCRIPT_DIR="$SCRIPT_DIR"
EOF
ok "설정 저장: $CONF"

# ── Xcode 에서 서명 설정 (사람이 1회 GUI) ──────────────────
b "Xcode 를 열어 서명을 설정합니다"
open "$WDA_PROJ"
cat <<MSG

  방금 Xcode 가 열렸어요. 아래대로 '한 번만' 설정해주세요:

   1) 왼쪽 위 파란 'WebDriverAgent' 아이콘 클릭
   2) 가운데 TARGETS 에서  WebDriverAgentRunner  선택
   3) 위쪽  'Signing & Capabilities'  탭 클릭
   4) 'Automatically manage signing' 체크
   5) Team  ->  (본인 Apple ID) Personal Team  선택
   6) 'Bundle Identifier' 를 유니크하게 변경. 예:
          $SUGGEST_BUNDLE
   7) 빨간 오류가 사라지고 'Xcode Managed Profile' 이 뜨면 완료
      (오류 'not available' 가 나면 번들ID 뒤 숫자를 바꿔 더 특이하게)

MSG
read -r -p "  위 설정을 마쳤으면 엔터를 누르세요... " _

# ── WDA 빌드·설치 (GUI 서명 그대로 사용) ───────────────────
b "아이폰에 WebDriverAgent 설치 (2~5분 소요, 처음 한 번만)"
echo "  아이폰 잠금을 풀어두세요. 로그가 주르륵 지나가도 정상입니다..."
set +e
xcodebuild \
  -project "$WDA_PROJ" \
  -scheme WebDriverAgentRunner \
  -destination "id=$UDID" \
  -allowProvisioningUpdates \
  build-for-testing 2>&1 | tail -n 30
RC=${PIPESTATUS[0]}
set -e 2>/dev/null || true

if [ "${RC:-1}" -ne 0 ]; then
  warn "설치 빌드에서 오류가 났을 수 있어요(대개 서명/신뢰 문제)."
  cat <<'MSG'

  ┌ 해결 순서 ────────────────────────────────────────────────┐
  │ 1) Xcode 의 Signing 탭에서 Team 선택 + 유니크 번들ID 지정,     │
  │    빨간 오류가 사라졌는지 확인                                 │
  │ 2) 아이폰: 설정 > 개인정보보호 및 보안 > 개발자 모드 → 켜기    │
  │ 3) 다시 이 setup_mac.command 를 실행                          │
  └──────────────────────────────────────────────────────────┘
MSG
else
  ok "WebDriverAgent 빌드 완료"
fi

b "═══ 세팅 거의 끝! ═══"
cat <<MSG

  이제 아이폰에서 딱 한 번만:
   ▸ 설정 > 일반 > VPN 및 기기 관리 > (본인 Apple ID) > '신뢰' 를 눌러주세요.
     (WebDriverAgentRunner 앱을 신뢰 처리)

  그다음부터는 매번  run.command  를 더블클릭만 하면 자동진행이 시작됩니다!

MSG
read -r -p "확인했으면 엔터를 누르세요. (창을 닫아도 됩니다) " _
