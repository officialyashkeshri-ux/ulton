# JARVIS AI — Testing

Two levels of testing. Only items marked **✅ Verified** have actually been run.

## 1. Automated unit tests (JVM)

Run: `./gradlew testDebugUnitTest` (also runs in GitHub Actions on every push).

| Suite | Covers | Status |
|---|---|---|
| `LocalIntentParserTest` (51 tests) | English, Hinglish and Hindi (Devanagari, incl. Devanagari digits) commands: open apps, follow-up "find … videos" after YouTube, "actually open Chrome instead", torch, volume, media, alarms (am/pm, subah/raat), timers, battery, settings, navigation, screen questions, tap, WhatsApp, remember, stop; chat questions fall through to AI | ✅ Verified (locally + GitHub Actions) |
| `AppMatcherTest` (9) | Exact, alias, Hindi alias, prefix, speech typos, unknown app | ✅ Verified (locally + GitHub Actions) |
| `SensitiveDataFilterTest` (9) | Passwords, OTPs, UPI PIN, card numbers, Hindi keywords, redaction; normal text untouched | ✅ Verified (locally + GitHub Actions) |
| `GeminiParsingTest` (8) | SSE streaming text, function calls + thoughtSignature preserved, thought parts hidden, blocked prompts, HTTP 400/403/429/503 mapping, tool→command mapping, unknown/unsafe tools rejected (`run_shell`, `javascript:` URL, invalid enum, missing args) | ✅ Verified (GitHub Actions) |
| `EngineHelpersTest` (3) | Yes/no in English/Hindi/Hinglish for confirmations, time/duration formatting | ✅ Verified (GitHub Actions) |

**Result: 80/80 unit tests passing; debug APK compiles (AGP 8.7.3, Kotlin 2.0.21, compileSdk 35).**

## 2. On-device manual test plan

These need a real phone and **have not been run yet** — tick them as you go.

### Voice
- [ ] Tap core → "Open YouTube" (English) → YouTube opens, JARVIS says "Opening YouTube."
- [ ] "Find Minecraft survival videos" → YouTube search results.
- [ ] "Actually, open Chrome instead" → Chrome opens.
- [ ] Hinglish: "torch jalao" → flashlight on; "torch band karo" → off.
- [ ] Hindi: set language Hindi → "टॉर्च जलाओ" → on; reply spoken in Hindi voice.
- [ ] Tap the core while JARVIS is speaking → speech stops, listening starts (interruption).
- [ ] Voice Settings → speed 1.5x / pitch / pick a voice → TEST VOICE changes.
- [ ] Silence after tapping mic → "I didn't hear anything" shown, no crash.

### Hey Jarvis
- [ ] Dashboard → WAKE ON → notification "JARVIS is listening" + mic indicator appear.
- [ ] Say "Hey Jarvis" → "Yes, I'm listening" → "battery" → spoken battery %.
- [ ] Say "Hey Jarvis open WhatsApp" in one breath (with Phone Control on) from home screen → WhatsApp opens.
- [ ] Notification Stop → service ends, indicator disappears.

### Device control
- [ ] Flashlight on/off (Automation tiles + voice).
- [ ] "Volume 30 percent" → system volume UI shows ~30%.
- [ ] Play music in Spotify/YT Music → "next song", "pause the music".
- [ ] "Set an alarm for 6:30 am" → alarm appears in Clock app.
- [ ] "Set a timer for 1 minute" → timer runs in Clock app.
- [ ] "Open wifi settings", "open bluetooth settings".
- [ ] With Phone Control: "go home", "go back", "open notification panel", "recent apps".
- [ ] Without Phone Control: "open notification panel" → explains it needs accessibility.

### Messaging
- [ ] Contacts granted: "send WhatsApp message to <name> saying hello" → confirmation dialog + spoken question.
- [ ] Say "haan" → WhatsApp opens with "hello" typed; nothing sent until you tap Send.
- [ ] Say "no" → "Okay, cancelled. Nothing was sent."
- [ ] Contacts denied → asks for Contacts permission.

### Screen intelligence
- [ ] Phone Control on (Android 11+): open Chrome page → Screen Assistant "EXPLAIN THIS PAGE" → switch to Chrome within 5 s → spoken explanation.
- [ ] Start screen sharing → consent dialog → notification shown → "what's on my screen" works → Stop.
- [ ] Open a login screen with password field → screen question → refuses.
- [ ] "Tap on Subscribe" on YouTube with Phone Control → tapped.

### Brain / failures
- [ ] No API key → chat question → tells you to add key; device commands still work.
- [ ] Wrong API key → "Gemini refused the API key".
- [ ] Airplane mode → chat → "I can't reach Gemini right now"; "torch on" still works.
- [ ] Wrong model name → "model name wasn't found".
- [ ] Quota exceeded (429) → friendly quota message.
- [ ] Deny microphone permission → toast, typing still works.

### Memory & privacy
- [ ] "Remember that I prefer Hinglish" → appears in Memory Center; edit; delete.
- [ ] "Remember my password is abc" → refused.
- [ ] Memory toggle off → remember refused.
- [ ] Clear history → list empties.
- [ ] Emergency Stop while wake mode + screen sharing on → both notifications disappear.
