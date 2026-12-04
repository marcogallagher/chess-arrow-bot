
package com.jbx.chessarrow

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.WindowManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.PopupWindow
import android.widget.TextView
import android.widget.Toast

class OverlayService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var floatingBall: TextView

    private var isCheatActive = false

    companion object {
        @Volatile
        var instance: OverlayService? = null

        @Volatile
        var overlayView: OverlayView? = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()

        instance = this

        if (!Settings.canDrawOverlays(this)) {
            Log.e("OverlayService", "Izin overlay belum diberikan")
            stopSelf()
            return
        }

        windowManager = getSystemService(
            WINDOW_SERVICE
        ) as WindowManager

        setupArrowLayer()
        createFloatingBall()
    }

    private fun getOverlayType(): Int {
        return if (Build.VERSION.SDK_INT >= 26) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_PHONE
        }
    }

    private fun getRealScreenSize(): Pair<Int, Int> {
        val metrics = DisplayMetrics()

        @Suppress("DEPRECATION")
        windowManager.defaultDisplay.getRealMetrics(metrics)

        return Pair(
            metrics.widthPixels,
            metrics.heightPixels
        )
    }

    private fun setupArrowLayer() {

        val (width, height) = getRealScreenSize()

        val view = OverlayView(this)

        val params = WindowManager.LayoutParams(
            width,
            height,
            getOverlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 0
            y = 0
        }

        try {
            windowManager.addView(view, params)
            overlayView = view

            Log.d(
                "OverlayService",
                "Arrow layer dibuat: ${width}x$height"
            )

        } catch (e: Exception) {
            Log.e("OverlayService", "Arrow layer gagal dibuat", e)
        }
    }

    private fun createFloatingBall() {

        floatingBall = TextView(this).apply {
            text = "♟"
            textSize = 30f
            setTextColor(Color.WHITE)

            setBackgroundColor(
                Color.parseColor("#CC1E90FF")
            )

            gravity = Gravity.CENTER
            setPadding(30, 20, 30, 20)

            setOnClickListener {
                showMenu()
            }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            getOverlayType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 300
        }

        try {
            windowManager.addView(floatingBall, params)
        } catch (e: Exception) {
            Log.e("OverlayService", "Floating ball gagal dibuat", e)
        }
    }

    private fun showMenu() {

        val popupView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(
                Color.parseColor("#EE111111")
            )
            setPadding(40, 40, 40, 40)
        }

        val toggleButton = Button(this).apply {

            text = if (isCheatActive) {
                "Matikan Panah"
            } else {
                "Nyalakan Panah"
            }

            setOnClickListener {

                isCheatActive = !isCheatActive

                toggleButtonText(this, isCheatActive)

                ScreenCaptureService.botEnabled = isCheatActive

                if (isCheatActive) {
                    Toast.makeText(
                        this@OverlayService,
                        "Panah Aktif!",
                        Toast.LENGTH_SHORT
                    ).show()
                } else {
                    overlayView?.clearArrow()

                    Toast.makeText(
                        this@OverlayService,
                        "Panah Berhenti",
                        Toast.LENGTH_SHORT
                    ).show()
                }
            }
        }

        popupView.addView(toggleButton)

        val popup = PopupWindow(
            popupView,
            600,
            WindowManager.LayoutParams.WRAP_CONTENT,
            true
        ).apply {
            isOutsideTouchable = true
            isFocusable = true
        }

        popup.showAtLocation(
            floatingBall,
            Gravity.CENTER,
            0,
            0
        )
    }

    private fun toggleButtonText(
        button: Button,
        active: Boolean
    ) {
        button.text = if (active) {
            "Matikan Panah"
        } else {
            "Nyalakan Panah"
        }
    }

    override fun onDestroy() {

        ScreenCaptureService.botEnabled = false

        try {
            if (::windowManager.isInitialized) {

                if (::floatingBall.isInitialized &&
                    floatingBall.isAttachedToWindow
                ) {
                    windowManager.removeView(floatingBall)
                }

                overlayView?.let {
                    if (it.isAttachedToWindow) {
                        windowManager.removeView(it)
                    }
                }
            }

        } catch (e: Exception) {
            Log.e("OverlayService", "Destroy error", e)
        }

        overlayView = null
        instance = null

        super.onDestroy()
    }
}
