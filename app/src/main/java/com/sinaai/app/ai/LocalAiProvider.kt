package com.sinaai.app.ai

import com.sinaai.app.domain.*
import java.io.File
import kotlinx.coroutines.flow.*

/** To be implemented by a llama.cpp binding. No implementation exists yet. */
interface LocalEngine {
    fun generate(model: File, context: List<Message>): Flow<String>
}

enum class ModelStatus { MISSING, INVALID, LOW_MEMORY, OK }

data class GgufHeader(val version: Int, val tensors: Long, val metadataEntries: Long)

object ModelManager {
    fun header(model: File): GgufHeader? {
        val bytes = ByteArray(24)
        if (model.length() < 24) return null
        java.io.DataInputStream(model.inputStream()).use { it.readFully(bytes) }
        if (String(bytes, 0, 4) != "GGUF") return null
        val b = java.nio.ByteBuffer.wrap(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
        return GgufHeader(b.getInt(4), b.getLong(8), b.getLong(16))
    }
    fun check(model: File?, freeRam: Long): ModelStatus {
        if (model == null || !model.isFile) return ModelStatus.MISSING
        val magic = ByteArray(4)
        val read = model.inputStream().use { it.read(magic) }
        if (read != 4 || String(magic) != "GGUF") return ModelStatus.INVALID
        // Rough headroom estimate; tune once a real engine exists.
        return if (model.length() + model.length() / 5 > freeRam) ModelStatus.LOW_MEMORY else ModelStatus.OK
    }
    fun hasSpaceFor(directory: File, bytes: Long) = directory.usableSpace > bytes
}

class LocalAiProvider(
    private val engine: LocalEngine? = null,
    private val model: () -> File? = { null },
    private val freeRam: () -> Long = { 0L }
) : AiProvider {
    override val isAvailable get() = engine != null && ModelManager.check(model(), freeRam()) == ModelStatus.OK
    override fun respond(context: List<Message>): Flow<String> {
        val file = model()
        return if (engine != null && file != null && isAvailable) engine.generate(file, context)
        else flow { throw AiException(AiError.LOCAL_UNAVAILABLE) }
    }
}
