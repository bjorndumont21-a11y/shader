package com.user.iacelular

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * Regra de memoria do aparelho (3 GB de RAM): o Qwen e qualquer compilador pesado
 * (proot/MinGW) nunca ficam na RAM ao mesmo tempo.
 */
class AppOrchestrator(private val context: Context, private val qwen: QwenEngine) {
    private val mutex = Mutex()

    /** Garante o modelo carregado (em background). */
    suspend fun ensureQwenLoaded() = mutex.withLock {
        if (!qwen.isLoaded) withContext(Dispatchers.Default) { qwen.load() }
    }

    /** Descarrega o Qwen para liberar RAM. */
    suspend fun unloadQwen() = mutex.withLock { qwen.unload() }

    /** Roda [block] (ex.: um compilador) com o Qwen fora da memoria; recarrega depois. */
    suspend fun <T> withQwenUnloaded(block: suspend () -> T): T = mutex.withLock {
        qwen.unload()
        try { block() } finally { withContext(Dispatchers.Default) { if (!qwen.isLoaded) qwen.load() } }
    }
}
