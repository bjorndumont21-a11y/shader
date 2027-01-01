package com.user.iacelular

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * O Qwen 0.5B nao sabe nada recente (o conhecimento dele para em 2023/2024) e erra muitos fatos.
 * Antes de gerar, injetamos a data real do aparelho e, se houver internet, um resumo da Wikipedia.
 */
object SearchAugmenter {

    private const val SYSTEM =
        "Voce e um assistente prestativo. Responda em portugues, de forma clara e curta. " +
            "Se houver um CONTEXTO abaixo, baseie a resposta nele e na data de hoje, e nao no que voce lembra. " +
            "Se nao souber, diga que nao sabe."

    private val STOP = setOf(
        "quem", "que", "qual", "quais", "quanto", "quantos", "como", "onde", "quando", "por", "para", "pra",
        "é", "e", "o", "a", "os", "as", "de", "do", "da", "dos", "das", "em", "no", "na", "um", "uma",
        "hoje", "atual", "atualmente", "agora", "me", "diga", "fale", "sobre", "foi", "sao", "são", "eh"
    )

    fun dataDeHoje(): String =
        LocalDate.now().format(DateTimeFormatter.ofPattern("EEEE, d 'de' MMMM 'de' yyyy", Locale("pt", "BR")))

    fun isOnline(context: Context): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork ?: return false) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    /** Palavras-chave da pergunta, sem as palavras vazias. */
    private fun keywords(q: String): String =
        q.lowercase(Locale("pt", "BR")).replace(Regex("[^\\p{L}\\p{N} ]"), " ")
            .split(" ").filter { it.isNotBlank() && it !in STOP }.joinToString(" ")

    private fun get(url: String): String? {
        val c = URL(url).openConnection() as HttpURLConnection
        c.connectTimeout = 4000
        c.readTimeout = 5000
        c.setRequestProperty("User-Agent", "IACelular/1.0 (app Android)")
        return try {
            if (c.responseCode != 200) null else c.inputStream.bufferedReader().readText()
        } finally {
            c.disconnect()
        }
    }

    /** Resumo da Wikipedia (pt) mais relacionado a pergunta, ou null se offline/sem resultado. */
    suspend fun buscarContexto(context: Context, pergunta: String): String? = withContext(Dispatchers.IO) {
        if (!isOnline(context)) return@withContext null
        val kw = keywords(pergunta)
        if (kw.length < 3) return@withContext null
        try {
            val q = URLEncoder.encode(kw, "UTF-8")
            val search = get(
                "https://pt.wikipedia.org/w/api.php?action=query&list=search&srsearch=$q&srlimit=1&format=json"
            ) ?: return@withContext null
            val hits = JSONObject(search).getJSONObject("query").getJSONArray("search")
            if (hits.length() == 0) return@withContext null
            val title = hits.getJSONObject(0).getString("title")
            val enc = URLEncoder.encode(title.replace(' ', '_'), "UTF-8").replace("+", "%20")
            val sum = get("https://pt.wikipedia.org/api/rest_v1/page/summary/$enc") ?: return@withContext null
            val extract = JSONObject(sum).optString("extract", "")
            if (extract.isBlank()) null else "$title: " + extract.take(900)
        } catch (e: Exception) {
            null
        }
    }

    /** Monta o prompt completo (formato ChatML do Qwen) ja com data e contexto. */
    suspend fun buildPrompt(context: Context, pergunta: String): String {
        val ctx = buscarContexto(context, pergunta)
        val sb = StringBuilder()
        sb.append("<|im_start|>system\n").append(SYSTEM)
        sb.append("\nData de hoje: ").append(dataDeHoje()).append(".")
        if (ctx != null) sb.append("\nCONTEXTO (Wikipedia): ").append(ctx)
        sb.append("<|im_end|>\n")
        sb.append("<|im_start|>user\n").append(pergunta).append("<|im_end|>\n<|im_start|>assistant\n")
        return sb.toString()
    }
}
