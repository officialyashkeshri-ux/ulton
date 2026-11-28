# JARVIS AI — Futuristic Voice Assistant Website

A JARVIS-inspired AI operating system for the browser: a living 3D particle core, natural voice conversations in **English, Hindi and Hinglish**, **Google Gemini** as the brain (server-side, streamed, with tool calling), real **website control**, and **screen / image vision**.

Next.js 15 · TypeScript · Tailwind CSS · Framer Motion · Gemini API · Web Speech API · Web Audio API · getDisplayMedia (WebRTC screen capture)

## Features

| | |
|---|---|
| **Core** | Full-screen dashboard with a true 3D point-sphere core (rotated + perspective-projected on canvas), HUD rings, orbiting sparks, reacting differently to idle / listening / thinking / speaking / executing; live audio waveform; particle field; cinematic boot sequence |
| **Voice** | Speech-to-text (Web Speech API), streamed text-to-speech that starts talking while Gemini is still writing, voice picker, speed & pitch, languages en-IN / hi-IN / en-US / en-GB, automatic Hindi voice for Devanagari replies |
| **Modes** | Tap-to-talk · Continuous conversation (keeps listening while the tab is visible) · "Hey Jarvis" wake phrase |
| **Interruption** | Tap the core, say "stop"/"ruko", or just talk over JARVIS (continuous modes; headphones recommended) |
| **Gemini brain** | Secure `/api/chat` route: key stays on the server, SSE streaming, 21 function-calling tools, multi-step tool loop, conversation memory, context, model selection, clear error messages, rate limiting |
| **Website control** | Navigate pages, open sections, change theme & particles, search site content, open tools, start timers, calculate, convert units, take notes, fill & submit the contact form (**with confirmation**), remember/forget, scroll, read the page, change voice/mode, open links (**with confirmation**) |
| **Vision** | Screen/tab sharing (with browser indicator), page snapshot of the site itself (no permission needed), image upload/drag-drop, "What's on my screen?" by voice |
| **Dashboard** | Core, AI Conversation + chat history, Voice Command Center, AI Activity Monitor (latency, tokens, tool calls), Memory Center, Tools, Contact, Settings, system status indicators |
| **Privacy** | Emergency stop, confirmations for sensitive actions, secrets (passwords/OTPs/PINs/cards) never stored, all memory/history in the visitor's own browser, strict security headers |

## Architecture

```
src/
  app/
    api/chat/route.ts     Secure Gemini proxy: validation, origin check, rate limit, SSE → NDJSON stream
    api/status/route.ts   Reports whether the brain is configured (never the key)
    page.tsx …            Core, chat, commands, vision, memory, tools, contact, settings
  lib/                    Shared, unit-tested logic
    gemini.ts             Request validation, system prompt, SSE parsing, error mapping
    tools.ts              Tool declarations + strict argument validation (unknown tools rejected)
    intents.ts            Instant offline intents (wake word, stop, navigation, time)
    calc.ts units.ts      Safe calculator (no eval) and unit converter
    siteIndex.ts          Searchable site content
    privacy.ts            Secret detection / redaction
    rateLimit.ts          Per-IP limiter
  jarvis/
    JarvisProvider.tsx    The engine: listen → understand → act → verify → speak, tool executor, confirmations
    voice.ts              SpeechRecognition wrapper + sentence-queued SpeechSynthesis
    media.ts              Mic analyser (Web Audio), screen capture, page snapshot, image resize, timer beep
    client.ts             Streaming client for /api/chat
  components/             Orb (3D core), Visuals (particles, waveform, boot), Shell, Chat, Markdown, UI kit
```

**Security model:** Gemini never touches the page directly. It can only return calls to the declared tools; the browser validates every call (`validateToolCall`) before running it, rejects unknown tools and unsafe arguments (e.g. non-https links), and asks the user before anything sensitive. The server validates and size-limits every request, only allows whitelisted models, rejects cross-origin calls, and rate-limits per IP.

## Run locally

```bash
npm install
cp .env.example .env.local      # then put your key in GEMINI_API_KEY
npm run dev                     # http://localhost:3000
```

Get a free key at https://aistudio.google.com/apikey. Microphone access needs `localhost` or HTTPS.

## Deploy (Vercel)

1. Import the project in Vercel (framework: Next.js) — or deploy with `npx vercel`.
2. Project → **Settings → Environment Variables** → add `GEMINI_API_KEY` (Production + Preview). Optional: `GEMINI_MODEL`, `RATE_LIMIT_PER_MINUTE`.
3. Redeploy. The status bar's **Gemini** dot turns green.

Any Node 20+ host works: `npm run build && npm start`.

## Tests

```bash
npm test                 # 24 unit tests: calculator, units, search, privacy, intents, rate limit, tool validation, Gemini parsing
npm run lint             # TypeScript strict type check
# end-to-end (needs Chrome): mock Gemini + production server + headless browser, 24 checks
npm run build
node tests/e2e/mock-gemini.mjs &
GEMINI_API_KEY=test-key-123 GEMINI_API_BASE=http://localhost:9999 npx next start -p 3100 &
node tests/e2e/run.mjs
```

The e2e suite verifies streaming replies, tool execution (theme, timer, calculator), thoughtSignature round-trips, the confirmation dialog + form filling + navigation, local intents skipping Gemini, page-snapshot vision, rejection of unknown tools, cross-origin and invalid-request rejection, server-only API key use, no client JS errors, and no horizontal overflow on 390 px phones for every page.

**Not automatable here** (needs a real microphone, speakers and a person): speech recognition accuracy, voices, barge-in, screen-share picker. See the manual checklist below.

## Manual test checklist (real device)

- [ ] Chrome desktop: tap core → "What can you do?" → spoken streamed answer
- [ ] "Change the theme to crimson" → colours change, JARVIS confirms
- [ ] Hinglish: "10 minute ka timer lagao" → timer appears, reply in Hinglish
- [ ] Hindi (language hi-IN): "मुझे एक चुटकुला सुनाओ" → Hindi voice reply
- [ ] Continuous mode: ask two questions without tapping
- [ ] Hey Jarvis mode: "Hey Jarvis, open tools"
- [ ] Interrupt while speaking (tap core / say "stop")
- [ ] Vision: share a tab → "What's on my screen?"
- [ ] Contact form via voice → confirm by saying "yes"
- [ ] Android Chrome: voice in/out, mobile layout

## Browser limitations

- **Speech recognition**: Chrome & Edge (desktop + Android). Safari partial, Firefox none → type instead. Chrome's recognition uses Google servers (needs internet).
- **Background listening**: browsers stop the mic when the tab is hidden or the phone locks; JARVIS resumes when you return.
- **Voice interruption** on speakers can pick up JARVIS's own voice — use headphones or tap to interrupt.
- **Android**: Chrome may beep on each listening restart; the live mic visualiser is disabled (the mic can't be shared).
- **Screen sharing**: desktop browsers only. On phones use "Snapshot this website" or upload a screenshot.
- **Website control** is limited to this site (browsers don't allow controlling other tabs/apps).
- **Contact form** saves submissions to the visitor's device; wire `/api` to an email/CRM service to send them.
- **Rate limiting** is in-memory per serverless instance; use Vercel KV/Upstash for strict global limits.
