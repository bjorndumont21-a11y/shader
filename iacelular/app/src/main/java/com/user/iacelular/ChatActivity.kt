package com.user.iacelular

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn

class ChatActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var status: TextView
    private lateinit var progress: ProgressBar
    private lateinit var chat: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var send: Button
    private lateinit var stop: Button
    private var genJob: Job? = null
    private var ready = false
    private val history = mutableListOf<Pair<String, String>>() // usuario, assistente

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val d = resources.displayMetrics.density
        fun dp(v: Int) = (v * d).toInt()

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.WHITE)
            setPadding(dp(12), dp(28), dp(12), dp(8))
        }
        val title = TextView(this).apply {
            text = "IA Celular"; textSize = 20f; setTypeface(typeface, Typeface.BOLD); setTextColor(Color.BLACK)
        }
        status = TextView(this).apply { textSize = 13f; setTextColor(Color.DKGRAY) }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; visibility = View.GONE
        }
        chat = TextView(this).apply { textSize = 16f; setTextColor(Color.BLACK); setTextIsSelectable(true) }
        scroll = ScrollView(this).apply { addView(chat) }

        input = EditText(this).apply {
            hint = "Pergunte alguma coisa"
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 4
            imeOptions = EditorInfo.IME_FLAG_NO_ENTER_ACTION
        }
        send = Button(this).apply { text = "Enviar" }
        stop = Button(this).apply { text = "Parar"; visibility = View.GONE }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(input, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            addView(send)
            addView(stop)
        }
        root.addView(title)
        root.addView(status)
        root.addView(progress, LinearLayout.LayoutParams(-1, dp(8)))
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        root.addView(bar)
        setContentView(root)

        send.setOnClickListener { sendMessage() }
        stop.setOnClickListener { genJob?.cancel() }
        setReady(false)
        prepare()
    }

    private fun setReady(r: Boolean) {
        ready = r
        send.isEnabled = r
        input.isEnabled = r
    }

    private fun prepare() {
        scope.launch {
            try {
                val engine = AppOrchestrator.engine(this@ChatActivity)
                if (!engine.isModelReady()) {
                    status.text = "Baixando o modelo (uma vez so, cerca de 400 MB). Use o Wi-Fi."
                    progress.visibility = View.VISIBLE
                    ModelDownloader.download(this@ChatActivity) { done, total ->
                        runOnUiThread {
                            if (total > 0) progress.progress = (done * 1000 / total).toInt()
                            status.text = "Baixando o modelo: ${done / 1048576} MB" +
                                (if (total > 0) " de ${total / 1048576} MB" else "")
                        }
                    }
                    progress.visibility = View.GONE
                }
                status.text = "Carregando o modelo..."
                withContext(Dispatchers.Default) { AppOrchestrator.ensureLoaded(this@ChatActivity) }
                status.text = "Pronto. Modelo Qwen2.5 0.5B rodando no aparelho, sem internet."
                setReady(true)
            } catch (e: Throwable) {
                progress.visibility = View.GONE
                status.text = "Erro: ${e.message ?: e.javaClass.simpleName}. Feche e abra o app para tentar de novo."
            }
        }
    }

    private fun buildPrompt(user: String): String {
        val sb = StringBuilder()
        sb.append("<|im_start|>system\nVoce e um assistente prestativo. Responda em portugues, de forma clara e curta.<|im_end|>\n")
        for ((u, a) in history.takeLast(4)) {
            sb.append("<|im_start|>user\n").append(u).append("<|im_end|>\n")
            sb.append("<|im_start|>assistant\n").append(a).append("<|im_end|>\n")
        }
        sb.append("<|im_start|>user\n").append(user).append("<|im_end|>\n<|im_start|>assistant\n")
        return sb.toString()
    }

    private fun sendMessage() {
        val text = input.text.toString().trim()
        if (text.isEmpty() || !ready || genJob?.isActive == true) return
        input.setText("")
        val prompt = buildPrompt(text)
        chat.append("\nVoce: $text\n\nIA: ")
        scrollDown()
        send.visibility = View.GONE; stop.visibility = View.VISIBLE
        val reply = StringBuilder()
        genJob = scope.launch {
            try {
                AppOrchestrator.engine(this@ChatActivity).generate(prompt, 512)
                    .flowOn(Dispatchers.Default)
                    .catch { e -> chat.append("\n[erro: ${e.message}]") }
                    .collect { tok ->
                        reply.append(tok)
                        chat.append(tok)
                        scrollDown()
                    }
            } finally {
                chat.append("\n")
                if (reply.isNotEmpty()) history.add(text to reply.toString().trim())
                send.visibility = View.VISIBLE; stop.visibility = View.GONE
            }
        }
    }

    private fun scrollDown() { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }

    override fun onDestroy() {
        super.onDestroy()
        genJob?.cancel()
        scope.cancel()
        if (isFinishing) AppOrchestrator.release()
    }
}
