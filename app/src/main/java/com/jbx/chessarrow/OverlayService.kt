package com.jbx.chessarrow

import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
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
        var instance: OverlayService? = null
        var arrowOverlay: ArrowOverlay? = null
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        instance = this
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        createFloatingBall()
        setupArrowLayer()
    }

    private fun setupArrowLayer() {
        arrowOverlay = ArrowOverlay(this)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) 
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY 
            else 
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or 
            WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE or 
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        )
        windowManager.addView(arrowOverlay, params)
    }

    private fun createFloatingBall() {
        floatingBall = TextView(this).apply {
            text = "♟"
            textSize = 30f
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#CC1E90FF"))
            gravity = Gravity.CENTER
            setPadding(30, 20, 30, 20)
            setOnClickListener { showMenu() }
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) 
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY 
            else 
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 100
            y = 300
        }

        windowManager.addView(floatingBall, params)
    }

    private fun showMenu() {
        val popupView = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#EE111111"))
            setPadding(40, 40, 40, 40)
        }

        val btnToggle = Button(this).apply {
            text = if (isCheatActive) "Matikan Panah" else "Nyalakan Panah"
            setOnClickListener {
                isCheatActive = !isCheatActive
                text = if (isCheatActive) "Matikan Panah" else "Nyalakan Panah"
                
                if (isCheatActive) {
                    ScreenCaptureService.botEnabled = true
                    Toast.makeText(this@OverlayService, "Panah Aktif!", Toast.LENGTH_SHORT).show()
                } else {
                    ScreenCaptureService.botEnabled = false
                    arrowOverlay?.clearArrow()
                    Toast.makeText(this@OverlayService, "Panah Berhenti.", Toast.LENGTH_SHORT).show()
                }
            }
        }

        popupView.addView(btnToggle)

        val popup = PopupWindow(popupView, 600, WindowManager.LayoutParams.WRAP_CONTENT, true).apply {
            isOutsideTouchable = true
            isFocusable = true
        }

        popup.showAtLocation(floatingBall, Gravity.CENTER, 0, 0)
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        if (::floatingBall.isInitialized) {
            windowManager.removeView(floatingBall)
        }
        arrowOverlay?.let { windowManager.removeView(it) }
    }
}
