package com.jbx.chessarrow

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

object BoardReader {

    private const val API_KEY =
        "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"

    private const val API_URL =
        "https://api.groq.com/openai/v1/chat/completions"

    private const val MODEL =
        "qwen/qwen3.8-27b"

    fun processFrame(boardBmp: Bitmap): String {

        if (API_KEY.startsWith("ISI_")) {
            Log.e("BoardReader", "API key belum diisi")
            return ""
        }

        val output = ByteArrayOutputStream()

        return try {

            boardBmp.compress(
                Bitmap.CompressFormat.JPEG,
                75,
                output
            )

            val base64 = Base64.encodeToString(
                output.toByteArray(),
                Base64.NO_WRAP
            )

            val result = askGroq(base64)

            if (isValidFen(result)) {
                Log.d("BoardReader", "FEN: $result")
                result
            } else {
                Log.e("BoardReader", "FEN tidak valid: $result")
                ""
            }

        } catch (e: Exception) {
            Log.e(
                "BoardReader",
                "Processing error: ${e.message}"
            )
            ""
        } finally {
            output.close()
        }
    }

    private fun isValidFen(fen: String): Boolean {

        val parts = fen.trim().split(Regex("\\s+"))

        if (parts.size != 6) return false

        if (parts[1] !in listOf("w", "b")) return false

        if (!Regex("^(?:-|K?Q?k?q?)$").matches(parts[2])) {
            return false
        }

        if (!Regex("^(?:-|[a-h][36])$").matches(parts[3])) {
            return false
        }

        if (parts[4].toIntOrNull() == null) return false
        if (parts[5].toIntOrNull() == null) return false

        val ranks = parts[0].split("/")

        if (ranks.size != 8) return false

        for (rank in ranks) {

            var count = 0

            for (character in rank) {
                if (character in '1'..'8') {
                    count += character.digitToInt()
                } else if (character in "prnbqkPRNBQK") {
                    count++
                } else {
                    return false
                }
            }

            if (count != 8) return false
        }

        if (parts[0].count { it == 'K' } != 1) return false
        if (parts[0].count { it == 'k' } != 1) return false

        return true
    }

    private fun askGroq(base64Image: String): String {

        val connection = URL(API_URL).openConnection()
            as HttpURLConnection

        try {

            connection.requestMethod = "POST"

            connection.setRequestProperty(
                "Content-Type",
                "application/json"
            )

            connection.setRequestProperty(
                "Authorization",
                "Bearer $API_KEY"
            )

            connection.connectTimeout = 20000
            connection.readTimeout = 30000
            connection.doOutput = true

            val prompt = """
                Analyze this chessboard image.

                Return ONLY a valid FEN string.
                No markdown.
                No explanation.
                No code blocks.

                Include the correct side to move.
                Use w or b as the second FEN field.

                If the board cannot be identified confidently,
                return INVALID.
            """.trimIndent()

            val content = JSONArray().apply {

                put(
                    JSONObject().apply {
                        put("type", "text")
                        put("text", prompt)
                    }
                )

                put(
                    JSONObject().apply {
                        put("type", "image_url")

                        put(
                            "image_url",
                            JSONObject().apply {
                                put(
                                    "url",
                                    "data:image/jpeg;base64,$base64Image"
                                )
                            }
                        )
                    }
                )
            }

            val messages = JSONArray().put(
                JSONObject().apply {
                    put("role", "user")
                    put("content", content)
                }
            )

            val body = JSONObject().apply {
                put("model", MODEL)
                put("temperature", 0.1)
                put("max_completion_tokens", 300)
                put("messages", messages)
            }

            connection.outputStream.use { stream ->
                stream.write(body.toString().toByteArray(Charsets.UTF_8))
            }

            val responseCode = connection.responseCode

            if (responseCode != 200) {

                val error = connection.errorStream
                    ?.bufferedReader()
                    ?.use { it.readText() }

                Log.e(
                    "BoardReader",
                    "Groq HTTP $responseCode: $error"
                )

                return ""
            }

            val response = connection.inputStream
                .bufferedReader()
                .use { it.readText() }

            val result = JSONObject(response)
                .getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")

            return result
                .replace("```", "")
                .replace("FEN:", "")
                .trim()

        } finally {
            connection.disconnect()
        }
    }
}
