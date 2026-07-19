"""
화면 인식 코어 (맥/아이폰 공용).
states.json 에 정의된 템플릿을 현재 화면에서 찾아 어느 '상태'인지 판별하고,
눌러야 할 좌표를 돌려준다.

- 템플릿/탭 좌표는 기준 해상도(2796x1290, 아이폰 15 Pro Max) 기준.
- 실제 캡처 화면 해상도가 다르면 자동으로 비율을 맞춰 매칭한다.
- 매칭 속도를 위해 match_scale 만큼 축소해서 계산한다.
"""
from __future__ import annotations
import json
import os
from dataclasses import dataclass

import cv2
import numpy as np


@dataclass
class MatchResult:
    name: str
    desc: str
    score: float
    tap_xy: tuple[int, int]          # 실제 캡처 화면 픽셀 좌표
    tap_ref_xy: tuple[int, int]      # 기준 해상도 좌표


class ScreenMatcher:
    def __init__(self, config_path: str, template_dir: str):
        with open(config_path, "r", encoding="utf-8") as f:
            cfg = json.load(f)
        self.ref_w, self.ref_h = cfg["reference_resolution"]
        self.match_scale = cfg.get("match_scale", 0.4)
        self.default_threshold = cfg.get("default_threshold", 0.72)
        self.states = []
        for s in cfg["states"]:
            path = os.path.join(template_dir, s["template"])
            img = cv2.imread(path, cv2.IMREAD_GRAYSCALE)
            if img is None:
                raise FileNotFoundError(f"템플릿을 못 찾음: {path}")
            # 템플릿도 동일 배율로 축소
            tmpl = cv2.resize(img, None, fx=self.match_scale, fy=self.match_scale,
                              interpolation=cv2.INTER_AREA)
            self.states.append({
                "name": s["name"],
                "desc": s.get("desc", s["name"]),
                "threshold": s.get("threshold", self.default_threshold),
                "tap": tuple(s["tap"]),
                "region": s.get("region"),  # 기준 좌표 [x0,y0,x1,y1] 또는 None
                "tmpl": tmpl,
            })

    def _prep(self, frame_bgr: np.ndarray):
        """캡처 화면을 기준 해상도로 정규화한 뒤 축소한 그레이스케일을 반환."""
        h, w = frame_bgr.shape[:2]
        gray = cv2.cvtColor(frame_bgr, cv2.COLOR_BGR2GRAY)
        # 기준 해상도로 리사이즈(비율 정규화) 후 match_scale 적용
        norm_w = int(self.ref_w * self.match_scale)
        norm_h = int(self.ref_h * self.match_scale)
        small = cv2.resize(gray, (norm_w, norm_h), interpolation=cv2.INTER_AREA)
        # 캡처 픽셀 <-> 기준 좌표 변환 배율
        self._sx = w / self.ref_w
        self._sy = h / self.ref_h
        return small

    def _roi(self, small: np.ndarray, region):
        """축소 이미지에서 region(기준좌표) 부분만 잘라 반환. region=None 이면 전체."""
        if not region:
            return small, 0, 0
        x0, y0, x1, y1 = region
        sx0 = max(0, int(x0 * self.match_scale))
        sy0 = max(0, int(y0 * self.match_scale))
        sx1 = min(small.shape[1], int(x1 * self.match_scale))
        sy1 = min(small.shape[0], int(y1 * self.match_scale))
        return small[sy0:sy1, sx0:sx1], sx0, sy0

    def find(self, frame_bgr: np.ndarray) -> MatchResult | None:
        """현재 화면에서 우선순위(정의 순서)대로 첫 매칭 상태를 반환. 없으면 None."""
        small = self._prep(frame_bgr)
        for st in self.states:
            tmpl = st["tmpl"]
            roi, _, _ = self._roi(small, st["region"])
            if tmpl.shape[0] > roi.shape[0] or tmpl.shape[1] > roi.shape[1]:
                continue
            res = cv2.matchTemplate(roi, tmpl, cv2.TM_CCOEFF_NORMED)
            _, max_val, _, _ = cv2.minMaxLoc(res)
            if max_val >= st["threshold"]:
                rx, ry = st["tap"]
                return MatchResult(
                    name=st["name"], desc=st["desc"], score=float(max_val),
                    tap_ref_xy=(rx, ry),
                    tap_xy=(int(rx * self._sx), int(ry * self._sy)),
                )
        return None

    def scores(self, frame_bgr: np.ndarray) -> dict[str, float]:
        """디버그용: 모든 상태의 매칭 점수."""
        small = self._prep(frame_bgr)
        out = {}
        for st in self.states:
            tmpl = st["tmpl"]
            roi, _, _ = self._roi(small, st["region"])
            if tmpl.shape[0] > roi.shape[0] or tmpl.shape[1] > roi.shape[1]:
                out[st["name"]] = -1.0
                continue
            res = cv2.matchTemplate(roi, tmpl, cv2.TM_CCOEFF_NORMED)
            _, max_val, _, _ = cv2.minMaxLoc(res)
            out[st["name"]] = round(float(max_val), 3)
        return out
