package app.lubemate.work

import android.content.Context
import androidx.work.*
import java.util.concurrent.TimeUnit

/** Tarefas em segundo plano: envio do que ficou por enviar e verificação de lembretes. */
object Background {
    private const val SYNC = "lubemate-sync"
    private const val REMINDERS = "lubemate-reminders"

    private val network = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()

    /** Envia as operações pendentes assim que houver rede (e tenta de novo se a ligação cair). */
    fun scheduleSync(context: Context) {
        val req = OneTimeWorkRequestBuilder<SyncWorker>()
            .setConstraints(network)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(SYNC, ExistingWorkPolicy.KEEP, req)
    }

    /** Verifica os lembretes duas vezes por dia. */
    fun scheduleReminders(context: Context, enabled: Boolean) {
        val wm = WorkManager.getInstance(context)
        if (!enabled) { wm.cancelUniqueWork(REMINDERS); return }
        val req = PeriodicWorkRequestBuilder<ReminderWorker>(12, TimeUnit.HOURS)
            .setConstraints(network)
            .setInitialDelay(15, TimeUnit.MINUTES)
            .build()
        wm.enqueueUniquePeriodicWork(REMINDERS, ExistingPeriodicWorkPolicy.KEEP, req)
    }

    fun cancelAll(context: Context) = WorkManager.getInstance(context).cancelAllWork()
}
