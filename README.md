# Sina AI 0.1.3

Phase 1 of the Sina plan: fix the app and make the gateway independent of any one AI company.

**No APK has been built yet.** Google's Maven and the Gradle plugin portal were unreachable where this version was written, so the Android code and Gradle setup are still unverified. The first green GitHub Actions run is the gate for phase 1.

## What changed in 0.1.3
- Unit tests: real `org.json` added for JVM tests (the Android stub threw "not mocked", so `CoreTest` could not pass in Gradle).
- A stopped or failed partial reply is now removed from the chat, so it is never saved or sent back as a complete answer.
- Chat bubbles: the user's messages sit on the end side (right in English, left in Arabic), Sina's on the start side.
- Saving cloud settings can no longer hang if the token fails to decrypt; it waits at most 5 seconds, then checks the server.
- App language has one source of truth (the `ui` preference), read before the screen is built.
- Gateway rewritten to speak the OpenAI-compatible chat API (see below), with Sina's persona as the system prompt, constant-time token checks and request size limits.
- Gateway tests (`proxy/worker.test.mjs`) run in CI before the Android build.

## Build and install
- GitHub: every push to `main` and every pull request runs `.github/workflows/android-ci.yml` → Actions → download `SinaAI-0.1.3-debug` → unzip → install (allow unknown apps). The APK is uploaded before the unit tests run, so a red run may still contain an APK.
- Local (JDK 17, SDK 36): `sh gradlew assembleDebug testDebugUnitTest` and `node proxy/worker.test.mjs`.
- Updating over a build signed on another machine may require uninstalling first, which erases chats.

## Gateway setup (Cloudflare Worker)
Deploy `proxy/worker.js`. It works with any OpenAI-compatible server, so moving Sina to your own model is a settings change, not a code change.

| Setting | Kind | Now (Gemini) | Phase 2 (your own server) |
| --- | --- | --- | --- |
| `MODEL_BASE_URL` | variable | `https://generativelanguage.googleapis.com/v1beta/openai` | `https://your-server/v1` (vLLM or Ollama) |
| `MODEL_NAME` | variable | a current Gemini model ID | the model you serve, e.g. your Qwen3-8B + Sina LoRA |
| `MODEL_API_KEY` | secret | your Gemini API key | your server's key, or leave empty |
| `DEVICE_TOKENS` | secret | random strings of 32+ characters, comma separated, one per device | same |
| `SINA_PROMPT` | variable, optional | replaces the built-in persona | same |

Variables from 0.1.2 (`GEMINI_API_KEY`, `GEMINI_MODEL`) are no longer read.

In the app's Settings enter the Worker URL and this device's token. "Server connected" appears only after the Worker answers and the model server accepts the key.

## Security
- No keys or tokens in the APK. The device token is typed at runtime and encrypted with Android Keystore.
- It is still a bearer secret: anyone who obtains it can use your quota until you remove it. There is no user login; add Cloudflare rate limiting.
- A saved token is dropped when the server URL changes. HTTPS only; backup and device transfer excluded; no logging.
- Chat history is stored unencrypted in the app's private storage.

## Tests
- Run here: gateway, 22 checks against a mock OpenAI-style server (auth, health, streaming, truncated stream, rate limit, bad input, size limits, persona).
- Written, not run here (they run in CI): the Kotlin unit tests, including a new check that a stopped partial reply is dropped, and the Room reopen/delete test.
- Not tested: device install, UI/RTL, real Gemini or vLLM.

## Limitations
- No local (on-phone) inference. The plan runs Sina's model on your own server instead (phase 2).
- No long-term memory yet (phase 4); attachments and voice disabled.
- No release signing or minification.
