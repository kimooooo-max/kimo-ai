package com.kimo.towerauto

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.util.Log
import android.view.accessibility.AccessibilityEvent

/**
 * 접근성 서비스 - 화면에 실제 탭 제스처를 보낸다.
 * (루팅 없이 다른 앱을 터치할 수 있는 유일한 방법)
 */
class AutoTapService : AccessibilityService() {

    override fun onServiceConnected() {
        instance = this
        Log.i(TAG, "접근성 서비스 연결됨")
    }

    override fun onDestroy() {
        if (instance === this) instance = null
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { /* 미사용 */ }
    override fun onInterrupt() {}

    /** (x,y) 위치를 짧게 탭 */
    fun tap(x: Int, y: Int, durationMs: Long = 60L) {
        val path = Path().apply { moveTo(x.toFloat(), y.toFloat()) }
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs)
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
        Log.i(TAG, "탭 ($x, $y)")
    }

    companion object {
        const val TAG = "AutoTapService"
        @Volatile
        var instance: AutoTapService? = null
    }
}
