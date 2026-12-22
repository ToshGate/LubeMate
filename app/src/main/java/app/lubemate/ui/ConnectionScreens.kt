package app.lubemate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.lubemate.AppViewModel
import app.lubemate.data.ProxyAuth
import app.lubemate.data.ProxyHeader
import app.lubemate.data.ProxyMode

private val fieldShape = RoundedCornerShape(12.dp)
private val noAutocorrect = KeyboardOptions(autoCorrectEnabled = false, capitalization = KeyboardCapitalization.None,
    keyboardType = KeyboardType.Ascii, imeAction = ImeAction.Next)

/** Campo para segredos: escondido, com um olho para o mostrar. */
@Composable
fun SecretField(value: String, onChange: (String) -> Unit, label: String, modifier: Modifier = Modifier) {
    var visible by rememberSaveable { mutableStateOf(false) }
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, shape = fieldShape, modifier = modifier,
        visualTransformation = if (visible) VisualTransformation.None else PasswordVisualTransformation(),
        keyboardOptions = noAutocorrect.copy(keyboardType = KeyboardType.Password),
        trailingIcon = {
            IconButton({ visible = !visible }) {
                Icon(if (visible) Icons.Outlined.VisibilityOff else Icons.Outlined.Visibility,
                    if (visible) "Esconder" else "Mostrar")
            }
        },
    )
}

/**
 * Editor da autenticação do proxy (login e «Ligação ao servidor»).
 * Modos: Nenhuma, Cloudflare (service token) e Cabeçalhos personalizados (até 5 pares nome/valor).
 */
@Composable
fun ProxyAuthEditor(value: ProxyAuth, onChange: (ProxyAuth) -> Unit, showProblem: Boolean) {
    val modes = listOf(ProxyMode.NONE to "Nenhuma", ProxyMode.CLOUDFLARE to "Cloudflare", ProxyMode.CUSTOM to "Cabeçalhos")
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
            modes.forEachIndexed { i, (m, label) ->
                SegmentedButton(value.mode == m, {
                    onChange(value.copy(mode = m, headers = if (m == ProxyMode.CUSTOM && value.headers.isEmpty()) listOf(ProxyHeader("", "")) else value.headers))
                }, SegmentedButtonDefaults.itemShape(i, modes.size)) { Text(label, maxLines = 1) }
            }
        }
        when (value.mode) {
            ProxyMode.NONE -> Hint("O servidor responde diretamente, sem proxy com autenticação à frente.")
            ProxyMode.CLOUDFLARE -> {
                OutlinedTextField(
                    value.cfClientId, { onChange(value.copy(cfClientId = it)) }, label = { Text("Client ID") },
                    singleLine = true, shape = fieldShape, modifier = Modifier.fillMaxWidth(), keyboardOptions = noAutocorrect,
                )
                SecretField(value.cfClientSecret, { onChange(value.copy(cfClientSecret = it)) }, "Client Secret", Modifier.fillMaxWidth())
                Hint("Service token da Cloudflare Zero Trust (Access → Service credentials). A aplicação do Access precisa de uma " +
                    "política «Service Auth» com este token. A chave API do LubeLogger continua a ser usada como até aqui.")
            }
            ProxyMode.CUSTOM -> {
                value.headers.forEachIndexed { i, h ->
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            h.name, { n -> onChange(value.copy(headers = value.headers.toMutableList().also { it[i] = h.copy(name = n) })) },
                            label = { Text("Nome") }, singleLine = true, shape = fieldShape, modifier = Modifier.weight(1f),
                            keyboardOptions = noAutocorrect,
                        )
                        SecretField(h.value, { v -> onChange(value.copy(headers = value.headers.toMutableList().also { it[i] = h.copy(value = v) })) },
                            "Valor", Modifier.weight(1.3f))
                        IconButton({ onChange(value.copy(headers = value.headers.toMutableList().also { it.removeAt(i) })) }) {
                            Icon(Icons.Outlined.Close, "Retirar cabeçalho")
                        }
                    }
                }
                if (value.headers.size < ProxyAuth.MAX_HEADERS) TextButton({ onChange(value.copy(headers = value.headers + ProxyHeader("", ""))) }) {
                    Icon(Icons.Outlined.Add, null, Modifier.size(18.dp)); Spacer(Modifier.width(6.dp)); Text("Adicionar cabeçalho")
                }
                Hint("Para Authelia, Authentik ou um proxy com chave num cabeçalho. Authorization e x-api-key não podem ser usados: " +
                    "a app usa-os para se autenticar no LubeLogger.")
            }
        }
        if (showProblem) value.problem()?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium) }
    }
}

@Composable
private fun Hint(text: String) = Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)

/** Secção opcional «Autenticação do proxy» do login: fechada até ser precisa. */
@Composable
fun ProxyAuthSection(value: ProxyAuth, onChange: (ProxyAuth) -> Unit, showProblem: Boolean) {
    var open by rememberSaveable { mutableStateOf(value.enabled) }
    Column(Modifier.fillMaxWidth().clip(fieldShape).background(MaterialTheme.colorScheme.surfaceContainer)) {
        Row(
            Modifier.fillMaxWidth().clickable { open = !open }.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Outlined.Shield, null)
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text("Autenticação do proxy", style = MaterialTheme.typography.bodyLarge)
                Text(if (value.enabled) value.label() else "Opcional: Cloudflare Access ou cabeçalhos próprios",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Icon(if (open) Icons.Outlined.ExpandLess else Icons.Outlined.ExpandMore, if (open) "Fechar" else "Abrir")
        }
        if (open) Box(Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) { ProxyAuthEditor(value, onChange, showProblem) }
    }
}

/** Resumo para mostrar ao utilizador (sem valores). */
fun ProxyAuth.label(): String = when (mode) {
    ProxyMode.NONE -> "Sem autenticação do proxy"
    ProxyMode.CLOUDFLARE -> "Cloudflare Access"
    ProxyMode.CUSTOM -> plural(headers.size, "cabeçalho personalizado", "cabeçalhos personalizados")
}

// ---------- Definições → Ligação ao servidor ----------

@Composable
fun ConnectionScreen(vm: AppViewModel) {
    val cfg = vm.config ?: return
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    ConnectionContent(
        url0 = cfg.baseUrl, proxy0 = cfg.proxy, appAuth = if (cfg.apiKey.isNotBlank()) "Chave API" else "Utilizador e palavra-passe",
        busy = busy, err = err, onBack = { vm.back() },
        onTestAndSave = { url, proxy ->
            busy = true; err = null
            vm.changeConnection(url, proxy) { e -> busy = false; if (e == null) vm.back() else err = e }
        },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ConnectionContent(
    url0: String, proxy0: ProxyAuth, appAuth: String, busy: Boolean, err: String?,
    onBack: () -> Unit = {}, onTestAndSave: (String, ProxyAuth) -> Unit = { _, _ -> },
) {
    LightStatusIcons()
    var url by rememberSaveable { mutableStateOf(url0) }
    var proxy by remember { mutableStateOf(proxy0) }
    var tried by rememberSaveable { mutableStateOf(false) }
    val problem = proxy.problem()
    Scaffold(
        contentWindowInsets = WindowInsets(0),
        containerColor = MaterialTheme.colorScheme.background,
        bottomBar = {
            Surface(color = MaterialTheme.colorScheme.background) {
                Button(
                    onClick = { tried = true; if (problem == null && url.length > 8) onTestAndSave(url.trim(), proxy) },
                    enabled = !busy, shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = Palette.Signal, contentColor = Palette.Ink),
                    modifier = Modifier.fillMaxWidth().navigationBarsPadding().imePadding()
                        .padding(horizontal = 20.dp, vertical = 12.dp).height(52.dp),
                ) {
                    if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Palette.Ink, strokeWidth = 2.dp)
                    else Text("Testar e guardar", style = MaterialTheme.typography.labelLarge)
                }
            }
        },
    ) { pad ->
        Column(Modifier.padding(pad).fillMaxSize().verticalScroll(rememberScrollState())) {
            Column(Modifier.fillMaxWidth().background(Palette.Asphalt).statusBarsPadding()
                .padding(start = 4.dp, end = 16.dp, top = 4.dp, bottom = 20.dp)) {
                IconButton(onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Voltar", tint = Color.White) }
                Text("Ligação ao servidor", style = MaterialTheme.typography.headlineMedium, color = Color.White,
                    modifier = Modifier.padding(horizontal = 16.dp))
            }
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                OutlinedTextField(
                    url, { url = it }, label = { Text("Endereço do servidor") }, singleLine = true, shape = fieldShape,
                    modifier = Modifier.fillMaxWidth(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                )
                Text("Autenticação do proxy", style = MaterialTheme.typography.titleMedium)
                ProxyAuthEditor(proxy, { proxy = it }, showProblem = tried)
                Text(
                    "A autenticação no LubeLogger ($appAuth) mantém-se. «Testar e guardar» só guarda se o servidor responder; " +
                        "se falhar, a ligação atual continua como está.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}
