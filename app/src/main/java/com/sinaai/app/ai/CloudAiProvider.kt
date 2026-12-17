package com.sinaai.app.ai

import com.sinaai.app.domain.*
import com.sinaai.app.security.EndpointPolicy
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.*
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.*
import org.json.*

/**
 * POST {"messages":[{"role","content"}]}. The reply is either {"reply":"..."}
 * or an event stream of data: {"delta":"..."} lines ending with data: [DONE].
 */
class CloudAiProvider(
    private val url: () -> String,
    private val token: () -> String = { "" },
    private val isOnline: () -> Boolean = { true },
    private val allowed: (String) -> Boolean = EndpointPolicy::isSecure
) : AiProvider {
    override val isAvailable get() = allowed(url())

    /** Null means the server answered {"status":"ok"} to an authenticated GET. */
    suspend fun check(): AiError? = withContext(Dispatchers.IO) {
        if (!isAvailable) return@withContext AiError.NOT_CONFIGURED
        if (!isOnline()) return@withContext AiError.OFFLINE
        var c: HttpURLConnection? = null
        try {
            c = URL(url()).openConnection() as HttpURLConnection
            c.connectTimeout = 10_000
            c.readTimeout = 10_000
            c.instanceFollowRedirects = false
            token().takeIf { it.isNotBlank() }?.let { c.setRequestProperty("Authorization", "Bearer " + it) }
            when (c.responseCode) {
                200 -> if (JSONObject(c.inputStream.bufferedReader().use { it.readText() }).optString("status") == "ok") null
                    else AiError.INVALID_RESPONSE
                401, 403 -> AiError.AUTH
                429 -> AiError.RATE_LIMIT
                in 500..599 -> AiError.SERVER_UNAVAILABLE
                else -> AiError.API
            }
        } catch (e: IOException) {
            AiError.SERVER_UNAVAILABLE
        } catch (e: JSONException) {
            AiError.INVALID_RESPONSE
        } finally {
            c?.disconnect()
        }
    }

    override fun respond(context: List<Message>): Flow<String> = channelFlow {
        if (!isAvailable) throw AiException(AiError.NOT_CONFIGURED)
        if (!isOnline()) throw AiException(AiError.OFFLINE)
        var connection: HttpURLConnection? = null
        launch(Dispatchers.IO) {
            try {
                val c = (URL(url()).openConnection() as HttpURLConnection).also { connection = it }
                c.requestMethod = "POST"
                c.connectTimeout = 15_000
                c.readTimeout = 60_000
                c.doOutput = true
                c.instanceFollowRedirects = false
                c.setRequestProperty("Content-Type", "application/json")
                token().takeIf { it.isNotBlank() }?.let { c.setRequestProperty("Authorization", "Bearer " + it) }
                val items = JSONArray()
                context.forEach {
                    items.put(JSONObject().put("role", if (it.fromUser) "user" else "assistant").put("content", it.text))
                }
                c.outputStream.use { it.write(JSONObject().put("messages", items).toString().toByteArray()) }
                when (c.responseCode) {
                    in 200..299 -> Unit
                    401, 403 -> throw AiException(AiError.AUTH)
                    429 -> throw AiException(AiError.RATE_LIMIT)
                    in 500..599 -> throw AiException(AiError.SERVER_UNAVAILABLE)
                    else -> throw AiException(AiError.API)
                }
                c.inputStream.bufferedReader().use { reader ->
                    if (c.contentType.orEmpty().startsWith("text/event-stream")) {
                        var done = false
                        var received = false
                        while (!done) {
                            val line = reader.readLine() ?: break
                            if (!line.startsWith("data:")) continue
                            val data = line.removePrefix("data:").trim()
                            if (data == "[DONE]") done = true else {
                                val delta = JSONObject(data).getString("delta")
                                if (delta.isNotEmpty()) { received = true; send(delta) }
                            }
                        }
                        // A stream cut before [DONE] must not look like a complete answer.
                        if (!done || !received) throw AiException(AiError.INVALID_RESPONSE)
                    } else {
                        val reply = JSONObject(reader.readText()).getString("reply")
                        if (reply.isBlank()) throw AiException(AiError.INVALID_RESPONSE)
                        send(reply)
                    }
                }
                close()
            } catch (e: IOException) {
                ensureActive()
                throw AiException(if (isOnline()) AiError.SERVER_UNAVAILABLE else AiError.OFFLINE)
            } catch (e: JSONException) {
                throw AiException(AiError.INVALID_RESPONSE)
            }
        }
        awaitClose { connection?.disconnect() }
    }
}
