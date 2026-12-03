package com.jbx.chessarrow

import android.content.Context
import android.util.Log
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.URL

object StockfishBridge {
    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var reader: BufferedReader? = null

    fun init(context: Context) {
        Thread {
            try {
                val binaryFile = File(context.filesDir, "stockfish")
                
                // Download otomatis pas pertama dibuka
                if (!binaryFile.exists() || binaryFile.length() < 1000000L) {
                    Log.d("Stockfish", "Downloading engine...")
                    val url = URL("https://github.com/official-stockfish/Stockfish/releases/download/sf_16.1/stockfish-android-armv8")
                    url.openStream().use { input ->
                        binaryFile.outputStream().use { output ->
                            input.copyTo(output)
                        }
                    }
                    binaryFile.setExecutable(true)
                    Log.d("Stockfish", "Download complete!")
                }

                val pb = ProcessBuilder(binaryFile.absolutePath)
                pb.redirectErrorStream(true)
                process = pb.start()

                writer = BufferedWriter(OutputStreamWriter(process!!.outputStream))
                reader = BufferedReader(InputStreamReader(process!!.inputStream))

                send("uci")
                waitFor("uciok")
            } catch (e: Exception) {
                Log.e("Stockfish", "Init error: ${e.message}")
            }
        }.start()
    }

    private fun send(command: String) {
        try {
            writer?.write("$command\n")
            writer?.flush()
        } catch (e: Exception) {
            Log.e("Stockfish", "Send error: $e")
        }
    }

    private fun waitFor(token: String) {
        try {
            while (true) {
                val line = reader?.readLine() ?: break
                if (line.contains(token)) break
            }
        } catch (e: Exception) {}
    }

    fun getBestMove(fen: String, depth: Int = 12): String? {
        send("position fen $fen")
        send("go depth $depth")
        try {
            while (true) {
                val line = reader?.readLine() ?: return null
                if (line.startsWith("bestmove")) {
                    return line.split(" ")[1]
                }
            }
        } catch (e: Exception) {
            Log.e("Stockfish", "Get move error: $e")
        }
        return null
    }
}
