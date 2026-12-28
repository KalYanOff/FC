package com.familyguard

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.widget.LinearLayout
import android.widget.TextView

class BlockActivity : Activity() {
    companion object { const val EXTRA_HOST = "blocked_host" }
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val host = intent.getStringExtra(EXTRA_HOST).orEmpty()
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(36, 36, 36, 36)
        }
        layout.addView(TextView(this).apply {
            text = "Сайт заблокирован"
            textSize = 26f
            gravity = Gravity.CENTER
        })
        layout.addView(TextView(this).apply {
            text = "\nАдрес $host находится в списке фильтрации Family Guard.\n\nВернись к предыдущей странице."
            textSize = 17f
            gravity = Gravity.CENTER
        })
        setContentView(layout)
    }

    @Deprecated("Deprecated in Android")
    override fun onBackPressed() {
        moveTaskToBack(true)
    }
}
