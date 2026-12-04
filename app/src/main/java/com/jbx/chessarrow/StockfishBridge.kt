package com.jbx.chessarrow

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object StockfishBridge {

    private const val TAG = "Stockfish"

    private const val ENGINE_URL =
        "https://github.com/official-stockfish/Stockfish/releases/download/sf_16.1/stockfish-android-armv8"

    private val lock = Any()

    @Volatile
    private var process: Process? = null

    @Volatile
    private var writer: BufferedWriter? = null

    @Volatile
    private var reader: BufferedReader? = null

    @Volatile
    private var engineReady = false

    @Volatile
    private var initializing = false

    @Volatile
    private var readyLatch = CountDownLatch(1)

    fun init(context: Context) {

        synchronized(lock) {

            if (initializing ||
                (process?.isAlive == true && engineReady)
            ) {
                return
            }

            initializing = true
            engineReady = false
            readyLatch = CountDownLatch(1)
        }

        Thread {

            try {

                val engineFile = File(
                    context.filesDir,
                    "stockfish"
                )

                if (!engineFile.exists() ||
                    engineFile.length() < 1_000_000L
                ) {

                    Log.d(TAG, "Downloading engine...")

                    val connection = URL(ENGINE_URL)
                        .openConnection() as HttpURLConnection

                    try {

                        connection.connectTimeout = 30000
                        connection.readTimeout = 60000

                        connection.inputStream.use { input ->

                            val tempFile = File(
                                context.filesDir,
                                "stockfish.download"
                            )

                            tempFile.outputStream().use { output ->
                                input.copyTo(output)
                            }

                            if (tempFile.length() < 1_000_000L) {
                                tempFile.delete()
                                throw IllegalStateException(
                                    "Engine download tidak lengkap"
                                )
                            }

                            if (engineFile.exists()) {
                                engineFile.delete()
                            }

                            if (!tempFile.renameTo(engineFile)) {
                                throw IllegalStateException(
                                    "Gagal menyimpan engine"
                                )
                            }
                        }

                    } finally {
                        connection.disconnect()
                    }
                }

                if (!engineFile.setExecutable(true, true) &&
                    !engineFile.canExecute()
                ) {
                    throw IllegalStateException(
                        "Engine tidak bisa dieksekusi"
                    )
                }

                val newProcess = ProcessBuilder(
                    engineFile.absolutePath
                )
                    .redirectErrorStream(true)
                    .start()

                synchronized(lock) {

                    process = newProcess

                    writer = BufferedWriter(
                        OutputStreamWriter(
                            newProcess.outputStream
                        )
                    )

                    reader = BufferedReader(
                        InputStreamReader(
                            newProcess.inputStream
                        )
                    )

                    sendCommand("uci")

                    if (!waitForToken("uciok", 15000)) {
                        throw IllegalStateException(
                            "Stockfish tidak memberikan uciok"
                        )
                    }

                    sendCommand("isready")

                    if (!waitForToken("readyok", 15000)) {
                        throw IllegalStateException(
                            "Stockfish tidak memberikan readyok"
                        )
                    }

                    engineReady = true
                    initializing = false

                    Log.d(TAG, "Stockfish siap!")
                }

            } catch (e: Exception) {

                Log.e(
                    TAG,
                    "Initialization failed",
                    e
                )

                synchronized(lock) {
                    engineReady = false
                    initializing = false

                    process?.destroy()
                    process = null
                    writer = null
                    reader = null
                }

            } finally {
                readyLatch.countDown()
            }

        }.start()
    }

    private fun sendCommand(command: String) {

        writer?.apply {
            write(command)
            newLine()
            flush()
        }
    }

    private fun waitForToken(
        token: String,
        timeoutMs: Long
    ): Boolean {

        val start = System.currentTimeMillis()

        while (
            System.currentTimeMillis() - start < timeoutMs
        ) {

            val line = reader?.readLine() ?: return false

            Log.d(TAG, line)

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

        if (!readyLatch.await(30, TimeUnit.SECONDS)) {
            Log.e(TAG, "Stockfish initialization timeout")
            return null
        }

        if (!engineReady) {
            Log.e(TAG, "Stockfish belum siap")
            return null
        }

        synchronized(lock) {

            try {

                if (process?.isAlive != true) {
                    engineReady = false
                    return null
                }

                sendCommand("ucinewgame")
                sendCommand("isready")

                if (!waitForToken("readyok", 10000)) {
                    return null
                }

                sendCommand("position fen $fen")

                sendCommand(
                    "go depth ${depth.coerceIn(1, 20)}"
                )

                val start = System.currentTimeMillis()

                while (
                    System.currentTimeMillis() - start < 30000
                ) {

                    val line = reader?.readLine() ?: return null

                    Log.d(TAG, line)

                    if (line.startsWith("bestmove")) {

                        val result = line
                            .trim()
                            .split(Regex("\\s+"))
                            .getOrNull(1)

                        if (
                            result == null ||
                            result == "0000" ||
                            result == "(none)"
                        ) {
                            return null
                        }

                        return result
                    }
                }

                Log.e(TAG, "Analysis timeout")

            } catch (e: Exception) {

                Log.e(
                    TAG,
                    "Analysis error",
                    e
                )
            }
        }

        return null
    }

    fun shutdown() {

        synchronized(lock) {

            try {
                writer?.let {
                    it.write("quit\n")
                    it.flush()
                }
            } catch (_: Exception) {
            }

            try {
                process?.destroy()
            } catch (_: Exception) {
            }

            process = null
            writer = null
            reader = null

            engineReady = false
            initializing = false

            readyLatch.countDown()
        }

        Log.d(TAG, "Stockfish stopped")
    }
}
