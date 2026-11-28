# JARVIS AI — Native Android Assistant

Kotlin · Jetpack Compose · Google Gemini · SpeechRecognizer · TextToSpeech · AccessibilityService · MediaProjection · Room · DataStore

JARVIS listens (push-to-talk or "Hey Jarvis"), understands English, Hindi and Hinglish, uses Gemini as its brain, controls your phone through a fixed set of safe Android actions, can look at your screen when you allow it, and talks back.

## Features

| Area | What works | Android API |
|---|---|---|
| Voice | Push-to-talk, live partial transcript, interruption (tap core/mic while speaking), auto-listen option, speed/pitch, voice picker, Hindi/English/Hinglish | `SpeechRecognizer`, `TextToSpeech` |
| Wake word | "Hey Jarvis" hands-free mode in a microphone foreground service with persistent notification | `Service` (type `microphone`) |
| Brain | Gemini REST with SSE streaming, function calling (19 tools), multi-step tool loop, conversation context, retry on network/server errors, clear error messages | OkHttp → `generativelanguage.googleapis.com` |
| Offline commands | Common commands parsed locally without AI (works with no key / no internet for device actions) | `LocalIntentParser` |
| Apps | Open any installed app by name (fuzzy + Hindi aliases), YouTube search, web search, URLs | `PackageManager`, intents |
| Device | Flashlight (verified via torch callback), media volume (verified by reading it back), play/pause/next/prev, alarms, timers, battery, time, Wi-Fi/Bluetooth/other settings | `CameraManager`, `AudioManager`, `AlarmClock`, `BatteryManager` |
| Navigation | Home, back, recents, notification panel, quick settings, tap button by text, scroll | `AccessibilityService` |
| Messaging | Find contacts; WhatsApp draft **after you confirm** — WhatsApp opens with the text and *you* tap Send | `ContactsContract`, WhatsApp deep link |
| Screen | "What's on my screen / explain this page / read this text / find the button / help me navigate" via Gemini vision | `MediaProjection` session or accessibility `takeScreenshot` (Android 11+) |
| Memory | View / add / edit / delete memories, disable memory, disable or clear history, frequent-command stats; secrets filtered | Room, DataStore |
| Safety | Emergency stop, confirmation dialogs, encrypted API key, password-field detection, no shell/code execution | `EncryptedSharedPreferences` |

Nine screens: Dashboard, AI Conversation, Automation Center, Screen Assistant, Memory Center, AI Brain Settings, Voice Settings, Permissions, Privacy Center.

## Architecture

```
voice/       SpeechInput, SpeechOutput, WakeWordService
brain/       AiProvider (interface), GeminiProvider + GeminiStreamParser, JarvisTools (tool schema + mapper)
router/      Command (typed actions), LocalIntentParser, CommandRouter
automation/  AppLauncher, AppMatcher, DeviceController, MediaControl, Messaging, JarvisAccessibilityService
screen/      ScreenCaptureService (MediaProjection), ScreenIntelligence
memory/      Room DB, MemoryRepository, SensitiveDataFilter
settings/    SettingsRepository (DataStore), SecureKeyStore (Keystore)
core/        AssistantEngine — the 8-step pipeline
ui/          Compose theme, animated core, waveform, 9 screens
```

The AI brain never touches Android directly: Gemini can only return one of the declared tool calls, `JarvisTools.toCommand` turns that into a typed `Command` (unknown tools are rejected), and `CommandRouter` executes it after checking permissions. Swapping in another provider means implementing `AiProvider`.

Modules are Kotlin packages inside one Gradle module (keeps builds fast on a phone); each package depends only on the ones below it, so splitting into Gradle modules later is mechanical.

## Install (no PC needed)

1. Download `app-debug.apk` (from the GitHub Actions run → Artifacts, or the file shared with you).
2. Open it on your phone → allow "Install unknown apps" for your file manager/browser.
3. Open **JARVIS AI** → menu → **AI Brain Settings** → tap **GET FREE KEY**, create a key in Google AI Studio, paste it, **SAVE KEY**, **TEST CONNECTION**.
4. Menu → **Permissions**: grant Microphone, Contacts, Notifications; enable **Phone Control** (Accessibility → Installed apps → JARVIS Phone Control); optionally media notification access and battery exemption.
5. Dashboard → tap the core and speak.

> Android 13+ may show "Restricted setting" when enabling accessibility for a sideloaded app. Fix: Settings → Apps → JARVIS AI → ⋮ (top right) → **Allow restricted settings**, then enable it again.

## Build

### Option A — GitHub Actions (recommended without a PC)
Push this project to a GitHub repo. `.github/workflows/build.yml` runs unit tests and builds the debug APK on every push. Download it from the run's **Artifacts** (`jarvis-debug-apk`).

### Option B — Android Studio
Open the folder (Android Studio Ladybug or newer, JDK 17) → Run.

### Option C — Termux on the phone (advanced)
Needs OpenJDK 17, the Android SDK command-line tools (platform 35 + build-tools) and Termux's ARM `aapt2`, because Google's aapt2 is x86-only:
```
pkg install openjdk-17 aapt2
# install Android cmdline-tools into ~/android-sdk, then: sdkmanager "platforms;android-35" "build-tools;35.0.0"
echo "sdk.dir=$HOME/android-sdk" > local.properties
./gradlew assembleDebug -Pandroid.aapt2FromMavenOverride=$PREFIX/bin/aapt2
```
APK: `app/build/outputs/apk/debug/app-debug.apk`. GitHub Actions (Option A) is much easier.

### Release APK
1. Create a keystore: `keytool -genkey -v -keystore jarvis.jks -keyalg RSA -keysize 2048 -validity 10000 -alias jarvis`
2. Create `keystore.properties` in the project root (git-ignored):
   ```
   storeFile=jarvis.jks
   storePassword=...
   keyAlias=jarvis
   keyPassword=...
   ```
3. `./gradlew assembleRelease` → `app/build/outputs/apk/release/app-release.apk` (minified + shrunk).

## Honest limitations

- **Wake word:** Android has no free always-on hotword API for third-party apps. JARVIS loops the system speech recogniser while hands-free mode is on, so it uses more battery, needs the persistent notification, and some phones beep each cycle. For a true low-power hotword you'd add Picovoice Porcupine (needs a free access key).
- **Background start:** Android 14+ only lets the microphone service start while JARVIS is on screen. Toggle "Hey Jarvis" from the app, not from a background trigger.
- **Opening apps from the background** (e.g. via "Hey Jarvis" while in another app) requires Phone Control (accessibility) to be enabled — Android blocks background activity starts otherwise.
- **Speaking over JARVIS** while it talks isn't reliable on phones (echo); interrupt by tapping the core or mic.
- **Sending WhatsApp messages** is drafted only — WhatsApp has no public API for sending as you; you tap Send.
- **Notification panel / back / recents / tapping buttons** need the accessibility service. **Home** works without it.
- **Screen capture** requires consent each sharing session (Android rule). JARVIS refuses when a password field is visible.
- **Hinglish** recognition quality depends on Google's `en-IN` recogniser.
