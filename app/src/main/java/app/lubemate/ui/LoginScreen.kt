package app.lubemate.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.lubemate.AppViewModel
import app.lubemate.data.ServerConfig

@Composable
fun LoginScreen(vm: AppViewModel) {
    var busy by remember { mutableStateOf(false) }
    var err by remember { mutableStateOf<String?>(null) }
    LoginContent(vm.config, busy, err) { cfg ->
        busy = true; err = null
        vm.login(cfg) { e -> busy = false; err = e }
    }
}

@Composable
fun LoginContent(prev: ServerConfig?, busy: Boolean, err: String?, onConnect: (ServerConfig) -> Unit) {
    LightStatusIcons()
    var url by remember { mutableStateOf(prev?.baseUrl ?: "https://") }
    var useKey by remember { mutableStateOf(prev?.username.isNullOrBlank()) }
    var apiKey by remember { mutableStateOf(prev?.apiKey ?: "") }
    var user by remember { mutableStateOf(prev?.username ?: "") }
    var pass by remember { mutableStateOf("") }
    var proxy by remember { mutableStateOf(prev?.proxy ?: app.lubemate.data.ProxyAuth()) }
    var tried by remember { mutableStateOf(false) }
    val keyOnly = useKey
    val ok = url.length > 8 && (if (keyOnly) apiKey.isNotBlank() else user.isNotBlank())

    // A página inteira faz scroll e o painel claro cresce com o conteúdo (nunca é espremido).
    // O fundo da página é o do painel, para o painel chegar ao fundo do ecrã quando o conteúdo é curto.
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState()).imePadding(),
    ) {
        Column(Modifier.fillMaxWidth().background(Palette.Asphalt).statusBarsPadding()
            .padding(start = 24.dp, end = 24.dp, top = 40.dp, bottom = 28.dp)) {
            Text("LubeMate", style = MaterialTheme.typography.displayMedium, color = Color.White)
            Spacer(Modifier.height(6.dp))
            Text(
                "A caderneta dos seus veículos, sempre ligada ao seu servidor LubeLogger.",
                style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.72f),
            )
        }
        RoadStripe(Modifier.fillMaxWidth().background(Palette.Asphalt).padding(start = 24.dp, bottom = 28.dp))
        Column(
            Modifier.fillMaxWidth()
                .background(Palette.Asphalt) // atrás dos cantos arredondados
                .background(MaterialTheme.colorScheme.background, RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp))
                .padding(24.dp).navigationBarsPadding(),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text("Ligar ao servidor", style = MaterialTheme.typography.titleLarge)
            OutlinedTextField(
                url, { url = it }, label = { Text("Endereço do servidor") },
                placeholder = { Text("https://lubelogger.exemplo.pt") },
                singleLine = true, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Next),
            )
            Text("Autenticação no LubeLogger", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 4.dp))
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                SegmentedButton(keyOnly, { useKey = true }, SegmentedButtonDefaults.itemShape(0, 2)) { Text("Chave API") }
                SegmentedButton(!keyOnly, { useKey = false }, SegmentedButtonDefaults.itemShape(1, 2)) { Text("Utilizador") }
            }
            if (keyOnly) {
                OutlinedTextField(
                    apiKey, { apiKey = it }, label = { Text("Chave API") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    supportingText = { Text("No LubeLogger: Definições, Chaves API. Escolha \"Editor\" para poder adicionar registos.") },
                )
            } else {
                OutlinedTextField(user, { user = it }, label = { Text("Utilizador") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp))
                OutlinedTextField(
                    pass, { pass = it }, label = { Text("Palavra-passe") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    supportingText = { Text("Se entra no LubeLogger com SSO, use uma chave API.") },
                )
            }
            // Opcional: servidores atrás da Cloudflare Access ou de um proxy com autenticação por cabeçalho
            ProxyAuthSection(proxy, { proxy = it }, showProblem = tried)
            if (err != null) Text(err, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            Button(
                onClick = {
                    tried = true
                    if (proxy.problem() == null) {
                        val base = if (keyOnly) ServerConfig(url, apiKey = apiKey) else ServerConfig(url, username = user.trim(), password = pass)
                        onConnect(base.copy(proxy = proxy))
                    }
                },
                enabled = ok && !busy,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = Palette.Signal, contentColor = Palette.Ink),
            ) {
                if (busy) CircularProgressIndicator(Modifier.size(22.dp), color = Palette.Ink, strokeWidth = 2.dp)
                else Text("Ligar", style = MaterialTheme.typography.labelLarge)
            }
            Text(
                "Cliente não oficial. As credenciais ficam só neste telemóvel.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
