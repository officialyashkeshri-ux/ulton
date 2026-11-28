// A stand-in for the Gemini REST API used by end-to-end tests (and for offline demos).
// It speaks the same wire format: SSE streamGenerateContent, function calls with thought
// signatures, functionResponse turns, generateContent for images and the models list.
import http from "node:http";

const PORT = Number(process.env.MOCK_GEMINI_PORT || 4011);
const EXPECTED_KEY = process.env.MOCK_GEMINI_KEY || "test-key";
export const requests = [];

const lastUserText = (contents) => {
  for (let i = contents.length - 1; i >= 0; i--) {
    const t = contents[i].parts?.find((p) => typeof p.text === "string")?.text;
    if (contents[i].role === "user" && t) return t.toLowerCase();
  }
  return "";
};

function script(contents) {
  const last = contents[contents.length - 1];
  const fr = last?.parts?.find((p) => p.functionResponse)?.functionResponse;
  if (fr) {
    const r = fr.response;
    if (r.status === "user_declined") return { text: ["Understood, ", "I won't do that."] };
    if (fr.name === "analyze_screen" && r.data?.answer) return { text: [String(r.data.answer)] };
    return { text: [`Done. `, `${r.message ?? "Completed."}`] };
  }
  const q = lastUserText(contents);
  if (last?.parts?.some((p) => p.inline_data?.data)) return { text: ["I can see a test pattern: ", "a red square on a blue background."] };
  if (q.includes("error500")) return { status: 500 };
  if (q.includes("iron man")) return { call: { name: "set_theme", args: { theme: "crimson" } }, lead: "Engaging armour colours. " };
  if (q.includes("tea")) return { call: { name: "start_timer", args: { seconds: 120, label: "Tea" } } };
  if (q.includes("mission report")) return { call: { name: "fill_form", args: { name: "Tony Stark", email: "tony@stark.example", subject: "Arc reactor upgrade", priority: "high", message: "Replace palladium core.", submit: true } } };
  if (q.includes("jot")) return { call: { name: "add_note", args: { text: "Buy more vibranium" } } };
  if (q.includes("docs about")) return { call: { name: "search_site", args: { query: "privacy" } } };
  if (q.includes("on my shared screen")) return { call: { name: "analyze_screen", args: { question: "What is on screen?" } } };
  if (q.includes("hindi")) return { text: ["नमस्ते! ", "मैं जार्विस हूँ। ", "आपकी क्या मदद करूँ?"] };
  if (q.includes("long answer")) return { text: Array.from({ length: 12 }, (_, i) => `This is sentence number ${i + 1} of a deliberately long answer. `), delay: 120 };
  return { text: ["I can help you with research, coding, ", "writing, planning and much more. ", "I can also run this website for you."] };
}

const server = http.createServer(async (req, res) => {
  const body = await new Promise((r) => { let b = ""; req.on("data", (c) => (b += c)); req.on("end", () => r(b)); });
  const key = req.headers["x-goog-api-key"];
  requests.push({ method: req.method, url: req.url, key, body: body.slice(0, 2000) });
  if (req.url === "/__requests") { res.setHeader("content-type", "application/json"); return res.end(JSON.stringify(requests)); }
  if (key !== EXPECTED_KEY) { res.statusCode = 400; return res.end(JSON.stringify({ error: { code: 400, message: "API key not valid. Please pass a valid API key." } })); }

  if (req.method === "GET" && req.url.startsWith("/v1beta/models")) {
    res.setHeader("content-type", "application/json");
    return res.end(JSON.stringify({ models: [
      { name: "models/gemini-2.5-flash", supportedGenerationMethods: ["generateContent"] },
      { name: "models/gemini-2.5-pro", supportedGenerationMethods: ["generateContent"] },
    ] }));
  }
  const json = JSON.parse(body || "{}");
  if (req.url.includes(":generateContent")) {
    const hasImage = json.contents?.[0]?.parts?.some((p) => p.inline_data?.data);
    res.setHeader("content-type", "application/json");
    return res.end(JSON.stringify({ candidates: [{ content: { parts: [{ text: hasImage ? "I can see a test pattern: a red square on a blue background." : "No image received." }] } }] }));
  }
  if (req.url.includes(":streamGenerateContent")) {
    const s = script(json.contents || []);
    if (s.status) { res.statusCode = s.status; return res.end(JSON.stringify({ error: { message: "Internal error" } })); }
    res.setHeader("content-type", "text/event-stream");
    const send = (o) => res.write(`data: ${JSON.stringify(o)}\r\n\r\n`);
    if (s.call) {
      if (s.lead) send({ candidates: [{ content: { role: "model", parts: [{ text: s.lead }] } }] });
      send({ candidates: [{ content: { role: "model", parts: [{ functionCall: s.call, thoughtSignature: "mock-signature" }] }, finishReason: "STOP" }] });
      return res.end();
    }
    for (const t of s.text) {
      send({ candidates: [{ content: { role: "model", parts: [{ text: t }] } }] });
      await new Promise((r) => setTimeout(r, s.delay ?? 40));
    }
    send({ candidates: [{ content: { role: "model", parts: [] }, finishReason: "STOP" }] });
    return res.end();
  }
  res.statusCode = 404;
  res.end("{}");
});

server.listen(PORT, "127.0.0.1", () => console.log(`mock gemini on ${PORT}`));
