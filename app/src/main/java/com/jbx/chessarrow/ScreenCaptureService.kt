package com.jbx.chessarrow

import android.app.*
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
import android.os.IBinder
import android.util.DisplayMetrics
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import kotlin.concurrent.thread

class ScreenCaptureService : Service() {
    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var loopThread: Thread? = null
    
    companion object {
        @Volatile var botEnabled = false
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        StockfishBridge.init(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = NotificationCompat.Builder(this, "bot_channel")
            .setContentTitle("Chess Arrow Aktif")
            .setContentText("Menunggu perintah...")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .build()
        startForeground(1, notification)

        val resultCode = intent?.getIntExtra("resultCode", -1) ?: -1
        val data = intent?.getParcelableExtra<Intent>("data")

        if (resultCode != -1 && data != null) {
            setupMediaProjection(resultCode, data)
        }

        return START_STICKY
    }

    private fun setupMediaProjection(resultCode: Int, data: Intent) {
        val projectionManager = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = projectionManager.getMediaProjection(resultCode, data)
        
        val windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val metrics = DisplayMetrics()
        windowManager.defaultDisplay.getRealMetrics(metrics)
        
        imageReader = ImageReader.newInstance(metrics.widthPixels, metrics.heightPixels, PixelFormat.RGBA_8888, 2)
        
        virtualDisplay = projection?.createVirtualDisplay(
            "ChessBotCapture",
            metrics.widthPixels, metrics.heightPixels, metrics.densityDpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            imageReader?.surface, null, null
        )

        startBotLoop()
    }

    private fun startBotLoop() {
        if (loopThread != null) return
        
        loopThread = thread {
            var lastScreenHash = 0
            var stableCount = 0
            
            while (true) {
                try {
                    if (botEnabled) {
                        val image = imageReader?.acquireLatestImage()
                        if (image != null) {
                            val planes = image.planes
                            val buffer = planes[0].buffer
                            val pixelStride = planes[0].pixelStride
                            val rowStride = planes[0].rowStride
                            val rowPadding = rowStride - pixelStride * image.width
                            
                            val fullBmp = Bitmap.createBitmap(
                                image.width + rowPadding / pixelStride, 
                                image.height, 
                                Bitmap.Config.ARGB_8888
                            )
                            fullBmp.copyPixelsFromBuffer(buffer)
                            image.close()

                            // Anti-Animasi: Cek apakah layar diam
                            val currentHash = fullBmp.hashCode()
                            if (currentHash == lastScreenHash) {
                                stableCount++
                            } else {
                                stableCount = 0
                                lastScreenHash = currentHash
                            }

                            // Kalau layar diam 3 kali, baru tembak AI
                            if (stableCount == 3) {
                                stableCount = 0 
                                
                                // Crop area papan (Vivo Y31i)
                                val boardRect = android.graphics.Rect(0, 458, 720, 1178)
                                val boardBmp = Bitmap.createBitmap(fullBmp, boardRect.left, boardRect.top, boardRect.width(), boardRect.height())

                                Log.d("BotLoop", "Papan diam, nanya AI...")
                                val fen = BoardReader.processFrame(boardBmp)
                                
                                if (fen.isNotEmpty() && (fen.contains("k") || fen.contains("K"))) {
                                    // Deteksi giliran dari FEN
                                    val mySide = if (fen.contains(" w ")) "w" else "b"
                                    
                                    // (Asumsi lo main Putih, kalau Hitam ganti "w" jadi "b")
                                    if (mySide == "w") { 
                                        val bestMove = StockfishBridge.getBestMove(fen, depth = 12)
                                        
                                        if (bestMove != null) {
                                            Log.d("BotLoop", "Langkah: $bestMove")
                                            OverlayService.arrowOverlay?.let { arrow ->
                                                val from = getSquareCenter(bestMove.substring(0, 2))
                                                val to = getSquareCenter(bestMove.substring(2, 4))
                                                
                                                android.os.Handler(android.os.Looper.getMainLooper()).post {
                                                    arrow.drawArrow(from, to)
                                                }
                                            }
                                        }
                                    } else {
                                        // Kalau giliran lawan, hapus panah lama
                                        OverlayService.arrowOverlay?.clearArrow()
                                    }
                                }
                            }
                        }
                    }
                    Thread.sleep(500)
                } catch (e: Exception) {
                    Log.e("BotLoop", "Error: ${e.message}")
                    Thread.sleep(1000)
                }
            }
        }
    }

    private fun getSquareCenter(square: String): android.graphics.PointF {
        val boardRect = android.graphics.Rect(0, 458, 720, 1178)
        val file = square[0] - 'a'
        val rank = 8 - (square[1] - '0')
        val squareSize = boardRect.width() / 8f
        
        val x = boardRect.left + (file * squareSize) + (squareSize / 2f)
        val y = boardRect.top + (rank * squareSize) + (squareSize / 2f)
        
        return android.graphics.PointF(x, y)
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val serviceChannel = NotificationChannel("bot_channel", "Bot Service", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(serviceChannel)
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        virtualDisplay?.release()
        imageReader?.close()
        projection?.stop()
    }
}
