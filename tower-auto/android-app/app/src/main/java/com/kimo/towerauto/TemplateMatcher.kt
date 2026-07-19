package com.kimo.towerauto

import android.graphics.Bitmap

/**
 * 순수 코틀린 템플릿 매칭 (ZNCC, 정규화 상호상관).
 * Python 쪽 matcher.py (cv2.TM_CCOEFF_NORMED) 와 동일한 개념.
 * 네이티브 OpenCV 의존성 없이 동작하도록 직접 구현.
 */
class TemplateMatcher(private val cfg: StatesConfig) {

    data class Result(
        val name: String,
        val desc: String,
        val score: Double,
        val tapX: Int,   // 실제 캡처 화면 픽셀 좌표
        val tapY: Int
    )

    // 성능: 탐색 stride (2~3 이면 충분, 탭 좌표는 config 고정값이라 정밀 위치 불필요)
    private val stride = 2

    private val normW = Math.round(cfg.refW * cfg.matchScale).toInt()
    private val normH = Math.round(cfg.refH * cfg.matchScale).toInt()

    /** 캡처 Bitmap(임의 해상도) 에서 우선순위대로 첫 매칭 상태 반환. 없으면 null. */
    fun find(frame: Bitmap): Result? {
        val srcW = frame.width
        val srcH = frame.height
        // 기준*scale 크기로 정규화 (Python 과 동일하게 종횡비 무시하고 리사이즈)
        val small = Bitmap.createScaledBitmap(frame, normW, normH, true)
        val img = StatesConfig.toGray(small)
        small.recycle()

        // 실제 픽셀 <-> 기준좌표 변환
        val sx = srcW.toDouble() / cfg.refW
        val sy = srcH.toDouble() / cfg.refH

        for (st in cfg.states) {
            val (rx0, ry0, rx1, ry1) = regionInSmall(st)
            val score = bestScore(img, normW, normH, st, rx0, ry0, rx1, ry1)
            if (score >= st.threshold) {
                return Result(
                    name = st.name, desc = st.desc, score = score,
                    tapX = Math.round(st.tapRefX * sx).toInt(),
                    tapY = Math.round(st.tapRefY * sy).toInt()
                )
            }
        }
        return null
    }

    /** 디버그용: 모든 상태 점수 */
    fun scores(frame: Bitmap): Map<String, Double> {
        val small = Bitmap.createScaledBitmap(frame, normW, normH, true)
        val img = StatesConfig.toGray(small)
        small.recycle()
        val out = LinkedHashMap<String, Double>()
        for (st in cfg.states) {
            val (rx0, ry0, rx1, ry1) = regionInSmall(st)
            out[st.name] = Math.round(bestScore(img, normW, normH, st, rx0, ry0, rx1, ry1) * 1000) / 1000.0
        }
        return out
    }

    private data class Box(val x0: Int, val y0: Int, val x1: Int, val y1: Int)

    private fun regionInSmall(st: StateDef): Box {
        val r = st.region ?: return Box(0, 0, normW, normH)
        val x0 = (r[0] * cfg.matchScale).toInt().coerceIn(0, normW)
        val y0 = (r[1] * cfg.matchScale).toInt().coerceIn(0, normH)
        val x1 = (r[2] * cfg.matchScale).toInt().coerceIn(0, normW)
        val y1 = (r[3] * cfg.matchScale).toInt().coerceIn(0, normH)
        return Box(x0, y0, x1, y1)
    }

    /** 지정 영역에서 템플릿 ZNCC 최대값 */
    private fun bestScore(
        img: FloatArray, iw: Int, ih: Int, st: StateDef,
        rx0: Int, ry0: Int, rx1: Int, ry1: Int
    ): Double {
        val tw = st.tw; val th = st.th
        val tsub = st.tMeanSubNorm; val tnorm = st.tNorm
        if (tnorm <= 1e-6) return 0.0
        val maxX = Math.min(rx1, iw) - tw
        val maxY = Math.min(ry1, ih) - th
        if (maxX < rx0 || maxY < ry0) return 0.0

        var best = -1.0
        var oy = ry0
        while (oy <= maxY) {
            var ox = rx0
            while (ox <= maxX) {
                // 윈도우 평균
                var sum = 0.0
                var ty = 0
                while (ty < th) {
                    var ii = (oy + ty) * iw + ox
                    var tx = 0
                    while (tx < tw) {
                        sum += img[ii]; ii++; tx++
                    }
                    ty++
                }
                val mean = sum / (tw * th)
                // 분자/분모(윈도우 정규화)
                var num = 0.0
                var den = 0.0
                var k = 0
                ty = 0
                while (ty < th) {
                    var ii = (oy + ty) * iw + ox
                    var tx = 0
                    while (tx < tw) {
                        val d = img[ii] - mean
                        num += d * tsub[k]
                        den += d * d
                        ii++; k++; tx++
                    }
                    ty++
                }
                val denom = Math.sqrt(den) * tnorm
                val score = if (denom > 1e-6) num / denom else 0.0
                if (score > best) best = score
                ox += stride
            }
            oy += stride
        }
        return best
    }
}
