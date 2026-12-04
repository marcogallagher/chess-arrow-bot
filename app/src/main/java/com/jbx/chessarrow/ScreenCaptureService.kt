package com.jbx.chessarrow

import android.app.*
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

    companion object {
        @Volatile
        var botEnabled = false

        private const val CHANNEL_ID = "bot_channel"
        private const val NOTIFICATION_ID = 1

        // Resolusi referensi awal.
        private const val REF_WIDTH = 720f
        private const val REF_HEIGHT = 1600f

        // Area papan pada screenshot referensi.
        private const val BOARD_LEFT = 0f
        private const val BOARD_TOP = 458f
        private const val BOARD_RIGHT = 720f
        private const val BOARD_BOTTOM = 1178f

        // Sisi pemain yang dianalisis.
        private const val USER_SIDE = "w"
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()

        createNotificationChannel()

        // Inisialisasi Stockfish.
        StockfishBridge.init(this)
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int
    ): Int {

        val notification = NotificationCompat.Builder(
            this,
            CHANNEL_ID
        )
            .setContentTitle("Chess Arrow Aktif")
            .setContentText("Menunggu papan catur...")
            .setSmallIcon(android.R.drawable.ic_menu_camera)
            .setOngoing(true)
            .build()

        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }

        val resultCode = intent?.getIntExtra("resultCode", -1) ?: -1

        val data = if (Build.VERSION.SDK_INT >= 33) {
            intent?.getParcelableExtra("data", Intent::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent?.getParcelableExtra("data")
        }

        if (resultCode != Activity.RESULT_OK || data == null) {
            Log.e("ChessCapture", "Permission screen capture tidak valid")
            stopSelf()
            return START_NOT_STICKY
        }

        if (projection != null) {
            Log.w("ChessCapture", "Projection sudah aktif")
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

            imageReader = ImageReader.newInstance(
                width,
                height,
                PixelFormat.RGBA_8888,
                3
            )

            mediaProjection.registerCallback(
                object : MediaProjection.Callback() {

                    override fun onStop() {
                        Log.d("ChessCapture", "Projection stopped")
                        stopSelf()
                    }

                },
                Handler(Looper.getMainLooper())
            )

            virtualDisplay = mediaProjection.createVirtualDisplay(
                "ChessArrowCapture",
                width,
                height,
                density,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                imageReader!!.surface,
                null,
                null
            )

            if (virtualDisplay == null) {
                throw IllegalStateException("VirtualDisplay gagal dibuat")
            }

            startBotLoop()

            Log.d(
                "ChessCapture",
                "Capture aktif: ${width}x$height"
            )

        } catch (e: Exception) {

            Log.e(
                "ChessCapture",
                "Projection error",
                e
            )

            stopSelf()
        }
    }

    private fun startBotLoop() {

        if (!running.compareAndSet(false, true)) return

        worker = thread(
            name = "ChessArrowWorker"
        ) {

            var lastHash = 0
            var stableCount = 0
            var lastProcessedHash = 0

            while (running.get()) {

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

                    val fullBitmap = try {

                        val plane = image.planes[0]
                        val buffer = plane.buffer

                        val pixelStride = plane.pixelStride
                        val rowStride = plane.rowStride

                        val paddedWidth =
                            rowStride / pixelStride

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
                        fullBitmap.recycle()
                        throw IllegalStateException(
                            "Area papan tidak valid"
                        )
                    }

                    val boardBitmap = Bitmap.createBitmap(
                        fullBitmap,
                        boardRect.left,
                        boardRect.top,
                        boardRect.width(),
                        boardRect.height()
                    )

                    fullBitmap.recycle()

                    val currentHash = getBitmapHash(boardBitmap)

                    if (currentHash == lastHash) {
                        stableCount++
                    } else {
                        stableCount = 0
                        lastHash = currentHash
                    }

                    if (
                        stableCount >= 3 &&
                        currentHash != lastProcessedHash
                    ) {

                        stableCount = 0
                        lastProcessedHash = currentHash

                        Log.d(
                            "ChessCapture",
                            "Papan stabil, membaca posisi..."
                        )

                        val fen = try {
                            BoardReader.processFrame(boardBitmap)
                        } finally {
                            boardBitmap.recycle()
                        }

                        if (fen.isNotEmpty()) {

                            Log.d(
                                "ChessCapture",
                                "FEN: $fen"
                            )

                            val fields = fen.split(Regex("\\s+"))

                            if (fields.size == 6) {

                                val sideToMove = fields[1]

                                if (sideToMove == USER_SIDE) {

                                    val bestMove =
                                        StockfishBridge.getBestMove(
                                            fen,
                                            depth = 12
                                        )

                                    if (
                                        bestMove != null &&
                                        bestMove.length >= 4 &&
                                        bestMove != "0000"
                                    ) {

                                        val from = getSquareCenter(
                                            bestMove.substring(0, 2),
                                            boardRect
                                        )

                                        val to = getSquareCenter(
                                            bestMove.substring(2, 4),
                                            boardRect
                                        )

                                        Handler(
                                            Looper.getMainLooper()
                                        ).post {

                                            if (botEnabled) {
                                                OverlayService.overlayView
                                                    ?.drawArrow(from, to)
                                            }
                                        }

                                        Log.d(
                                            "ChessCapture",
                                            "Move: $bestMove"
                                        )

                                    } else {
                                        clearArrow()
                                    }

                                } else {
                                    clearArrow()
                                }
                            }

                        } else {
                            Log.w(
                                "ChessCapture",
                                "FEN kosong atau tidak valid"
                            )
                        }

                    } else {
                        boardBitmap.recycle()
                    }

                    Thread.sleep(300)

                } catch (e: InterruptedException) {
                    break

                } catch (e: Exception) {

                    Log.e(
                        "ChessCapture",
                        "Worker error",
                        e
                    )

                    Thread.sleep(1000)
                }
            }

            running.set(false)
        }
    }

    private fun getBoardRect(
        screenWidth: Int,
        screenHeight: Int
    ): Rect {

        val scaleX = screenWidth / REF_WIDTH
        val scaleY = screenHeight / REF_HEIGHT

        val left = (BOARD_LEFT * scaleX).toInt()
        val top = (BOARD_TOP * scaleY).toInt()
        val right = (BOARD_RIGHT * scaleX).toInt()
        val bottom = (BOARD_BOTTOM * scaleY).toInt()

        return Rect(
            left.coerceIn(0, screenWidth),
            top.coerceIn(0, screenHeight),
            right.coerceIn(0, screenWidth),
            bottom.coerceIn(0, screenHeight)
        )
    }

    private fun getBitmapHash(bitmap: Bitmap): Int {

        val sample = Bitmap.createScaledBitmap(
            bitmap,
            32,
            32,
            true
        )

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

        sample.recycle()

        return pixels.contentHashCode()
    }

    private fun getSquareCenter(
        square: String,
        boardRect: Rect
    ): PointF {

        require(square.length >= 2)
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

    private fun clearArrow() {

        Handler(Looper.getMainLooper()).post {
            OverlayService.overlayView?.clearArrow()
        }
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
