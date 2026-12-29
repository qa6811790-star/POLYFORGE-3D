package com.example.engine.diagnostics

import android.content.Context
import android.os.Build
import android.util.Log
import java.io.File
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Installs an uncaught-exception logger that writes diagnostic reports to app-private storage
 * (`filesDir/crash_logs/`) and always re-delegates to the previous handler so crashes are never
 * silently swallowed.
 */
object CrashLogger {
    private const val TAG = "POLYFORGE_CRASH"
    private const val LOG_DIR_NAME = "crash_logs"
    private const val MAX_LOG_FILES = 10

    @Volatile
    private var installed = false

    @Volatile
    private var logDir: File? = null

    fun install(context: Context) {
        if (installed) return
        synchronized(this) {
            if (installed) return
            val appCtx = context.applicationContext ?: context
            val dir = File(appCtx.filesDir, LOG_DIR_NAME).apply { mkdirs() }
            logDir = dir

            val previous = Thread.getDefaultUncaughtExceptionHandler()
            Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
                runCatching {
                    writeCrashReport(dir, thread, throwable)
                }.onFailure { logErr ->
                    Log.e(TAG, "Failed to persist crash report", logErr)
                }
                Log.e(TAG, "Uncaught exception on thread '${thread.name}'", throwable)
                previous?.uncaughtException(thread, throwable)
            }
            installed = true
        }
    }

    /** Records a non-fatal error for post-mortem diagnostics without crashing the user session. */
    fun recordNonFatal(context: String, throwable: Throwable) {
        Log.e(TAG, "Non-fatal error [$context]: ${throwable.message}", throwable)
        val dir = logDir ?: return
        runCatching {
            val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
            val out = File(dir, "nonfatal_${timestamp}.txt")
            out.writeText(formatReport(context, Thread.currentThread(), throwable))
            pruneLogs(dir)
        }.onFailure { err ->
            Log.w(TAG, "Unable to write non-fatal log", err)
        }
    }

    internal fun writeCrashReport(dir: File, thread: Thread, throwable: Throwable): File {
        if (!dir.exists()) dir.mkdirs()
        val timestamp = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US).format(Date())
        val out = File(dir, "crash_${timestamp}.txt")
        out.writeText(formatReport("FATAL_UNCAUGHT", thread, throwable))
        pruneLogs(dir)
        return out
    }

    internal fun formatReport(kind: String, thread: Thread, throwable: Throwable): String {
        val sw = StringWriter()
        throwable.printStackTrace(PrintWriter(sw))
        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSSZ", Locale.US).format(Date())
        return buildString {
            appendLine("POLYFORGE Diagnostic Report")
            appendLine("Type: $kind")
            appendLine("Time: $iso")
            appendLine("Thread: ${thread.name} (id=${thread.id})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (SDK ${Build.VERSION.SDK_INT})")
            appendLine("Exception: ${throwable::class.java.name}: ${throwable.message}")
            appendLine("--- Stack Trace ---")
            append(sw.toString())
        }
    }

    internal fun pruneLogs(dir: File, maxKeep: Int = MAX_LOG_FILES) {
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") } ?: return
        if (files.size <= maxKeep) return
        val sorted = files.sortedBy { it.name }
        val toDelete = sorted.size - maxKeep
        for (i in 0 until toDelete) {
            sorted[i].delete()
        }
    }

    fun listRecentLogs(context: Context): List<File> {
        val dir = File(context.applicationContext.filesDir, LOG_DIR_NAME)
        if (!dir.exists()) return emptyList()
        return dir.listFiles { f -> f.isFile && f.name.endsWith(".txt") }
            ?.sortedByDescending { it.name }
            ?: emptyList()
    }
}
