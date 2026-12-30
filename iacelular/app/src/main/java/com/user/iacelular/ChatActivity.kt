package com.user.iacelular

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.widget.*
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.flowOn

class ChatActivity : Activity() {

    // Paleta (tema escuro)
    private val BG = Color.parseColor("#131313")
    private val SURFACE = Color.parseColor("#262626")
    private val SURFACE_HI = Color.parseColor("#303030")
    private val TEXT = Color.parseColor("#ECECEC")
    private val TEXT_DIM = Color.parseColor("#9A9A9A")
    private val ACCENT = Color.parseColor("#7B5CFF")

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private lateinit var statusCard: LinearLayout
    private lateinit var statusText: TextView
    private lateinit var progress: ProgressBar
    private lateinit var emptyState: LinearLayout
    private lateinit var messages: LinearLayout
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private lateinit var actionBtn: TextView
    private var genJob: Job? = null
    private var ready = false
    private val history = mutableListOf<Pair<String, String>>() // usuario, assistente

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply { setColor(color); cornerRadius = dp(radiusDp).toFloat() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.statusBarColor = BG
        window.navigationBarColor = BG

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(BG)
            fitsSystemWindows = true
        }

        // ---------- Cabecalho ----------
        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
        }
        val title = TextView(this).apply {
            text = "IA Celular"; textSize = 19f; setTextColor(TEXT)
            setTypeface(typeface, Typeface.BOLD)
        }
        val newChat = TextView(this).apply {
            text = "+"; textSize = 24f; setTextColor(TEXT); gravity = Gravity.CENTER
            background = rounded(SURFACE, 22)
            setOnClickListener { newConversation() }
        }
        val header = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(8))
            addView(logo, LinearLayout.LayoutParams(dp(34), dp(34)))
            addView(title, LinearLayout.LayoutParams(0, -2, 1f).apply { leftMargin = dp(10) })
            addView(newChat, LinearLayout.LayoutParams(dp(44), dp(44)))
        }
        root.addView(header)

        // ---------- Cartao de status (download / carregando / erro) ----------
        statusText = TextView(this).apply { textSize = 14f; setTextColor(TEXT) }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 1000; visibility = View.GONE
            progressTintList = ColorStateList.valueOf(ACCENT)
            progressBackgroundTintList = ColorStateList.valueOf(SURFACE_HI)
        }
        statusCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(SURFACE, 16)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            addView(statusText)
            addView(progress, LinearLayout.LayoutParams(-1, dp(10)).apply { topMargin = dp(10) })
        }
        root.addView(statusCard, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(16), dp(4), dp(16), dp(4))
        })

        // ---------- Area central: tela vazia + mensagens ----------
        messages = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(16), dp(8), dp(16), dp(16))
        }
        scroll = ScrollView(this).apply {
            isVerticalScrollBarEnabled = false
            addView(messages, FrameLayout.LayoutParams(-1, -2))
        }

        val bigLogo = ImageView(this).apply { setImageResource(R.mipmap.ic_launcher) }
        val hello = TextView(this).apply {
            text = "Como posso ajudar?"; textSize = 26f; setTextColor(TEXT); gravity = Gravity.CENTER
            setTypeface(typeface, Typeface.BOLD)
        }
        val sub = TextView(this).apply {
            text = "Funciona no seu celular, sem internet"; textSize = 14f
            setTextColor(TEXT_DIM); gravity = Gravity.CENTER
        }
        emptyState = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(dp(24), 0, dp(24), dp(24))
            addView(bigLogo, LinearLayout.LayoutParams(dp(84), dp(84)))
            addView(hello, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(18) })
            addView(sub, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
            for (s in listOf("Explique algo de forma simples", "Escreva um e-mail educado", "Me conte uma curiosidade")) {
                val chip = TextView(this@ChatActivity).apply {
                    text = s; textSize = 15f; setTextColor(TEXT); gravity = Gravity.CENTER
                    background = rounded(SURFACE, 22)
                    setPadding(dp(18), dp(11), dp(18), dp(11))
                    setOnClickListener { if (ready) { input.setText(s); sendMessage() } }
                }
                addView(chip, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(12) })
            }
        }

        val center = FrameLayout(this).apply {
            addView(scroll, FrameLayout.LayoutParams(-1, -1))
            addView(emptyState, FrameLayout.LayoutParams(-1, -1))
        }
        root.addView(center, LinearLayout.LayoutParams(-1, 0, 1f))

        // ---------- Barra de entrada ----------
        input = EditText(this).apply {
            hint = "Pergunte à IA"
            setHintTextColor(TEXT_DIM); setTextColor(TEXT); textSize = 16f
            background = null
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES
            maxLines = 5
            setPadding(dp(8), dp(10), dp(8), dp(10))
        }
        actionBtn = TextView(this).apply {
            textSize = 20f; gravity = Gravity.CENTER
            setOnClickListener { onAction() }
        }
        val bar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = rounded(SURFACE, 28)
            setPadding(dp(16), dp(6), dp(8), dp(6))
            addView(input, LinearLayout.LayoutParams(0, -2, 1f))
            addView(actionBtn, LinearLayout.LayoutParams(dp(42), dp(42)).apply { leftMargin = dp(6) })
        }
        root.addView(bar, LinearLayout.LayoutParams(-1, -2).apply {
            setMargins(dp(12), dp(6), dp(12), dp(10))
        })
        setContentView(root)

        input.addTextChangedListener(object : android.text.TextWatcher {
            override fun afterTextChanged(s: android.text.Editable?) { updateAction() }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        setReady(false)
        prepare()
    }

    // ---------- Estado dos botoes ----------
    private fun generating() = genJob?.isActive == true

    private fun updateAction() {
        if (generating()) {
            actionBtn.text = "■"; actionBtn.setTextColor(Color.BLACK)
            actionBtn.background = rounded(Color.WHITE, 21)
        } else {
            val can = ready && input.text.toString().trim().isNotEmpty()
            actionBtn.text = "↑"
            actionBtn.setTextColor(if (can) Color.BLACK else TEXT_DIM)
            actionBtn.background = rounded(if (can) Color.WHITE else SURFACE_HI, 21)
        }
    }

    private fun onAction() {
        if (generating()) genJob?.cancel() else sendMessage()
    }

    private fun setReady(r: Boolean) {
        ready = r
        input.isEnabled = r
        input.hint = if (r) "Pergunte à IA" else "Aguarde o modelo carregar..."
        updateAction()
    }

    // ---------- Preparacao do modelo ----------
    private fun prepare() {
        scope.launch {
            try {
                val engine = AppOrchestrator.engine(this@ChatActivity)
                if (!engine.isModelReady()) {
                    statusText.text = "Baixando o modelo (uma vez só, cerca de 400 MB). Use o Wi-Fi."
                    progress.visibility = View.VISIBLE
                    ModelDownloader.download(this@ChatActivity) { done, total ->
                        runOnUiThread {
                            if (total > 0) progress.progress = (done * 1000 / total).toInt()
                            statusText.text = "Baixando o modelo: ${done / 1048576} MB" +
                                (if (total > 0) " de ${total / 1048576} MB" else "")
                        }
                    }
                    progress.visibility = View.GONE
                }
                statusText.text = "Carregando o modelo..."
                progress.visibility = View.VISIBLE
                progress.isIndeterminate = true
                withContext(Dispatchers.Default) { AppOrchestrator.ensureLoaded(this@ChatActivity) }
                progress.isIndeterminate = false
                progress.visibility = View.GONE
                statusCard.visibility = View.GONE
                setReady(true)
            } catch (e: Throwable) {
                progress.isIndeterminate = false
                progress.visibility = View.GONE
                statusText.text = "Erro: ${e.message ?: e.javaClass.simpleName}. Feche e abra o app para tentar de novo."
            }
        }
    }

    // ---------- Conversa ----------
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

    private fun addUserBubble(text: String) {
        val tv = TextView(this).apply {
            this.text = text; textSize = 16f; setTextColor(TEXT)
            background = rounded(SURFACE, 20)
            setPadding(dp(16), dp(11), dp(16), dp(11))
            setTextIsSelectable(true)
            maxWidth = (resources.displayMetrics.widthPixels * 0.8f).toInt()
        }
        messages.addView(tv, LinearLayout.LayoutParams(-2, -2).apply {
            gravity = Gravity.END; topMargin = dp(14)
        })
    }

    private fun addAiText(): TextView {
        val tv = TextView(this).apply {
            text = "Pensando..."; textSize = 16f; setTextColor(TEXT_DIM)
            setLineSpacing(0f, 1.25f)
            setTextIsSelectable(true)
        }
        messages.addView(tv, LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(14) })
        return tv
    }

    private fun newConversation() {
        genJob?.cancel()
        history.clear()
        messages.removeAllViews()
        emptyState.visibility = View.VISIBLE
        updateAction()
    }

    private fun sendMessage() {
        val text = input.text.toString().trim()
        if (text.isEmpty() || !ready || generating()) return
        input.setText("")
        (getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager).hideSoftInputFromWindow(input.windowToken, 0)
        emptyState.visibility = View.GONE
        val prompt = buildPrompt(text)
        addUserBubble(text)
        val aiView = addAiText()
        scrollDown()
        val reply = StringBuilder()
        genJob = scope.launch {
            try {
                AppOrchestrator.engine(this@ChatActivity).generate(prompt, 512)
                    .flowOn(Dispatchers.Default)
                    .catch { e -> aiView.append("\n[erro: ${e.message}]") }
                    .collect { tok ->
                        if (reply.isEmpty()) { aiView.text = ""; aiView.setTextColor(TEXT) }
                        reply.append(tok)
                        aiView.append(tok)
                        scrollDown()
                    }
            } finally {
                if (reply.isEmpty()) { aiView.text = "(sem resposta)"; aiView.setTextColor(TEXT_DIM) }
                else history.add(text to reply.toString().trim())
                updateAction()
            }
        }
        updateAction()
    }

    private fun scrollDown() { scroll.post { scroll.fullScroll(View.FOCUS_DOWN) } }

    override fun onDestroy() {
        super.onDestroy()
        genJob?.cancel()
        scope.cancel()
        if (isFinishing) AppOrchestrator.release()
    }
}
