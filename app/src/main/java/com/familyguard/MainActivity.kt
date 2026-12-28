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

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val pad = (20 * resources.displayMetrics.density).toInt()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad * 2, pad, pad)
        }
        layout.addView(TextView(this).apply {
            text = "Family Guard · alpha 0.1\n\nФильтр адресов для Яндекс Браузера и Google Chrome. Не использует собственный VPN и может работать параллельно с Happ."
            textSize = 18f
        })
        layout.addView(TextView(this).apply {
            text = "\nШаг 1. Включи службу специальных возможностей Family Guard.\nШаг 2. Нажми «Обновить базу сайтов для взрослых».\nШаг 3. Проверь переход на домен из загруженного списка.\n\nВажно: прототип требует проверки адресной строки на конкретных версиях браузеров. Он блокирует домены, но не распознаёт отдельные изображения или видео на разрешённых сайтах."
            textSize = 15f
        })
        layout.addView(Button(this).apply {
            text = "Открыть настройки специальных возможностей"
            setOnClickListener { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        })
        val status = TextView(this).apply { textSize = 15f; setPadding(0, pad, 0, 0) }
        layout.addView(Button(this).apply {
            text = "Обновить базу сайтов для взрослых"
            setOnClickListener {
                status.text = "Загружаю список OISD NSFW..."
                DomainFilter.refresh(this@MainActivity) { result ->
                    runOnUiThread {
                        status.text = result.fold(
                            { "База обновлена: $it доменов." },
                            { "Ошибка обновления: ${it.message ?: "неизвестная ошибка"}" }
                        )
                    }
                }
            }
        })
        layout.addView(Button(this).apply {
            text = "Проверить состояние службы"
            setOnClickListener { status.text = if (isServiceEnabled()) "Служба Family Guard включена." else "Служба Family Guard выключена." }
        })
        layout.addView(status)
        setContentView(layout)
        status.text = if (isServiceEnabled()) "Служба Family Guard включена." else "Служба Family Guard выключена."
    }

    private fun isServiceEnabled(): Boolean {
        val manager = getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
        return manager.getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == packageName && it.resolveInfo.serviceInfo.name == GuardAccessibilityService::class.java.name }
    }
}
