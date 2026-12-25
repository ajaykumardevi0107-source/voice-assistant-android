# VoiceAssistant (Android - Kotlin)

An Android voice assistant app in Kotlin using classic Android Views (`LinearLayout`, `TextView`, `Button`). Tap **Talk**, speak in Tamil (`ta-IN`) or English (`en-IN` fallback), send your speech to the Anthropic Messages API (`claude-sonnet-5-6`), and hear the spoken reply via Android `TextToSpeech` (`Locale("ta", "IN")`).

## Setup

1. Open this folder in **Android Studio** and wait for Gradle sync to finish.
2. Open `app/src/main/java/com/example/voiceassistant/MainActivity.kt` and replace `"PASTE_YOUR_API_KEY_HERE"` with your Anthropic API key from [console.anthropic.com](https://console.anthropic.com).
   > **Note:** Putting an API key directly in client code is for personal testing only. Never ship a release app with an API key inside.
3. Connect an Android phone (Android 8 / API 26 or higher) with **USB debugging** enabled, or start an emulator.
4. *(Optional)* To hear Tamil replies, install **Tamil (India)** voice data under **Settings > Text-to-speech output** on your phone.
5. Click **Run** in Android Studio, tap **Talk**, grant microphone permission, and speak.
