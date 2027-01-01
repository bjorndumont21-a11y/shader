package com.user.iacelular

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch

data class ChatMessage(
    val texto: String,
    val deUsuario: Boolean,
)

sealed class EstadoApp {
    object BaixandoModelo : EstadoApp()
    data class Baixando(val percent: Int) : EstadoApp()
    object Pronto : EstadoApp()
    object Gerando : EstadoApp()
    object Verificando : EstadoApp() // segunda passada do FactChecker
    data class Erro(val mensagem: String) : EstadoApp()
}

/**
 * Amarra todas as peças que já construímos:
 *   ModelDownloader (baixa o .gguf na 1ª vez)
 *   -> AppOrchestrator (garante Qwen e compilador nunca juntos na RAM)
 *   -> SearchAugmenter (injeta data real + contexto da Wikipédia ANTES de gerar)
 *   -> QwenEngine (gera a resposta)
 *   -> FactChecker (confere e corrige a resposta DEPOIS de gerada)
 */
class ChatViewModel(application: Application) : AndroidViewModel(application) {

    private val qwen = QwenEngine(application)
    private val orchestrator = AppOrchestrator(application, qwen)

    private val _mensagens = MutableStateFlow<List<ChatMessage>>(emptyList())
    val mensagens: StateFlow<List<ChatMessage>> = _mensagens.asStateFlow()

    private val _estado = MutableStateFlow<EstadoApp>(EstadoApp.BaixandoModelo)
    val estado: StateFlow<EstadoApp> = _estado.asStateFlow()

    init {
        viewModelScope.launch {
            prepararModelo()
        }
    }

    private suspend fun prepararModelo() {
        try {
            if (!qwen.isModelReady()) {
                ModelDownloader.download(getApplication()) { percent ->
                    _estado.value = EstadoApp.Baixando(percent)
                }
            }
            orchestrator.ensureQwenLoaded()
            _estado.value = EstadoApp.Pronto
        } catch (e: Exception) {
            _estado.value = EstadoApp.Erro("Não foi possível preparar o modelo: ${e.message}")
        }
    }

    private var job: Job? = null

    private fun atualizarUltima(texto: String) {
        val l = _mensagens.value
        if (l.isNotEmpty()) _mensagens.value = l.dropLast(1) + ChatMessage(texto, deUsuario = false)
    }

    fun parar() { job?.cancel() }

    fun novaConversa() {
        job?.cancel()
        _mensagens.value = emptyList()
        if (_estado.value !is EstadoApp.Erro && _estado.value !is EstadoApp.Baixando) _estado.value = EstadoApp.Pronto
    }

    fun enviarPergunta(perguntaUsuario: String) {
        if (perguntaUsuario.isBlank() || _estado.value !is EstadoApp.Pronto) return
        _mensagens.value = _mensagens.value + ChatMessage(perguntaUsuario, deUsuario = true)

        job = viewModelScope.launch {
            val acc = StringBuilder()
            try {
                val context = getApplication<Application>()

                orchestrator.ensureQwenLoaded()

                // 1) Monta o prompt ja com data real + contexto externo, se aplicavel
                _estado.value = EstadoApp.Gerando
                val promptFinal = SearchAugmenter.buildPrompt(context, perguntaUsuario)

                // 2) Gera a resposta (streaming token a token, fora da thread principal)
                _mensagens.value = _mensagens.value + ChatMessage("", deUsuario = false)
                qwen.generate(promptFinal)
                    .flowOn(Dispatchers.Default)
                    .collect { token ->
                        acc.append(token)
                        atualizarUltima(acc.toString())
                    }
                val respostaAtual = acc.toString().trim()

                // 3) Confere e corrige, se necessario — substitui a ultima mensagem se mudar
                _estado.value = EstadoApp.Verificando
                val respostaFinal = FactChecker.verificarECorrigir(
                    context = context,
                    qwen = qwen,
                    perguntaOriginal = perguntaUsuario,
                    respostaGerada = respostaAtual,
                )
                if (respostaFinal != respostaAtual) atualizarUltima(respostaFinal)

                _estado.value = EstadoApp.Pronto
            } catch (e: kotlinx.coroutines.CancellationException) {
                if (acc.isEmpty()) atualizarUltima("(parado)")
                _estado.value = EstadoApp.Pronto
            } catch (e: Exception) {
                _estado.value = EstadoApp.Erro("Erro ao gerar resposta: ${e.message}")
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        qwen.unload()
    }
}
