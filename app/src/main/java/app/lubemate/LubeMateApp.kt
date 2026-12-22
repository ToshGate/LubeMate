package app.lubemate

import android.app.Activity
import android.app.Application
import android.os.Bundle
import app.lubemate.data.Prefs
import app.lubemate.util.AppLog

class LubeMateApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppLog.init(this, Prefs(this).loggingEnabled)
        registerActivityLifecycleCallbacks(object : ActivityLifecycleCallbacks {
            override fun onActivityStarted(a: Activity) { AppLog.i("App", "Ecrã visível") }
            override fun onActivityStopped(a: Activity) {
                AppLog.i("App", "Ecrã deixou de estar visível (a mudar de configuração: ${a.isChangingConfigurations})")
            }
            override fun onActivityCreated(a: Activity, s: Bundle?) {}
            override fun onActivityResumed(a: Activity) {}
            override fun onActivityPaused(a: Activity) {}
            override fun onActivitySaveInstanceState(a: Activity, o: Bundle) {}
            override fun onActivityDestroyed(a: Activity) {}
        })
    }
}
