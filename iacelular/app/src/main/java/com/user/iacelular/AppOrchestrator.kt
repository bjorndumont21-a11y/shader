package com.user.iacelular

import android.content.Context

/**
 * Regra de memoria do aparelho (3 GB de RAM): o modelo so fica carregado enquanto o app
 * esta aberto e e descarregado ao sair, para nao disputar memoria com outros programas
 * (por exemplo, um compilador rodando em paralelo).
 */
object AppOrchestrator {
    private var engine: QwenEngine? = null

    @Synchronized
    fun engine(context: Context): QwenEngine {
        val e = engine ?: QwenEngine(context.applicationContext).also { engine = it }
        return e
    }

    /** Chamar em thread de background. */
    @Synchronized
    fun ensureLoaded(context: Context) {
        val e = engine(context)
        if (!e.isLoaded) e.load()
    }

    @Synchronized
    fun release() {
        engine?.unload()
    }
}
