package com.kavel.motion
import android.app.Activity
import android.app.AlertDialog
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.View
import android.widget.*
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class Main : Activity() {
    private val prefs by lazy { getSharedPreferences("set", 0) }
    private val dir by lazy { File(filesDir, "projects").apply { mkdirs() } }
    private val renderer by lazy { Renderer(applicationContext) }
    private var project: JSONObject? = null
    private val undo = ArrayList<String>(); private val redo = ArrayList<String>()
    private var back: () -> Unit = {}
    private var playing: Runnable? = null
    private var time = 0

    override fun onCreate(b: Bundle?) { super.onCreate(b); home() }
    @Deprecated("") override fun onBackPressed() { if (project == null) finish() else back() }
    override fun onPause() { super.onPause(); if (prefs.getBoolean("auto", true)) save() }

    private fun safe() = prefs.getBoolean("safe", true)
    private fun save() { project?.let { File(dir, it.getString("id") + ".json").writeText(it.toString()) } }
    private fun col() = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; setPadding(24, 24, 24, 24) }
    private fun row() = LinearLayout(this)
    private fun btn(s: String, f: () -> Unit) = Button(this).apply { text = s; isAllCaps = false; setOnClickListener { f() } }
    private fun label(s: String, size: Float = 14f) = TextView(this).apply { text = s; textSize = size; setTextColor(Color.WHITE); setPadding(8, 12, 8, 12) }
    private fun show(v: View) { v.setBackgroundColor(0xFF0D0F15.toInt()); v.fitsSystemWindows = true; setContentView(v) }
    private fun pick(title: String, items: Array<String>, f: (Int) -> Unit) { AlertDialog.Builder(this).setTitle(title).setItems(items) { _, i -> f(i) }.show() }
    private fun slider(box: LinearLayout, name: String, max: Int, v: Int, f: (Int) -> Unit) {
        val t = label("$name: $v")
        box.addView(t)
        box.addView(SeekBar(this).apply {
            this.max = max; progress = v
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(s: SeekBar?, p: Int, user: Boolean) { t.text = "$name: $p"; f(p) }
                override fun onStartTrackingTouch(s: SeekBar?) {}
                override fun onStopTrackingTouch(s: SeekBar?) {}
            })
        })
    }

    private fun home() {
        project = null; playing = null
        val root = col(); val top = row(); val list = col()
        top.addView(btn("☰") { settings() }); top.addView(label("Kavel Motion v0.3.5", 20f))
        root.addView(top)
        val search = EditText(this).apply { hint = "Tìm kiếm dự án..."; setSingleLine() }
        fun fill(q: String) {
            list.removeAllViews()
            for (file in dir.listFiles().orEmpty().sortedByDescending { it.lastModified() }) {
                val p = runCatching { JSONObject(file.readText()) }.getOrNull() ?: continue
                if (!p.getString("name").contains(q, true)) continue
                val line = row()
                line.addView(Preview(this, renderer, p, true).apply { time = 0; setOnClickListener { open(p) } }, LinearLayout.LayoutParams(240, 135))
                val names = p.list("clips").filter { it.getInt("t") == 1 }.joinToString { it.getString("n") }
                line.addView(label("${p.getString("name")}\n00:15 • ${p.optInt("res", 1080)}p ${p.optInt("fps", 60)}fps\n$names").apply { setOnClickListener { open(p) } }, LinearLayout.LayoutParams(0, -2, 1f))
                line.addView(btn("⋮") {
                    pick(p.getString("name"), arrayOf("Copy Dự Án", "Xoá Dự Án", "Xuất Dự Án")) { i ->
                        when (i) {
                            0 -> { val id = System.currentTimeMillis().toString(); File(dir, "$id.json").writeText(p.put("id", id).put("name", p.getString("name") + " (bản sao)").toString()); fill(q) }
                            1 -> AlertDialog.Builder(this).setMessage("Xoá dự án này?").setPositiveButton("Xoá") { _, _ -> file.delete(); fill(q) }.setNegativeButton("Huỷ", null).show()
                            else -> { open(p); exportDialog() }
                        }
                    }
                }, LinearLayout.LayoutParams(120, -2))
                list.addView(line)
            }
            if (list.childCount == 0) list.addView(label("Chưa có dự án. Bấm Tạo Dự Án Mới để bắt đầu."))
        }
        search.addTextChangedListener(object : TextWatcher {
            override fun afterTextChanged(s: Editable?) { fill(s.toString()) }
            override fun beforeTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
            override fun onTextChanged(s: CharSequence?, a: Int, b: Int, c: Int) {}
        })
        root.addView(search)
        fun create(fx: String?) {
            val id = System.currentTimeMillis().toString()
            val p = JSONObject().put("id", id).put("name", "Dự án ${id.takeLast(4)}").put("clips", JSONArray()).put("keys", JSONArray())
            if (fx != null) p.getJSONArray("clips").put(clip(0, 0, TOTAL, "Phong cảnh", "land/0.png")).put(clip(1, 0, TOTAL, fx))
            open(p); save()
        }
        root.addView(btn("＋ TẠO DỰ ÁN MỚI") { create(null) }, LinearLayout.LayoutParams(-1, 220))
        root.addView(btn("🔥 Mẫu Giật Beat") { create(FX[0]) })
        root.addView(label("Dự án gần đây", 18f))
        root.addView(ScrollView(this).apply { addView(list) })
        fill(""); show(root)
    }

    private fun settings() {
        val box = col()
        for ((key, name, def) in listOf(Triple("adv", "Chế độ nâng cao", false), Triple("auto", "Tự động lưu", true), Triple("safe", "Giới hạn chớp sáng (tối đa 3 Hz)", true)))
            box.addView(Switch(this).apply { text = name; isChecked = prefs.getBoolean(key, def); setOnCheckedChangeListener { _, v -> prefs.edit().putBoolean(key, v).apply() } })
        AlertDialog.Builder(this).setTitle("Cài đặt").setView(box).setPositiveButton("Đóng", null).show()
    }

    private fun open(p: JSONObject) { undo.clear(); redo.clear(); time = 0; editor(p) }

    private fun editor(p: JSONObject) {
        project = p; playing = null
        back = { if (prefs.getBoolean("auto", true)) save(); home() }
        val root = col(); val top = row()
        val view = Preview(this, renderer, p, safe()).also { it.time = time }
        lateinit var line: Timeline
        fun refresh() { view.invalidate(); line.invalidate(); if (prefs.getBoolean("auto", true)) save() }
        fun mark() { undo.add(p.toString()); redo.clear() }
        fun seek(t: Int) { time = t; view.time = t; line.head = t; view.invalidate(); line.invalidate() }
        line = Timeline(this, p, ::mark, ::refresh, ::seek).also { it.head = time }
        fun add(o: JSONObject) { mark(); p.getJSONArray("clips").put(o); refresh() }
        fun len() = minOf(3000, TOTAL - time)
        fun swap(from: ArrayList<String>, to: ArrayList<String>) {
            if (from.isEmpty()) return
            to.add(p.toString()); val old = JSONObject(from.removeAt(from.lastIndex)); save(); editor(old); save()
        }
        top.addView(btn("←") { back() }); top.addView(btn("💾") { save(); Toast.makeText(this, "Đã lưu", Toast.LENGTH_SHORT).show() })
        top.addView(btn("Xuất video") { exportDialog() })
        root.addView(top)
        root.addView(view, LinearLayout.LayoutParams(-1, resources.displayMetrics.widthPixels * 9 / 16))
        root.addView(btn("▶ / ⏸") {
            if (playing != null) playing = null else {
                val start = System.currentTimeMillis() - time
                val run = object : Runnable { override fun run() { if (playing !== this) return; seek(((System.currentTimeMillis() - start) % TOTAL).toInt()); view.postDelayed(this, 16) } }
                playing = run; view.post(run)
            }
        })
        val tools = row()
        fun tool(s: String, f: () -> Unit) = tools.addView(btn(s, f))
        tool("🖼 Thêm media") { startActivityForResult(Intent(Intent.ACTION_OPEN_DOCUMENT).addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"), 1) }
        tool("🏞 Cảnh mẫu") { pick("Cảnh mẫu", Array(10) { "Phong cảnh ${it + 1}" }) { add(clip(0, time, TOTAL - time, "Phong cảnh ${it + 1}", "land/$it.png")) } }
        tool("⚡ Giật/Chớp") { pick("Giật / Chớp", FX) { add(clip(1, time, len(), FX[it])) } }
        tool("T Lớp phủ") {
            val e = EditText(this)
            AlertDialog.Builder(this).setTitle("Văn bản").setView(e).setPositiveButton("Thêm") { _, _ -> add(clip(2, time, len(), e.text.toString())) }.show()
        }
        tool("✂ Tách") {
            line.selected?.let { o ->
                val s = o.getInt("s"); val l = o.getInt("l")
                if (time > s + 200 && time < s + l - 200) { mark(); o.put("l", time - s); p.getJSONArray("clips").put(JSONObject(o.toString()).put("s", time).put("l", s + l - time)); refresh() }
            }
        }
        tool("🗑 Xoá clip") {
            val a = p.getJSONArray("clips")
            for (i in a.length() - 1 downTo 0) if (a.getJSONObject(i) === line.selected) { mark(); a.remove(i); line.selected = null; refresh() }
        }
        tool("◆ Keyframe") {
            val box = col(); var z = 100; var r = 0; var o = 100
            slider(box, "Thu phóng %", 300, z) { z = it }; slider(box, "Xoay °", 360, r) { r = it }; slider(box, "Độ mờ %", 100, o) { o = it }
            fun removeHere() { val a = p.getJSONArray("keys"); for (i in a.length() - 1 downTo 0) if (kotlin.math.abs(a.getJSONObject(i).getInt("at") - time) < 200) a.remove(i) }
            AlertDialog.Builder(this).setTitle("Keyframe").setView(box)
                .setPositiveButton("Thêm") { _, _ -> mark(); removeHere(); p.getJSONArray("keys").put(JSONObject().put("at", time).put("zoom", z.coerceAtLeast(10)).put("rot", r).put("alpha", o)); refresh() }
                .setNegativeButton("Xoá tại đây") { _, _ -> mark(); removeHere(); refresh() }.show()
        }
        tool("📈 Đồ thị") { pick("Đường cong", EASE) { mark(); p.put("ease", it); refresh() } }
        tool("↶") { swap(undo, redo) }
        tool("↷") { swap(redo, undo) }
        root.addView(HorizontalScrollView(this).apply { addView(tools) })
        root.addView(line, LinearLayout.LayoutParams(-1, 360))
        val sliders = col()
        slider(sliders, "Cường độ giật %", 100, p.optInt("amp", 75)) { p.put("amp", it); view.invalidate() }
        slider(sliders, "Tần số chớp Hz", 12, p.optInt("hz", 12)) { p.put("hz", it); view.invalidate() }
        if (prefs.getBoolean("adv", false)) slider(sliders, "Mờ chuyển động %", 100, p.optInt("blur", 60)) { p.put("blur", it); view.invalidate() }
        root.addView(sliders)
        show(ScrollView(this).apply { addView(root) })
    }

    @Deprecated("") override fun onActivityResult(req: Int, res: Int, data: Intent?) {
        val uri = data?.data ?: return; val p = project ?: return
        if (res != RESULT_OK) return
        if (req == 1) {
            contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
            undo.add(p.toString()); p.getJSONArray("clips").put(clip(0, time, TOTAL - time, "Ảnh", uri.toString())); save(); editor(p)
        } else if (req == 2) runExport(uri)
    }

    private fun exportDialog() {
        val p = project ?: return
        val box = col()
        val sizes = intArrayOf(360, 720, 1080, 1440, 2160); val rates = intArrayOf(5, 24, 30, 60)
        fun spinner(items: List<String>, at: Int) = Spinner(this).apply { adapter = ArrayAdapter(context, android.R.layout.simple_spinner_dropdown_item, items); setSelection(at); box.addView(this) }
        val s = spinner(sizes.map { "${it}p" }, 2); val f = spinner(rates.map { "$it FPS" }, 3)
        AlertDialog.Builder(this).setTitle("Xuất video MP4").setView(box).setPositiveButton("Chọn nơi lưu & xuất") { _, _ ->
            p.put("res", sizes[s.selectedItemPosition]).put("fps", rates[f.selectedItemPosition]); save()
            startActivityForResult(Intent(Intent.ACTION_CREATE_DOCUMENT).setType("video/mp4").putExtra(Intent.EXTRA_TITLE, p.getString("name") + ".mp4"), 2)
        }.show()
    }

    private fun runExport(uri: android.net.Uri) {
        playing = null
        val copy = JSONObject(project.toString()); val isSafe = safe()
        val bar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        val dialog = AlertDialog.Builder(this).setTitle("Đang xuất...").setView(bar).setCancelable(false).show()
        window.addFlags(128)
        Thread {
            val tmp = File(cacheDir, "out.mp4")
            val result = runCatching {
                exportMp4(renderer, copy, tmp, copy.getInt("res"), copy.getInt("fps"), isSafe) { v -> runOnUiThread { bar.progress = v } }
                contentResolver.openOutputStream(uri)!!.use { out -> tmp.inputStream().use { it.copyTo(out) } }
            }
            tmp.delete()
            runOnUiThread {
                window.clearFlags(128); dialog.dismiss()
                Toast.makeText(this, if (result.isSuccess) "Xuất xong" else "Máy không xuất được, hãy thử độ phân giải thấp hơn", Toast.LENGTH_LONG).show()
            }
        }.start()
    }
}
