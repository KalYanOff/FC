package com.familyguard

import android.content.Context
import java.net.HttpURLConnection
import java.net.URL
import java.util.Locale
import java.util.concurrent.Executors

object DomainFilter {
    private const val LIST_URL = "https://nsfw.oisd.nl/domainswild2"
    private const val FILE_NAME = "blocked_domains.txt"
    private val executor = Executors.newSingleThreadExecutor()
    @Volatile private var cached: Set<String>? = null

    fun isBlocked(context: Context, host: String): Boolean {
        val domains = cached ?: load(context).also { cached = it }
        val normalized = host.lowercase(Locale.ROOT).trimEnd('.')
        var current = normalized
        while (current.isNotEmpty()) {
            if (current in domains) return true
            val dot = current.indexOf('.')
            if (dot < 0) break
            current = current.substring(dot + 1)
        }
        return false
    }

    fun count(context: Context): Int = (cached ?: load(context).also { cached = it }).size

    fun refresh(context: Context, callback: (Result<Int>) -> Unit) {
        val app = context.applicationContext
        executor.execute {
            try {
                val connection = (URL(LIST_URL).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "FamilyGuard-Android/0.1")
                }
                val domains = try {
                    if (connection.responseCode != HttpURLConnection.HTTP_OK) {
                        error("Сервер списка вернул HTTP ${connection.responseCode}")
                    }
                    connection.inputStream.bufferedReader().useLines { lines ->
                        lines.mapNotNull(::parseDomain).toSet()
                    }
                } finally { connection.disconnect() }
                if (domains.size < 1000) error("Получен подозрительно короткий список: ${domains.size} доменов")
                app.openFileOutput(FILE_NAME, Context.MODE_PRIVATE).bufferedWriter().use { out ->
                    domains.sorted().forEach { out.append(it).append('\n') }
                }
                cached = domains
                callback(Result.success(domains.size))
            } catch (e: Exception) {
                callback(Result.failure(e))
            }
        }
    }

    private fun load(context: Context): Set<String> {
        val fromFile = try {
            context.openFileInput(FILE_NAME).bufferedReader().useLines { lines ->
                lines.mapNotNull(::parseDomain).toSet()
            }
        } catch (_: Exception) { emptySet() }
        if (fromFile.isNotEmpty()) return fromFile
        return try {
            context.assets.open("blocked_domains.txt").bufferedReader().useLines { lines ->
                lines.mapNotNull(::parseDomain).toSet()
            }
        } catch (_: Exception) { emptySet() }
    }

    private fun parseDomain(line: String): String? {
        var value = line.substringBefore('#').trim().lowercase(Locale.ROOT)
        if (value.isBlank()) return null
        if (value.startsWith("||")) value = value.removePrefix("||").substringBefore('^').substringBefore('/')
        val parts = value.split(Regex("\\s+"))
        if (parts.size > 1 && (parts[0] == "0.0.0.0" || parts[0] == "127.0.0.1" || parts[0] == "::" || parts[0] == "::1")) value = parts.getOrNull(1) ?: return null
        value = value.removePrefix(".").removePrefix("www.").trimEnd('.')
        if (value.startsWith("http://") || value.startsWith("https://")) {
            value = try { URL(value).host.lowercase(Locale.ROOT) } catch (_: Exception) { return null }
        }
        if (value.length > 253 || value.isBlank() || value.contains('/') || value.contains(':') || value.contains('*')) return null
        if (!value.contains('.')) return null
        if (!value.matches(Regex("[a-z0-9.-]+"))) return null
        if (value.split('.').any { it.isBlank() || it.startsWith('-') || it.endsWith('-') }) return null
        return value
    }
}
