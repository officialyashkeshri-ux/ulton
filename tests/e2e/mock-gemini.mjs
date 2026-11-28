// Mock of Gemini's streamGenerateContent SSE endpoint for end-to-end tests.
import http from "node:http";
const log = [];
const server = http.createServer((req, res) => {
  if (req.url === "/__log") { res.end(JSON.stringify(log)); return; }
  let body = "";
  req.on("data", (c) => (body += c));
  req.on("end", () => {
    const j = JSON.parse(body || "{}");
    const key = req.headers["x-goog-api-key"];
    const model = /models\/([^:]+)/.exec(req.url)?.[1];
    log.push({ url: req.url, key, model, hasTools: !!j.tools, n: j.contents?.length, system: j.systemInstruction?.parts?.[0]?.text?.slice(0, 80) });
    if (key !== "test-key-123") { res.writeHead(400); res.end(JSON.stringify({ error: { message: "API key not valid" } })); return; }
    res.writeHead(200, { "content-type": "text/event-stream" });
    const send = (o) => res.write(`data: ${JSON.stringify(o)}\r\n\r\n`);
    const text = (t) => send({ candidates: [{ content: { role: "model", parts: [{ text: t }] } }] });
    const call = (name, args) => send({ candidates: [{ content: { role: "model", parts: [{ functionCall: { name, args }, thoughtSignature: "sig-" + name }] } }] });
    const last = j.contents[j.contents.length - 1];
    const fr = last.parts.find((p) => p.functionResponse);
    const userText = (last.parts.find((p) => p.text)?.text || "").toLowerCase();
    if (!j.tools) { // vision
      const hasImg = last.parts.some((p) => p.inlineData?.data?.length > 1000);
      text(hasImg ? "I can see the JARVIS dashboard with a glowing circular core." : "No image received.");
    } else if (fr) {
      // check signature was echoed back
      const prev = j.contents[j.contents.length - 2];
      const sig = prev.parts.find((p) => p.functionCall)?.thoughtSignature;
      text(`Done (${fr.functionResponse.name}, sig ${sig ? "ok" : "missing"}): ${JSON.stringify(fr.functionResponse.response).slice(0, 160)}`);
    } else if (userText.includes("theme")) call("set_theme", { accent: "gold" });
    else if (userText.includes("timer")) call("start_timer", { seconds: 120, label: "Tea" });
    else if (userText.includes("18%")) call("calculate", { expression: "18% * 4250" });
    else if (userText.includes("contact form")) call("fill_contact_form", { name: "Yash", email: "yash@example.com", message: "Hello from JARVIS" });
    else if (userText.includes("screen")) call("look_at_screen", { question: "What is on my screen?" });
    else if (userText.includes("hack")) call("run_shell", { cmd: "rm -rf /" });
    else if (userText.includes("go to settings and")) { call("navigate", { page: "settings" }); }
    else { text("Hello! I can help with "); setTimeout(() => { text("research, coding, writing and planning."); res.end(); }, 150); return; }
    send({ candidates: [{ content: { parts: [] }, finishReason: "STOP" }], usageMetadata: { promptTokenCount: 50, candidatesTokenCount: 10, totalTokenCount: 60 } });
    res.end();
  });
});
server.listen(9999, () => console.log("mock gemini on 9999"));
