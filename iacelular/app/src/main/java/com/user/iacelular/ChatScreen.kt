package com.user.iacelular

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel

private val Surf = Color(0xFF262626)
private val SurfHi = Color(0xFF303030)
private val Dim = Color(0xFF9A9A9A)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ChatScreen(viewModel: ChatViewModel = viewModel()) {
    val mensagens by viewModel.mensagens.collectAsState()
    val estado by viewModel.estado.collectAsState()
    var textoDigitado by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val pronto = estado is EstadoApp.Pronto
    val ocupado = estado is EstadoApp.Gerando || estado is EstadoApp.Verificando
    val ultimoTamanho = mensagens.lastOrNull()?.texto?.length ?: 0

    LaunchedEffect(mensagens.size, ultimoTamanho) {
        if (mensagens.isNotEmpty()) listState.scrollToItem(mensagens.size - 1)
    }

    fun enviar(t: String) {
        viewModel.enviarPergunta(t)
        textoDigitado = ""
    }

    Scaffold(
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.background),
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.mipmap.ic_launcher_round),
                            contentDescription = null,
                            modifier = Modifier.size(32.dp).clip(CircleShape),
                        )
                        Spacer(Modifier.width(10.dp))
                        Text("IA Celular", fontWeight = FontWeight.Bold, fontSize = 19.sp)
                    }
                },
                actions = {
                    Box(
                        modifier = Modifier.padding(end = 8.dp).size(42.dp).clip(CircleShape)
                            .background(Surf).clickable { viewModel.novaConversa() },
                        contentAlignment = Alignment.Center,
                    ) { Text("+", fontSize = 24.sp) }
                },
            )
        },
        bottomBar = {
            Column(Modifier.navigationBarsPadding().imePadding()) {
                StatusBar(estado)
                LinhaDeEntrada(
                    texto = textoDigitado,
                    habilitado = pronto,
                    ocupado = ocupado,
                    onTextoMudou = { textoDigitado = it },
                    onEnviar = { enviar(textoDigitado) },
                    onParar = { viewModel.parar() },
                )
            }
        },
    ) { padding ->
        Box(Modifier.fillMaxSize().padding(padding)) {
            if (mensagens.isEmpty()) {
                TelaVazia(habilitado = pronto, onSugestao = { enviar(it) })
            } else {
                LazyColumn(
                    state = listState,
                    modifier = Modifier.fillMaxSize().padding(horizontal = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                    contentPadding = PaddingValues(vertical = 12.dp),
                ) {
                    items(mensagens) { msg -> BalaoMensagem(msg) }
                }
            }
        }
    }
}

@Composable
private fun TelaVazia(habilitado: Boolean, onSugestao: (String) -> Unit) {
    Column(
        modifier = Modifier.fillMaxSize().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Image(
            painter = painterResource(R.mipmap.ic_launcher_round),
            contentDescription = null,
            modifier = Modifier.size(84.dp).clip(CircleShape),
        )
        Spacer(Modifier.height(18.dp))
        Text("Como posso ajudar?", fontSize = 26.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
        Spacer(Modifier.height(6.dp))
        Text("Funciona no seu celular. Com internet, confere os fatos na Wikipédia.", color = Dim, fontSize = 14.sp, textAlign = TextAlign.Center)
        for (s in listOf("Quem é o presidente do Brasil hoje?", "Explique algo de forma simples", "Me conte uma curiosidade")) {
            Spacer(Modifier.height(12.dp))
            Box(
                modifier = Modifier.clip(RoundedCornerShape(22.dp)).background(Surf)
                    .clickable(enabled = habilitado) { onSugestao(s) }
                    .padding(horizontal = 18.dp, vertical = 11.dp),
            ) { Text(s, fontSize = 15.sp) }
        }
    }
}

@Composable
private fun StatusBar(estado: EstadoApp) {
    val texto = when (estado) {
        is EstadoApp.BaixandoModelo -> "Preparando modelo…"
        is EstadoApp.Baixando -> "Baixando modelo de IA: ${estado.percent}%"
        is EstadoApp.Pronto -> null // nada a mostrar quando está tudo ok e ocioso
        is EstadoApp.Gerando -> "Gerando resposta…"
        is EstadoApp.Verificando -> "Conferindo informação…"
        is EstadoApp.Erro -> "Erro: ${estado.mensagem}"
    }
    if (texto != null) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 4.dp)
                .clip(RoundedCornerShape(14.dp)).background(Surf).padding(12.dp),
        ) {
            Text(texto, fontSize = 13.sp, color = if (estado is EstadoApp.Erro) Color(0xFFFF8A80) else Color(0xFFECECEC))
            if (estado is EstadoApp.Baixando) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { estado.percent / 100f },
                    modifier = Modifier.fillMaxWidth().height(6.dp).clip(RoundedCornerShape(3.dp)),
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = SurfHi,
                )
            }
        }
    }
}

@Composable
private fun LinhaDeEntrada(
    texto: String,
    habilitado: Boolean,
    ocupado: Boolean,
    onTextoMudou: (String) -> Unit,
    onEnviar: () -> Unit,
    onParar: () -> Unit,
) {
    val pode = habilitado && texto.isNotBlank()
    Row(
        modifier = Modifier.fillMaxWidth().padding(12.dp).clip(RoundedCornerShape(28.dp))
            .background(Surf).padding(start = 6.dp, end = 6.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TextField(
            value = texto,
            onValueChange = onTextoMudou,
            enabled = habilitado,
            modifier = Modifier.weight(1f),
            maxLines = 5,
            placeholder = { Text(if (habilitado || ocupado) "Pergunte algo…" else "Aguarde o modelo ficar pronto…", color = Dim) },
            colors = TextFieldDefaults.colors(
                focusedContainerColor = Color.Transparent,
                unfocusedContainerColor = Color.Transparent,
                disabledContainerColor = Color.Transparent,
                focusedIndicatorColor = Color.Transparent,
                unfocusedIndicatorColor = Color.Transparent,
                disabledIndicatorColor = Color.Transparent,
            ),
        )
        Box(
            modifier = Modifier.size(42.dp).clip(CircleShape)
                .background(if (ocupado || pode) Color.White else SurfHi)
                .clickable(enabled = ocupado || pode) { if (ocupado) onParar() else onEnviar() },
            contentAlignment = Alignment.Center,
        ) {
            Text(
                if (ocupado) "■" else "↑",
                color = if (ocupado || pode) Color.Black else Dim,
                fontSize = 20.sp,
            )
        }
    }
}

@Composable
private fun BalaoMensagem(msg: ChatMessage) {
    if (msg.deUsuario) {
        Box(modifier = Modifier.fillMaxWidth(), contentAlignment = Alignment.CenterEnd) {
            Box(
                modifier = Modifier.widthIn(max = 300.dp).clip(RoundedCornerShape(20.dp))
                    .background(Surf).padding(horizontal = 16.dp, vertical = 11.dp),
            ) { SelectionContainer { Text(msg.texto, fontSize = 16.sp) } }
        }
    } else {
        if (msg.texto.isEmpty()) {
            Text("Pensando…", color = Dim, fontSize = 16.sp)
        } else {
            SelectionContainer { Text(msg.texto, fontSize = 16.sp, lineHeight = 22.sp) }
        }
    }
}
