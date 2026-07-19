# 아이폰 자동진행 (맥에서 실행)

아이폰은 iOS 보안 때문에 **폰 단독으로는** 다른 앱을 자동 터치할 수 없다(탈옥 제외).
그래서 아이폰을 **맥에 USB로 연결**하고, 맥에서 이 프로그램을 돌려서
아이폰 화면을 캡처 → 인식 → 대신 터치한다. (내부적으로 애플이 허용하는 WebDriverAgent 사용)

> **거의 자동화해 뒀습니다.** 아래 "한 번만"의 GUI 3단계는 애플 정책상 사람이 직접 해야 하는
> 부분이고, 그 외 설치·빌드·실행은 스크립트가 다 합니다. 세팅 후엔 **매일 더블클릭 한 번**.

---

## ✅ 한 번만 (최초 1회)

### 1) 맥에서 준비 (GUI 2가지)
- **Xcode 실행 → 메뉴 Xcode > Settings > Accounts → `+` → Apple ID 로그인**
  (평소 쓰는 무료 애플 계정이면 됩니다. 유료 개발자 가입 불필요)

### 2) 아이폰에서 준비 (GUI 1가지)
- 아이폰 **설정 > 개인정보 보호 및 보안 > 개발자 모드 → 켜기** → 재시동
  (iOS 16 이상. '개발자 모드' 항목이 안 보이면, 아래 setup 을 한 번 돌린 뒤 다시 보면 나타납니다)

### 3) 세팅 스크립트 더블클릭
- 아이폰을 USB로 맥에 연결 (아이폰에 뜨는 **'이 컴퓨터를 신뢰'** 누르기)
- 이 폴더의 **`setup_mac.command`** 파일을 **더블클릭**
  - 처음 더블클릭 시 "확인되지 않은 개발자" 경고가 뜨면:
    마우스 우클릭 > **열기** 를 선택하면 실행됩니다.
  - 필요한 도구 설치 후, 중간에 **Xcode 가 자동으로 열립니다.**

### 4) Xcode 에서 서명 지정 (스크립트 안내대로, 1회)
setup 이 Xcode 를 열면서 안내 문구를 보여줍니다. 그대로:
- 왼쪽 파란 **WebDriverAgent** → TARGETS 의 **WebDriverAgentRunner** → **Signing & Capabilities** 탭
- **Automatically manage signing** 체크 → **Team** = 본인 **Personal Team** 선택
- **Bundle Identifier** 를 유니크하게 변경 (스크립트가 예시 이름을 알려줍니다. 예: `com.내계정.wda.tower1234`)
- 빨간 오류가 사라지고 **Xcode Managed Profile** 이 뜨면 완료 → 터미널로 돌아와 **엔터**
- 그러면 WebDriverAgent 가 아이폰에 설치됩니다 (2~5분)

### 5) 앱 신뢰
- 설치되면 아이폰 **설정 > 일반 > VPN 및 기기 관리 > (내 Apple ID) > 신뢰**

이걸로 세팅 끝!

> 💡 왜 서명을 손으로? 무료 Apple 계정은 팀/번들ID 조합을 자동으로 못 고르는 경우가 있어,
> Xcode 화면에서 한 번 지정해두는 게 가장 확실합니다. 한 번 해두면 그 설정이 저장돼요.

---

## ▶️ 매일 쓰기 (이게 전부)

1. 아이폰을 USB로 맥에 연결
2. 게임을 **시험의 탑** 화면에 둔다
3. 이 폴더의 **`run.command`** 를 **더블클릭**

그러면 알아서 아이폰과 연결하고, 보상/확인/다음층/자동진행이 뜰 때마다 자동으로 눌러 준다.
**멈추려면** 실행된 검은 창에서 **Control + C**, 또는 창을 닫으면 된다.

> 무료 애플 계정으로 설치한 WebDriverAgent 는 7일이 지나면 만료된다.
> 그럴 땐 `run.command` 가 자동으로 다시 설치를 시도하므로, 보통은 그냥 다시 더블클릭하면 된다.
> 그래도 안 되면 `setup_mac.command` 를 한 번 더 실행.

---

## 실행 옵션 (선택)

`run.command` 를 더블클릭하면 기본값으로 돈다. 값을 바꾸고 싶으면 터미널에서 직접:

```bash
cd tower-auto/ios-mac
./run.command --interval 1.5 --tap-delay 2.0   # 화면 확인 주기 / 탭 후 대기(초)
./run.command --once                           # 한 번만 인식(디버그)
```

## 기기 없이 인식만 테스트 (맥만으로)

```bash
cd tower-auto/ios-mac
python3 autotouch.py --dry-run ../reference
```

`7530->reward_chest, 7531->confirm_popup, 7532->next_floor, 7533->auto_progress` 로 나오면 인식 로직 정상.

---

## 잘 안 될 때

- **아이폰을 못 찾음**: 케이블 연결 상태, 아이폰의 '이 컴퓨터를 신뢰' 확인, 아이폰 잠금 해제 후 다시.
  (iOS 17 이상은 애플 자체 도구 `xcrun`으로 인식하므로, 터미널에서 `xcrun xctrace list devices` 로
  아이폰이 보이면 정상. 안 보이면 케이블/신뢰 문제입니다.)
- **WDA 실행 실패 / 연결 시간 초과**: 아이폰 `설정 > 일반 > VPN 및 기기 관리` 에서 앱 신뢰,
  `개발자 모드` 켜짐 확인 후 `setup_mac.command` 다시 실행.
- **Team ID 를 못 찾음**: Xcode 에 Apple ID 로그인이 됐는지 확인. 안내창에 Team ID(10자리)를
  직접 붙여넣어도 된다(Xcode > Settings > Accounts 에서 팀 이름 옆에 표시).
- **버튼을 잘 못 누름**: 상위 폴더 [`states.json`](../states.json) 의 `threshold` 조정
  (못 잡으면 낮추고, 헛터치하면 올린다).

문제가 나면 검은 창에 출력된 메시지, 또는 `~/.tower-auto/wda.log` 내용을 알려주면 도와드립니다.

## 파일 설명

- `setup_mac.command` : 1회 세팅(도구 설치 + WDA 아이폰 설치)
- `run.command` : 매일 실행(WDA 켜기 + 연결 + 자동진행)
- `autotouch.py` : 메인 루프 / `matcher.py` : 화면 인식 / `device_wda.py` : 아이폰 캡처·탭
