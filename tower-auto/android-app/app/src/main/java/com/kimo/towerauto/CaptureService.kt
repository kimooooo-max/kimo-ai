package com.kimo.towerauto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.util.Log
import android.widget.Toast

/**
 * MediaProjection 으로 화면을 캡처하고, 주기적으로 인식 -> 탭을 수행하는 포그라운드 서비스.
 */
class CaptureService : Service() {

    private var projection: MediaProjection? = null
    private var imageReader: ImageReader? = null
    private var virtualDisplay: VirtualDisplay? = null
    private lateinit var bgThread: HandlerThread
    private lateinit var bgHandler: Handler

    private lateinit var matcher: TemplateMatcher

    private var capW = 0
    private var capH = 0

    private var intervalMs = 1200L      // 화면 확인 주기
    private var tapCooldownMs = 2200L   // 탭 후 대기
    private var lastTapAt = 0L
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopEverything()
            return START_NOT_STICKY
        }
        startForeground(NOTIF_ID, buildNotification())

        val resultCode = intent?.getIntExtra(EXTRA_RESULT_CODE, 0) ?: 0
        val data = intent?.getParcelableExtra<Intent>(EXTRA_DATA)
        val realW = intent?.getIntExtra(EXTRA_W, 0) ?: 0
        val realH = intent?.getIntExtra(EXTRA_H, 0) ?: 0
        val dpi = intent?.getIntExtra(EXTRA_DPI, 320) ?: 320
        if (data == null || realW == 0) {
            Toast.makeText(this, "화면 캡처 정보를 못 받음", Toast.LENGTH_SHORT).show()
            stopSelf(); return START_NOT_STICKY
        }

        matcher = TemplateMatcher(StatesConfig.load(this))

        // 절반 해상도로 캡처(종횡비 유지) -> 메모리/성능 절약
        capW = realW / 2
        capH = realH / 2

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(resultCode, data).apply {
            registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopEverything() }
            }, bgHandlerOrMain())
        }

        imageReader = ImageReader.newInstance(capW, capH, PixelFormat.RGBA_8888, 2)
        virtualDisplay = projection!!.createVirtualDisplay(
            "towerauto-cap", capW, capH, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader!!.surface, null, bgHandler
        )

        running = true
        bgHandler.postDelayed(loop, 800)  // 첫 프레임 준비 시간
        Log.i(TAG, "캡처 시작 ${capW}x$capH")
        return START_STICKY
    }

    private val loop = object : Runnable {
        override fun run() {
            if (!running) return
            try {
                tick()
            } catch (t: Throwable) {
                Log.e(TAG, "tick 오류", t)
            }
            if (running) bgHandler.postDelayed(this, intervalMs)
        }
    }

    private fun tick() {
        val reader = imageReader ?: return
        val image = reader.acquireLatestImage() ?: return
        val bmp: Bitmap
        try {
            val plane = image.planes[0]
            val buffer = plane.buffer
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            val rowPadding = rowStride - pixelStride * capW
            val stridedW = capW + rowPadding / pixelStride
            val tmp = Bitmap.createBitmap(stridedW, capH, Bitmap.Config.ARGB_8888)
            tmp.copyPixelsFromBuffer(buffer)
            bmp = if (stridedW != capW) Bitmap.createBitmap(tmp, 0, 0, capW, capH) else tmp
            if (bmp !== tmp) tmp.recycle()
        } finally {
            image.close()
        }

        val now = System.currentTimeMillis()
        if (now - lastTapAt < tapCooldownMs) { bmp.recycle(); return }

        val r = matcher.find(bmp)
        bmp.recycle()
        if (r != null) {
            val tapper = AutoTapService.instance
            if (tapper == null) {
                Log.w(TAG, "접근성 서비스가 꺼져있음 - 탭 불가")
                return
            }
            Log.i(TAG, "[인식] ${r.desc} score=${"%.2f".format(r.score)} -> 탭(${r.tapX},${r.tapY})")
            tapper.tap(r.tapX, r.tapY)
            lastTapAt = now
        }
    }

    private fun bgHandlerOrMain(): Handler = bgHandler

    private fun stopEverything() {
        running = false
        try { bgHandler.removeCallbacksAndMessages(null) } catch (_: Throwable) {}
        virtualDisplay?.release(); virtualDisplay = null
        imageReader?.close(); imageReader = null
        projection?.stop(); projection = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
        Log.i(TAG, "캡처 종료")
    }

    override fun onCreate() {
        super.onCreate()
        bgThread = HandlerThread("towerauto-cap").also { it.start() }
        bgHandler = Handler(bgThread.looper)
    }

    override fun onDestroy() {
        running = false
        try { bgThread.quitSafely() } catch (_: Throwable) {}
        super.onDestroy()
    }

    private fun buildNotification(): Notification {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(CHANNEL, "시험의 탑 자동진행",
                NotificationManager.IMPORTANCE_LOW)
            nm.createNotificationChannel(ch)
        }
        val stopIntent = Intent(this, CaptureService::class.java).apply { action = ACTION_STOP }
        val stopPi = android.app.PendingIntent.getService(
            this, 1, stopIntent,
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return builder
            .setContentTitle("시험의 탑 자동진행 실행 중")
            .setContentText("게임 화면을 인식해 자동 터치합니다")
            .setSmallIcon(android.R.drawable.ic_media_play)
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "중지", stopPi)
            .setOngoing(true)
            .build()
    }

    companion object {
        const val TAG = "CaptureService"
        const val CHANNEL = "towerauto"
        const val NOTIF_ID = 1001
        const val ACTION_STOP = "com.kimo.towerauto.STOP"
        const val EXTRA_RESULT_CODE = "result_code"
        const val EXTRA_DATA = "data"
        const val EXTRA_W = "w"
        const val EXTRA_H = "h"
        const val EXTRA_DPI = "dpi"
    }
}
