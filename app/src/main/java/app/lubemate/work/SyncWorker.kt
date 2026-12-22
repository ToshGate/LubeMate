package app.lubemate.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import app.lubemate.data.LubeApi
import app.lubemate.data.Prefs
import app.lubemate.data.SyncEngine

class SyncWorker(ctx: Context, params: WorkerParameters) : CoroutineWorker(ctx, params) {
    override suspend fun doWork(): Result {
        val cfg = Prefs(applicationContext).load() ?: return Result.success()
        return when (SyncEngine(applicationContext).run(LubeApi(cfg))) {
            SyncEngine.Result.DONE -> Result.success()
            SyncEngine.Result.NO_NETWORK -> Result.retry()
        }
    }
}
