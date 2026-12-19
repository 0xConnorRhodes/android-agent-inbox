package com.connor.agentinbox

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import com.connor.agentinbox.data.InboxRepository

class InboxApp : Application() {
    val repo: InboxRepository by lazy { InboxRepository(this) }

    /** A settings bundle opened from outside (the synced settings
     *  folder): MainActivity captures the VIEW intent here, the inbox
     *  screen opens Settings with the file preloaded, and the import
     *  section takes it with one approval tap, then this clears. */
    val pendingImportUri = androidx.compose.runtime.mutableStateOf<android.net.Uri?>(null)
    val settingsStore by lazy { com.connor.agentinbox.data.SettingsStore(this) }
    override fun onCreate() {
        super.onCreate()
        if (BuildConfig.DEBUG) {
            android.os.StrictMode.setThreadPolicy(android.os.StrictMode.ThreadPolicy.Builder().detectAll().penaltyLog().build())
            android.os.StrictMode.setVmPolicy(android.os.StrictMode.VmPolicy.Builder().detectAll().penaltyLog().build())
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) { repo.refresh() }
        })
    }
    companion object { fun get(app: Application): InboxApp = app as InboxApp }
}
