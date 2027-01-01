package com.user.iacelular

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.fold

/**
 * Segunda passada: se houver internet e contexto da Wikipedia, pede ao Qwen para conferir a
 * resposta e corrigi-la caso contradiga o contexto. Sem internet, devolve a resposta como esta.
 */
object FactChecker {

    suspend fun verificarECorrigir(
        context: Context,
        qwen: QwenEngine,
        perguntaOriginal: String,
        respostaGerada: String,
    ): String {
        if (respostaGerada.isBlank()) return respostaGerada
        val ctx = SearchAugmenter.buscarContexto(context, perguntaOriginal) ?: return respostaGerada

        val prompt = buildString {
            append("<|im_start|>system\nVoce confere respostas. Responda em portugues.<|im_end|>\n")
            append("<|im_start|>user\n")
            append("Data de hoje: ${SearchAugmenter.dataDeHoje()}.\n")
            append("CONTEXTO (Wikipedia): $ctx\n\n")
            append("Pergunta: $perguntaOriginal\n")
            append("Resposta proposta: $respostaGerada\n\n")
            append("Se a resposta proposta contradiz o CONTEXTO, escreva apenas a resposta corrigida, curta. ")
            append("Se estiver de acordo com o CONTEXTO, repita a resposta proposta sem mudar nada.")
            append("<|im_end|>\n<|im_start|>assistant\n")
        }
        val out = StringBuilder()
        qwen.generate(prompt, 256).flowOn(Dispatchers.Default).fold(out) { acc, t -> acc.append(t) }
        val corrigida = out.toString().trim()
        // protecao contra saida vazia ou descontrolada do modelo pequeno
        if (corrigida.isBlank() || corrigida.length > respostaGerada.length * 3 + 200) return respostaGerada
        return corrigida
    }
}
