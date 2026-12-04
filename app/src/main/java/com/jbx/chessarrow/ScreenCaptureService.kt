
package com.jbx.chessarrow

import android.app.Activity
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.graphics.PointF
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Base64
import android.util.Log
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

class ScreenCaptureService : Service() {

    private var projection: MediaProjection? = null
    private var virtualDisplay: VirtualDisplay? = null
    private var imageReader: ImageReader? = null
    private var worker: Thread? = null

    private val running = AtomicBoolean(false)

    private val mainHandler = Handler(Looper.getMainLooper())

    companion object {
        @Volatile
        var botEnabled = false

        private const val TAG = "ChessCapture"
        private const val CHANNEL_ID = "bot_channel"
        private const val NOTIFICATION_ID = 1

        // Posisi papan berdasarkan screenshot referensi 720x1600.
        // Posisi vertikal dihitung secara proporsional.
        private const val BOARD_TOP_RATIO = 458f / 1600f

        private const val STABLE_REQUIRED = 3
        private const val RETRY_DELAY = 10000L
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()
        StockfishBridge.init(this)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        startForeground(
            NOTIFICATION_ID,
            createNotification("Menunggu izin tangkapan layar...")
        )

        val resultCode = intent?.getIntExtra("resultCode", -1) ?: -1

        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra("data", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("data")
        }

        if (resultCode != Activity.RESULT_OK || data == null) {
            Log.e(TAG, "Permission screen capture tidak valid")
            updateStatus("Izin tangkapan layar tidak valid")
            stopSelf()
            return START_NOT_STICKY
        }

        if (projection != null) {
            Log.w(TAG, "Projection sudah aktif")
            return START_NOT_STICKY
        }

        setupMediaProjection(resultCode, data)

        return START_NOT_STICKY
    }

    private fun setupMediaProjection(
        resultCode: Int,
        data: Intent
    ) {
        try {
            val manager = getSystemService(
                Context.MEDIA_PROJECTION_SERVICE
            ) as MediaProjectionManager

            val mediaProjection = manager.getMediaProjection(
                resultCode,
                data
            )

            projection = mediaProjection

            val windowManager = getSystemService(
                WINDOW_SERVICE
            ) as WindowManager

            val metrics = android.util.DisplayMetrics()

            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)

            val width = metrics.widthPixels
            val height = metrics.heightPixels
            val density = metrics.densityDpi

            Log.d(TAG, "Resolusi capture: ${width}x$height")

            imageReader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                3
            )

            mediaProjection.registerCallback(
                object : MediaProjection.Callback() {
                    override fun onStop() {
                        Log.d(TAG, "Projection dihentikan")
                        stopSelf()
                    }
                },
                mainHandler
            )

            virtualDisplay = mediaProjection.createVirtualDisplay(
                "ChessArrowCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface,
                null,
                mainHandler
            )

            if (virtualDisplay == null) {
                throw IllegalStateException(
                    "VirtualDisplay gagal dibuat"
                )
            }

            updateStatus("Capture aktif: ${width}x$height")
            startBotLoop()

            Log.d(TAG, "Capture berhasil diaktifkan")

        } catch (e: Exception) {
            Log.e(TAG, "Projection error", e)
            updateStatus("Capture gagal: ${e.message}")
            stopSelf()
        }
    }

    private fun startBotLoop() {

        if (!running.compareAndSet(false, true)) return

        worker = thread(name = "ChessArrowWorker") {

            var lastHash: Int? = null
            var lastProcessedHash: Int? = null
            var stableCount = 0
            var nextAttemptAt = 0L

            while (running.get()) {

                var fullBitmap: Bitmap? = null
                var boardBitmap: Bitmap? = null

                try {

                    if (!botEnabled) {
                        Thread.sleep(300)
                        continue
                    }

                    val image = imageReader?.acquireLatestImage()

                    if (image == null) {
                        Thread.sleep(200)
                        continue
                    }

                    fullBitmap = try {
                        val plane = image.planes[0]
                        val buffer = plane.buffer

                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride

                        val paddedWidth = rowStride / pixelStride

                        if (paddedWidth < image.width) {
                            throw IllegalStateException(
                                "Ukuran buffer gambar tidak valid"
                            )
                        }

                        val paddedBitmap = Bitmap.createBitmap(
                            paddedWidth,
                            image.height,
                            Bitmap.Config.ARGB_8888
                        )

                        buffer.rewind()
                        paddedBitmap.copyPixelsFromBuffer(buffer)

                        if (paddedWidth > image.width) {
                            val cropped = Bitmap.createBitmap(
                                paddedBitmap,
                                0,
                                0,
                                image.width,
                                image.height
                            )

                            paddedBitmap.recycle()
                            cropped
                        } else {
                            paddedBitmap
                        }

                    } finally {
                        image.close()
                    }

                    val boardRect = getBoardRect(
                        fullBitmap.width,
                        fullBitmap.height
                    )

                    if (boardRect.width() <= 0 ||
                        boardRect.height() <= 0
                    ) {
                        throw IllegalStateException(
                            "Area papan tidak valid"
                        )
                    }

                    boardBitmap = Bitmap.createBitmap(
                        fullBitmap,
                        boardRect.left,
                        boardRect.top,
                        boardRect.width(),
                        boardRect.height()
                    )

                    fullBitmap.recycle()
                    fullBitmap = null

                    val currentHash = getBitmapHash(boardBitmap)

                    if (currentHash == lastHash) {
                        stableCount++
                    } else {
                        stableCount = 0
                        lastHash = currentHash

                        Log.d(TAG, "Perubahan gambar papan terdeteksi")
                    }

                    val now = System.currentTimeMillis()

                    if (
                        stableCount >= STABLE_REQUIRED &&
                        currentHash != lastProcessedHash &&
                        now >= nextAttemptAt
                    ) {

                        stableCount = 0

                        Log.d(TAG, "Papan stabil, membaca FEN...")
                        updateStatus("Membaca posisi papan...")

                        val fen = BoardReader.processFrame(boardBitmap)

                        if (fen.isBlank()) {
                            Log.e(TAG, "FEN gagal dibaca")
                            updateStatus("FEN gagal dibaca, mencoba lagi")
                            nextAttemptAt = now + RETRY_DELAY
                            continue
                        }

                        Log.d(TAG, "FEN berhasil: $fen")
                        updateStatus("FEN berhasil, Stockfish bekerja...")

                        val fields = fen.trim().split(Regex("\\s+"))

                        if (fields.size != 6) {
                            Log.e(TAG, "Format FEN tidak lengkap")
                            nextAttemptAt = now + RETRY_DELAY
                            continue
                        }

                        // Analisis giliran yang tertulis pada FEN,
                        // baik putih maupun hitam.
                        val bestMove = StockfishBridge.getBestMove(
                            fen,
                            depth = 12
                        )

                        if (
                            bestMove == null ||
                            bestMove.length < 4 ||
                            bestMove == "0000"
                        ) {
                            Log.e(TAG, "Stockfish gagal menghasilkan langkah")
                            updateStatus("Stockfish gagal, mencoba lagi")
                            nextAttemptAt =
                                System.currentTimeMillis() + RETRY_DELAY
                            continue
                        }

                        try {
                            val from = getSquareCenter(
                                bestMove.substring(0, 2),
                                boardRect
                            )

                            val to = getSquareCenter(
                                bestMove.substring(2, 4),
                                boardRect
                            )

                            mainHandler.post {
                                if (botEnabled) {
                                    OverlayService.overlayView?.drawArrow(
                                        from,
                                        to,
                                        fullWidth = boardRectScreenWidth,
                                        fullHeight = boardRectScreenHeight
                                    )
                                }
                            }

                            lastProcessedHash = currentHash

                            Log.d(TAG, "Move ditemukan: $bestMove")
                            updateStatus("Langkah ditemukan: $bestMove")

                        } catch (e: Exception) {
                            Log.e(TAG, "Koordinat langkah tidak valid", e)
                            updateStatus("Koordinat panah gagal")
                            nextAttemptAt =
                                System.currentTimeMillis() + RETRY_DELAY
                        }

                    }

                    Thread.sleep(250)

                } catch (e: InterruptedException) {
                    break

                } catch (e: Exception) {
                    Log.e(TAG, "Worker error", e)
                    updateStatus("Worker error: ${e.message}")
                    Thread.sleep(1000)

                } finally {
                    if (boardBitmap?.isRecycled == false) {
                        boardBitmap.recycle()
                    }

                    if (fullBitmap?.isRecycled == false) {
                        fullBitmap.recycle()
                    }
                }
            }

            running.set(false)
        }
    }

    private var boardRectScreenWidth = 0
    private var boardRectScreenHeight = 0

    private fun getBoardRect(
        screenWidth: Int,
        screenHeight: Int
    ): Rect {

        boardRectScreenWidth = screenWidth
        boardRectScreenHeight = screenHeight

        val top = (screenHeight * BOARD_TOP_RATIO).toInt()

        // Papan diasumsikan berbentuk persegi dan selebar layar,
        // sesuai screenshot referensi yang diberikan.
        val size = screenWidth

        val left = ((screenWidth - size) / 2).coerceAtLeast(0)
        val right = (left + size).coerceAtMost(screenWidth)
        val bottom = (top + size).coerceAtMost(screenHeight)

        return Rect(
            left,
            top.coerceIn(0, screenHeight),
            right,
            bottom
        )
    }

    private fun getBitmapHash(bitmap: Bitmap): Int {

        val sample = Bitmap.createScaledBitmap(
            bitmap,
            32,
            32,
            true
        )

        return try {
            val pixels = IntArray(32 * 32)

            sample.getPixels(
                pixels,
                0,
                32,
                0,
                0,
                32,
                32
            )

            pixels.contentHashCode()

        } finally {
            sample.recycle()
        }
    }

    private fun getSquareCenter(
        square: String,
        boardRect: Rect
    ): PointF {

        require(square.length == 2)
        require(square[0] in 'a'..'h')
        require(square[1] in '1'..'8')

        val file = square[0] - 'a'
        val rank = 8 - (square[1] - '0')

        val squareWidth = boardRect.width() / 8f
        val squareHeight = boardRect.height() / 8f

        val x = boardRect.left +
            file * squareWidth +
            squareWidth / 2f

        val y = boardRect.top +
            rank * squareHeight +
            squareHeight / 2f

        return PointF(x, y)
    }

    private fun updateStatus(message: String) {
        mainHandler.post {
            val manager = getSystemService(
                NotificationManager::class.java
            )

            manager.notify(
                NOTIFICATION_ID,
                createNotification(message)
            )
        }
    }

    private fun createNotification(message: String): Notification {
        return NotificationCompat.Builder(
            this,
            CHANNEL_ID
        )
            .setContentTitle("Chess Arrow")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Chess Arrow Service",
                NotificationManager.IMPORTANCE_LOW
            )

            getSystemService(
                NotificationManager::class.java
            ).createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {

        running.set(false)
        botEnabled = false

        worker?.interrupt()

        virtualDisplay?.release()
        virtualDisplay = null

        imageReader?.close()
        imageReader = null

        projection?.stop()
        projection = null

        StockfishBridge.shutdown()

        super.onDestroy()
    }
}
