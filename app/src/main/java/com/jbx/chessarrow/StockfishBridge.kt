
package com.jbx.chessarrow

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.BufferedWriter
import java.io.File
import java.io.InputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

object StockfishBridge {

    private const val TAG = "StockfishBridge"

    /*
     * URL lama dari kode kamu.
     *
     * Belum terverifikasi valid sebagai binary Android.
     * Ganti dengan URL direct download binary Android ARM64
     * yang benar-benar kompatibel.
     */
    private const val ENGINE_URL =
        "https://github.com/official-stockfish/Stockfish/releases/download/sf_16.1/stockfish-android-armv8"

    private const val MIN_FILE_SIZE = 100_000L

    private const val DOWNLOAD_TIMEOUT = 30000
    private const val ENGINE_TIMEOUT = 15000
    private const val SEARCH_TIMEOUT = 30000

    private var engineProcess: Process? = null
    private var writer: BufferedWriter? = null

    private val outputQueue = LinkedBlockingQueue<String>()

    private val lock = Any()

    @Volatile
    private var initialized = false

    @Volatile
    private var initializing = false

    @Volatile
    private var lastError = "Belum diinisialisasi"

    private lateinit var engineFile: File

    fun init(context: Context) {
        synchronized(lock) {
            if (initialized || initializing) return
            initializing = true
        }

        Thread {
            try {
                engineFile = File(
                    context.applicationContext.filesDir,
                    "stockfish"
                )

                if (!isValidBinary(engineFile)) {
                    Log.d(TAG, "Binary belum tersedia, mulai download")

                    if (engineFile.exists()) {
                        engineFile.delete()
                    }

                    downloadEngine(engineFile)
                }

                if (!isValidBinary(engineFile)) {
                    throw Exception(
                        "Binary Stockfish tidak valid atau bukan ARM64 Android"
                    )
                }

                if (!engineFile.setExecutable(true, true)) {
                    throw Exception(
                        "Gagal memberikan izin executable"
                    )
                }

                startEngine()

                sendCommand("uci")

                if (!waitForToken("uciok", ENGINE_TIMEOUT)) {
                    throw Exception(
                        "Stockfish tidak memberikan respons uciok"
                    )
                }

                sendCommand("isready")

                if (!waitForToken("readyok", ENGINE_TIMEOUT)) {
                    throw Exception(
                        "Stockfish tidak memberikan respons readyok"
                    )
                }

                initialized = true
                lastError = ""

                Log.d(TAG, "Stockfish berhasil diinisialisasi")

            } catch (e: Exception) {
                initialized = false
                lastError = e.message ?: "Kesalahan tidak diketahui"

                Log.e(TAG, "Inisialisasi gagal: $lastError", e)

                stopEngine()

            } finally {
                initializing = false
            }

        }.start()
    }

    private fun downloadEngine(destination: File) {

        val url = URL(ENGINE_URL)

        val connection = url.openConnection() as HttpURLConnection

        connection.connectTimeout = DOWNLOAD_TIMEOUT
        connection.readTimeout = DOWNLOAD_TIMEOUT
        connection.requestMethod = "GET"
        connection.instanceFollowRedirects = true
        connection.setRequestProperty(
            "User-Agent",
            "ChessArrow-Android"
        )

        try {

            val responseCode = connection.responseCode

            if (responseCode !in 200..299) {
                throw Exception(
                    "Download gagal. HTTP $responseCode"
                )
            }

            val tempFile = File(
                destination.parentFile,
                "stockfish.download"
            )

            if (tempFile.exists()) {
                tempFile.delete()
            }

            connection.inputStream.use { input ->
                tempFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }

            if (!isValidBinary(tempFile)) {
                tempFile.delete()

                throw Exception(
                    "File hasil download bukan binary ARM64 ELF yang valid"
                )
            }

            if (destination.exists()) {
                destination.delete()
            }

            if (!tempFile.renameTo(destination)) {
                tempFile.delete()

                throw Exception(
                    "Gagal memindahkan file Stockfish"
                )
            }

            Log.d(
                TAG,
                "Download selesai: ${destination.length()} bytes"
            )

        } finally {
            connection.disconnect()
        }
    }

    /*
     * Memeriksa:
     * - File tersedia
     * - Ukuran minimal
     * - Format ELF
     * - Arsitektur AArch64 (ARM64)
     */
    private fun isValidBinary(file: File): Boolean {

        if (!file.exists()) return false

        if (!file.isFile) return false

        if (file.length() < MIN_FILE_SIZE) return false

        if (!Build.SUPPORTED_ABIS.contains("arm64-v8a")) {
            Log.e(TAG, "Perangkat tidak mendukung ARM64")
            return false
        }

        return try {
            file.inputStream().use { input ->

                val header = ByteArray(20)

                if (input.read(header) != header.size) {
                    return false
                }

                // ELF magic
                val isElf =
                    header[0] == 0x7F.toByte() &&
                    header[1] == 'E'.code.toByte() &&
                    header[2] == 'L'.code.toByte() &&
                    header[3] == 'F'.code.toByte()

                if (!isElf) return false

                // ELFCLASS64
                if (header[4] != 2.toByte()) return false

                // e_machine = EM_AARCH64 (183)
                val machine =
                    (header[18].toInt() and 0xFF) or
                    ((header[19].toInt() and 0xFF) shl 8)

                machine == 183
            }

        } catch (e: Exception) {
            Log.e(TAG, "Pemeriksaan binary gagal", e)
            false
        }
    }

    private fun startEngine() {

        outputQueue.clear()

        engineProcess = ProcessBuilder(
            engineFile.absolutePath
        )
            .redirectErrorStream(true)
            .start()

        writer = BufferedWriter(
            OutputStreamWriter(
                engineProcess!!.outputStream
            )
        )

        val process = engineProcess!!

        Thread {
            try {
                process.inputStream.bufferedReader().use { reader ->
                    while (true) {
                        val line = reader.readLine() ?: break

                        outputQueue.offer(line)

                        Log.d(TAG, "ENGINE: $line")
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Reader engine error", e)
            }
        }.start()
    }

    private fun sendCommand(command: String) {
        val currentWriter = writer
            ?: throw Exception("Engine belum berjalan")

        currentWriter.write(command)
        currentWriter.newLine()
        currentWriter.flush()

        Log.d(TAG, "SEND: $command")
    }

    private fun waitForToken(
        token: String,
        timeout: Long
    ): Boolean {

        val deadline = System.currentTimeMillis() + timeout

        while (System.currentTimeMillis() < deadline) {

            if (engineProcess?.isAlive != true) {
                throw Exception("Proses Stockfish berhenti")
            }

            val remaining =
                deadline - System.currentTimeMillis()

            val line = outputQueue.poll(
                remaining.coerceAtLeast(1),
                TimeUnit.MILLISECONDS
            ) ?: return false

            if (line.trim() == token) {
                return true
            }
        }

        return false
    }

    fun getBestMove(
        fen: String,
        depth: Int = 12
    ): String? {

        synchronized(lock) {

            if (!initialized) {
                Log.e(TAG, "Engine belum siap: $lastError")
                return null
            }

            return try {

                if (engineProcess?.isAlive != true) {
                    initialized = false
                    throw Exception("Proses Stockfish sudah mati")
                }

                outputQueue.clear()

                sendCommand("ucinewgame")
                sendCommand("isready")

                if (!waitForToken("readyok", ENGINE_TIMEOUT)) {
                    throw Exception("Engine tidak siap")
                }

                sendCommand("position fen $fen")
                sendCommand("go depth ${depth.coerceIn(1, 30)}")

                val deadline =
                    System.currentTimeMillis() + SEARCH_TIMEOUT

                while (System.currentTimeMillis() < deadline) {

                    val remaining =
                        deadline - System.currentTimeMillis()

                    val line = outputQueue.poll(
                        remaining.coerceAtLeast(1),
                        TimeUnit.MILLISECONDS
                    ) ?: break

                    if (line.startsWith("bestmove ")) {

                        val move = line
                            .removePrefix("bestmove ")
                            .trim()
                            .split(" ")
                            .firstOrNull()

                        if (
                            move.isNullOrBlank() ||
                            move == "(none)" ||
                            move == "0000"
                        ) {
                            Log.e(TAG, "Best move tidak tersedia")
                            return null
                        }

                        Log.d(TAG, "BEST MOVE: $move")

                        return move
                    }
                }

                throw Exception("Waktu pencarian Stockfish habis")

            } catch (e: Exception) {

                lastError = e.message ?: "Kesalahan engine"

                Log.e(TAG, "Analisis gagal: $lastError", e)

                initialized = false
                stopEngine()

                null
            }
        }
    }

    fun getStatus(): String {
        return when {
            initialized -> "Stockfish siap"
            initializing -> "Stockfish sedang disiapkan"
            else -> "Stockfish gagal: $lastError"
        }
    }

    private fun stopEngine() {

        try {
            writer?.write("quit")
            writer?.newLine()
            writer?.flush()
        } catch (_: Exception) {
        }

        try {
            engineProcess?.destroy()
        } catch (_: Exception) {
        }

        try {
            if (engineProcess?.isAlive == true) {
                engineProcess?.destroyForcibly()
            }
        } catch (_: Exception) {
        }

        writer = null
        engineProcess = null

        outputQueue.clear()
        initialized = false
    }

    fun shutdown() {
        synchronized(lock) {
            stopEngine()
        }
    }
}
