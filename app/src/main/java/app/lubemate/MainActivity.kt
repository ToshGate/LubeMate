package app.lubemate

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.Composable
import androidx.core.content.ContextCompat
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import app.lubemate.ui.*

class MainActivity : ComponentActivity() {
    private val vm: AppViewModel by viewModels()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        vm.handleIntent(intent) // atalho do ícone ou toque numa notificação com a app já aberta
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (savedInstanceState == null) vm.handleIntent(intent)
        setContent {
            LubeTheme {
                AskNotificationPermission(vm)
                val holder = rememberSaveableStateHolder()
                // Ao sair de um ecrã, o estado guardado dele (campos, fotos escolhidas) é descartado.
                val keys = vm.stack.map { it.key() }
                var previous by remember { mutableStateOf(keys) }
                LaunchedEffect(keys) {
                    (previous - keys.toSet()).forEach { holder.removeState(it) }
                    previous = keys
                }
                BackHandler(enabled = vm.stack.size > 1) { vm.back() }
                AnimatedContent(
                    targetState = vm.screen,
                    transitionSpec = { fadeIn() togetherWith fadeOut() },
                    label = "nav",
                ) { s ->
                    // Guarda o estado de cada ecrã (posição das listas, filtros) enquanto está na pilha.
                    holder.SaveableStateProvider(s.key()) {
                        when (s) {
                            Screen.Login -> LoginScreen(vm)
                            Screen.Main -> MainScreen(vm)
                            is Screen.EditRecord -> RecordFormScreen(vm, s.vehicleId, s.kind, s.record)
                            is Screen.EditReminder -> ReminderFormScreen(vm, s.vehicleId, s.reminder)
                            Screen.Connection -> ConnectionScreen(vm)
                        }
                    }
                }
            }
        }
    }
}

private fun Screen.key(): String = when (this) {
    Screen.Login -> "login"
    Screen.Main -> "main"
    is Screen.EditRecord -> "rec-$nonce"
    is Screen.EditReminder -> "rem-$nonce"
    Screen.Connection -> "connection"
}

/**
 * Android 13+: pede autorização para notificações uma única vez, depois de iniciar sessão.
 * Se for recusada, os avisos de lembretes ficam desligados (podem voltar a ligar-se em Mais).
 */
@Composable
private fun AskNotificationPermission(vm: AppViewModel) {
    if (Build.VERSION.SDK_INT < 33) return
    val ctx = androidx.compose.ui.platform.LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (!ok) vm.setNotify(false)
    }
    val loggedIn = vm.screen != Screen.Login
    LaunchedEffect(loggedIn, vm.notifyReminders) {
        val granted = ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (loggedIn && vm.notifyReminders && !granted && !vm.prefs.askedNotifications) {
            vm.prefs.askedNotifications = true
            launcher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
