package com.flaw.topboost

import android.app.Application
import android.util.Log
import java.io.File

class CrashCaptureApplication : Application() {
    override fun onCreate() {
        super.onCreate()
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            try {
                File(filesDir, "last_crash.txt").writeText(
                    "TOP BOOST CRASH REPORT\\n" +
                    "Thread: ${thread.name}\\n" +
                    Log.getStackTraceString(error)
                )
            } catch (_: Throwable) {
                // Keep the original crash handler even if writing the report fails.
            }
            previous?.uncaughtException(thread, error)
        }
    }
}
