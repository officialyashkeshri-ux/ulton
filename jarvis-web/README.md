# J.A.R.V.I.S. AI: voice assistant website

A futuristic AI assistant for the browser. You talk to it (English, हिन्दी or Hinglish) or type, Google Gemini does the thinking, and it answers out loud. It can also **operate the website itself**: navigate, change themes, search, run tools, fill forms after you confirm, read and click things on the page, and look at a screen or image you choose to share.

Built with Next.js 15 (App Router) · TypeScript · Tailwind CSS 4 · Framer Motion · three.js · Gemini REST API · Web Speech API · Web Audio API · WebRTC media capture.

<p>
<img src="docs/screenshots/02-command-speaking.png" width="560">
<img src="docs/screenshots/10-mobile.png" width="200">
</p>
<p>
<img src="docs/screenshots/01-command-crimson.png" width="380"> <img src="docs/screenshots/03-confirmation.png" width="380">
</p>

> Screenshots are from the production build driven by Playwright. `12-live-gemini.png` is a real conversation with the live Gemini API.

---

## Quick start

```bash
cd jarvis-web
npm install
cp .env.example .env.local      # then put your key in GEMINI_API_KEY
npm run dev                      # http://localhost:3000
```

Get a key at <https://aistudio.google.com/apikey>. Open the site in **Chrome or Edge** (desktop or Android) for full voice support, allow the microphone, and tap the core.

Production build: `npm run build && npm start`.

### Environment variables

| Variable | Required | Purpose |
|---|---|---|
| `GEMINI_API_KEY` | yes | Server-side only; never sent to the browser |
| `GEMINI_MODEL` | no | Default model (`gemini-3.5-flash`). Note: `gemini-2.5-*` is no longer available to new keys |
| `GEMINI_FALLBACK_MODELS` | no | Tried in order if the model is retired (404), overloaded (503) or rate-limited (429) before answering (default `gemini-3-flash-preview`) |
| `GEMINI_THINKING_LEVEL` | no | Gemini 3 thinking level (`low` by default: about 2 s replies instead of up to 28 s) |
| `GEMINI_ALLOWED_MODELS` | no | Comma-separated models users can pick in Settings. If unset, the list comes from your key |
| `RATE_LIMIT_PER_MINUTE` | no | Per-IP limit for AI endpoints (default 30) |
| `JARVIS_ACCESS_CODE` | no | If set, visitors must enter this code in Settings. **Recommended for public deployments** so strangers can't spend your quota |
| `GEMINI_BASE_URL` | no | Override the API base (tests, proxies) |

---

## What it does

**Interface.** A full-screen HUD: a three.js particle core with a fresnel-glow heart, gyroscopic rings and orbiting sparks. It has five distinct states (idle, listening, thinking, speaking, executing), each with its own colour, turbulence and motion, and it reacts live to microphone volume through a Web Audio analyser. There's also a live waveform, a particle field, scanlines, glass panels, a cinematic boot sequence, three themes (Arc, Crimson, Stealth), and layouts for desktop, tablet and phone. A 2D fallback is used when WebGL isn't available, and reduced motion is respected.

**Voice.**
- Speech-to-text uses the Web Speech API: en-IN, or hi-IN for Hindi. Hinglish uses en-IN and replies in Roman Hindi.
- Replies are spoken with the browser's speech synthesis, sentence by sentence as Gemini streams. You can pick the voice, speed and pitch, and Devanagari text switches to a Hindi voice automatically.
- **"Hey Jarvis"** gets "Yes, I'm listening." and the mic reopens for your question.
- **Continuous mode** keeps listening while the tab is visible, optionally only when you say "Jarvis".
- **Interruption**: talk over JARVIS (with an echo filter), tap the core, press Esc or say "stop" / "bas" / "रुको".
- Spoken **yes/no** (or haan/nahi) answers confirmation questions.

**Gemini brain.** Responses stream from a server-side API route. Gemini calls functions over a multi-step tool loop, and the conversation keeps its context and history (with thought signatures preserved). Memories you approve are injected into the system prompt. Errors are classified (key, quota, model, network, safety, server), with retries and honest spoken messages.

**Website control.** 16 typed tools:

| Tool | What it does |
|---|---|
| `navigate` | Open a page |
| `open_section` | Scroll to and highlight a panel |
| `set_theme` | Change the theme |
| `search_site` | Search pages and docs (overlay) |
| `open_tool` | Open a built-in tool |
| `start_timer` | Countdown with a Web Audio chime and spoken alert |
| `add_note` | Save a note |
| `calculate` | Safe parser, no `eval` |
| `fill_form` | Fill the Mission Brief, **always confirmed first** |
| `read_page` | DOM text, buttons and links on the current page |
| `click_element` | Click by label; delete/clear/submit/send need confirmation |
| `analyze_screen` | Answer questions about a shared screen or image |
| `remember` / `forget` | Manage memories; secrets refused |
| `set_voice` | Speed, language, continuous mode |
| `new_chat` | Start a fresh conversation |

"Open settings", "settings kholo" and "switch to crimson theme" work instantly, even without a key.

**Vision.** Share a screen, window or tab (`getDisplayMedia`), or upload an image, then ask about it. A frame is captured only when you ask, sent to Gemini vision, and discarded. The camera is never used.

**Pages.**
- **Command Center:** conversation, voice deck, status, activity.
- **Vision Lab.**
- **Tools:** timer, notes, calculator, Mission Brief form.
- **Memory Center:** memories plus chat history, with export and delete.
- **Activity Monitor:** every request and tool call, with latency.
- **Knowledge Base.**
- **Settings:** model, voice, behaviour, theme, browser support table, access code, reset.
- A floating JARVIS dock (mic, latest reply, quick input) appears on every page except the Command Center.

---

## Architecture

```
Browser                                                     Server (Next.js route handlers)
┌───────────────────────────────┐   POST /api/chat (turns)   ┌──────────────────────────────────┐
│ voice.ts  Web Speech + Audio  │ ─────────────────────────▶ │ guard: key? access code? rate    │
│ agent.ts  loop, confirmations │ ◀──── NDJSON stream ────── │ validate + repair history        │
│ executor.ts  website tools    │  text / tool_call / done   │ gemini.ts  SSE → events          │──▶ Gemini API
│ vision.ts  screen/image frame │   POST /api/vision (jpeg)  │ describeImage                    │   (x-goog-api-key)
│ zustand store (localStorage)  │   GET /api/models, status  │ listModels                       │
└───────────────────────────────┘                            └──────────────────────────────────┘
```

* Gemini only *requests* tools; the browser executes them after checking them against the tool list and the confirmation policy. Unknown tools are refused, and there are no code-execution or URL-fetching tools.
* **Security:**
  - The key lives in server env only. It's sent in a request header, never a URL. A test asserts it isn't in any client bundle.
  - Content-Security-Policy sets `connect-src 'self'`.
  - `Permissions-Policy` limits microphone and screen capture to this site and disables the camera.
  - Requests are validated and size-limited, and model parts are sanitised.
  - Per-IP rate limiting, plus an optional access code.
  - The markdown renderer outputs React elements only, never raw HTML.
* **Privacy:** conversations, memories, notes and settings stay in this browser (`localStorage`) and are sent to Gemini only as part of your requests. Passwords, OTPs, PINs and card numbers are never remembered.

```
src/
  app/            pages + api/{chat,vision,models,status}
  agent/          agent.ts (loop + voice controller), executor.ts, voice.ts, vision.ts
  components/     Orb (three.js), Effects (waveform, particles, boot), Command panels, Shell, Dock
  lib/            tools catalog, text/language utils, safe calculator, site index, local intents
  server/         gemini client, guards/validation, config
  state/          zustand store
tests/
  unit/           Vitest: parsing, languages, calculator, SSE, retries, errors, validation, rate limit
  e2e/            Playwright: full app in Chromium (desktop + Android emulation)
  mock-gemini.mjs Gemini wire-compatible mock server
```

---

## Deploy

**Vercel (recommended).** Import the repo, set **Root Directory** to `jarvis-web`, add `GEMINI_API_KEY` (and ideally `JARVIS_ACCESS_CODE`) under Environment Variables, and deploy. The API routes run on the Node runtime and stream responses. HTTPS is automatic, and browsers require it for the microphone.

**Any Node host or Docker.** `npm ci && npm run build && npm start` (port 3000) behind an HTTPS reverse proxy. Don't buffer `/api/chat` responses (for nginx: `proxy_buffering off`), or streaming will arrive all at once.

The rate limiter is in-memory, per instance. For multi-instance production, swap it for a shared store (for example Redis or Upstash). It's one function in `src/server/guard.ts`.

---

## Browser support and honest limitations

| | Chrome / Edge (desktop, Android) | Safari (macOS, iOS) | Firefox |
|---|---|---|---|
| Speech recognition | ✔ | ✔ (14.1+) | ✕ (type instead) |
| Speech output | ✔ | ✔ | ✔ |
| Screen sharing | ✔ desktop · ✕ Android | ✔ macOS · ✕ iOS | ✔ desktop |
| Image upload, chat, website control | ✔ | ✔ | ✔ |

* **No background listening on the web.** Browsers stop the microphone when the tab is hidden or the phone locks. Continuous mode works only while the page is open and visible.
* Chrome's speech recognition streams audio to Google's speech service, and needs internet and HTTPS.
* Android Chrome's recogniser can beep between phrases and doesn't support true continuous mode. JARVIS runs back-to-back sessions and uses recogniser events (not a second mic stream) for the visuals.
* Voice interruption works best with headphones; speakers can echo into the mic, which JARVIS filters.
* Browsers don't expose speech-synthesis audio, so the "speaking" animation follows word-boundary events rather than the real waveform.
* Hindi voice quality depends on the voices installed on your device.

---

## Testing

```bash
npm test                       # 23 unit tests (Vitest)
npm run build
npx playwright test            # 29 end-to-end tests, starts the mock Gemini + the production server
```

The E2E suite runs the production build against `tests/mock-gemini.mjs`, a server that speaks Gemini's wire format: SSE streaming, function calls with thought signatures, function responses, vision and the model list. Headless Chromium has no speech engine, so the suite installs stand-ins for `SpeechRecognition` and `speechSynthesis` that the tests drive. Everything above those browser APIs is the real code.

| Area | Covered by E2E |
|---|---|
| Gemini | Streaming reply and sentence-by-sentence speech; tool calling (theme, timer, notes, search, form, vision); error handling |
| Confirmations | Form fill confirmed by button and by "haan, kar do"; declining does nothing |
| Voice | "Hey Jarvis" → acknowledgement → auto re-listen → answer; continuous mode with wake word; interruption by speaking; Esc; Hindi voice selection and speed |
| Vision | Image upload → vision answer |
| Security | Key absent from every client script; CSP and Permissions-Policy headers; malformed and oversized requests rejected |
| Pages and layout | All pages render; memory refuses secrets and persists across reloads; settings; Android layout without horizontal overflow; bottom navigation |

### Live Gemini verification (29 Nov 2026, real API key, production build, Chromium)

| Scenario | Result |
|---|---|
| English / Hindi / Hinglish questions | Natural replies in the right language and script (0.6–2 s after warm-up) |
| Tool call → browser executes → result back → answer | Theme switched; JARVIS confirmed in character |
| Multi-step maths with `calculate` | "18% of 2,400 is 432 … √1,764 is 42 … 474" ✔ |
| Timer, memories, confirmed form fill and submit | All correct; the confirmation dialog listed every field first |
| Vision (upload) and `analyze_screen` via the agent | Correctly described a blue background, red square and the text "JARVIS TEST" |
| Voice: "Hey Jarvis" → Hindi question → spoken Hindi answer | ✔ (first token 2.0 s) |
| Free-tier quota exhausted mid-test | Server fell back to `gemini-3-flash-preview` automatically; the user saw no error |

Findings from the live run that changed the code: `gemini-2.5-flash` returns 404 for new keys; Gemini 3 Flash took 28 s with default thinking versus 2.3 s with `thinkingLevel: low`; free-tier keys hit per-minute quotas quickly (each tool step is one request), so fallback now covers 429.

**Still not verified:** real microphones and voices on physical devices (the browser tests replace only the speech APIs), and screen sharing with a real screen. Check on a phone: "Hey Jarvis" plus a question, a Hindi request, and screen sharing on desktop Chrome.
