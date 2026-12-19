package com.myreader.app

import android.app.Application
import com.myreader.app.tts.GeulsumTtsManager
import com.tom_roush.pdfbox.android.PDFBoxResourceLoader
import java.io.File

class GeulsumApp : Application() {
    val ttsManager: GeulsumTtsManager by lazy {
        GeulsumTtsManager(applicationContext)
    }

    override fun onCreate() {
        super.onCreate()
        val defaultHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            runCatching {
                val crashFile = File(filesDir, "last_crash.txt")
                crashFile.writeText(throwable.stackTraceToString().take(3500))
            }
            defaultHandler?.uncaughtException(thread, throwable)
        }
        runCatching {
            PDFBoxResourceLoader.init(applicationContext)
        }
    }
}
