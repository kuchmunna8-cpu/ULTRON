package com.ultron.ai.bubble

import android.animation.ValueAnimator
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.*
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.IBinder
import android.text.InputType
import android.view.*
import android.view.animation.LinearInterpolator
import android.widget.*
import androidx.core.app.NotificationCompat
import com.ultron.ai.MainActivity
import com.ultron.ai.UltronApp
import com.ultron.ai.brain.ActionExecutor
import com.ultron.ai.brain.Mode
import com.ultron.ai.data.K
import com.ultron.ai.system.Perm
import com.ultron.ai.ui.theme.accentFor
import com.ultron.ai.ultron
import com.ultron.ai.voice.VoiceEngine
import kotlinx.coroutines.*
import kotlin.math.abs
import kotlin.math.sin

class BubbleView(ctx: Context, private val accent: Int) : View(ctx) {
    var listening = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private var angle = 0f
    private val anim = ValueAnimator.ofFloat(0f, 360f).apply {
        duration = 3000; repeatCount = ValueAnimator.INFINITE; interpolator = LinearInterpolator()
        addUpdateListener { angle = it.animatedValue as Float; invalidate() }
    }
    override fun onAttachedToWindow() { super.onAttachedToWindow(); anim.start() }
    override fun onDetachedFromWindow() { anim.cancel(); super.onDetachedFromWindow() }
    override fun onDraw(canvas: Canvas) {
        val cx = width / 2f; val cy = height / 2f; val r = minOf(cx, cy)
        val pulse = if (listening) 1f + 0.08f * sin(Math.toRadians(angle * 4.0)).toFloat() else 1f
        val col = if (listening) 0xFF00E676.toInt() else accent
        paint.style = Paint.Style.FILL
        paint.shader = RadialGradient(cx, cy, r, intArrayOf(0xFF0C1626.toInt(), 0xFF050A14.toInt()), null, Shader.TileMode.CLAMP)
        canvas.drawCircle(cx, cy, r * 0.92f, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.color = col
        paint.strokeWidth = r * 0.07f
        val rr = r * 0.7f * pulse
        val rect = RectF(cx - rr, cy - rr, cx + rr, cy + rr)
        canvas.drawArc(rect, angle, 90f, false, paint)
        canvas.drawArc(rect, angle + 180f, 90f, false, paint)
        paint.strokeWidth = r * 0.03f
        canvas.drawCircle(cx, cy, r * 0.9f, paint)
        paint.style = Paint.Style.FILL
        canvas.drawCircle(cx, cy, r * 0.26f * pulse, paint)
    }
}

class BubbleService : Service() {
    private lateinit var wm: WindowManager
    private lateinit var voice: VoiceEngine
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var bubble: BubbleView? = null
    private var panel: View? = null
    private var bubbleLp: WindowManager.LayoutParams? = null
    private lateinit var log: TextView
    private lateinit var scroll: ScrollView
    private lateinit var input: EditText
    private var listening = false
    private var accent = 0xFF00E5FF.toInt()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        if (!Perm.overlay(this)) { stopSelf(); return }
        wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        voice = VoiceEngine(this)
        startFg()
        scope.launch {
            accent = accentFor(ultron.settings.current().accent).toInt()
            addBubble()
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "STOP") {
            scope.launch { ultron.settings.put(K.bubbleEnabled, false); stopSelf() }
        }
        return START_STICKY
    }

    private fun startFg() {
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 1, Intent(this, BubbleService::class.java).setAction("STOP"), PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(this, UltronApp.CH_BUBBLE)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentTitle("ULTRON AI active")
            .setContentText("Floating bubble chal raha hai")
            .setContentIntent(open)
            .addAction(0, "Stop", stop)
            .setOngoing(true).build()
        if (Build.VERSION.SDK_INT >= 34) startForeground(7, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        else startForeground(7, n)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    private fun addBubble() {
        val v = BubbleView(this, accent)
        val lp = WindowManager.LayoutParams(
            dp(64), dp(64), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.START; x = dp(12); y = dp(220) }
        var sx = 0; var sy = 0; var tx = 0f; var ty = 0f; var moved = false
        v.setOnTouchListener { view, e ->
            when (e.action) {
                MotionEvent.ACTION_DOWN -> { sx = lp.x; sy = lp.y; tx = e.rawX; ty = e.rawY; moved = false; true }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (e.rawX - tx).toInt(); val dy = (e.rawY - ty).toInt()
                    if (abs(dx) > 12 || abs(dy) > 12) moved = true
                    lp.x = sx + dx; lp.y = sy + dy
                    wm.updateViewLayout(view, lp); true
                }
                MotionEvent.ACTION_UP -> { if (!moved) togglePanel(); true }
                else -> false
            }
        }
        wm.addView(v, lp)
        bubble = v; bubbleLp = lp
    }

    private fun togglePanel() { if (panel == null) showPanel() else hidePanel() }

    private fun hidePanel() {
        stopMic()
        panel?.let { runCatching { wm.removeView(it) } }
        panel = null
    }

    private fun showPanel() {
        val pad = dp(10)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply { setColor(0xF2050A14.toInt()); cornerRadius = dp(20).toFloat(); setStroke(dp(1), accent) }
            setPadding(pad, pad, pad, pad)
        }
        val header = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        header.addView(TextView(this).apply {
            text = "ULTRON AI"; setTextColor(accent); textSize = 16f; typeface = Typeface.MONOSPACE
        }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        header.addView(TextView(this).apply {
            text = "—"; setTextColor(Color.WHITE); textSize = 20f; setPadding(dp(12), 0, dp(12), 0); setOnClickListener { hidePanel() }
        })
        header.addView(TextView(this).apply {
            text = "✕"; setTextColor(0xFFFF5252.toInt()); textSize = 18f; setPadding(dp(8), 0, dp(4), 0); setOnClickListener { stopBubble() }
        })
        root.addView(header)

        scroll = ScrollView(this)
        log = TextView(this).apply { setTextColor(0xFFE6F1FF.toInt()); textSize = 14f; setPadding(0, dp(8), 0, dp(8)) }
        scroll.addView(log)
        root.addView(scroll, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f))

        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL }
        input = EditText(this).apply {
            hint = "Ultron se baat karo..."; setHintTextColor(0xFF8FA6C2.toInt()); setTextColor(Color.WHITE)
            inputType = InputType.TYPE_CLASS_TEXT; imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_SEND
            setOnEditorActionListener { _, _, _ -> submit(text.toString()); true }
        }
        row.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        row.addView(Button(this).apply { text = "🎤"; setOnClickListener { toggleMic() } },
            LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        row.addView(Button(this).apply { text = "➤"; setOnClickListener { submit(input.text.toString()) } },
            LinearLayout.LayoutParams(dp(52), ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(row)

        val lp = WindowManager.LayoutParams(
            dp(320), dp(400), WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply { gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL; y = dp(70); softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE }
        wm.addView(root, lp)
        panel = root
        append("ULTRON: Arey bhai! Bol, kya karna hai?")
    }

    private fun append(line: String) {
        if (panel == null) return
        log.append(line + "\n\n")
        scroll.post { scroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun submit(text: String) {
        val t = text.trim()
        if (t.isEmpty()) return
        input.setText("")
        append("You: $t")
        voice.stopSpeaking()
        scope.launch {
            val r = ultron.assistant.handle(t, Mode.CHAT, false)
            if (r.isError) { append("⚠ ${r.text}"); return@launch }
            append("ULTRON: ${r.text}")
            r.action?.let {
                if (ActionExecutor.needsConfirm(it)) append("(Is action ko ULTRON app me confirm karna padega.)")
                else append("→ " + ActionExecutor.execute(this@BubbleService, it))
            }
            val s = ultron.settings.current()
            if (s.speakReplies) voice.speak(r.text, s.language, s.rate, s.pitch, s.voiceName) {}
        }
    }

    private fun toggleMic() { if (listening) stopMic() else startMic() }

    private fun startMic() {
        if (!Perm.mic(this)) { append("⚠ Mic permission nahi hai. Pehle ULTRON app me mic allow karo."); return }
        voice.stopSpeaking()
        listening = true; bubble?.listening = true
        scope.launch {
            val lang = ultron.settings.current().language
            voice.listen(VoiceEngine.sttTag(lang), { input.setText(it) }, { final ->
                stopMic(); submit(final)
            }, { code ->
                stopMic()
                if (!VoiceEngine.isSilence(code)) append("⚠ " + VoiceEngine.errorText(code))
            })
        }
    }

    private fun stopMic() {
        listening = false; bubble?.listening = false
        voice.stopListening()
    }

    private fun stopBubble() {
        scope.launch { ultron.settings.put(K.bubbleEnabled, false); stopSelf() }
    }

    override fun onDestroy() {
        runCatching { stopMic() }
        runCatching { voice.shutdown() }
        panel?.let { runCatching { wm.removeView(it) } }
        bubble?.let { runCatching { wm.removeView(it) } }
        scope.cancel()
        super.onDestroy()
    }
}
