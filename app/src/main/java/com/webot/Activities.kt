package com.webot

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.LinearLayout
import android.widget.Toast
import java.io.File

fun partFile(a: android.content.Context) = File(a.filesDir, "part.txt")

class MainActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setPadding(48, 96, 48, 48)
        fun add(text: String, click: () -> Unit) {
            val b = Button(this)
            b.text = text
            b.setOnClickListener { click() }
            box.addView(b)
        }
        add("Включить службу") { startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
        add("Загрузить часть (.txt)") { startActivity(Intent(this, PickActivity::class.java)) }
        setContentView(box)
    }
}

class PickActivity : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState != null) return
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT)
        i.addCategory(Intent.CATEGORY_OPENABLE)
        i.type = "text/*"
        startActivityForResult(i, 1)
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        val uri = data?.data
        if (resultCode == RESULT_OK && uri != null) {
            val msg = try {
                val text = contentResolver.openInputStream(uri)!!.use { it.reader().readText() }
                    .replace("\r\n", "\n").trimEnd('\n')
                partFile(this).writeText(text)
                "Строк: ${text.lines().size}, символов: ${text.length}"
            } catch (e: Exception) {
                "Ошибка файла: ${e.message}"
            }
            Toast.makeText(this, msg, Toast.LENGTH_LONG).show()
        }
        finish()
    }
}
