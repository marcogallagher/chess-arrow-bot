package com.jbx.chessarrow

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

object BoardReader {
    // =======================================================
    // MASUKIN API KEY GROQ LO DI SINI (yang diawali gsk_)
    private const val API_KEY = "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"
    // =======================================================
    
    private const val API_URL = "https://api.groq.com/openai/v1/chat/completions"
    private var lastFen = ""

    fun processFrame(boardBmp: Bitmap): String {
        val outputStream = ByteArrayOutputStream()
        // Kompres ke JPEG kualitas 70 biar ringan
        boardBmp.compress(Bitmap.CompressFormat.JPEG, 70, outputStream)
        val base64Image = Base64.encodeToString(outputStream.toByteArray(), Base64.NO_WRAP)

        val fen = askGroq(base64Image)
        
        if (fen.isNotEmpty() && fen != lastFen) {
            lastFen = fen
            Log.d("BoardReader", "FEN dari AI: $fen")
            return fen
        }
        return ""
    }

    private fun askGroq(base64Image: String): String {
        try {
            val url = URL(API_URL)
            val conn = url.openConnection() as HttpURLConnection
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $API_KEY")
            conn.doOutput = true
            conn.connectTimeout = 15000
            conn.readTimeout = 15000

            val prompt = "Analyze this chess board image. Return ONLY the FEN string, nothing else. No markdown, no backticks. Just the FEN. Include whose turn it is (w or b) as the second field."

            val jsonBody = JSONObject()
            jsonBody.put("model", "qwen-3.8-27b") // Model Vision Groq
            jsonBody.put("temperature", 0.1)
            
            val messages = JSONArray()
            val userMessage = JSONObject()
            userMessage.put("role", "user")
            
            val contentArray = JSONArray()
            
            val textObj = JSONObject()
            textObj.put("type", "text")
            textObj.put("text", prompt)
            contentArray.put(textObj)
            
            val imgObj = JSONObject()
            imgObj.put("type", "image_url")
            val imgUrlObj = JSONObject()
            imgUrlObj.put("url", "data:image/jpeg;base64,$base64Image")
            imgObj.put("image_url", imgUrlObj)
            contentArray.put(imgObj)
            
            userMessage.put("content", contentArray)
            messages.put(userMessage)
            jsonBody.put("messages", messages)

            val writer = OutputStreamWriter(conn.outputStream)
            writer.write(jsonBody.toString())
            writer.flush()
            writer.close()

            if (conn.responseCode == 200) {
                val response = conn.inputStream.bufferedReader().use { it.readText() }
                val jsonResponse = JSONObject(response)
                val content = jsonResponse.getJSONArray("choices")
                    .getJSONObject(0)
                    .getJSONObject("message")
                    .getString("content")
                
                return content.replace("```", "").replace("FEN:", "").trim()
            } else {
                Log.e("BoardReader", "Groq Error: ${conn.responseCode} - ${conn.errorStream?.bufferedReader()?.readText()}")
            }
        } catch (e: Exception) {
            Log.e("BoardReader", "API Error: ${e.message}")
        }
        return ""
    }
}
