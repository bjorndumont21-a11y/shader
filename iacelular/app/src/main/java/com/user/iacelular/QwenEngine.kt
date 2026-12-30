package com.user.iacelular

import android.content.Context
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.channels.awaitClose
import java.io.File

/**
 * Camada Kotlin que fala com o llama.cpp via JNI.
 * O modelo (.gguf) fica em /data/data/<pacote>/files/models/qwen2.5-0.5b-instruct-q4_k_m.gguf
 * e é baixado na primeira abertura do app (ver ModelDownloader).
 *
 * Modelo 0.5B escolhido porque o aparelho alvo tem só 3GB de RAM total — ver
 * AppOrchestrator.kt para a regra de nunca manter isso carregado junto com o
 * compilador (proot/MinGW), que também disputa memória.
 */
class QwenEngine(private val context: Context) {

    private var nativeHandle: Long = 0L
    val isLoaded: Boolean
        get() = nativeHandle != 0L
    private val modelFile: File
        get() = File(context.filesDir, "models/qwen2.5-0.5b-instruct-q4_k_m.gguf")

    init {
        System.loadLibrary("qwen_bridge") // carrega libqwen_bridge.so (ver native-lib.cpp)
    }

    fun isModelReady(): Boolean = modelFile.exists()

    /** Carrega o modelo na memória. Chamar numa thread de background (não na UI thread). */
    fun load(nThreads: Int = Runtime.getRuntime().availableProcessors().coerceAtMost(4)) {
        if (!isModelReady()) throw IllegalStateException("Modelo ainda não foi baixado")
        nativeHandle = nativeLoadModel(modelFile.absolutePath, nThreads)
        if (nativeHandle == 0L) throw IllegalStateException("Falha ao carregar o modelo (memória insuficiente?)")
    }

    fun unload() {
        if (nativeHandle != 0L) {
            nativeFreeModel(nativeHandle)
            nativeHandle = 0L
        }
    }

    /**
     * Gera a resposta em streaming (token a token) para um prompt de chat.
     * Use dentro de uma coroutine (ex: viewModelScope.launch(Dispatchers.Default) { ... }).
     */
    fun generate(prompt: String, maxTokens: Int = 512): Flow<String> = callbackFlow {
        if (nativeHandle == 0L) {
            close(IllegalStateException("Modelo não carregado"))
            return@callbackFlow
        }
        val callback = object : TokenCallback {
            override fun onToken(token: String): Boolean {
                val sent = trySend(token).isSuccess
                return sent // retornar false interrompe a geração (botão "parar")
            }
        }
        nativeGenerate(nativeHandle, prompt, maxTokens, callback)
        close()
        awaitClose { /* nada a limpar aqui; load/unload controlam o ciclo de vida do modelo */ }
    }

    // --- Ponte nativa (implementada em native-lib.cpp) ---
    private external fun nativeLoadModel(modelPath: String, nThreads: Int): Long
    private external fun nativeFreeModel(handle: Long)
    private external fun nativeGenerate(handle: Long, prompt: String, maxTokens: Int, cb: TokenCallback)

    interface TokenCallback {
        /** Retorna true para continuar gerando, false para parar. */
        fun onToken(token: String): Boolean
    }
}
