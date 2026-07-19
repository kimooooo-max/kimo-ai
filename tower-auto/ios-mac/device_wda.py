"""
아이폰 제어 백엔드 (맥에서 실행).
WebDriverAgent(WDA) 를 통해 아이폰 화면을 캡처하고 좌표를 탭한다.

전제: 아이폰에 WebDriverAgent 가 실행되어 있고, 맥의 localhost:8100 으로
포트포워딩되어 있어야 한다 (README 참고).
"""
from __future__ import annotations
import numpy as np

try:
    import wda  # facebook-wda
except ImportError as e:  # pragma: no cover
    raise SystemExit("facebook-wda 가 필요합니다:  pip install facebook-wda") from e


class IPhoneWDA:
    def __init__(self, url: str = "http://localhost:8100"):
        self.c = wda.Client(url)
        # 세션을 열어두면 탭이 더 안정적
        self.c.status()  # 연결 확인 (실패 시 예외)
        size = self.c.window_size()          # 포인트 단위
        shot = self._pil_shot()
        self.scale = shot.width / size.width  # 픽셀 -> 포인트 변환용 (보통 3.0)
        self.width, self.height = shot.width, shot.height
        print(f"[WDA] 연결됨. 화면 {self.width}x{self.height}px, scale={self.scale:.1f}")

    def _pil_shot(self):
        return self.c.screenshot()  # PIL.Image (픽셀 해상도)

    def capture(self) -> np.ndarray:
        """현재 화면을 BGR numpy 배열(픽셀)로 반환."""
        pil = self._pil_shot().convert("RGB")
        rgb = np.asarray(pil)
        return rgb[:, :, ::-1].copy()  # RGB -> BGR

    def tap(self, x: int, y: int) -> None:
        """픽셀 좌표를 탭 (내부에서 포인트로 변환)."""
        self.c.tap(x / self.scale, y / self.scale)
