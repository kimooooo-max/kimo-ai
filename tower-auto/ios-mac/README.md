# 아이폰 자동진행 (맥에서 실행)

아이폰은 iOS 보안 때문에 **폰 단독으로는** 다른 앱을 자동 터치할 수 없다(탈옥 제외).
그래서 아이폰을 **맥에 USB로 연결**하고, 맥에서 이 파이썬 프로그램을 돌려서
아이폰 화면을 캡처 → 인식 → 대신 터치한다.

내부적으로 **WebDriverAgent(WDA)** 를 사용한다(애플이 허용하는 자동화 방식).

---

## 준비물

- **맥(Mac)** + 아이폰 15 Pro Max + USB 케이블
- **Xcode** (맥 App Store에서 설치)
- **Python 3.9+**
- 무료 Apple ID (개발자 계정 유료 가입 없이도 7일짜리 서명으로 가능)

---

## 1단계: 파이썬 준비

```bash
cd tower-auto/ios-mac
python3 -m pip install -r requirements.txt
```

먼저 기기 없이 인식이 되는지 테스트(맥만으로 가능):

```bash
python3 autotouch.py --dry-run ../reference
```

아래처럼 나오면 인식 로직은 정상:

```
7530.jpg -> reward_chest ...
7531.jpg -> confirm_popup ...
7532.jpg -> next_floor ...
7533.jpg -> auto_progress ...
```

---

## 2단계: 아이폰에 WebDriverAgent 띄우기

가장 표준적인 방법(Xcode 사용):

1. WebDriverAgent 내려받기 (둘 중 하나)
   - Appium 포함본: `~/.appium/.../WebDriverAgent` 또는
   - 직접: `git clone https://github.com/appium/WebDriverAgent`
2. `WebDriverAgent.xcodeproj` 를 Xcode로 연다.
3. `WebDriverAgentRunner` 타겟 → **Signing & Capabilities** → 본인 Apple ID 팀 선택,
   Bundle Identifier 를 고유하게(예: `com.본인이름.WebDriverAgentRunner`) 바꾼다.
4. 아이폰을 USB로 연결하고, 실행 대상(기기)을 아이폰으로 선택.
5. 메뉴 `Product > Test` (또는 ⌘U) → 아이폰에 WDA가 설치·실행된다.
   - 아이폰 `설정 > 일반 > VPN 및 기기 관리` 에서 본인 개발자 앱을 **신뢰** 처리.

> 처음엔 좀 번거롭지만, 한 번 세팅하면 그다음엔 실행만 하면 된다.
> WDA는 무료 계정 서명 기준 7일마다 다시 `Product > Test` 해줘야 한다.

## 3단계: 맥으로 포트 연결 (localhost:8100)

아이폰의 WDA(포트 8100)를 맥으로 넘긴다. 아래 중 하나:

```bash
# 방법 A) libimobiledevice 의 iproxy
brew install libimobiledevice
iproxy 8100 8100

# 방법 B) tidevice (파이썬)
python3 -m pip install tidevice
tidevice relay 8100 8100
```

브라우저에서 `http://localhost:8100/status` 를 열어 JSON이 나오면 연결 성공.

---

## 4단계: 자동진행 실행

아이폰을 **시험의 탑 화면**에 두고, 맥에서:

```bash
python3 autotouch.py
```

이제 보상/확인/다음층/자동진행 화면이 뜰 때마다 맥이 자동으로 아이폰을 터치한다.
멈추려면 터미널에서 **Ctrl + C**.

옵션:

```bash
python3 autotouch.py --interval 1.5 --tap-delay 2.0     # 확인 주기 / 탭 후 대기(초)
python3 autotouch.py --url http://localhost:8100        # WDA 주소
python3 autotouch.py --once                             # 한 번만 인식(디버그)
```

---

## 인식이 잘 안 될 때

- 상위 폴더 [`states.json`](../states.json) 에서 조정:
  - 못 잡으면 `threshold` 낮추기, 헛터치하면 올리기
- 아이폰 15 Pro Max 가 아니어도 해상도는 자동 보정되지만,
  많이 다르면 `templates/` 이미지를 본인 화면 스크린샷으로 다시 캡처하는 게 정확하다.

## 참고

- `autotouch.py` : 메인 루프
- `matcher.py` : 화면 인식(안드로이드 앱과 동일한 개념)
- `device_wda.py` : WDA로 아이폰 캡처/탭
