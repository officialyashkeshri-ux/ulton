# JARVIS AI: testing report

**Bottom line:** 87 automated tests, 0 failures (`./gradlew test`). The debug APK builds and is signed, the R8 release build keeps every manifest component, and Android Lint reports 0 errors.

**What is not verified yet:** the parts that need a real phone (live microphone, speech recogniser, TTS audio, wake word, Accessibility gestures, MediaProjection, WhatsApp UI) and a live Gemini call with a real key. They are implemented and compiled, but there was no physical device or emulator in the build environment: no KVM, so no emulator, and no API key. Section 3 is the on-device checklist for exactly those items. **Treat them as untested until that checklist passes on a phone.**

## 1. Environment

* Linux container, OpenJDK 21, Gradle 8.14.3, AGP 8.10.1, Kotlin 2.1.21, Android SDK 35, Robolectric 4.14.1 (Android 14 / API 34 framework)
* Date: 2026-11-28

## 2. Automated tests (all passing)

| Suite | Tests | What it proves |
|---|---|---|
| `core` · `LocalIntentParserTest` | 14 | ~110 utterances: **English** commands; **Hindi** (Devanagari, including ० digits); **Hinglish**. Opening apps, torch, volume, timers, alarms, battery, time, settings, media, messaging, calls, screen commands; the follow-up example from the brief (Open YouTube → Find Minecraft videos → "Actually, open Chrome instead"); questions are left for the AI; stop words; memory commands |
| `core` · `SafetyAndParsingTest` | 13 | WhatsApp always needs confirmation; risky taps (Buy, Delete, अभी खरीदें) need confirmation; unknown tools such as `run_shell` and `javascript:`/`file:` URLs are blocked; passwords, OTPs, card numbers and Hindi "ओटीपी" are never remembered; OTP redaction; yes/no in 3 languages; language detection; durations ("dedh ghanta", "आधा घंटा"); clock times ("saade 8", "paune 6", "raat 2 baje"); fuzzy app matching; sentence streaming; markdown removal; no dangerous tools in the catalog |
| `core` · `WakePhraseTest` | 2 | "Hey Jarvis", "हे जार्विस", "hey travis" (common mis-hearing) and command-after-wake-word; normal speech is ignored |
| `brain` · `GeminiProviderTest` | 12 | Against a mock HTTP server: SSE streaming, API key only in the header, all 27 function declarations sent, function-call parsing, thought-signature replay, **network failure**, invalid key, rate limit (no retry), 5xx retry, unknown model, safety block, malformed stream, missing key, vision request with inline JPEG, model listing |
| `brain` · `AgentOrchestratorTest` | 13 | Full pipeline with fake AI and executor: offline commands without a key; brief example conversation; AI tool loop → result → answer; **WhatsApp waits for "haan bhej do"**; "no" cancels; **permission missing → explained, nothing runs**; AI asking for a shell command is blocked; **network failure → offline fallback**; **AI failure** on a question → honest message; unknown app → AI fallback without speaking an error; offline actions kept in AI context; Hindi confirmation prompt |
| `app` · `AndroidToolExecutorTest` (Robolectric) | 18 | Real executor against the Android framework: launches YouTube/WhatsApp/Chrome (Hindi name "व्हाट्सएप" too); "Switching to Chrome"; unknown app reported; `ACTION_SET_TIMER` / `ACTION_SET_ALARM` intents and extras; YouTube in-app search intent; Wi-Fi settings plus an honest Android-limit note; battery read from `BatteryManager`; volume set and **read back**; Hindi/Hinglish spoken results; permission checks (contacts, Accessibility, screen vision, memory switches); home without Accessibility; WhatsApp deep link with country code (+91) and no false "sent" claim; dialer never calls; secrets refused; **end-to-end: English/Hindi/Hinglish speech text → real Android intents** |
| `app` · `MemoryRepositoryTest` (Robolectric + Room) | 5 | Remember / update / edit / forget; secrets refused; history OTP redaction and clearing; frequent-command counting (passwords never counted); action log redaction |
| `app` · `UiScreenshotTest` (Robolectric native graphics) | 10 | All 9 screens plus the 3 animated core phases render (not blank) with their key controls present. PNGs are in `docs/screenshots/` |

Static checks: `./gradlew :app:lintDebug` gives **0 errors**, no `NewApi` problems for minSdk 26 (only version-update and style warnings).
Release build: R8 output keeps `JarvisApp`, `MainActivity`, all 4 services, `ProjectionPermissionActivity`, `CleanupWorker` and Porcupine.

## 3. On-device checklist (pending: run on a phone)

Install `dist/JarvisAI-1.0.0-debug.apk`, complete the first-run setup in the README, then tick each item. Expected results are given so a failure is unambiguous.

### Voice
- [ ] Tap the core → "LISTENING…", waveform moves with your voice, partial text appears
- [ ] English: "Open YouTube" → YouTube opens, JARVIS says "Opening YouTube."
- [ ] Hindi (Voice Settings → हिन्दी): "पांच मिनट का टाइमर लगाओ" → clock app timer 5:00, Hindi reply in a Hindi voice
- [ ] Hinglish: "torch on karo" → torch on, "Torch on kar di."
- [ ] Follow-up without the wake word: "Open YouTube" … "Find Minecraft survival videos" → YouTube search results … "Actually, open Chrome instead" → "Switching to Chrome."
- [ ] Interrupt: ask a long question, tap the core while JARVIS speaks → speech stops, listening restarts
- [ ] Speed and pitch sliders change the voice; voice list selection works; *Test Hindi* speaks Hindi
- [ ] Say "stop" during a follow-up → JARVIS stops

### Wake word / background
- [ ] Turn *Wake* on → notification "JARVIS is on standby" plus Android mic indicator
- [ ] Go to the home screen, say "Hey Jarvis" → "Yes, I'm listening." → "open WhatsApp" → WhatsApp opens (needs Accessibility or overlay)
- [ ] "Hey Jarvis, what time is it" in one breath (recogniser engine)
- [ ] Porcupine engine with an AccessKey → wake works, lower battery use
- [ ] Notification *Stop listening* → service ends, mic indicator gone

### Device control
- [ ] Flashlight on/off/toggle (Automation Center tiles and voice)
- [ ] Volume up/down/set 40/mute
- [ ] Play/pause/next on Spotify or YouTube Music (with and without notification access)
- [ ] "What song is this?" (notification access)
- [ ] Alarm "6:30 am" appears in the clock app; Automation "Test alarm" rings in 2 minutes
- [ ] Battery percentage matches the status bar
- [ ] Wi-Fi / Bluetooth settings open, with the explanation that apps can't toggle them
- [ ] Accessibility on: back, home, recents, notification panel, quick settings, lock screen, screenshot

### Messaging
- [ ] "Send a WhatsApp message to <contact> saying test" → confirmation card plus spoken question → "no" → cancelled, nothing opens
- [ ] Repeat → "yes" → WhatsApp chat opens with the text → (Accessibility + setting on) Send is pressed and JARVIS says "Sent…"
- [ ] "Call <contact>" → dialer with the number, no call placed
- [ ] Contacts permission denied → JARVIS explains and the dashboard shows "Fix in Permissions"

### Screen intelligence
- [ ] Screen vision off → "What's on my screen?" → JARVIS says it's off in Privacy Center
- [ ] On, with Accessibility: open a web page, "Explain this page" → accurate spoken summary, toast "JARVIS looked at your screen"
- [ ] On, without Accessibility: system capture consent dialog → approve → answer; notification "JARVIS can see your screen" with Stop
- [ ] Login screen with a password field → password area is not described
- [ ] Banking app (FLAG_SECURE) → "blocks screenshots for privacy"
- [ ] "Read this text", "Tap on Settings", "Scroll down", "Find the search button"

### Failures and recovery
- [ ] Airplane mode: "What is the capital of France?" → honest "couldn't reach Gemini" message; "torch on" still works
- [ ] Wrong API key → *Test* shows "the Gemini API key was rejected"
- [ ] Microphone permission revoked → spoken explanation plus Permissions shortcut
- [ ] E-STOP while listening, speaking and in background mode → everything stops, notifications cleared

### Memory and privacy
- [ ] "Remember that my favourite colour is blue" → in Memory Center; "What's my favourite colour?" → "blue"
- [ ] "Remember my wifi password is 1234" → refused
- [ ] Edit, delete, disable memory; clear history; *Delete all JARVIS data*

## 4. Bugs found and fixed while testing

* SMS commands starting with "text …" were routed to WhatsApp (parser test).
* Hindi requests got English spoken results when run through the orchestrator directly. The orchestrator now passes the resolved language to the executor.
* Java `\b` doesn't treat Devanagari vowel signs as word characters, so Hindi keywords such as "ओटीपी" failed to match. Replaced with a Unicode-aware word-boundary helper.
* A cancelled voice turn could restart the wake-word engine underneath a new turn (microphone conflict). Cleanup is now tied to job identity.
* "App not found → ask Gemini" spoke the error before handing over. Fixed.
* Panel body text rendered black on dark navy (seen in screenshots). The theme now provides the HUD content colour.
* Long key/value rows wrapped the value into a broken "Of / f" (screenshot). Fixed with weighted layout.
