package inz.asystentai.core.logging

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter

class AppLogger(
    private val context: Context,
    private val tag: String = "AsystentAI",
    private val logFileName: String = "app_logs.txt"
) {
    fun d(message: String) {
        Log.d(tag, message)
        writeToFile(message)
    }

    private fun writeToFile(message: String) {
        try {
            val logFile = File(context.filesDir, logFileName)
            FileWriter(logFile, true).use { writer ->
                writer.appendLine("${System.currentTimeMillis()}: $message")
            }
        } catch (_: Exception) {
        }
    }
}