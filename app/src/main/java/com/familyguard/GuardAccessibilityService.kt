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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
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

    private fun enforceSearchFilter(raw: String, host: String): String? {
        val normalized = if (raw.startsWith("http://") || raw.startsWith("https://")) raw else "https://$raw"
        val uri = try { Uri.parse(normalized) } catch (_: Exception) { return null }
        val path = uri.path.orEmpty().lowercase(Locale.ROOT)
        val query = uri.queryParameterNames
        val isGoogleSearch = (host == "google.com" || host.endsWith(".google.com")) &&
            (path == "/search" || path == "/webhp")
        val isYandexSearch = (host == "yandex.ru" || host.endsWith(".yandex.ru") ||
            host == "ya.ru" || host.endsWith(".ya.ru")) &&
            (path == "/search" || path == "/")

        if (isGoogleSearch && query.contains("q") && uri.getQueryParameter("safe") != "active") {
            return uri.buildUpon().appendQueryParameter("safe", "active").build().toString()
        }
        if (isYandexSearch && query.contains("text") && uri.getQueryParameter("family") != "yes") {
            return uri.buildUpon().appendQueryParameter("family", "yes").build().toString()
        }
        return null
    }

    private fun openForcedSearch(packageName: String, url: String) {
        val now = System.currentTimeMillis()
        if (url == lastForcedSearchUrl && now - lastForcedSearchAt < 4000) return
        lastForcedSearchUrl = url
        lastForcedSearchAt = now
        val intent = Intent(Intent.ACTION_VIEW, Uri.parse(url)).apply {
            setPackage(packageName)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try { startActivity(intent) } catch (_: Exception) {
            showBlocked("Не удалось включить безопасный поиск")
        }
    }

    private fun showBlocked(label: String) {
        val now = System.currentTimeMillis()
        if (label == lastBlocked && now - lastBlockedAt < 2500) return
        lastBlocked = label
        lastBlockedAt = now
        performGlobalAction(GLOBAL_ACTION_BACK)
        handler.postDelayed({
            val intent = Intent(this, BlockActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(BlockActivity.EXTRA_HOST, label)
            }
            startActivity(intent)
        }, 220)
    }

    override fun onInterrupt() {}

    private fun findAddressCandidate(root: AccessibilityNodeInfo): String? {
        val queue = ArrayDeque<AccessibilityNodeInfo>()
        queue.add(root)
        var visited = 0
        while (queue.isNotEmpty() && visited < 500) {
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
            for (i in 0 until node.childCount) node.getChild(i)?.let(queue::add)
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
