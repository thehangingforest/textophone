package io.github.thehangingforest.textophone

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Typeface
import android.os.Bundle
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.method.LinkMovementMethod
import android.text.style.StyleSpan
import android.text.style.ForegroundColorSpan
import android.text.style.URLSpan
import android.widget.Button
import android.widget.ImageButton
import android.widget.PopupMenu
import android.widget.TextView
import android.widget.Toast
import java.util.Locale

class MainActivity : Activity() {
    companion object {
        private const val REQ_MIC = 42
        private const val PREFS = "dicteefr"
        private const val K_THEME = "theme"   // light | dark | system
        private const val K_LANG = "lang"     // fr | en
    }

    private lateinit var status: TextView
    private lateinit var result: TextView
    private lateinit var btnDictate: Button
    private lateinit var btnCopy: Button
    private lateinit var btnShare: Button
    private var recorder: Recorder? = null
    private val committed = StringBuilder()
    private var partial = ""
    private var ready = false
    private lateinit var prefs: android.content.SharedPreferences
    private var themeMode = "system"
    private var lang = "fr"

    override fun onCreate(savedInstanceState: Bundle?) {
        prefs = getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        themeMode = prefs.getString(K_THEME, "system") ?: "system"
        lang = prefs.getString(K_LANG, "fr") ?: "fr"
        applyTheme(themeMode)
        applyLocale(lang)
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        status = findViewById(R.id.status)
        result = findViewById(R.id.result)
        btnDictate = findViewById(R.id.btn_dictate)
        btnCopy = findViewById(R.id.btn_copy)
        btnShare = findViewById(R.id.btn_share)

        btnDictate.setOnClickListener { onDictate() }
        btnCopy.setOnClickListener {
            val cm = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText("dictee", committed.toString()))
            Toast.makeText(this, R.string.copied, Toast.LENGTH_SHORT).show()
        }
        btnShare.setOnClickListener {
            val i = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, committed.toString())
            }
            startActivity(Intent.createChooser(i, getString(R.string.share)))
        }
        findViewById<ImageButton>(R.id.menuButton).setOnClickListener { showMenu(it) }

        setBusy(false)
        status.setText(if (lang == "en") R.string.loading_en else R.string.loading)
        loadModels()
    }

    /* Charge fr-de + en-km + vad sur un thread de fond (~75 Mo en byte[]). */
    private fun loadModels() {
        ready = false
        Thread({
            val err = try {
                val asrFr = readAsset("fr-de.tzf")
                val asrEn = readAsset("en-km.tzf")
                val vad = readAsset("silero_vad.onnx")
                TinyAsr.init(asrFr, asrEn, vad)
            } catch (t: Throwable) { "assets: ${t.message}" }
            runOnUiThread {
                if (err == null) {
                    ready = true
                    val ms = TinyAsr.chunkMs()
                    status.text = getString(R.string.ready, ms)
                    btnDictate.isEnabled = true
                } else {
                    status.text = getString(R.string.load_error, err)
                }
            }
        }, "dictee-load").start()
    }

    private fun readAsset(name: String): ByteArray =
        assets.open(name).use { it.readBytes() }

    /* ---- menu 3 points ---- */
    private fun showMenu(anchor: android.view.View) {
        val p = PopupMenu(this, anchor)
        p.menu.add(0, 1, 0, getString(R.string.theme))
        p.menu.add(0, 2, 0, getString(R.string.language))
        p.menu.add(0, 3, 0, getString(R.string.about))
        p.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                1 -> showThemeMenu(anchor)
                2 -> showLangMenu(anchor)
                3 -> showAbout()
            }
            true
        }
        p.show()
    }

    private fun showThemeMenu(anchor: android.view.View) {
        val p = PopupMenu(this, anchor)
        p.menu.add(0, 10, 0, getString(R.string.theme_light))
        p.menu.add(0, 11, 0, getString(R.string.theme_dark))
        p.menu.add(0, 12, 0, getString(R.string.theme_system))
        p.setOnMenuItemClickListener { item ->
            val mode = when (item.itemId) {
                10 -> "light"; 11 -> "dark"; else -> "system"
            }
            prefs.edit().putString(K_THEME, mode).apply()
            themeMode = mode
            applyTheme(mode)
            recreate()
            true
        }
        p.show()
    }

    private fun showLangMenu(anchor: android.view.View) {
        val p = PopupMenu(this, anchor)
        p.menu.add(0, 20, 0, getString(R.string.lang_fr))
        p.menu.add(0, 21, 0, getString(R.string.lang_en))
        p.setOnMenuItemClickListener { item ->
            val l = if (item.itemId == 21) "en" else "fr"
            if (l != lang) {
                if (recorder != null) stopDictation()
                prefs.edit().putString(K_LANG, l).apply()
                lang = l
                applyLocale(l)
                recreate()
            }
            true
        }
        p.show()
    }

    private fun showAbout() {
        val url = getString(R.string.about_url)
        val text = getString(R.string.about_body) + "\n\n" + url
        val span = SpannableString(text)
        val i = text.indexOf(url)
        span.setSpan(URLSpan(url), i, i + url.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.about))
            .setMessage(span)
            .setPositiveButton(android.R.string.ok, null)
            .create()
        dialog.show()
        dialog.findViewById<TextView>(android.R.id.message)?.movementMethod =
            LinkMovementMethod.getInstance()
    }

    private fun applyTheme(mode: String) {
        val night = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
                Configuration.UI_MODE_NIGHT_YES
        val dark = when (mode) { "light" -> false; "dark" -> true; else -> night }
        setTheme(if (dark) R.style.AppTheme_Dark else R.style.AppTheme)
    }

    private fun applyLocale(l: String) {
        val loc = Locale(l)
        Locale.setDefault(loc)
        val cfg = resources.configuration
        cfg.setLocale(loc)
        @Suppress("DEPRECATION")
        resources.updateConfiguration(cfg, resources.displayMetrics)
    }

    private fun onDictate() {
        if (!ready) return
        if (recorder != null) { stopDictation(); return }
        if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            requestPermissions(arrayOf(Manifest.permission.RECORD_AUDIO), REQ_MIC)
            return
        }
        startDictation()
    }

    override fun onRequestPermissionsResult(requestCode: Int, permissions: Array<out String>, grantResults: IntArray) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        if (requestCode == REQ_MIC && grantResults.isNotEmpty() &&
            grantResults[0] == PackageManager.PERMISSION_GRANTED) startDictation()
        else Toast.makeText(this, R.string.mic_denied, Toast.LENGTH_LONG).show()
    }

    private fun startDictation() {
        val err = TinyAsr.startSession(lang)
        if (err != null) { status.text = getString(R.string.load_error, err); return }
        committed.setLength(0); partial = ""
        render()
        try {
            recorder = Recorder { pcm, n ->
                val json = TinyAsr.push(pcm, n)
                if (json != null) {
                    val ev = Events.parse(json)
                    runOnUiThread { applyEvents(ev) }
                }
            }.also { it.start() }
            setBusy(true)
            status.setText(R.string.listening)
        } catch (t: Throwable) {
            recorder = null
            status.text = getString(R.string.load_error, t.message ?: "AudioRecord")
        }
    }

    private fun stopDictation() {
        recorder?.stop(); recorder = null
        applyEvents(Events.parse(TinyAsr.finish()))
        setBusy(false)
        status.text = getString(R.string.ready, TinyAsr.chunkMs())
    }

    private fun applyEvents(ev: Events.Result) {
        if (ev.replace) { committed.setLength(0); committed.append(ev.committed) }
        else if (ev.committed.isNotEmpty()) {
            if (committed.isNotEmpty() && !committed.endsWith(" ")) committed.append(' ')
            committed.append(ev.committed)
        }
        partial = ev.partial
        render()
    }

    private fun render() {
        val sb = SpannableStringBuilder()
        val start = sb.length
        sb.append(committed)
        if (partial.isNotEmpty()) {
            if (sb.isNotEmpty() && !sb.endsWith(" ")) sb.append(' ')
            val pStart = sb.length
            sb.append(partial)
            sb.setSpan(StyleSpan(Typeface.ITALIC), pStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            sb.setSpan(ForegroundColorSpan(0xFF888888.toInt()), pStart, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
        sb.setSpan(StyleSpan(Typeface.NORMAL), start, start, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        result.text = sb
        val canShare = committed.isNotEmpty()
        btnCopy.isEnabled = canShare
        btnShare.isEnabled = canShare
    }

    private fun setBusy(busy: Boolean) {
        btnDictate.setText(if (busy) R.string.stop else R.string.dictate)
        btnDictate.isEnabled = ready || busy
        btnCopy.isEnabled = committed.isNotEmpty()
        btnShare.isEnabled = committed.isNotEmpty()
    }

    override fun onDestroy() {
        recorder?.stop(); recorder = null
        TinyAsr.release()
        super.onDestroy()
    }
}
