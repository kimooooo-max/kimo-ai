#!/usr/bin/env python3
"""
시험의 탑 자동 진행 - 아이폰(맥 연결) 버전.

사용법:
    # 1) 아이폰에 WebDriverAgent 실행 + localhost:8100 포워딩 (README 참고)
    # 2) 실행
    python3 autotouch.py

    # 화면 인식만 테스트 (기기 없이, 스크린샷 폴더로):
    python3 autotouch.py --dry-run ../reference

옵션:
    --interval  N   화면 확인 주기(초). 기본 1.5
    --tap-delay N   탭 후 대기(초). 기본 2.0
    --url  URL      WDA 주소. 기본 http://localhost:8100
    --once          한 번만 인식하고 종료(디버그)
"""
from __future__ import annotations
import argparse
import glob
import os
import sys
import time

import cv2

from matcher import ScreenMatcher

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.dirname(HERE)
CONFIG = os.path.join(ROOT, "states.json")
TEMPLATES = os.path.join(ROOT, "templates")


def run_dry(folder: str):
    """기기 없이 스크린샷 폴더로 인식만 검증."""
    m = ScreenMatcher(CONFIG, TEMPLATES)
    files = sorted(glob.glob(os.path.join(folder, "*.jpg")) +
                   glob.glob(os.path.join(folder, "*.png")))
    if not files:
        print(f"이미지를 못 찾음: {folder}")
        return
    for f in files:
        img = cv2.imread(f)
        r = m.find(img)
        name = os.path.basename(f)
        if r:
            print(f"{name:16} -> {r.name} (score {r.score:.2f}) tap@ref{r.tap_ref_xy}")
        else:
            print(f"{name:16} -> (매칭 없음)  {m.scores(img)}")


def run_live(url: str, interval: float, tap_delay: float, once: bool):
    from device_wda import IPhoneWDA
    m = ScreenMatcher(CONFIG, TEMPLATES)
    dev = IPhoneWDA(url)
    print("자동 진행 시작. 중단하려면 Ctrl+C.")
    idle = 0
    while True:
        frame = dev.capture()
        r = m.find(frame)
        if r:
            print(f"[인식] {r.desc}  (score {r.score:.2f}) -> 탭 {r.tap_xy}")
            dev.tap(*r.tap_xy)
            idle = 0
            if once:
                return
            time.sleep(tap_delay)
        else:
            idle += 1
            if idle % 10 == 0:
                print(f"  ...대기 중 (인식된 화면 없음) scores={m.scores(frame)}")
            if once:
                print("매칭 없음:", m.scores(frame))
                return
            time.sleep(interval)


def main():
    ap = argparse.ArgumentParser(description="시험의 탑 자동 진행 (아이폰/맥)")
    ap.add_argument("--dry-run", metavar="DIR", help="스크린샷 폴더로 인식만 테스트")
    ap.add_argument("--url", default="http://localhost:8100")
    ap.add_argument("--interval", type=float, default=1.5)
    ap.add_argument("--tap-delay", type=float, default=2.0)
    ap.add_argument("--once", action="store_true")
    args = ap.parse_args()

    if args.dry_run:
        run_dry(args.dry_run)
        return
    try:
        run_live(args.url, args.interval, args.tap_delay, args.once)
    except KeyboardInterrupt:
        print("\n중단됨.")
        sys.exit(0)


if __name__ == "__main__":
    main()
