package com.example.voiceassistant

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.text.method.ScrollingMovementMethod
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.util.Locale

class MainActivity : AppCompatActivity() {

    // For personal testing only. Never ship an app with an API key inside.
    private val apiKey = "PASTE_YOUR_API_KEY_HERE"

    private lateinit var replyText: TextView
    private lateinit var talkButton: Button
    private lateinit var recognizer: SpeechRecognizer
    private lateinit var tts: TextToSpeech

    private val client = OkHttpClient()
    private val history = JSONArray()
    private val conversationLog = StringBuilder()

    private var speechLanguage = "ta-IN"
    private var isTtsReady = false
    private var isTamilVoiceMissing = false
    private var inFlightCall: Call? = null

    private val systemPrompt =
        "You are a friendly voice assistant talking to the user on a phone call. " +
            "Everything you write is spoken aloud, so talk like a warm, smart friend. " +
            "Reply in Tamil script, in simple spoken Tamil with an occasional common English word, " +
            "the way people talk in daily life. If the user speaks English, reply in English. " +
            "Keep replies to one or two short sentences and one idea at a time. " +
            "Never use lists, bullet points, markdown, emojis or symbols. " +
            "Answer first, do not repeat the question back. " +
            "If the user shares bad news, say something kind before fixing it. " +
            "If you do not know something, say so honestly. " +
            "Ask one short, specific question when the user is unclear."

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        replyText = findViewById(R.id.replyText)
        talkButton = findViewById(R.id.talkButton)
        replyText.movementMethod = ScrollingMovementMethod()

        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts.setLanguage(Locale("ta", "IN"))
                if (result == TextToSpeech.LANG_MISSING_DATA ||
                    result == TextToSpeech.LANG_NOT_SUPPORTED
                ) {
                    isTamilVoiceMissing = true
                    isTtsReady = false
                    runOnUiThread {
                        updateDisplay(
                            "Tamil voice data is not installed. Please install Tamil (India) voice data in your phone settings."
                        )
                    }
                } else {
                    isTamilVoiceMissing = false
                    isTtsReady = true
                }
            } else {
                isTtsReady = false
                runOnUiThread {
                    updateDisplay("Could not initialize text-to-speech.")
                }
            }
        }

        recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        recognizer.setRecognitionListener(object : RecognitionListener {
            override fun onResults(results: Bundle?) {
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.trim()

                if (text.isNullOrEmpty()) {
                    updateDisplay("Could not hear you. Try again.")
                    return
                }

                conversationLog.append("You: ").append(text).append("\n")
                updateDisplay("Thinking...")
                askClaude(text)
            }

            override fun onError(error: Int) {
                // 12 = ERROR_LANGUAGE_NOT_SUPPORTED, 13 = ERROR_LANGUAGE_UNAVAILABLE (API 31+)
                if (speechLanguage == "ta-IN" && (error == 12 || error == 13)) {
                    speechLanguage = "en-IN"
                    updateDisplay("Tamil speech recognition is not supported on this device. Falling back to en-IN...")
                    startListening()
                    return
                }
                updateDisplay("Could not hear you. Try again.")
            }

            override fun onReadyForSpeech(params: Bundle?) {
                updateDisplay("Listening ($speechLanguage)...")
            }

            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onPartialResults(partialResults: Bundle?) {}
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })

        talkButton.setOnClickListener {
            if (::tts.isInitialized) {
                tts.stop()
            }

            if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO)
                != PackageManager.PERMISSION_GRANTED
            ) {
                ActivityCompat.requestPermissions(
                    this,
                    arrayOf(Manifest.permission.RECORD_AUDIO),
                    REQUEST_RECORD_AUDIO
                )
            } else {
                startListening()
            }
        }
    }

    private fun startListening() {
        if (::tts.isInitialized) {
            tts.stop()
        }

        if (!SpeechRecognizer.isRecognitionAvailable(this)) {
            updateDisplay("Speech recognition is not available on this phone.")
            return
        }

        recognizer.cancel()
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(
                RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
            )
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, speechLanguage)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, speechLanguage)
        }
        recognizer.startListening(intent)
    }

    private fun askClaude(userText: String) {
        if (apiKey.isBlank() || apiKey == "PASTE_YOUR_API_KEY_HERE") {
            updateDisplay("Please paste your Anthropic API key into MainActivity.kt.")
            return
        }

        inFlightCall?.cancel()
        removeTrailingUserMessage()
        history.put(JSONObject().put("role", "user").put("content", userText))

        val body = JSONObject()
            .put("model", "claude-sonnet-5-6")
            .put("max_tokens", 300)
            .put("system", systemPrompt)
            .put("messages", history)

        val request = Request.Builder()
            .url("https://api.anthropic.com/v1/messages")
            .addHeader("x-api-key", apiKey)
            .addHeader("anthropic-version", "2023-06-01")
            .addHeader("content-type", "application/json")
            .post(body.toString().toRequestBody("application/json".toMediaType()))
            .build()

        val call = client.newCall(request)
        inFlightCall = call

        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                runOnUiThread {
                    if (inFlightCall === call) {
                        inFlightCall = null
                    }
                    removeTrailingUserMessage()
                    if (!call.isCanceled()) {
                        updateDisplay("Network error: ${e.message ?: "Unknown error"}")
                    }
                }
            }

            override fun onResponse(call: Call, response: Response) {
                val raw = response.use { it.body?.string().orEmpty() }
                val isSuccessful = response.isSuccessful
                val statusCode = response.code

                if (!isSuccessful) {
                    val errorMsg = parseApiError(raw, statusCode)
                    runOnUiThread {
                        if (inFlightCall === call) {
                            inFlightCall = null
                        }
                        removeTrailingUserMessage()
                        updateDisplay("API error: $errorMsg")
                    }
                    return
                }

                val reply = parseReplyText(raw)
                runOnUiThread {
                    if (inFlightCall === call) {
                        inFlightCall = null
                    }

                    if (reply.isNullOrBlank()) {
                        removeTrailingUserMessage()
                        updateDisplay("Error: Could not read reply from response.")
                        return@runOnUiThread
                    }

                    history.put(JSONObject().put("role", "assistant").put("content", reply))
                    conversationLog.append("Assistant: ").append(reply).append("\n\n")

                    if (isTtsReady) {
                        updateDisplay()
                        tts.speak(reply, TextToSpeech.QUEUE_FLUSH, null, "reply")
                    } else if (isTamilVoiceMissing) {
                        updateDisplay(
                            "Tamil voice data is not installed. Please install Tamil (India) voice data in your phone settings."
                        )
                    } else {
                        updateDisplay()
                    }
                }
            }
        })
    }

    private fun removeTrailingUserMessage() {
        val lastIndex = history.length() - 1
        if (lastIndex >= 0) {
            val lastMessage = history.optJSONObject(lastIndex)
            if (lastMessage?.optString("role") == "user") {
                history.remove(lastIndex)
            }
        }
    }

    private fun parseReplyText(raw: String): String? {
        return try {
            val content = JSONObject(raw).getJSONArray("content")
            for (i in 0 until content.length()) {
                val block = content.getJSONObject(i)
                if (block.optString("type") == "text") {
                    return block.getString("text")
                }
            }
            content.optJSONObject(0)?.optString("text")
        } catch (_: Exception) {
            null
        }
    }

    private fun parseApiError(raw: String, statusCode: Int): String {
        return try {
            JSONObject(raw).getJSONObject("error").getString("message")
        } catch (_: Exception) {
            if (raw.isNotBlank()) "HTTP $statusCode: $raw" else "HTTP $statusCode"
        }
    }

    private fun updateDisplay(status: String? = null) {
        val textToShow = buildString {
            if (conversationLog.isNotEmpty()) {
                append(conversationLog.toString().trimEnd())
            }
            if (!status.isNullOrBlank()) {
                if (isNotEmpty()) append("\n\n")
                append(status)
            }
        }
        replyText.text = if (textToShow.isNotEmpty()) textToShow else "Tap Talk and speak"
        replyText.post {
            val layout = replyText.layout ?: return@post
            val scrollAmount = layout.getLineTop(replyText.lineCount) - replyText.height
            replyText.scrollTo(0, maxOf(scrollAmount, 0))
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQUEST_RECORD_AUDIO) {
            if (grantResults.firstOrNull() == PackageManager.PERMISSION_GRANTED) {
                startListening()
            } else {
                updateDisplay("Microphone permission is required to talk.")
            }
        }
    }

    override fun onDestroy() {
        inFlightCall?.cancel()
        if (::recognizer.isInitialized) {
            recognizer.destroy()
        }
        if (::tts.isInitialized) {
            tts.stop()
            tts.shutdown()
        }
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_RECORD_AUDIO = 1
    }
}
