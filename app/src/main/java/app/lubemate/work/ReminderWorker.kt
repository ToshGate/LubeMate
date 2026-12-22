package app.lubemate.work

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lubemate.MainActivity
import app.lubemate.R
import app.lubemate.data.Cache
import app.lubemate.data.LubeApi
import app.lubemate.data.Prefs
import app.lubemate.data.Reminder
import app.lubemate.data.Vehicle

/**
 * Verifica os lembretes de todos os veículos e avisa quando um fica urgente, muito urgente ou em atraso.
 * Cada lembrete só volta a ser notificado se a urgência aumentar.
 */
class ReminderWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val prefs = Prefs(applicationContext)
        if (!prefs.notifyReminders) return Result.success()
        val cfg = prefs.load() ?: return Result.success()
        val api = LubeApi(cfg)
        val cache = Cache(applicationContext)
        return try {
            val vehiclesJson = api.vehiclesJson()
            cache.put(Cache.VEHICLES, vehiclesJson)
            val vehicles = app.lubemate.data.Parse.vehicles(vehiclesJson).map { it.vehicle }.filter { it.soldDate.isBlank() }
            val found = mutableListOf<Pair<Vehicle, Reminder>>()
            for (v in vehicles) {
                val json = api.remindersJson(v.id)
                cache.put(Cache.reminders(v.id), json)
                app.lubemate.data.Parse.reminders(json).forEach { found += v to it }
            }
            notify(applicationContext, prefs, found)
            Result.success()
        } catch (e: Exception) {
            Result.retry()
        }
    }

    companion object {
        const val CHANNEL = "lembretes"
        const val EXTRA_VEHICLE = "vehicleId"
        const val EXTRA_OPEN = "open"

        /** Nível a partir do qual se avisa: 1 urgente, 2 muito urgente, 3 em atraso. */
        fun level(u: String) = when (u) { "PastDue" -> 3; "VeryUrgent" -> 2; "Urgent" -> 1; else -> 0 }

        /** Decide que lembretes notificar e atualiza o registo do que já foi notificado. */
        fun toNotify(found: List<Pair<Vehicle, Reminder>>, previous: Map<String, Int>): Pair<List<Pair<Vehicle, Reminder>>, Map<String, Int>> {
            val next = mutableMapOf<String, Int>()
            val out = mutableListOf<Pair<Vehicle, Reminder>>()
            for ((v, r) in found) {
                val key = "${v.id}:${r.id}"
                val lvl = level(r.urgency)
                if (lvl == 0) continue // em dia: esquece, para voltar a avisar num próximo ciclo
                if (lvl > (previous[key] ?: 0)) out += v to r
                next[key] = maxOf(lvl, previous[key] ?: 0)
            }
            return out to next
        }

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT >= 26) {
                val nm = context.getSystemService(NotificationManager::class.java)
                nm.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Lembretes", NotificationManager.IMPORTANCE_DEFAULT).apply {
                        description = "Avisos quando um lembrete fica urgente ou em atraso"
                    }
                )
            }
        }

        private fun notify(context: Context, prefs: Prefs, found: List<Pair<Vehicle, Reminder>>) {
            val (list, next) = toNotify(found, prefs.notified)
            prefs.notified = next
            if (list.isEmpty()) return
            if (Build.VERSION.SDK_INT >= 33 &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            ensureChannel(context)
            val nm = NotificationManagerCompat.from(context)
            list.forEach { (v, r) ->
                val intent = Intent(context, MainActivity::class.java)
                    .putExtra(EXTRA_VEHICLE, v.id).putExtra(EXTRA_OPEN, "reminders")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                val pi = PendingIntent.getActivity(context, "${v.id}:${r.id}".hashCode(), intent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
                val state = when (r.urgency) { "PastDue" -> "Em atraso"; "VeryUrgent" -> "Muito urgente"; else -> "Urgente" }
                val due = listOfNotNull(
                    r.dueDate.takeIf { it.isNotBlank() && r.metric != "Odometer" }?.let { "até ${app.lubemate.ui.prettyDate(it)}" },
                    r.dueOdometer.takeIf { it.isNotBlank() && it != "0" && r.metric != "Date" }?.let { "aos ${app.lubemate.ui.num(it)} km" },
                ).joinToString(" ou ")
                val n = NotificationCompat.Builder(context, CHANNEL)
                    .setSmallIcon(R.drawable.ic_stat_reminder)
                    .setContentTitle(r.description)
                    .setContentText("${v.title}: $state" + if (due.isNotBlank()) ", $due" else "")
                    .setStyle(NotificationCompat.BigTextStyle().bigText("${v.title}\n$state" + if (due.isNotBlank()) ", $due" else ""))
                    .setContentIntent(pi).setAutoCancel(true)
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .build()
                runCatching { nm.notify("${v.id}:${r.id}".hashCode(), n) }
            }
        }
    }
}
