package com.familyguard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import java.net.IDN
import java.net.URI as JavaURI
import java.util.Locale

class GuardAccessibilityService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private var lastBlocked = ""
    private var lastBlockedAt = 0L
    private var lastForcedSearchUrl = ""
    private var lastForcedSearchAt = 0L

    private val supportedBrowsers = setOf("com.yandex.browser", "com.android.chrome")
    private val otherKnownBrowsers = setOf(
        "org.mozilla.firefox", "com.opera.browser", "com.opera.mini.native",
        "com.brave.browser", "com.microsoft.emmx", "com.sec.android.app.sbrowser",
        "com.duckduckgo.mobile.android", "com.vivaldi.browser", "com.kiwibrowser.browser",
        "com.mi.globalbrowser", "com.android.browser"
    )
    private val urlHints = listOf("url", "address", "omnibox", "location", "search_box")

    override fun onServiceConnected() {
        super.onServiceConnected()
        recordServiceState("Служба подключена")
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        try {
            val packageNameNow = event.packageName?.toString() ?: return
            if (packageNameNow in otherKnownBrowsers) {
                showBlocked("Браузер не поддерживается")
                return
            }
            if (packageNameNow !in supportedBrowsers) return

            val root = rootInActiveWindow ?: return
            val candidate = findAddressCandidate(root) ?: return
            val host = extractHost(candidate) ?: return

            if (isVkVideoUrl(candidate, host)) {
                showBlocked("Видео ВКонтакте")
                return
            }

            val forcedSearchUrl = enforceSearchFilter(candidate, host)
            if (forcedSearchUrl != null) {
                openForcedSearch(packageNameNow, forcedSearchUrl)
                return
            }

            if (DomainFilter.isBlocked(this, host)) showBlocked(host)
        } catch (e: Exception) {
            recordServiceState("Ошибка обработки: ${e.javaClass.simpleName}: ${e.message.orEmpty()}")
        }
    }

    private fun isVkVideoUrl(raw: String, host: String): Boolean {
        val uri = try {
            val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
            JavaURI(normalized)
        } catch (_: Exception) { return false }

        val path = (uri.path ?: "/").lowercase(Locale.ROOT)
        val query = (uri.rawQuery ?: "").lowercase(Locale.ROOT)
        val vkHost = host == "vk.com" || host.endsWith(".vk.com") ||
            host == "vk.ru" || host.endsWith(".vk.ru")
        if (host == "vkvideo.ru" || host.endsWith(".vkvideo.ru")) return true
        if (!vkHost) return false

        return path.startsWith("/video") ||
            path.startsWith("/videos") ||
            path.startsWith("/clip") ||
            path.startsWith("/clips") ||
            path == "/video_ext.php" ||
            path == "/search" && (query.contains("section=video") || query.contains("c[section]=video")) ||
            query.contains("z=video") ||
            query.contains("z%3dvideo") ||
            query.contains("video_ext.php")
    }

    /**
     * Applies the search provider's safe-search URL parameter on every search,
     * regardless of regular or incognito browsing. We deliberately do not rely
     * on detecting the incognito badge because that UI differs between browser versions.
     */
    private fun enforceSearchFilter(raw: String, host: String): String? {
        val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        val uri = try { Uri.parse(normalized) } catch (_: Exception) { return null }
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val queryNames = uri.queryParameterNames

        val isGoogleHost = host == "google.com" || host.endsWith(".google.com") ||
            host == "google.ru" || host.endsWith(".google.ru")
        val isGoogleSearch = isGoogleHost &&
            (path == "/search" || path == "/webhp" || path == "/imghp")
        val isYandexHost = host == "yandex.ru" || host.endsWith(".yandex.ru") ||
            host == "ya.ru" || host.endsWith(".ya.ru")
        val isYandexSearch = isYandexHost &&
            (path == "/search" || path == "/" || path == "/video/search" ||
                path == "/images/search" || path == "/images")

        if (isGoogleSearch && (queryNames.contains("q") || queryNames.contains("tbm")) &&
            uri.getQueryParameter("safe") != "active") {
            return replaceQueryParameter(uri, "safe", "active")
        }

        // family=yes is a URL-level enforcement attempt, not a network policy.
        // Yandex's official durable setting is cookie/account/DNS/hosts based.
        if (isYandexSearch && queryNames.contains("text") &&
            uri.getQueryParameter("family") != "yes") {
            return replaceQueryParameter(uri, "family", "yes")
        }
        return null
    }

    private fun replaceQueryParameter(uri: Uri, name: String, value: String): String {
        val builder = uri.buildUpon().clearQuery()
        for (key in uri.queryParameterNames) {
            if (key == name) continue
            for (existing in uri.getQueryParameters(key)) {
                builder.appendQueryParameter(key, existing)
            }
        }
        builder.appendQueryParameter(name, value)
        return builder.build().toString()
    }

    private fun openForcedSearch(packageName: String, url: String) {
        val now = System.currentTimeMillis()
        if (url == lastForcedSearchUrl && now - lastForcedSearchAt < 5000) return
        lastForcedSearchUrl = url
        lastForcedSearchAt = now
        recordServiceState("Применён параметр безопасного поиска")
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            startActivity(intent)
        } catch (e: Exception) {
            recordServiceState("Не удалось открыть безопасный поиск: ${e.message.orEmpty()}")
            showBlocked("Не удалось применить безопасный поиск")
        }
    }

    private fun showBlocked(label: String) {
        val now = System.currentTimeMillis()
        if (label == lastBlocked && now - lastBlockedAt < 2500) return
        lastBlocked = label
        lastBlockedAt = now
        recordServiceState("Блокировка: $label")
        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({
            try {
                val intent = Intent(this, BlockActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                    putExtra(BlockActivity.EXTRA_HOST, label)
                }
                startActivity(intent)
            } catch (e: Exception) {
                recordServiceState("Ошибка экрана блокировки: ${e.message.orEmpty()}")
            }
        }, 220)
    }

    private fun recordServiceState(message: String) {
        try {
            getSharedPreferences("guard_diagnostics", MODE_PRIVATE).edit()
                .putString("last_event", message)
                .putLong("last_event_at", System.currentTimeMillis())
                .apply()
        } catch (_: Exception) {
            // Diagnostics must never interrupt the protection service.
        }
    }

    override fun onInterrupt() {
        recordServiceState("Система прервала AccessibilityService")
    }

    override fun onDestroy() {
        recordServiceState("AccessibilityService остановлена")
        handler.removeCallbacksAndMessages(null)
        super.onDestroy()
    }

    private fun findAddressCandidate(root: AccessibilityNodeInfo): String? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 700) {
            val node = queue.removeFirst()
            visited++
            val id = (node.viewIdResourceName ?: "").lowercase(Locale.ROOT)
            val isAddressField = node.isEditable || urlHints.any { id.contains(it) }
            if (isAddressField) {
                val value = node.text?.toString()?.trim().orEmpty()
                if (value.isNotBlank() && looksLikeAddress(value)) return value
                val desc = node.contentDescription?.toString()?.trim().orEmpty()
                if (desc.isNotBlank() && looksLikeAddress(desc)) return desc
            }
            for (i in 0 until node.childCount) {
                try { node.getChild(i)?.let(queue::add) } catch (_: Exception) { }
            }
        }
        return null
    }

    private fun looksLikeAddress(value: String): Boolean {
        val s = value.trim().lowercase(Locale.ROOT)
        return s.startsWith("http://") || s.startsWith("https://") ||
            (s.contains('.') && !s.contains(' ') && s.length < 260)
    }

    private fun extractHost(raw: String): String? {
        return try {
            val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
            val host = JavaURI(normalized).host ?: return null
            IDN.toASCII(host.lowercase(Locale.ROOT)).trimEnd('.')
        } catch (_: Exception) { null }
    }
}
