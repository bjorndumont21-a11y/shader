package com.user.iacelular

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

/** Baixa o modelo .gguf na primeira abertura do app. */
object ModelDownloader {
    const val MODEL_NAME = "qwen2.5-0.5b-instruct-q4_k_m.gguf"
    private const val URL_MODEL =
        "https://huggingface.co/Qwen/Qwen2.5-0.5B-Instruct-GGUF/resolve/main/$MODEL_NAME"

    /** onProgress recebe a porcentagem (0 a 100). Lanca excecao se falhar. */
    suspend fun download(context: Context, onProgress: (Int) -> Unit) = withContext(Dispatchers.IO) {
        val dir = File(context.filesDir, "models").apply { mkdirs() }
        val dest = File(dir, MODEL_NAME)
        if (dest.exists()) return@withContext
        val part = File(dir, "$MODEL_NAME.part")
        part.delete()

        var url = URL(URL_MODEL)
        var conn: HttpURLConnection
        var redirects = 0
        while (true) {
            conn = url.openConnection() as HttpURLConnection
            conn.connectTimeout = 20000
            conn.readTimeout = 30000
            conn.instanceFollowRedirects = false
            val code = conn.responseCode
            if (code in 301..308 && redirects < 6) {
                url = URL(url, conn.getHeaderField("Location"))
                conn.disconnect()
                redirects++
                continue
            }
            if (code != 200) throw IllegalStateException("Servidor respondeu $code")
            break
        }
        val total = conn.contentLengthLong
        conn.inputStream.use { input ->
            part.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var done = 0L
                var last = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    done += n
                    val now = System.currentTimeMillis()
                    if (now - last > 400 && total > 0) { onProgress((done * 100 / total).toInt()); last = now }
                }
                onProgress(100)
            }
        }
        if (total > 0 && part.length() != total) { part.delete(); throw IllegalStateException("Download incompleto") }
        if (!part.renameTo(dest)) throw IllegalStateException("Nao consegui salvar o modelo")
    }
}
