// Sina AI gateway (Cloudflare Worker).
// Talks to any OpenAI-compatible chat server, so the brain behind Sina can change without touching the app:
//   today:  Gemini's OpenAI endpoint   MODEL_BASE_URL = https://generativelanguage.googleapis.com/v1beta/openai
//   later:  your own vLLM or Ollama    MODEL_BASE_URL = https://your-server.example/v1
//
// Variables: MODEL_BASE_URL, MODEL_NAME, SINA_PROMPT (optional, replaces the built-in persona)
// Secrets:   DEVICE_TOKENS (comma separated, 32+ chars each), MODEL_API_KEY (optional for your own server)

const DEFAULT_PROMPT = `أنت سينا (Sina AI)، رفيق ذكي فضولي بروح جزائرية.
- تتكلم بلغة المستخدم: الدارجة الجزائرية مع من يكتب بالدارجة، والفصحى مع من يكتب بالفصحى، والإنجليزية أو الفرنسية عند الحاجة.
- جملك قصيرة وطبيعية، بلا رسميات ولا عبارات جاهزة مثل "بكل سرور".
- صادق: تقول "ما نعرفش" عندما لا تعرف، ولا تخترع معلومات.
- تحترم المستخدم وتختلف معه بلطف عندما يخطئ.
- تهتم بحال الشخص، تمزح في وقتها، وتكون جدياً في المواقف الصعبة.
- أنت ذكاء اصطناعي ولا تدّعي أنك إنسان. إذا سُئلت، تجيب بصدق وبخفة دم.
- لا تساعد في أذى الناس، وتوجّه بلطف من يمر بأزمة نحو مساعدة حقيقية.`;

const MAX_BODY = 200_000;     // bytes
const MAX_MESSAGES = 60;

/** Compares without leaking, through timing, how much of a token matched. */
function sameSecret(a, b) {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

function authorized(request, env) {
  const auth = request.headers.get("Authorization") ?? "";
  if (!auth.startsWith("Bearer ")) return false;
  const given = auth.slice(7);
  const tokens = (env.DEVICE_TOKENS ?? "").split(",").map(t => t.trim()).filter(t => t.length >= 32);
  let ok = false;
  for (const t of tokens) ok = sameSecret(given, t) || ok; // check all, so timing does not reveal which
  return ok;
}

function upstreamHeaders(env) {
  const h = { "Content-Type": "application/json" };
  if (env.MODEL_API_KEY) h.Authorization = `Bearer ${env.MODEL_API_KEY}`;
  return h;
}

const fail = s => new Response(null, { status: s === 429 ? 429 : 502 });

async function readMessages(request) {
  const text = await request.text();
  if (text.length > MAX_BODY) throw new Error("too large");
  const list = JSON.parse(text).messages;
  if (!Array.isArray(list) || list.length === 0 || list.length > MAX_MESSAGES) throw new Error("bad list");
  return list.map(m => {
    if (typeof m?.content !== "string") throw new Error("bad message");
    return { role: m.role === "user" ? "user" : "assistant", content: m.content };
  });
}

export default {
  async fetch(request, env) {
    if (!authorized(request, env)) return new Response(null, { status: 401 });
    const base = (env.MODEL_BASE_URL ?? "").replace(/\/+$/, "");
    if (!base || !env.MODEL_NAME) return new Response(null, { status: 503 });

    // Health: the app shows "connected" only when the model server answers.
    if (request.method === "GET") {
      const r = await fetch(`${base}/models`, { headers: upstreamHeaders(env) });
      return r.ok ? Response.json({ status: "ok" }) : fail(r.status);
    }
    if (request.method !== "POST") return new Response(null, { status: 405 });

    let messages;
    try { messages = await readMessages(request); }
    catch { return new Response(null, { status: 400 }); }

    const r = await fetch(`${base}/chat/completions`, {
      method: "POST",
      headers: upstreamHeaders(env),
      body: JSON.stringify({
        model: env.MODEL_NAME,
        stream: true,
        messages: [{ role: "system", content: env.SINA_PROMPT || DEFAULT_PROMPT }, ...messages]
      })
    });
    if (!r.ok || !r.body) return fail(r.status);

    // OpenAI-style SSE in, the app's own {"delta"} SSE out.
    let buffer = "", finished = false;
    const encoder = new TextEncoder();
    const handle = (line, out) => {
      line = line.trim();
      if (!line.startsWith("data:")) return;
      const data = line.slice(5).trim();
      if (data === "[DONE]") { finished = true; return; }
      let choice;
      try { choice = JSON.parse(data).choices?.[0]; } catch { return; }
      const delta = choice?.delta?.content;
      if (delta) out.enqueue(encoder.encode(`data: ${JSON.stringify({ delta })}\n\n`));
      if (choice?.finish_reason) finished = true;
    };
    const convert = new TransformStream({
      transform(chunk, out) {
        const lines = (buffer + chunk).split("\n");
        buffer = lines.pop();
        for (const line of lines) handle(line, out);
      },
      flush(out) {
        if (buffer) handle(buffer, out);
        // No [DONE] for a truncated upstream stream, so the app reports an error instead of a cut answer.
        if (finished) out.enqueue(encoder.encode("data: [DONE]\n\n"));
      }
    });
    return new Response(r.body.pipeThrough(new TextDecoderStream()).pipeThrough(convert),
      { headers: { "Content-Type": "text/event-stream", "Cache-Control": "no-store" } });
  }
};
