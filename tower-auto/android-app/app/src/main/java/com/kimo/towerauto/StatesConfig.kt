package com.kimo.towerauto

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import org.json.JSONObject

/** states.json 의 한 상태 정의 + 미리 축소/그레이스케일 처리된 템플릿 */
class StateDef(
    val name: String,
    val desc: String,
    val threshold: Double,
    val tapRefX: Int,
    val tapRefY: Int,
    val region: IntArray?,        // 기준좌표 [x0,y0,x1,y1] 또는 null
    val gray: FloatArray,         // 축소된 그레이스케일 템플릿
    val tw: Int,
    val th: Int,
    val tMeanSubNorm: FloatArray, // (T - mean)
    val tNorm: Double             // sqrt(sum((T-mean)^2))
)

class StatesConfig(
    val refW: Int,
    val refH: Int,
    val matchScale: Double,
    val states: List<StateDef>
) {
    companion object {
        fun load(ctx: Context): StatesConfig {
            val json = ctx.assets.open("states.json").bufferedReader().use { it.readText() }
            val root = JSONObject(json)
            val res = root.getJSONArray("reference_resolution")
            val refW = res.getInt(0)
            val refH = res.getInt(1)
            val matchScale = root.optDouble("match_scale", 0.35)
            val defThr = root.optDouble("default_threshold", 0.72)

            val arr = root.getJSONArray("states")
            val list = ArrayList<StateDef>()
            for (i in 0 until arr.length()) {
                val s = arr.getJSONObject(i)
                val tapArr = s.getJSONArray("tap")
                val region = s.optJSONArray("region")?.let {
                    intArrayOf(it.getInt(0), it.getInt(1), it.getInt(2), it.getInt(3))
                }
                // 템플릿 로드 -> matchScale 로 축소 -> 그레이스케일
                val name = "templates/" + s.getString("template")
                val bmp = ctx.assets.open(name).use { BitmapFactory.decodeStream(it) }
                val tw = Math.max(1, Math.round(bmp.width * matchScale).toInt())
                val th = Math.max(1, Math.round(bmp.height * matchScale).toInt())
                val small = Bitmap.createScaledBitmap(bmp, tw, th, true)
                val gray = toGray(small)
                bmp.recycle(); small.recycle()

                var mean = 0.0
                for (v in gray) mean += v
                mean /= gray.size
                val sub = FloatArray(gray.size)
                var norm = 0.0
                for (j in gray.indices) {
                    val d = (gray[j] - mean).toFloat()
                    sub[j] = d
                    norm += d.toDouble() * d
                }
                norm = Math.sqrt(norm)

                list.add(
                    StateDef(
                        name = s.getString("name"),
                        desc = s.optString("desc", s.getString("name")),
                        threshold = s.optDouble("threshold", defThr),
                        tapRefX = tapArr.getInt(0),
                        tapRefY = tapArr.getInt(1),
                        region = region,
                        gray = gray, tw = tw, th = th,
                        tMeanSubNorm = sub, tNorm = norm
                    )
                )
            }
            return StatesConfig(refW, refH, matchScale, list)
        }

        /** ARGB Bitmap -> 0..255 그레이스케일 FloatArray (row-major) */
        fun toGray(bmp: Bitmap): FloatArray {
            val w = bmp.width; val h = bmp.height
            val px = IntArray(w * h)
            bmp.getPixels(px, 0, w, 0, 0, w, h)
            val out = FloatArray(w * h)
            for (i in px.indices) {
                val p = px[i]
                val r = (p shr 16) and 0xFF
                val g = (p shr 8) and 0xFF
                val b = p and 0xFF
                // 표준 휘도 (OpenCV COLOR_BGR2GRAY 와 동일 계수)
                out[i] = (0.299f * r + 0.587f * g + 0.114f * b)
            }
            return out
        }
    }
}
