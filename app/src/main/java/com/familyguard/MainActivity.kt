package com.familyguard

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.view.accessibility.AccessibilityManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MainActivity : Activity() {
    private lateinit var status: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        layout.addView(TextView(this).apply {
            text = "Family Guard · alpha 0.2\n\nФильтр адресов для Яндекс Браузера и Google Chrome. Не использует собственный VPN и может работать параллельно с Happ."
            textSize = 18f
        })
        layout.addView(TextView(this).apply {
            text = "\nШаг 1. Включи службу специальных возможностей Family Guard.\nШаг 2. Нажми «Обновить базу сайтов для взрослых».\nШаг 3. Безопасные параметры поиска применяются к каждому обнаруженному запросу, независимо от обычного или инкогнито-режима.\n\nВажно: Family Guard не может достоверно подтвердить внутреннее состояние фильтра Яндекса или Google. Для Яндекса параметр family=yes является попыткой включения, а не сетевой гарантией."
            textSize = 15f
        })
        layout.addView(Button(this).apply {
            text = "Открыть настройки специальных возможностей"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        status = TextView(this).apply { textSize = 14f; setPadding(0, pad, 0, 0) }
        layout.addView(Button(this).apply {
            text = "Обновить базу сайтов для взрослых"
            setOnClickListener {
                status.text = "Загружаю список OISD NSFW..."
                DomainFilter.refresh(this@MainActivity) { result ->
                    runOnUiThread {
                        status.text = result.fold(
                            { "База обновлена: $it доменов.\n\n${diagnosticText()}" },
                            { "Ошибка обновления: ${it.message ?: "неизвестная ошибка"}\n\n${diagnosticText()}" }
                        )
                    }
                }
            }
        })
        layout.addView(Button(this).apply {
            text = "Проверить состояние и диагностику службы"
            setOnClickListener { status.text = diagnosticText() }
        })
        layout.addView(status)
        setContentView(layout)
        status.text = diagnosticText()
    }

    private fun diagnosticText(): String {
        val enabled = if (isServiceEnabled()) "Служба Family Guard включена." else "Служба Family Guard выключена."
        val prefs = getSharedPreferences("guard_diagnostics", Context.MODE_PRIVATE)
        val event = prefs.getString("last_event", "Событий пока нет").orEmpty()
        val timestamp = prefs.getLong("last_event_at", 0L)
        val time = if (timestamp > 0L) {
            SimpleDateFormat("dd.MM.yyyy HH:mm:ss", Locale.getDefault()).format(Date(timestamp))
        } else "нет времени"
        return "$enabled\nПоследнее событие: $event\nВремя: $time"
    }

    private fun isServiceEnabled(): Boolean {
        val manager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName && it.resolveInfo.serviceInfo.name == GuardAccessibilityService::class.java.name }
    }
}
