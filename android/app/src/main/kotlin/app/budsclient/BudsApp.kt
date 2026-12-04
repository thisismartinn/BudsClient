package app.budsclient

import android.app.Application
import java.io.File

/** Saves the stack trace of any crash so the next launch can show it (copyable) instead of failing silently. */
class BudsApp : Application() {
    override fun onCreate() {
        super.onCreate()
        BudsRepository.prefs = getSharedPreferences("buds", MODE_PRIVATE)
        History.init(this)
        val file = File(filesDir, "last_crash.txt")
        if (file.exists()) {
            BudsRepository.setLastCrash(file.readText().take(1500))
            file.delete()
        }
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, e ->
            runCatching { file.writeText(e.stackTraceToString()) }
            previous?.uncaughtException(thread, e)
        }
    }
}
