import http from "node:http";
import assert from "node:assert/strict";
const worker = (await import(process.argv[2] ?? new URL("./worker.js", import.meta.url))).default;

let mode = "ok", lastBody = null, lastAuth = null;
const server = http.createServer((req, res) => {
  let body = "";
  req.on("data", c => body += c);
  req.on("end", () => {
    lastAuth = req.headers.authorization;
    if (req.method === "GET" && req.url === "/v1/models") { res.writeHead(mode === "down" ? 500 : 200); return res.end("{}"); }
    if (req.url !== "/v1/chat/completions") { res.writeHead(404); return res.end(); }
    lastBody = JSON.parse(body);
    if (mode === "limit") { res.writeHead(429); return res.end(); }
    res.writeHead(200, { "Content-Type": "text/event-stream" });
    const ev = o => `data: ${JSON.stringify(o)}\r\n\r\n`;
    res.write(ev({ choices: [{ delta: { role: "assistant" } }] }));
    res.write(ev({ choices: [{ delta: { content: "صباح " } }] }));
    res.write(ev({ choices: [{ delta: { content: "النور" } }] }));
    if (mode === "cut") return res.end();
    res.write(ev({ choices: [{ delta: {}, finish_reason: "stop" }] }));
    res.end("data: [DONE]");          // no trailing newline: must still count
  });
});
await new Promise(r => server.listen(0, "127.0.0.1", r));
const token = "t".repeat(40);
const env = { DEVICE_TOKENS: `${"x".repeat(40)}, ${token}`, MODEL_BASE_URL: `http://127.0.0.1:${server.address().port}/v1/`,
  MODEL_NAME: "qwen3-8b", MODEL_API_KEY: "k" };
const call = (method, body, auth = `Bearer ${token}`) =>
  worker.fetch(new Request("https://w/", { method, headers: { Authorization: auth }, body }), env);
const post = msgs => call("POST", JSON.stringify({ messages: msgs }));

assert.equal((await call("GET", undefined, "Bearer wrong")).status, 401);
assert.equal((await call("GET", undefined, "")).status, 401);
assert.deepEqual(await (await call("GET")).json(), { status: "ok" });
assert.equal(lastAuth, "Bearer k");
mode = "down"; assert.equal((await call("GET")).status, 502); mode = "ok";

let r = await post([{ role: "user", content: "صباح الخير" }]);
let text = await r.text();
assert.equal(r.headers.get("content-type"), "text/event-stream");
assert.equal(text, 'data: {"delta":"صباح "}\n\ndata: {"delta":"النور"}\n\ndata: [DONE]\n\n');
assert.equal(lastBody.model, "qwen3-8b");
assert.equal(lastBody.stream, true);
assert.equal(lastBody.messages[0].role, "system");
assert.match(lastBody.messages[0].content, /سينا/);
assert.deepEqual(lastBody.messages[1], { role: "user", content: "صباح الخير" });

mode = "cut";
text = await (await post([{ role: "user", content: "x" }])).text();
assert.ok(!text.includes("[DONE]"), "truncated stream must not end with DONE");
mode = "limit"; assert.equal((await post([{ role: "user", content: "x" }])).status, 429); mode = "ok";

assert.equal((await call("POST", "not json")).status, 400);
assert.equal((await post([])).status, 400);
assert.equal((await post([{ role: "user", content: 5 }])).status, 400);
assert.equal((await post(Array(61).fill({ role: "user", content: "x" }))).status, 400);
assert.equal((await call("POST", JSON.stringify({ messages: [{ role: "user", content: "x".repeat(200_001) }] }))).status, 400);
assert.equal((await call("PUT", "{}")).status, 405);

env.SINA_PROMPT = "custom";
await (await post([{ role: "user", content: "x" }])).text();
assert.equal(lastBody.messages[0].content, "custom");

server.close();
console.log("worker: all checks passed");
