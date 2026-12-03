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
    
    private val REQ_MEDIA_PROJECTION = 1001
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(60, 60, 60, 60)
        }

        // Judul Neo-Brutalism
        val titleText = TextView(this).apply {
            text = "CHESS ARROW"
            textSize = 32f
            setTextColor(Color.BLACK)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            gravity = Gravity.CENTER
            setPadding(30, 30, 30, 30)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFDE00")) // Kuning
                setStroke(6, Color.BLACK) // Garis hitam tebal
            }
        }

        statusText = TextView(this).apply {
            text = "STATUS: SIAP"
            textSize = 16f
            setTextColor(Color.BLACK)
            typeface = Typeface.create("sans-serif", Typeface.BOLD)
            setPadding(0, 50, 0, 50)
        }

        val btnStart = Button(this).apply {
            text = "NYALAKAN PANAH"
            textSize = 20f
            setTextColor(Color.BLACK)
            typeface = Typeface.create("sans-serif-black", Typeface.BOLD)
            setPadding(40, 40, 40, 40)
            background = GradientDrawable().apply {
                setColor(Color.parseColor("#FFDE00"))
                setStroke(6, Color.BLACK)
            }
            // Efek bayangan tebal pas ditekan
            stateListAnimator = null 
            setOnClickListener { 
                animate().translationX(5f).translationY(5f).setDuration(50).withEndAction {
                    animate().translationX(0f).translationY(0f).setDuration(50)
                }
                mulaiBot() 
            }
        }

        layout.addView(titleText)
        layout.addView(statusText)
        layout.addView(btnStart)
        setContentView(layout)
    }

    private fun mulaiBot() {
        if (!Settings.canDrawOverlays(this)) {
            statusText.text = "STATUS: MINTA IZIN OVERLAY..."
            startActivity(Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName")))
            return
        }

        statusText.text = "STATUS: MINTA IZIN REKAM LAYAR..."
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        startActivityForResult(projectionManager.createScreenCaptureIntent(), REQ_MEDIA_PROJECTION)
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        
        if (requestCode == REQ_MEDIA_PROJECTION && resultCode == Activity.RESULT_OK && data != null) {
            val serviceIntent = Intent(this, ScreenCaptureService::class.java).apply {
                putExtra("resultCode", resultCode)
                putExtra("data", data)
            }
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O) {
                startForegroundService(serviceIntent)
            } else {
                startService(serviceIntent)
            }
            
            startService(Intent(this, OverlayService::class.java))
            statusText.text = "STATUS: PANAH AKTIF!"
            Toast.makeText(this, "Buka Chess.com & Nyalakan Panah!", Toast.LENGTH_LONG).show()
        }
    }
}
