package inz.asystentai.core.logging

import android.content.Context
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class AppLogger(
    private val context: Context,
    private val tag: String = "AsystentAI",
    private val logFileName: String = "app_logs.txt"
) {
    private val dateFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.getDefault())

    fun d(message: String) {
        Log.d(tag, message)
        writeToFile(message)
    }

    private fun writeToFile(message: String) {
        try {
            val logFile = File(context.filesDir, logFileName)
            val timestamp = dateFormat.format(Date())
            FileWriter(logFile, true).use { writer ->
                writer.appendLine("[$timestamp] $message")
            }
        } catch (_: Exception) {
        }
    }
}