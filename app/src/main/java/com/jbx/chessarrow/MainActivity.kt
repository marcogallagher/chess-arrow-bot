package com.jbx.chessarrow

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private val requestProjection = 1001
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.WHITE)
            setPadding(60, 60, 60, 60)
        }

        val title = TextView(this).apply {
            text = "CHESS ARROW"
            textSize = 32f
            setTextColor(Color.BLACK)
            typeface = Typeface.create(
                "sans-serif-black",
                Typeface.BOLD
            )
            gravity = Gravity.CENTER
            setPadding(30, 30, 30, 30)

            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFDE00"))
                setStroke(6, Color.BLACK)
            }
        }

        statusText = TextView(this).apply {
            text = "STATUS: SIAP"
            textSize = 16f
            setTextColor(Color.BLACK)
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 50, 0, 50)
        }

        val startButton = Button(this).apply {
            text = "NYALAKAN PANAH"
            textSize = 20f
            setTextColor(Color.BLACK)
            typeface = Typeface.create(
                "sans-serif-black",
                Typeface.BOLD
            )

            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFDE00"))
                setStroke(6, Color.BLACK)
            }

            stateListAnimator = null

            setOnClickListener {
                animate()
                    .translationX(5f)
                    .translationY(5f)
                    .setDuration(50)
                    .withEndAction {
                        animate()
                            .translationX(0f)
                            .translationY(0f)
                            .setDuration(50)
                    }

                startChessArrow()
            }
        }

        layout.addView(title)
        layout.addView(statusText)
        layout.addView(startButton)

        setContentView(layout)
    }

    private fun startChessArrow() {

        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "STATUS: IZIN OVERLAY DIPERLUKAN"

            startActivity(
                Intent(
                    Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                    Uri.parse("package:$packageName")
                )
            )

            return
        }

        // Mulai overlay terlebih dahulu.
        startService(
            Intent(this, OverlayService::class.java)
        )

        statusText.text = "STATUS: MEMINTA IZIN SCREEN CAPTURE"

        val manager = getSystemService(
            Context.MEDIA_PROJECTION_SERVICE
        ) as MediaProjectionManager

        startActivityForResult(
            manager.createScreenCaptureIntent(),
            requestProjection
        )
    }

    @Deprecated("Using legacy activity result API")
    override fun onActivityResult(
        requestCode: Int,
        resultCode: Int,
        data: Intent?
    ) {
        super.onActivityResult(requestCode, resultCode, data)

        if (requestCode != requestProjection) return

        if (resultCode != Activity.RESULT_OK || data == null) {
            statusText.text = "STATUS: SCREEN CAPTURE DITOLAK"
            return
        }

        val serviceIntent = Intent(
            this,
            ScreenCaptureService::class.java
        ).apply {
            putExtra("resultCode", resultCode)
            putExtra("data", data)
        }

        try {
            if (android.os.Build.VERSION.SDK_INT >= 26) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }

            statusText.text = "STATUS: SCREEN CAPTURE AKTIF"

            Toast.makeText(
                this,
                "Chess Arrow siap. Buka papan catur!",
                Toast.LENGTH_LONG
            ).show()

        } catch (e: Exception) {
            statusText.text = "STATUS: GAGAL MENJALANKAN SERVICE"

            Toast.makeText(
                this,
                e.message ?: "Unknown error",
                Toast.LENGTH_LONG
            ).show()
        }
    }
}
