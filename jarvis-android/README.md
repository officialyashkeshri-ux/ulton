# JARVIS AI: Android personal assistant

A native Android assistant written in Kotlin with Jetpack Compose. It listens ("Hey Jarvis"), understands English, Hindi and Hinglish, thinks with Google Gemini, speaks back, looks at your screen when you ask, and carries out real phone actions. Every action goes through Android permissions and a safety layer.

<p>
<img src="docs/screenshots/01-dashboard.png" width="200"> <img src="docs/screenshots/02-core-phases.png" width="200">
<img src="docs/screenshots/04-automation.png" width="200"> <img src="docs/screenshots/10-privacy.png" width="200">
</p>

> These screenshots were rendered from the real Compose screens by the automated UI tests (`UiScreenshotTest`). They are not mock-ups.

---

## 1. Install the APK

1. Copy `dist/JarvisAI-1.0.0-debug.apk` to your phone (Android 8.0 / API 26 or newer).
2. Open it and allow "Install unknown apps" for your file manager or browser when Android asks.
   With a USB cable you can run `adb install -r dist/JarvisAI-1.0.0-debug.apk` instead.
3. Open **JARVIS AI**, tap **Allow microphone**, then **Add Gemini key**.

SHA-256 of the included APK: `5b632e84e1ea05a283205c81a0ec4bae991f4a1a0336fe84afa1225d2091d206`

### First-run setup (about two minutes)

| Step | Where | Why |
|---|---|---|
| Microphone + notifications | Dashboard → *Allow microphone* | Hearing you; the visible background-listening notification |
| Gemini API key | Menu → **AI Brain Settings** → paste key → *Save & test* | Conversation, reasoning, screen vision. Free key: <https://aistudio.google.com/apikey> |
| Accessibility service (recommended) | Menu → **Permissions** → *Accessibility service* → turn on "JARVIS AI controls" | Back/recents/notification panel, tapping buttons, scrolling, typing, reading the screen, instant screenshots, opening apps from the background, pressing WhatsApp *Send* after you confirm |
| Contacts | Permissions → *Contacts* | Find people by name for WhatsApp / SMS / dialer |
| Notification access | Permissions → *Notification access* | Control and name what's playing; "read my notifications" |
| Screen vision | Menu → **Privacy Center** → *Screen vision* | Off by default; needed for "What's on my screen?" |
| Wake word | Dashboard → *Wake* button (or Voice Settings) | Background "Hey Jarvis" listening |

Phone commands such as opening apps, torch, volume, timers, alarms, battery and settings work **offline without a Gemini key**. Open questions need the key.

---

## 2. Things to say

| English | हिन्दी | Hinglish |
|---|---|---|
| Hey Jarvis, open YouTube | यूट्यूब खोलो | youtube kholo |
| Find Minecraft survival videos *(follow-up, searches inside YouTube)* | यूट्यूब पर गाने चलाओ | youtube pe minecraft videos dikhao |
| Actually, open Chrome instead | नहीं, क्रोम खोलो | nahi, chrome kholo |
| Turn on the flashlight | टॉर्च चालू करो | torch on karo |
| Volume up / set volume to 40 | आवाज़ बढ़ाओ | volume badhao |
| Set a timer for 5 minutes | पांच मिनट का टाइमर लगाओ | 10 minute ka timer lagao |
| Wake me up at 6:30 am | सुबह सात बजे का अलार्म लगाओ | saade 6 baje ka alarm |
| What's my battery? | बैटरी कितनी है | battery kitni hai |
| Open Wi-Fi settings | वाईफाई सेटिंग खोलो | bluetooth on karo |
| Next song / pause | अगला गाना | gaana roko |
| Send a WhatsApp message to Rahul saying I'm late | राहुल को मैसेज भेजो कि मैं आ रहा हूँ | rahul ko message bhejo ki main late aaunga |
| Call Mom | माँ को कॉल करो | mummy ko call karo |
| What's on my screen? / Explain this page | स्क्रीन पर क्या है | screen pe kya hai |
| Read this text / Tap on Sign in / Scroll down | होम स्क्रीन पर जाओ | home jao |
| Remember that my favourite music is lo-fi | | yaad rakhna ki mera favourite game minecraft hai |
| *anything else*: "Plan a 20-minute workout", "Explain black holes simply" | | |

Say **"stop"**, **"bas"** or **"रुको"** to cut JARVIS off. Tapping the core while it speaks interrupts it and listens again. **E-STOP** on the dashboard halts everything.

---

## 3. What is implemented

| Area | Implementation |
|---|---|
| **Voice in** | `SpeechRecognizer` with live partial transcript and mic level. en-IN / hi-IN / en-US, and Hindi⇄English switching on Android 14+ recognisers |
| **Voice out** | `TextToSpeech` with sentence streaming (speaks while Gemini is still writing). Voice picker, speed and pitch; Hindi text automatically uses a Hindi voice |
| **Wake word** | (a) the phone recogniser in a loop: no key needed, and "Hey Jarvis, open YouTube" works in one breath; (b) Picovoice Porcupine built-in **"Jarvis"** keyword: on-device and low power, needs a free AccessKey |
| **Background** | Foreground service of type `microphone` with a persistent notification (*Talk now* / *Stop listening*); auto-stops when disabled |
| **Conversation** | Follow-ups without the wake word (continuous mode); conversation context ("search for cats" after opening YouTube searches YouTube); typed chat screen |
| **AI brain** | Gemini REST API: SSE streaming, function calling with 27 typed tools, multi-step tool loops, thought-signature replay, vision, model discovery. Errors are classified (auth, quota, network, model, safety) with retries for server errors. Provider interface (`AiProvider`) ready for other providers |
| **Offline intent engine** | Instant EN/HI/Hinglish parser for common commands; also the fallback when Gemini is unreachable |
| **Phone control** | Launch any installed app (fuzzy, Devanagari names), YouTube and web search, play music by search, media play/pause/next/prev (media session or media keys), now playing, volume, torch, alarms, timers, battery, time, 16 settings pages, home/back/recents/notification panel/quick settings/lock/screenshot |
| **Messaging** | Contact lookup, WhatsApp draft → spoken **yes/no confirmation** → open chat → (optional, Accessibility) press Send; SMS draft; dialer (never auto-calls) |
| **Screen intelligence** | Accessibility screenshot (Android 11+) or MediaProjection session with consent; password fields blacked out; secure (FLAG_SECURE) screens detected; Gemini vision answers; read on-screen text; tap by label; scroll; type |
| **Pipeline** | Listen → speech-to-text → intent → tool choice → **safety policy** → **permission check** → execute → **verify** (torch callback, volume read-back, foreground app, next system alarm, WhatsApp send button) → speak |
| **Memory** | Room DB: memories (view, add, edit, delete, disable), conversation history (toggle, clear, retention 1–90 days via WorkManager), frequent commands, action log. Secrets are rejected and codes redacted |
| **Settings** | DataStore; API keys AES-256-GCM encrypted with a non-exportable Android Keystore key |
| **UI** | 9 screens: Dashboard, AI Conversation, Automation Center, Screen Assistant, Memory Center, AI Brain Settings, Voice Settings, Permissions, Privacy Center |

### Security model

* The AI can only *request* one of 27 typed tools (`ToolCatalog`). There is no shell, script, file-delete, install or payment tool, and unknown tool names are blocked (unit-tested).
* `SafetyPolicy` runs on every call, including AI-requested ones. WhatsApp sends always need a "yes" (English, Hindi or Hinglish). Taps on *Buy / Pay / Delete / Send / Install / Confirm…* need confirmation. Non-http(s) URLs and storing passwords, PINs, OTPs or card numbers are refused.
* Microphone use is visible: Listening phase in the app, or the foreground notification plus Android's mic indicator. Screen capture uses Android's consent dialog and a notification with a Stop button.
* No cleartext traffic, no backups of data or keys, and the API key is sent in a header (never in a URL).

### Honest Android limitations

* **Wi-Fi / Bluetooth / mobile data cannot be toggled by apps** since Android 10. JARVIS opens the right settings page or panel and tells you to flip the switch.
* **Phone calls**: JARVIS opens the dialer with the number; you press Call. Placing calls silently is deliberately not implemented.
* **Background listening** must be switched on while JARVIS is on screen (Android 12+ rule), can't auto-start after reboot (Android 14 forbids boot-started microphone services), and some phone makers (Xiaomi, Oppo, Vivo…) kill background services. Exempt JARVIS from battery optimisation if that happens.
* **Recogniser wake word** keeps the speech recogniser running: more battery, and some phones beep on each restart. Use Porcupine for all-day use.
* **Opening apps from the background** is blocked by Android 10+ unless Accessibility (or "display over other apps") is on.
* **Voice barge-in** while JARVIS talks: tap the core, say "stop" when it's listening, or use Porcupine. Speaking over the TTS isn't reliably recognised because of echo.
* **Hinglish recognition quality** depends on the phone's recogniser; Android 14+ Google recognisers handle mixing best.
* Apps that mark screens as secure (banking, some password managers) show up black. JARVIS detects this and says so.

---

## 4. Build from source

Requirements: JDK 17+ (built here with JDK 21), Android SDK platform 35 + build-tools 35. Android Studio Ladybug or newer opens the project directly.

```bash
cd jarvis-android
echo "sdk.dir=/path/to/Android/sdk" > local.properties   # Android Studio writes this for you
./gradlew test            # 87 JVM + Robolectric tests (parser, Gemini client, pipeline, Android actions, UI)
./gradlew assembleDebug   # -> app/build/outputs/apk/debug/app-debug.apk
```

Optional dev convenience: add `GEMINI_API_KEY=...` to `local.properties` to pre-fill the key in **debug** builds only. Release builds never contain a key.

### Release APK

1. Create a signing key once:
   `keytool -genkeypair -v -keystore jarvis-release.jks -alias jarvis -keyalg RSA -keysize 4096 -validity 10000`
2. Create `jarvis-android/keystore.properties` (git-ignored):
   ```properties
   storeFile=jarvis-release.jks
   storePassword=...
   keyAlias=jarvis
   keyPassword=...
   ```
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk` (R8-minified, about 4 MB).
   Without `keystore.properties` you get `app-release-unsigned.apk`, which you can sign with `apksigner`.

---

## 5. Project structure

```
jarvis-android/
├─ core/   (pure Kotlin)  models, 27-tool catalog, EN/HI/Hinglish intent parser, wake phrase,
│                         number/time parsing, safety policy, secret filter, phrases, sentence chunker
├─ brain/  (pure Kotlin)  AiProvider interface, GeminiProvider (REST/SSE/tools/vision),
│                         AgentOrchestrator (the 8-step pipeline), PromptBuilder
└─ app/    (Android)
   ├─ voice/          SpeechInput, VoiceOutput (TTS), wake word engines
   ├─ engine/         JarvisEngine: listen/think/speak state machine, follow-ups, e-stop
   ├─ automation/     AndroidToolExecutor + torch/volume/media/battery/contacts
   ├─ accessibility/  JarvisAccessibilityService
   ├─ notifications/  JarvisNotificationListener (media sessions, notifications)
   ├─ screen/         ScreenIntelligence, MediaProjection capture
   ├─ service/        JarvisListeningService (foreground, microphone)
   ├─ data/           Room (memory, history, action log, stats), DataStore + Keystore
   ├─ permissions/    PermissionCenter
   ├─ work/           CleanupWorker (history retention)
   └─ ui/             Compose HUD theme, animated core, 9 screens
```

The AI brain (`:brain`) has no Android dependency and cannot touch the phone. It can only return typed `ToolCall`s, which the Android `ToolExecutor` checks and runs.

See **[TESTING.md](TESTING.md)** for what was tested, how, and what still needs a physical phone.
