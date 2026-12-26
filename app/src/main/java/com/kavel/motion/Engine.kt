package com.kavel.motion
import android.content.Context
import android.graphics.*
import android.media.*
import android.net.Uri
import android.view.MotionEvent
import android.view.View
import org.json.JSONObject
import java.io.File
import kotlin.math.*

val FX = arrayOf("Giật Beat","Chớp Trắng","Chớp Đen","Giật Ngang","Giật Dọc","Chớp Strobe 12Hz","RGB Shift","Nhịp Đập Pulse")
val EASE = arrayOf("Linear","Ease In","Ease Out","Bounce","Shake Pulse")
const val TOTAL = 15000

fun JSONObject.list(k: String): List<JSONObject> { val a = getJSONArray(k); return (0 until a.length()).map { a.getJSONObject(it) } }
fun clip(track: Int, start: Int, len: Int, name: String, src: String = "") =
    JSONObject().put("t", track).put("s", start).put("l", len).put("n", name).put("src", src)

class Renderer(private val c: Context) {
    private val cache = java.util.concurrent.ConcurrentHashMap<String, Bitmap>()
    private fun bitmap(src: String): Bitmap? = cache[src] ?: runCatching {
        val open = { if (src.startsWith("land/")) c.assets.open(src) else c.contentResolver.openInputStream(Uri.parse(src))!! }
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        open().use { BitmapFactory.decodeStream(it, null, o) }
        o.inSampleSize = max(1, o.outWidth / 1920); o.inJustDecodeBounds = false
        open().use { BitmapFactory.decodeStream(it, null, o) }!!.also { cache[src] = it }
    }.getOrNull()

    private fun ease(i: Int, x: Float): Float = when (i) {
        1 -> x * x
        2 -> 1 - (1 - x) * (1 - x)
        3 -> (1 - abs(cos(x * 3 * PI)) * (1 - x)).toFloat()
        4 -> x + (sin(x * 8 * PI) * 0.15 * (1 - x)).toFloat()
        else -> x
    }

    fun draw(cv: Canvas, w: Int, h: Int, p: JSONObject, t: Int, safe: Boolean) {
        cv.drawColor(Color.BLACK)
        val clips = p.list("clips")
        val on = clips.filter { t >= it.getInt("s") && t < it.getInt("s") + it.getInt("l") }
        val amp = p.optInt("amp", 75) / 100f
        var hz = p.optInt("hz", 12).coerceAtLeast(1)
        if (safe) hz = min(hz, 3)
        val phase = t / 1000f * hz
        val hit = phase % 1f < 0.5f
        val fx = on.filter { it.getInt("t") == 1 }.map { it.getString("n") }
        var dx = 0f; var dy = 0f; var scale = 1f; val d = w * 0.04f * amp
        for (f in fx) when (f) {
            FX[0] -> { val k = 1 - (t % 500) / 500f; scale += 0.15f * amp * k; dx += d * k * sin(t / 15f) }
            FX[3] -> dx += d * sin(t / 20f)
            FX[4] -> dy += d * sin(t / 20f)
            FX[7] -> scale += 0.1f * amp * abs(sin(t / 1000f * PI * 2)).toFloat()
        }
        var zoom = 1f; var rot = 0f; var alpha = 1f
        val keys = p.list("keys").sortedBy { it.getInt("at") }
        if (keys.isNotEmpty()) {
            val a = keys.lastOrNull { it.getInt("at") <= t } ?: keys.first()
            val b = keys.firstOrNull { it.getInt("at") > t } ?: a
            val x = if (a === b) 0f else ease(p.optInt("ease"), ((t - a.getInt("at")).toFloat() / (b.getInt("at") - a.getInt("at"))).coerceIn(0f, 1f))
            fun mix(k: String) = (a.getInt(k) + (b.getInt(k) - a.getInt(k)) * x)
            zoom = mix("zoom") / 100f; rot = mix("rot"); alpha = mix("alpha") / 100f
        }
        val bm = on.lastOrNull { it.getInt("t") == 0 }?.let { bitmap(it.getString("src")) }
        if (bm != null) {
            val s = max(w.toFloat() / bm.width, h.toFloat() / bm.height) * scale * zoom
            fun put(ox: Float, a: Float, tint: Int? = null) {
                val paint = Paint(Paint.FILTER_BITMAP_FLAG)
                paint.alpha = (255 * a * alpha).toInt().coerceIn(0, 255)
                if (tint != null) { paint.colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.MULTIPLY); paint.xfermode = PorterDuffXfermode(PorterDuff.Mode.ADD) }
                val m = Matrix()
                m.postTranslate(-bm.width / 2f, -bm.height / 2f); m.postScale(s, s); m.postRotate(rot)
                m.postTranslate(w / 2f + dx + ox, h / 2f + dy)
                cv.drawBitmap(bm, m, paint)
            }
            if (FX[6] in fx) { put(-d, 1f, Color.RED); put(0f, 1f, Color.GREEN); put(d, 1f, Color.BLUE) } else put(0f, 1f)
            val blur = p.optInt("blur", 60) / 100f
            if (fx.any { it == FX[0] || it == FX[3] }) { put(-dx * 0.5f, 0.3f * blur); put(-dx, 0.2f * blur) }
        }
        fun flash(color: Int) = cv.drawColor(Color.argb((220 * amp).toInt(), Color.red(color), Color.green(color), Color.blue(color)))
        if (FX[1] in fx && hit) flash(Color.WHITE)
        if (FX[2] in fx && hit) flash(Color.BLACK)
        if (FX[5] in fx && hit) flash(if (phase.toInt() % 2 == 0) Color.WHITE else Color.BLACK)
        val tp = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE; textSize = h * 0.09f; textAlign = Paint.Align.CENTER; setShadowLayer(8f, 0f, 2f, Color.BLACK) }
        on.filter { it.getInt("t") == 2 }.forEachIndexed { i, o -> cv.drawText(o.getString("n"), w / 2f, h * (0.85f - i * 0.11f), tp) }
    }
}

class Preview(c: Context, val r: Renderer, val p: JSONObject, val safe: Boolean) : View(c) {
    var time = 0
    override fun onDraw(cv: Canvas) { r.draw(cv, width, height, p, time, safe) }
}

class Timeline(c: Context, val p: JSONObject, val before: () -> Unit, val changed: () -> Unit, val seek: (Int) -> Unit) : View(c) {
    var selected: JSONObject? = null
    var head = 0
    private var mode = 0; private var x0 = 0f; private var s0 = 0; private var l0 = 0; private var moved = false
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val colors = intArrayOf(0xFF138A99.toInt(), 0xFF8E35C9.toInt(), 0xFFB7791F.toInt(), 0xFF2F855A.toInt())
    private fun px(ms: Int) = ms * width / TOTAL.toFloat()
    override fun onDraw(cv: Canvas) {
        val row = height / 4f
        for (o in p.list("clips")) {
            val rect = RectF(px(o.getInt("s")), o.getInt("t") * row + 4, px(o.getInt("s") + o.getInt("l")), (o.getInt("t") + 1) * row - 4)
            paint.color = colors[o.getInt("t")]; cv.drawRoundRect(rect, 12f, 12f, paint)
            paint.color = Color.WHITE; paint.textSize = row * 0.3f
            cv.save(); cv.clipRect(rect); cv.drawText(o.getString("n"), rect.left + 24, rect.centerY() + 8, paint); cv.restore()
            if (o === selected) for (x in floatArrayOf(rect.left, rect.right - 12)) cv.drawRect(x, rect.top, x + 12, rect.bottom, paint)
        }
        paint.color = Color.YELLOW
        for (k in p.list("keys")) cv.drawCircle(px(k.getInt("at")), 10f, 9f, paint)
        paint.color = Color.CYAN; cv.drawRect(px(head) - 2, 0f, px(head) + 2, height.toFloat(), paint)
    }
    private var cached: List<JSONObject> = emptyList()
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val ms = (e.x / width * TOTAL).toInt().coerceIn(0, TOTAL - 1)
        when (e.action) {
            MotionEvent.ACTION_DOWN -> {
                parent.requestDisallowInterceptTouchEvent(true)
                cached = p.list("clips")
                selected = cached.lastOrNull { it.getInt("t") == (e.y / (height / 4f)).toInt() && ms >= it.getInt("s") && ms <= it.getInt("s") + it.getInt("l") }
                selected?.let { s0 = it.getInt("s"); l0 = it.getInt("l"); mode = if (e.x - px(s0) < 40) 1 else if (px(s0 + l0) - e.x < 40) 2 else 0 }
                x0 = e.x; moved = false; head = ms; seek(ms)
            }
            MotionEvent.ACTION_MOVE -> selected?.let {
                if (!moved && abs(e.x - x0) < 12) return true
                if (!moved) { before(); moved = true }
                val d = ((e.x - x0) / width * TOTAL).toInt()
                when (mode) {
                    1 -> { val n = (s0 + d).coerceIn(0, s0 + l0 - 300); it.put("s", n).put("l", s0 + l0 - n) }
                    2 -> it.put("l", (l0 + d).coerceIn(300, TOTAL - s0))
                    else -> it.put("s", (s0 + d).coerceIn(0, TOTAL - l0))
                }
            }
            MotionEvent.ACTION_UP -> if (moved) changed()
        }
        invalidate(); return true
    }
}

fun exportMp4(r: Renderer, p: JSONObject, out: File, height: Int, fps: Int, safe: Boolean, progress: (Int) -> Unit) {
    val w = (height * 16 / 9) / 2 * 2
    val f = MediaFormat.createVideoFormat("video/avc", w, height).apply {
        setInteger(MediaFormat.KEY_COLOR_FORMAT, MediaCodecInfo.CodecCapabilities.COLOR_FormatSurface)
        setInteger(MediaFormat.KEY_BIT_RATE, (w * height * 4).coerceAtMost(40_000_000))
        setInteger(MediaFormat.KEY_FRAME_RATE, fps); setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
    }
    val enc = MediaCodec.createEncoderByType("video/avc")
    var mux: MediaMuxer? = null
    try {
        enc.configure(f, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
        val surface = enc.createInputSurface(); enc.start()
        val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4); mux = m
        val info = MediaCodec.BufferInfo(); var track = -1; var written = 0L
        fun drain(end: Boolean) {
            while (true) {
                val i = enc.dequeueOutputBuffer(info, 10000)
                if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = m.addTrack(enc.outputFormat); m.start() }
                else if (i >= 0) {
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) {
                        info.presentationTimeUs = written++ * 1_000_000 / fps
                        m.writeSampleData(track, enc.getOutputBuffer(i)!!, info)
                    }
                    enc.releaseOutputBuffer(i, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
                } else if (!end) return
            }
        }
        val frames = TOTAL * fps / 1000
        for (n in 0 until frames) {
            val cv = surface.lockHardwareCanvas(); r.draw(cv, w, height, p, n * 1000 / fps, safe); surface.unlockCanvasAndPost(cv)
            drain(false); progress((n + 1) * 100 / frames)
        }
        enc.signalEndOfInputStream(); drain(true); m.stop()
    } finally { runCatching { mux?.release() }; enc.release() }
}
