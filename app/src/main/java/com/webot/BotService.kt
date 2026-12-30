package com.webot

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Display
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import kotlin.math.abs

class BotService : AccessibilityService() {
    private val CHUNK = 100_000
    private var busy = false
    private val main = Handler(Looper.getMainLooper())
    private var panel: LinearLayout? = null
    private lateinit var status: TextView

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    override fun onServiceConnected() {
        val wm = getSystemService(WINDOW_SERVICE) as WindowManager
        val box = LinearLayout(this)
        box.orientation = LinearLayout.VERTICAL
        box.setBackgroundColor(0xCC000000.toInt())
        status = TextView(this)
        status.setTextColor(-1)
        status.maxWidth = 420
        status.text = "WE-бот"
        box.addView(status)
        fun add(text: String, click: () -> Unit) {
            val b = Button(this)
            b.text = text
            b.setOnClickListener { click() }
            box.addView(b)
        }
        add("Файл") {
            startActivity(Intent(this, PickActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        add("Вставить") { insert() }
        add("Отправить") { send() }
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        )
        lp.gravity = Gravity.START or Gravity.CENTER_VERTICAL
        wm.addView(box, lp)
        panel = box
    }

    override fun onUnbind(intent: Intent?): Boolean {
        panel?.let { (getSystemService(WINDOW_SERVICE) as WindowManager).removeView(it) }
        panel = null
        return super.onUnbind(intent)
    }

    private fun say(s: String) {
        status.text = s
    }

    private fun tap(x: Float, y: Float) {
        val p = Path()
        p.moveTo(x, y)
        val g = GestureDescription.Builder().addStroke(GestureDescription.StrokeDescription(p, 0, 60)).build()
        dispatchGesture(g, null, null)
    }

    private fun field(): AccessibilityNodeInfo? =
        findFocus(AccessibilityNodeInfo.FOCUS_INPUT)?.takeIf { it.isEditable }

    private fun insert() {
        if (busy) return
        val file = partFile(this)
        if (!file.exists()) return say("Сначала выбери файл")
        if (field() != null) return write(file.readText())
        val size = Point()
        @Suppress("DEPRECATION")
        (getSystemService(WINDOW_SERVICE) as WindowManager).defaultDisplay.getRealSize(size)
        say("Открываю поле…")
        // центр зелёного поля Commands, доли экрана по скриншоту 1600x720
        tap(size.x * 0.497f, size.y * 0.46f)
        main.postDelayed({ write(file.readText()) }, 2000)
    }

    private fun write(text: String) {
        if (busy) return
        val node = field() ?: return say("Поле ввода не найдено")
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "")
        if (!node.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)) return say("Поле не даёт себя очистить")
        busy = true
        paste(node, text.chunked(CHUNK), 0)
    }

    /** Вставляет по куску через буфер обмена: целиком часть не проходит. */
    private fun paste(node: AccessibilityNodeInfo, parts: List<String>, i: Int) {
        if (i == parts.size) {
            busy = false
            return say("Вставлено кусков: $i из $i\nПроверь конец поля")
        }
        val clipboard = getSystemService(CLIPBOARD_SERVICE) as ClipboardManager
        val ok = try {
            clipboard.setPrimaryClip(ClipData.newPlainText("we", parts[i]))
            node.refresh()
            node.performAction(AccessibilityNodeInfo.ACTION_PASTE)
        } catch (e: Exception) {
            busy = false
            return say("Кусок ${i + 1}: ${e.javaClass.simpleName}")
        }
        if (!ok) {
            busy = false
            return say("Кусок ${i + 1} из ${parts.size} не вставился")
        }
        say("Кусок ${i + 1} из ${parts.size}")
        main.postDelayed({ paste(node, parts, i + 1) }, 1500)
    }

    private fun send() {
        panel?.visibility = View.INVISIBLE
        main.postDelayed({
            takeScreenshot(Display.DEFAULT_DISPLAY, mainExecutor, object : TakeScreenshotCallback {
                override fun onSuccess(s: ScreenshotResult) {
                    panel?.visibility = View.VISIBLE
                    val bmp = Bitmap.wrapHardwareBuffer(s.hardwareBuffer, s.colorSpace)
                        ?.copy(Bitmap.Config.ARGB_8888, false)
                    s.hardwareBuffer.close()
                    val a = bmp?.let { arrow(it) } ?: return say("Стрелка не найдена")
                    tap(a.first, a.second)
                    say("Нажал стрелку")
                }

                override fun onFailure(errorCode: Int) {
                    panel?.visibility = View.VISIBLE
                    say("Нет скриншота: $errorCode")
                }
            })
        }, 300)
    }

    /** Ищет синюю рамку окна ввода (взято из IE-бота). */
    private fun arrow(bmp: Bitmap): Pair<Float, Float>? {
        val row = IntArray(bmp.width)
        var top = -1
        var bottom = -1
        var right = -1
        for (y in 0 until bmp.height) {
            bmp.getPixels(row, 0, bmp.width, 0, y, bmp.width, 1)
            var count = 0
            var last = -1
            for (x in row.indices) {
                val p = row[x]
                if (((p shr 16) and 255) + abs(((p shr 8) and 255) - 153) + abs((p and 255) - 255) <= 24) {
                    count++
                    last = x
                }
            }
            if (count > bmp.width * 0.4) {
                if (top < 0) top = y
                bottom = y
                right = maxOf(right, last)
            }
        }
        val h = bottom - top
        if (top < 0 || h < 30) return null
        return Pair(right - h * 0.55f, (top + bottom) / 2f)
    }
}
