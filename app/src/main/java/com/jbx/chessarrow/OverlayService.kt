package com.jbx.chessarrow

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.provider.Settings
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
            stopSelf()
            return
        }

        windowManager = getSystemService(
            WINDOW_SERVICE
        ) as WindowManager

        // Pasang layer panah terlebih dahulu.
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

    private fun setupArrowLayer() {

        val metrics = resources.displayMetrics

        val view = OverlayView(this)

        val params = WindowManager.LayoutParams(
            metrics.widthPixels,
            metrics.heightPixels,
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

        } catch (e: Exception) {
            android.util.Log.e(
                "OverlayService",
                "Overlay error: ${e.message}"
            )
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
            android.util.Log.e(
                "OverlayService",
                "Floating ball error: ${e.message}"
            )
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

                text = if (isCheatActive) {
                    "Matikan Panah"
                } else {
                    "Nyalakan Panah"
                }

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

    override fun onDestroy() {
        ScreenCaptureService.botEnabled = false

        try {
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

        } catch (e: Exception) {
            android.util.Log.e(
                "OverlayService",
                "Destroy error: ${e.message}"
            )
        }

        overlayView = null
        instance = null

        super.onDestroy()
    }
}
