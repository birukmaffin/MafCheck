package com.maffin.receiptcheck.overlay

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.ContentUris
import android.content.Intent
import android.content.pm.ServiceInfo
import android.database.ContentObserver
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.MediaStore
import android.text.SpannableString
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import com.maffin.receiptcheck.core.CheckPipeline
import com.maffin.receiptcheck.data.Prefs
import com.maffin.receiptcheck.model.CheckResult
import com.maffin.receiptcheck.model.Status
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * Floating bubble that stays on top of other apps.
 * Tap = check the newest image in the gallery. Auto mode = check every new image/screenshot.
 */
class BubbleService : Service() {
    private data class Img(val id: Long, val uri: Uri, val addedSec: Long)

    private lateinit var wm: WindowManager
    private var bubble: View? = null
    private var card: View? = null
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val cache = HashMap<Long, CheckResult>()
    private var lastAutoId = -1L
    private var working = false
    private var observer: ContentObserver? = null
    private val dismissRunnable = Runnable { dismissCard() }

    override fun onBind(intent: Intent?): IBinder? = null
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int) = START_STICKY

    override fun onCreate() {
        super.onCreate()
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        startAsForeground()
        try {
            addBubble()
            registerObserver()
        } catch (e: Exception) { // overlay permission missing
            stopSelf()
        }
    }

    override fun onDestroy() {
        observer?.let { contentResolver.unregisterContentObserver(it) }
        handler.removeCallbacksAndMessages(null)
        dismissCard()
        bubble?.let { runCatching { wm.removeView(it) } }
        scope.cancel()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26)
            nm.createNotificationChannel(NotificationChannel("bubble", "Receipt Check", NotificationManager.IMPORTANCE_LOW))
        val n = NotificationCompat.Builder(this, "bubble")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Receipt Check is active")
            .setContentText("Tap the bubble to check the newest image")
            .setOngoing(true).build()
        val type = if (Build.VERSION.SDK_INT >= 34) ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE else 0
        ServiceCompat.startForeground(this, 1, n, type)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun addBubble() {
        val tv = TextView(this).apply {
            text = "🧾"; textSize = 26f; gravity = Gravity.CENTER; alpha = 0.92f
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF7B1FA2.toInt()) }
        }
        val lp = WindowManager.LayoutParams(
            dp(56), dp(56), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = 0; y = dp(200) }

        tv.setOnTouchListener(object : View.OnTouchListener {
            var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
            override fun onTouch(v: View, e: MotionEvent): Boolean {
                when (e.action) {
                    MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY; moved = false }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (e.rawX - tx).toInt(); val dy = (e.rawY - ty).toInt()
                        if (abs(dx) > 10 || abs(dy) > 10) moved = true
                        lp.x = sx + dx; lp.y = sy + dy
                        wm.updateViewLayout(v, lp)
                    }
                    MotionEvent.ACTION_UP -> if (!moved) checkLatest()
                }
                return true
            }
        })
        wm.addView(tv, lp)
        bubble = tv
    }

    private fun latestImage(): Img? {
        val col = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val proj = arrayOf(MediaStore.Images.Media._ID, MediaStore.Images.Media.DATE_ADDED)
        contentResolver.query(col, proj, null, null, "${MediaStore.Images.Media.DATE_ADDED} DESC")?.use { c ->
            if (c.moveToFirst()) {
                val id = c.getLong(0)
                return Img(id, ContentUris.withAppendedId(col, id), c.getLong(1))
            }
        }
        return null
    }

    private fun checkLatest() {
        val img = latestImage()
        if (img == null) {
            show(CheckResult(Status.UNVERIFIED, listOf("No images found. Allow photo access in the app.")))
            return
        }
        process(img, manual = true)
    }

    private fun process(img: Img, manual: Boolean) {
        cache[img.id]?.let { if (manual || it.isReceipt) show(it); return }
        if (working) return
        working = true
        if (manual) showCard("⏳ Checking…", emptyList(), 0xFF455A64.toInt())
        scope.launch {
            try {
                val r = CheckPipeline.run(applicationContext, img.uri)
                if (r.status != Status.ERROR) cache[img.id] = r
                if (manual || r.isReceipt) show(r) else dismissCard()
            } catch (e: Exception) {
                if (manual) showCard("📡 Error", listOf(e.message ?: "Unknown error"), Status.ERROR.color)
            } finally {
                working = false
            }
        }
    }

    private val autoRun = Runnable {
        val img = latestImage() ?: return@Runnable
        if (img.id != lastAutoId && System.currentTimeMillis() / 1000 - img.addedSec < 30) {
            lastAutoId = img.id
            process(img, manual = false)
        }
    }

    private fun registerObserver() {
        val o = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) {
                if (!Prefs(this@BubbleService).autoCheck) return
                handler.removeCallbacks(autoRun)
                handler.postDelayed(autoRun, 1500) // let the file finish writing
            }
        }
        contentResolver.registerContentObserver(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, true, o)
        observer = o
    }

    private fun show(r: CheckResult) = showCard(r.status.label, r.lines, r.status.color)

    private fun showCard(title: String, lines: List<String>, color: Int) {
        dismissCard()
        val full = if (lines.isEmpty()) title else title + "\n" + lines.joinToString("\n")
        val tv = TextView(this).apply {
            text = SpannableString(full).apply {
                setSpan(StyleSpan(Typeface.BOLD), 0, title.length, 0)
                setSpan(RelativeSizeSpan(1.3f), 0, title.length, 0)
            }
            textSize = 15f
            setTextColor(Color.WHITE)
            setPadding(dp(16), dp(14), dp(16), dp(14))
            background = GradientDrawable().apply { cornerRadius = dp(16).toFloat(); setColor(color) }
            setOnClickListener { dismissCard() }
        }
        val lp = WindowManager.LayoutParams(
            resources.displayMetrics.widthPixels - dp(32), WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(60) }
        runCatching { wm.addView(tv, lp); card = tv }
        handler.postDelayed(dismissRunnable, 20_000)
    }

    private fun dismissCard() {
        handler.removeCallbacks(dismissRunnable)
        card?.let { runCatching { wm.removeView(it) } }
        card = null
    }
}
