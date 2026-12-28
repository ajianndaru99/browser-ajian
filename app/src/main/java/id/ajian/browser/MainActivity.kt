package id.ajian.browser

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.*
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.ComponentCallbacks2
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.provider.Settings
import android.system.Os
import android.text.Editable
import android.text.InputType
import android.text.TextUtils
import android.text.TextWatcher
import android.util.Base64
import android.util.TypedValue
import android.view.*
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.*
import android.widget.*
import android.window.OnBackInvokedCallback
import android.window.OnBackInvokedDispatcher
import androidx.webkit.*
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import java.io.ByteArrayInputStream
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

private const val REQ_FILE = 1001
private const val REQ_NOTIF = 1002
private const val MAX_TABS = 30
private const val MAX_SHORTCUTS = 12
private const val MAX_REDIRECTS = 5
private const val MEDIA_POLL_ACTIVE_MS = 1500L
private const val MEDIA_POLL_IDLE_MS = 6000L
private const val CACHE_WARN_BYTES = 150L * 1024L * 1024L
private const val CACHE_MAX_AGE_MS = 3L * 24L * 60L * 60L * 1000L
private const val CACHE_SWEEP_INTERVAL_MS = 24L * 60L * 60L * 1000L
private const val RELEASE_API = "https://api.github.com/repos/ajianndaru99/browser-ajian/releases/latest"
private const val DESKTOP_JS = """
(()=>{try{
if(window!==window.top)return;
Object.defineProperty(navigator,"platform",{configurable:true,get:function(){return "Win32";}});
Object.defineProperty(navigator,"maxTouchPoints",{configurable:true,get:function(){return 0;}});
try{if(navigator.userAgentData){Object.defineProperty(navigator,"userAgentData",{configurable:true,get:function(){return {brands:navigator.userAgentData.brands||[],mobile:false,platform:"Windows",getHighEntropyValues:function(){return Promise.resolve({mobile:false,platform:"Windows",architecture:"x86",bitness:"64"});}};}});}}catch(e){}
var setVp=function(){try{var h=document.head||document.documentElement;if(!h)return;var m=document.querySelector('meta[name="viewport"]');if(!m){m=document.createElement("meta");m.name="viewport";h.appendChild(m);}if(m.getAttribute("content")!=="width=980")m.setAttribute("content","width=980");}catch(e){}};
setVp();document.addEventListener("DOMContentLoaded",setVp,{once:true});
}catch(e){}})()
"""

private data class Palette(
    val bg: Int,
    val surface: Int,
    val pill: Int,
    val card: Int,
    val text: Int,
    val sub: Int,
    val accent: Int,
    val stroke: Int,
    val divider: Int,
    val chipActive: Int,
    val chipIdle: Int
)

@TargetApi(33)
private object Api33 {
    fun create(action: () -> Unit): Any = OnBackInvokedCallback { action() }
    fun register(a: Activity, cb: Any) {
        a.onBackInvokedDispatcher.registerOnBackInvokedCallback(
            OnBackInvokedDispatcher.PRIORITY_DEFAULT,
            cb as OnBackInvokedCallback
        )
    }
    fun unregister(a: Activity, cb: Any) {
        a.onBackInvokedDispatcher.unregisterOnBackInvokedCallback(
            cb as OnBackInvokedCallback
        )
    }
}

private class BackgroundWebView(ctx: Context) : WebView(ctx) {
    var keepAlive = true
    override fun onWindowVisibilityChanged(visibility: Int) {
        if (keepAlive && visibility != View.VISIBLE) {
            super.onWindowVisibilityChanged(View.VISIBLE)
        } else {
            super.onWindowVisibilityChanged(visibility)
        }
    }
}

class Tab(var url: String) {
    var title = if (url.isBlank()) "Beranda" else url
    var web: WebView? = null
    var script: ScriptHandler? = null
    var desktopScript: ScriptHandler? = null
    var state: Bundle? = null
    var playing = false
    var desktop = false
    var used = 0L
    var lockDomain: String? = null
    fun isHome(): Boolean = url.isBlank()
}

class MainActivity : Activity() {
    private val tabs = mutableListOf<Tab>()
    private lateinit var active: Tab

    private lateinit var rootLayout: LinearLayout
    private lateinit var topChrome: LinearLayout
    private lateinit var bottomChrome: LinearLayout

    private lateinit var tabletTabBar: LinearLayout
    private lateinit var tabStripScroll: HorizontalScrollView
    private lateinit var tabStrip: LinearLayout
    private lateinit var tabletNewTabBtn: ImageView

    private lateinit var addressBar: LinearLayout
    private lateinit var topBackBtn: ImageView
    private lateinit var topFwdBtn: ImageView
    private lateinit var topHomeBtn: ImageView
    private lateinit var addressPill: LinearLayout
    private lateinit var securityBadge: TextView
    private lateinit var address: EditText
    private lateinit var addressActionBtn: ImageView
    private lateinit var phoneNewTabBtn: ImageView
    private lateinit var topTabWrap: FrameLayout
    private lateinit var topTabBtn: TextView
    private lateinit var topMenuBtn: ImageView

    private lateinit var findBar: LinearLayout
    private lateinit var findInput: EditText
    private lateinit var findCount: TextView
    private lateinit var findPrevBtn: TextView
    private lateinit var findNextBtn: TextView
    private lateinit var findCloseBtn: ImageView

    private lateinit var progress: ProgressBar
    private lateinit var topDivider: View
    private lateinit var holder: FrameLayout

    private lateinit var bottomDivider: View
    private lateinit var bottomBar: LinearLayout
    private lateinit var botBackBtn: ImageView
    private lateinit var botFwdBtn: ImageView
    private lateinit var botHomeBtn: ImageView
    private lateinit var botTabBtn: TextView
    private lateinit var botMenuBtn: ImageView

    private var webGlobalsReady = false
    private var fullView: View? = null
    private var fullCallback: WebChromeClient.CustomViewCallback? = null
    private var fullTab: Tab? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var fileTab: Tab? = null
    private var downloadDialogOpen = false
    private var adblock = true
    private var bgPlay = true
    private var lowData = false
    private var maxAlive = 2
    private var backCallback: Any? = null
    private var backRegistered = false

    private var mediaTab: Tab? = null
    private var mediaActive = false
    private var mediaPolling = false
    private var userPaused = false
    private var seekLockUntil = 0L
    private var transitionLockUntil = 0L
    private var emptyPollCount = 0

    private val mediaHandler = Handler(Looper.getMainLooper())
    private val mediaPollTask = object : Runnable {
        override fun run() {
            if (!mediaPolling || !bgPlay || isDestroyed) return
            if (active.isHome() && !mediaActive && tabs.none { it.web != null && it.playing }) {
                mediaPolling = false
                return
            }
            pollMediaState()
            val delay = if (mediaActive) MEDIA_POLL_ACTIVE_MS else MEDIA_POLL_IDLE_MS
            mediaHandler.postDelayed(this, delay)
        }
    }

    private val pendingDownloads = mutableMapOf<Long, String>()
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != DownloadManager.ACTION_DOWNLOAD_COMPLETE) return
            val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
            val name = pendingDownloads.remove(id) ?: return
            val dm = getSystemService(DownloadManager::class.java) ?: return
            val query = DownloadManager.Query().setFilterById(id)
            dm.query(query)?.use { c ->
                if (!c.moveToFirst()) return
                val status = c.getInt(c.getColumnIndexOrThrow(DownloadManager.COLUMN_STATUS))
                when (status) {
                    DownloadManager.STATUS_SUCCESSFUL ->
                        Toast.makeText(this@MainActivity, "Unduhan berhasil: $name (Downloads)", Toast.LENGTH_LONG).show()
                    DownloadManager.STATUS_FAILED ->
                        Toast.makeText(this@MainActivity, "Unduhan gagal: $name", Toast.LENGTH_LONG).show()
                }
            }
        }
    }

    private val defaultUa by lazy { WebSettings.getDefaultUserAgent(this) }
    private val desktopUa by lazy {
        val chrome = Regex("Chrome/[0-9.]+").find(defaultUa)?.value ?: "Chrome/130.0.0.0"
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
    }
    private val blocked by lazy {
        assets.open("blocklist.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
        }
    }
    private val cleaner by lazy { assets.open("adclean.js").bufferedReader().use { it.readText() } }
    private val prefs by lazy { getSharedPreferences("app", MODE_PRIVATE) }

    private fun isNightMode(): Boolean {
        val mask = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
        return mask == Configuration.UI_MODE_NIGHT_YES
    }

    private fun palette(): Palette = if (isNightMode()) {
        Palette(
            bg = Color.rgb(0x12, 0x15, 0x19),
            surface = Color.rgb(0x1A, 0x1E, 0x24),
            pill = Color.rgb(0x27, 0x2C, 0x35),
            card = Color.rgb(0x1E, 0x23, 0x2A),
            text = Color.rgb(0xEE, 0xF2, 0xF6),
            sub = Color.rgb(0x96, 0xA0, 0xAE),
            accent = Color.rgb(0x3B, 0x82, 0xF6),
            stroke = Color.argb(0x2E, 0xFF, 0xFF, 0xFF),
            divider = Color.argb(0x24, 0xFF, 0xFF, 0xFF),
            chipActive = Color.rgb(0x26, 0x33, 0x45),
            chipIdle = Color.rgb(0x1F, 0x24, 0x2B)
        )
    } else {
        Palette(
            bg = Color.rgb(0xF6, 0xF8, 0xFA),
            surface = Color.WHITE,
            pill = Color.rgb(0xEE, 0xF1, 0xF5),
            card = Color.WHITE,
            text = Color.rgb(0x18, 0x1D, 0x24),
            sub = Color.rgb(0x5F, 0x6B, 0x7A),
            accent = Color.rgb(0x1E, 0x5A, 0x8A),
            stroke = Color.argb(0x1E, 0x00, 0x00, 0x00),
            divider = Color.argb(0x1C, 0x00, 0x00, 0x00),
            chipActive = Color.rgb(0xE3, 0xEE, 0xFA),
            chipIdle = Color.rgb(0xEF, 0xF2, 0xF5)
        )
    }

    private fun applyBorderlessRipple(v: View) {
        val out = TypedValue()
        if (theme.resolveAttribute(android.R.attr.selectableItemBackgroundBorderless, out, true)) {
            v.setBackgroundResource(out.resourceId)
        }
    }

    private fun makeVectorBtn(resId: Int, widthDp: Int = 44, heightDp: Int = 44, padDp: Int = 10, onClick: () -> Unit): ImageView {
        return ImageView(this).apply {
            setImageResource(resId)
            scaleType = ImageView.ScaleType.CENTER_INSIDE
            setPadding(dp(padDp), dp(padDp), dp(padDp), dp(padDp))
            layoutParams = LinearLayout.LayoutParams(dp(widthDp), dp(heightDp))
            applyBorderlessRipple(this)
            setOnClickListener { onClick() }
        }
    }

    private fun makeTextBtn(symbol: String, sizeSp: Float = 14f, widthDp: Int = 38, onClick: () -> Unit): TextView {
        return TextView(this).apply {
            text = symbol
            textSize = sizeSp
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(widthDp), dp(40))
            applyBorderlessRipple(this)
            setOnClickListener { onClick() }
        }
    }

    private fun ensureWebViewGlobals() {
        if (webGlobalsReady) return
        webGlobalsReady = true
        try {
            CookieManager.getInstance().setAcceptCookie(true)
            ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() {
                override fun shouldInterceptRequest(request: WebResourceRequest) = filter(request)
            })
        } catch (_: Exception) {}
    }

    private fun shortcutColor(label: String, url: String): Int {
        val u = url.lowercase()
        return when {
            u.contains("youtube.com") -> Color.rgb(0xD9, 0x30, 0x25)
            u.contains("google.com") -> Color.rgb(0x1A, 0x73, 0xE8)
            u.contains("wikipedia.org") -> Color.rgb(0x54, 0x6E, 0x7A)
            u.contains("github.com") -> Color.rgb(0x2B, 0x31, 0x37)
            else -> {
                val colors = intArrayOf(
                    Color.rgb(0x1E, 0x5A, 0x8A),
                    Color.rgb(0x0D, 0x94, 0x88),
                    Color.rgb(0x7C, 0x3A, 0xED),
                    Color.rgb(0xD9, 0x77, 0x06),
                    Color.rgb(0x05, 0x96, 0x69),
                    Color.rgb(0xE1, 0x1D, 0x48)
                )
                colors[(label.hashCode() and 0x7fffffff) % colors.size]
            }
        }
    }

    private fun loadShortcuts(): MutableList<Pair<String, String>> {
        val raw = prefs.getString("shortcuts", null)
        if (raw == null) {
            return mutableListOf(
                "YouTube" to "https://m.youtube.com/",
                "Google" to "https://www.google.com/",
                "Wikipedia" to "https://id.wikipedia.org/",
                "GitHub" to "https://github.com/"
            )
        }
        val list = mutableListOf<Pair<String, String>>()
        try {
            val arr = JSONArray(raw)
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                val name = obj.optString("name").trim()
                if (name.isEmpty()) continue
                val url = safeHttpUrl(obj.optString("url")) ?: continue
                list.add(name.take(24) to url)
            }
        } catch (_: Exception) {}
        return list.take(MAX_SHORTCUTS).toMutableList()
    }

    private fun saveShortcuts(list: List<Pair<String, String>>) {
        val arr = JSONArray()
        list.take(MAX_SHORTCUTS).forEach { (name, url) ->
            arr.put(JSONObject().put("name", name).put("url", url))
        }
        prefs.edit().putString("shortcuts", arr.toString()).apply()
    }

    private fun pinActiveToHome() {
        val safe = safeHttpUrl(active.url) ?: return
        val list = loadShortcuts()
        if (list.any { it.second.equals(safe, ignoreCase = true) }) {
            Toast.makeText(this, "Sudah ada di Beranda", Toast.LENGTH_SHORT).show()
            return
        }
        if (list.size >= MAX_SHORTCUTS) {
            Toast.makeText(this, "Maksimal $MAX_SHORTCUTS pintasan (tekan lama di Beranda untuk hapus)", Toast.LENGTH_LONG).show()
            return
        }
        val host = try { Uri.parse(safe).host?.removePrefix("www.")?.removePrefix("m.") ?: safe } catch (_: Exception) { safe }
        val label = active.title.trim().takeIf { it.isNotBlank() && it != safe }?.take(18) ?: host.take(18)
        list.add(label to safe)
        saveShortcuts(list)
        Toast.makeText(this, "Disematkan ke Beranda: $label", Toast.LENGTH_SHORT).show()
    }

    private fun showAddShortcutDialog() {
        val list = loadShortcuts()
        if (list.size >= MAX_SHORTCUTS) {
            Toast.makeText(this, "Maksimal $MAX_SHORTCUTS pintasan", Toast.LENGTH_SHORT).show()
            return
        }
        val wrap = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(12), dp(20), dp(4))
        }
        val nameInput = EditText(this).apply {
            hint = "Nama (mis. Berita)"
            setSingleLine()
        }
        val urlInput = EditText(this).apply {
            hint = "Alamat (mis. kompas.com)"
            setSingleLine()
            inputType = InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT
        }
        wrap.addView(nameInput)
        wrap.addView(urlInput)
        AlertDialog.Builder(this)
            .setTitle("Tambah pintasan Beranda")
            .setView(wrap)
            .setPositiveButton("Simpan") { _, _ ->
                val rawUrl = urlInput.text.toString().trim()
                val full = if (rawUrl.startsWith("http://", true) || rawUrl.startsWith("https://", true)) rawUrl else "https://$rawUrl"
                val safe = safeHttpUrl(full)
                if (safe == null) {
                    Toast.makeText(this, "Alamat tidak valid", Toast.LENGTH_SHORT).show()
                    return@setPositiveButton
                }
                val host = try { Uri.parse(safe).host?.removePrefix("www.")?.removePrefix("m.") ?: safe } catch (_: Exception) { safe }
                val label = nameInput.text.toString().trim().ifEmpty { host }.take(18)
                val cur = loadShortcuts()
                cur.add(label to safe)
                saveShortcuts(cur)
                if (active.isHome()) {
                    holder.removeAllViews()
                    holder.addView(buildHomeView())
                }
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun buildHomeView(): View {
        val p = palette()
        val tablet = isTablet()
        val outer = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // Di HP: posisikan konten ke zona ibu jari (bawah); di Tablet: seimbang di tengah
            gravity = if (tablet) Gravity.CENTER_HORIZONTAL else (Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL)
            setBackgroundColor(p.bg)
            setPadding(dp(18), dp(if (tablet) 52 else 28), dp(18), dp(if (tablet) 32 else 22))
        }
        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            val maxW = if (tablet) dp(640) else ViewGroup.LayoutParams.MATCH_PARENT
            layoutParams = LinearLayout.LayoutParams(maxW, ViewGroup.LayoutParams.WRAP_CONTENT)
        }
        val title = TextView(this).apply {
            text = "Browseran"
            textSize = if (tablet) 32f else 28f
            setTextColor(p.text)
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val statusText = buildString {
            append(if (adblock) "Adblock aktif" else "Adblock nonaktif")
            if (lowData) append(" · Mode sinyal lemah")
        }
        val subtitle = TextView(this).apply {
            text = statusText
            textSize = 12f
            setTextColor(p.sub)
            gravity = Gravity.CENTER
            setPadding(0, dp(4), 0, dp(20))
        }
        val searchPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = GradientDrawable().apply {
                cornerRadius = dp(24).toFloat()
                setColor(p.card)
                setStroke(1, p.stroke)
            }
            setPadding(dp(16), dp(12), dp(16), dp(12))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            ).apply { setMargins(dp(4), 0, dp(4), dp(20)) }
            setOnClickListener {
                address.requestFocus()
                getSystemService(InputMethodManager::class.java)?.showSoftInput(address, InputMethodManager.SHOW_IMPLICIT)
            }
        }
        searchPill.addView(TextView(this).apply {
            text = "🔍  Cari di Google atau ketik alamat…"
            textSize = 14f
            setTextColor(p.sub)
        })

        content.addView(title)
        content.addView(subtitle)
        if (tablet) content.addView(searchPill) // Di HP pil alamat sudah tepat di bawah ibu jari!

        val shortcuts = loadShortcuts()
        if (shortcuts.isEmpty()) {
            val resetBtn = Button(this).apply {
                text = "Pulihkan pintasan bawaan"
                isAllCaps = false
                setOnClickListener {
                    prefs.edit().remove("shortcuts").apply()
                    if (active.isHome()) {
                        holder.removeAllViews()
                        holder.addView(buildHomeView())
                    }
                }
            }
            content.addView(resetBtn)
        } else {
            val cols = if (tablet) 4 else 2
            val grid = GridLayout(this).apply {
                columnCount = cols
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT
                )
            }
            for ((index, pair) in shortcuts.withIndex()) {
                val (label, url) = pair
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(p.card)
                        setStroke(1, p.stroke)
                    }
                    setPadding(dp(12), dp(16), dp(12), dp(14))
                    setOnClickListener { navigateActive(url) }
                    setOnLongClickListener {
                        AlertDialog.Builder(this@MainActivity)
                            .setTitle("Hapus pintasan?")
                            .setMessage("Hapus \"$label\" dari Beranda?")
                            .setPositiveButton("Hapus") { _, _ ->
                                val cur = loadShortcuts()
                                if (index in cur.indices) {
                                    cur.removeAt(index)
                                    saveShortcuts(cur)
                                    if (active.isHome()) {
                                        holder.removeAllViews()
                                        holder.addView(buildHomeView())
                                    }
                                }
                            }
                            .setNegativeButton("Batal", null)
                            .show()
                        true
                    }
                }
                val icon = TextView(this).apply {
                    text = label.take(1).uppercase()
                    textSize = 19f
                    setTypeface(typeface, Typeface.BOLD)
                    setTextColor(Color.WHITE)
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        shape = GradientDrawable.OVAL
                        setColor(shortcutColor(label, url))
                    }
                    layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                }
                val name = TextView(this).apply {
                    text = label
                    textSize = 13f
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    setTextColor(p.text)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(8), 0, 0)
                }
                card.addView(icon)
                card.addView(name)
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(6), dp(6), dp(6), dp(6))
                }
                grid.addView(card, lp)
            }
            if (shortcuts.size < MAX_SHORTCUTS) {
                val addCard = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    gravity = Gravity.CENTER
                    background = GradientDrawable().apply {
                        cornerRadius = dp(14).toFloat()
                        setColor(p.pill)
                        setStroke(1, p.stroke)
                    }
                    setPadding(dp(12), dp(16), dp(12), dp(14))
                    setOnClickListener { showAddShortcutDialog() }
                }
                addCard.addView(ImageView(this).apply {
                    setImageResource(R.drawable.ic_add)
                    setColorFilter(p.sub)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setPadding(dp(8), dp(8), dp(8), dp(8))
                    layoutParams = LinearLayout.LayoutParams(dp(44), dp(44))
                })
                addCard.addView(TextView(this).apply {
                    text = "Tambah"
                    textSize = 13f
                    setTextColor(p.sub)
                    gravity = Gravity.CENTER
                    setPadding(0, dp(8), 0, 0)
                })
                val lp = GridLayout.LayoutParams().apply {
                    width = 0
                    columnSpec = GridLayout.spec(GridLayout.UNDEFINED, 1f)
                    setMargins(dp(6), dp(6), dp(6), dp(6))
                }
                grid.addView(addCard, lp)
            }
            content.addView(grid)
            content.addView(TextView(this).apply {
                text = "Tekan lama pintasan untuk menghapus"
                textSize = 11f
                setTextColor(p.sub)
                gravity = Gravity.CENTER
                setPadding(0, dp(14), 0, 0)
            })
        }
        outer.addView(content)
        return ScrollView(this).apply {
            isFillViewport = true
            setBackgroundColor(p.bg)
            addView(outer)
        }
    }

    private fun safeHttpUrl(raw: String?): String? {
        val s = raw?.trim() ?: return null
        if (s.isEmpty() || s.contains('\n') || s.contains('\r')) return null
        val uri = try { Uri.parse(s) } catch (_: Exception) { return null }
        val scheme = uri.scheme?.lowercase()
        if (scheme != "http" && scheme != "https") return null
        if (uri.host.isNullOrBlank()) return null
        return s
    }

    override fun onCreate(saved: Bundle?) {
        super.onCreate(saved)
        val mem = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        maxAlive = when {
            mem.totalMem < 3_500_000_000L -> 1 // HP RAM 2-3 GB: maksimal 1 WebView hidup
            mem.totalMem < 5_500_000_000L -> 2 // HP RAM 4 GB
            else -> 3
        }
        adblock = prefs.getBoolean("adblock", true)
        bgPlay = prefs.getBoolean("bg_play", true)
        lowData = prefs.getBoolean("low_data", false)

        // Deretan tab horizontal (khusus Tablet) + tombol '+' vektor
        tabStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(6), dp(4), dp(4), dp(2))
        }
        tabStripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabStrip)
        }
        tabletNewTabBtn = makeVectorBtn(R.drawable.ic_add, 40, 40, 9) { newTab("") }
        tabletTabBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            addView(tabStripScroll, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(tabletNewTabBtn)
        }

        // Toolbar Alamat (otomatis pindah ke ATAS di Tablet, ke BAWAH / zona ibu jari di HP)
        topBackBtn = makeVectorBtn(R.drawable.ic_back, 40, 40, 9) { active.web?.goBack() }
        topFwdBtn = makeVectorBtn(R.drawable.ic_forward, 40, 40, 9) { active.web?.goForward() }
        topHomeBtn = makeVectorBtn(R.drawable.ic_home, 40, 40, 9) { goHome() }

        securityBadge = TextView(this).apply {
            text = "🔍"
            textSize = 13f
            gravity = Gravity.CENTER
            setPadding(dp(12), 0, dp(6), 0)
        }
        address = EditText(this).apply {
            setSingleLine()
            background = null
            hint = "Cari atau ketik alamat"
            textSize = 14.5f
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setSelectAllOnFocus(true)
            setPadding(dp(2), dp(8), dp(2), dp(8))
            imeOptions = EditorInfo.IME_ACTION_GO
            inputType = InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT
            setOnEditorActionListener { _, _, _ -> go(text.toString()); true }
            setOnFocusChangeListener { _, hasFocus ->
                if (!hasFocus) syncAddress()
                updateAddressAction()
            }
        }
        addressActionBtn = makeVectorBtn(R.drawable.ic_refresh, 38, 38, 9) {
            if (address.hasFocus()) {
                address.setText("")
            } else if (!active.isHome()) {
                active.web?.reload()
            }
        }
        addressPill = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                setMargins(dp(4), dp(4), dp(4), dp(4))
            }
            addView(securityBadge)
            addView(address, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(addressActionBtn)
        }

        phoneNewTabBtn = makeVectorBtn(R.drawable.ic_add, 44, 44, 10) { newTab("") }
        topTabBtn = TextView(this).apply {
            text = "1"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        topTabWrap = FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
            applyBorderlessRipple(this)
            setOnClickListener { showTabs() }
            addView(topTabBtn, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }
        topMenuBtn = makeVectorBtn(R.drawable.ic_more, 40, 40, 9) { showMenu() }

        addressBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(8), dp(4), dp(6), dp(2))
            addView(topBackBtn)
            addView(topFwdBtn)
            addView(topHomeBtn)
            addView(addressPill)
            addView(phoneNewTabBtn)
            addView(topTabWrap)
            addView(topMenuBtn)
        }

        // Bilah Cari di Halaman
        findInput = EditText(this).apply {
            setSingleLine()
            background = null
            hint = "Cari di halaman…"
            textSize = 14f
            setPadding(dp(12), dp(8), dp(8), dp(8))
            imeOptions = EditorInfo.IME_ACTION_SEARCH
            addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
                override fun afterTextChanged(s: Editable?) {
                    val q = s?.toString().orEmpty()
                    if (q.isEmpty()) {
                        active.web?.clearMatches()
                        findCount.text = ""
                    } else {
                        active.web?.findAllAsync(q)
                    }
                }
            })
            setOnEditorActionListener { _, _, _ -> active.web?.findNext(true); true }
        }
        findCount = TextView(this).apply {
            textSize = 12f
            setPadding(dp(4), 0, dp(4), 0)
        }
        findPrevBtn = makeTextBtn("▲", 14f, 38) { active.web?.findNext(false) }
        findNextBtn = makeTextBtn("▼", 14f, 38) { active.web?.findNext(true) }
        findCloseBtn = makeVectorBtn(R.drawable.ic_close, 40, 40, 10) { closeFindBar() }
        findBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            visibility = View.GONE
            setPadding(dp(8), dp(2), dp(6), dp(2))
            addView(findInput, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(findCount)
            addView(findPrevBtn)
            addView(findNextBtn)
            addView(findCloseBtn)
        }

        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        topDivider = View(this)
        holder = FrameLayout(this)

        // Bilah Navigasi Bawah (khusus HP — ikon vektor tajam 50dp, 100% zona ibu jari)
        bottomDivider = View(this)
        botBackBtn = makeVectorBtn(R.drawable.ic_back, 48, 50, 12) { active.web?.goBack() }
        botFwdBtn = makeVectorBtn(R.drawable.ic_forward, 48, 50, 12) { active.web?.goForward() }
        botHomeBtn = makeVectorBtn(R.drawable.ic_home, 48, 50, 12) { goHome() }
        botTabBtn = TextView(this).apply {
            text = "1"
            textSize = 12.5f
            setTypeface(typeface, Typeface.BOLD)
            gravity = Gravity.CENTER
        }
        val botTabWrap = FrameLayout(this).apply {
            applyBorderlessRipple(this)
            setOnClickListener { showTabs() }
            addView(botTabBtn, FrameLayout.LayoutParams(dp(24), dp(24), Gravity.CENTER))
        }
        botMenuBtn = makeVectorBtn(R.drawable.ic_more, 48, 50, 12) { showMenu() }
        bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(-1, dp(50))
            fun addSlot(v: View) = addView(v, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f))
            addSlot(botBackBtn)
            addSlot(botFwdBtn)
            addSlot(botHomeBtn)
            addSlot(botTabWrap)
            addSlot(botMenuBtn)
        }

        topChrome = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        bottomChrome = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        rootLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(topChrome, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
            addView(bottomChrome, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        setContentView(rootLayout)

        val dlFilter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(downloadReceiver, dlFilter, Context.RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(downloadReceiver, dlFilter)
        }

        restoreTabs()
        if (saved == null) {
            safeHttpUrl(intent?.dataString)?.let { url ->
                if (tabs.size >= MAX_TABS) tabs.removeAt(0)
                tabs.add(Tab(url))
            }
        }
        if (tabs.isEmpty()) tabs.add(Tab(""))
        active = tabs.last()
        updateLayoutMode()
        applyThemeColors()
        show(active)

        MediaPlaybackService.onCommand = { cmd, seekMs -> handleMediaCommand(cmd, seekMs) }
        if (bgPlay) startMediaPolling()
        if (!prefs.getBoolean("onboarding_done", false)) {
            window.decorView.post { if (!isFinishing && !isDestroyed) showOnboardingDialog() }
        }
        scheduleCacheMaintenance()
    }

    private fun detach(v: View) {
        (v.parent as? ViewGroup)?.removeView(v)
    }

    private fun updateLayoutMode() {
        val tablet = isTablet()
        val tabVis = if (tablet) View.VISIBLE else View.GONE
        val phoneVis = if (tablet) View.GONE else View.VISIBLE

        topBackBtn.visibility = tabVis
        topFwdBtn.visibility = tabVis
        topHomeBtn.visibility = tabVis
        topTabWrap.visibility = tabVis
        topMenuBtn.visibility = tabVis
        phoneNewTabBtn.visibility = phoneVis

        topChrome.removeAllViews()
        bottomChrome.removeAllViews()
        listOf(tabletTabBar, addressBar, findBar, progress, topDivider, bottomDivider, bottomBar).forEach { detach(it) }

        if (tablet) {
            // Mode Tablet: seluruh bilah rapi & profesional di ATAS (gaya desktop)
            topChrome.addView(tabletTabBar, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            topChrome.addView(addressBar, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            topChrome.addView(findBar, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            topChrome.addView(progress, LinearLayout.LayoutParams(-1, dp(2)))
            topChrome.addView(topDivider, LinearLayout.LayoutParams(-1, 1))
            bottomChrome.visibility = View.GONE
        } else {
            // Mode HP: layar atas 100% lega, seluruh kontrol di BAWAH (zona ibu jari)
            topChrome.addView(progress, LinearLayout.LayoutParams(-1, dp(2)))
            bottomChrome.visibility = View.VISIBLE
            bottomChrome.addView(bottomDivider, LinearLayout.LayoutParams(-1, 1))
            bottomChrome.addView(findBar, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            bottomChrome.addView(addressBar, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            bottomChrome.addView(bottomBar)
        }
    }

    private fun applyThemeColors() {
        val p = palette()
        val night = isNightMode()

        @Suppress("DEPRECATION")
        run {
            window.statusBarColor = if (isTablet()) p.surface else p.bg
            window.navigationBarColor = p.surface
        }
        if (Build.VERSION.SDK_INT >= 30) {
            val flags = if (night) 0 else (
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
                )
            window.insetsController?.setSystemBarsAppearance(
                flags,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            @Suppress("DEPRECATION")
            val vis = window.decorView.systemUiVisibility
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = if (night) {
                vis and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
            } else {
                vis or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
            }
        }

        rootLayout.setBackgroundColor(p.bg)
        topChrome.setBackgroundColor(if (isTablet()) p.surface else p.bg)
        bottomChrome.setBackgroundColor(p.surface)
        tabletTabBar.setBackgroundColor(p.surface)
        addressBar.setBackgroundColor(p.surface)
        findBar.setBackgroundColor(p.surface)
        bottomBar.setBackgroundColor(p.surface)
        topDivider.setBackgroundColor(p.divider)
        bottomDivider.setBackgroundColor(p.divider)

        addressPill.background = GradientDrawable().apply {
            cornerRadius = dp(21).toFloat()
            setColor(p.pill)
            setStroke(1, p.stroke)
        }
        address.setTextColor(p.text)
        address.setHintTextColor(p.sub)
        findInput.setTextColor(p.text)
        findInput.setHintTextColor(p.sub)
        findCount.setTextColor(p.sub)
        findPrevBtn.setTextColor(p.text)
        findNextBtn.setTextColor(p.text)

        listOf(
            tabletNewTabBtn, topBackBtn, topFwdBtn, topHomeBtn, addressActionBtn,
            phoneNewTabBtn, topMenuBtn, findCloseBtn,
            botBackBtn, botFwdBtn, botHomeBtn, botMenuBtn
        ).forEach { it.setColorFilter(p.text) }

        fun styleBadge(tv: TextView) {
            tv.background = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setStroke(dp(2), p.text)
                setColor(Color.TRANSPARENT)
            }
            tv.setTextColor(p.text)
        }
        styleBadge(botTabBtn)
        styleBadge(topTabBtn)
    }

    private fun updateAddressAction() {
        val showBtn = address.hasFocus() || !active.isHome()
        addressActionBtn.visibility = if (showBtn) View.VISIBLE else View.GONE
        addressActionBtn.setImageResource(if (address.hasFocus()) R.drawable.ic_close else R.drawable.ic_refresh)
    }

    private fun updateNavButtons() {
        val canBack = !active.isHome() && active.web?.canGoBack() == true
        val canFwd = !active.isHome() && active.web?.canGoForward() == true
        fun applyState(btn: ImageView, enabled: Boolean) {
            btn.isEnabled = enabled
            btn.alpha = if (enabled) 1.0f else 0.30f
        }
        applyState(topBackBtn, canBack)
        applyState(botBackBtn, canBack)
        applyState(topFwdBtn, canFwd)
        applyState(botFwdBtn, canFwd)

        securityBadge.text = when {
            active.isHome() -> "🔍"
            active.lockDomain != null -> "🛡️"
            active.desktop -> "🖥️"
            active.url.startsWith("https://", ignoreCase = true) -> "🔒"
            else -> "🌐"
        }
        updateAddressAction()
    }

    private fun goHome() {
        if (active.isHome()) return
        closeFindBar()
        active.state = null
        active.lockDomain = null
        active.desktop = false
        destroy(active)
        active.url = ""
        active.title = "Beranda"
        show(active)
    }

    private fun isWeakNetwork(): Boolean {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return false
        val net = cm.activeNetwork ?: return true
        val caps = cm.getNetworkCapabilities(net) ?: return true
        if (!caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) return true
        val down = caps.linkDownstreamBandwidthKbps
        return down in 1..500
    }

    private fun applyNetworkMode(w: WebView?) {
        w ?: return
        val weak = lowData || isWeakNetwork()
        w.settings.cacheMode = if (weak) WebSettings.LOAD_CACHE_ELSE_NETWORK else WebSettings.LOAD_DEFAULT
        w.settings.blockNetworkImage = lowData
    }

    private fun cacheDirs(): List<File> {
        val data = applicationInfo.dataDir
        return listOf(
            cacheDir,
            File(data, "app_webview/Default/Cache"),
            File(data, "app_webview/Default/Code Cache"),
            File(data, "app_webview/Default/GPUCache"),
            File(data, "app_webview/Default/DawnCache"),
            File(data, "app_webview/Cache")
        ).distinctBy { it.absolutePath }
    }

    private fun dirSize(dir: File): Long {
        if (!dir.exists()) return 0L
        var sum = 0L
        dir.listFiles()?.forEach { f ->
            sum += if (f.isDirectory) dirSize(f) else f.length()
        }
        return sum
    }

    private fun measureCacheBytes(): Long = cacheDirs().sumOf { dirSize(it) }

    private fun deleteOldFiles(dir: File, cutoff: Long): Long {
        if (!dir.exists()) return 0L
        var freed = 0L
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) {
                freed += deleteOldFiles(f, cutoff)
                if (f.list().isNullOrEmpty()) f.delete()
            } else if (f.lastModified() in 1 until cutoff) {
                val len = f.length()
                if (f.delete()) freed += len
            }
        }
        return freed
    }

    private fun deleteDirContents(dir: File) {
        if (!dir.exists()) return
        dir.listFiles()?.forEach { f ->
            if (f.isDirectory) {
                deleteDirContents(f)
                f.delete()
            } else {
                f.delete()
            }
        }
    }

    private fun scheduleCacheMaintenance() {
        val now = System.currentTimeMillis()
        val last = prefs.getLong("last_cache_sweep", 0L)
        if (now - last < CACHE_SWEEP_INTERVAL_MS) return
        prefs.edit().putLong("last_cache_sweep", now).apply()
        Thread {
            val cutoff = now - CACHE_MAX_AGE_MS
            cacheDirs().forEach { deleteOldFiles(it, cutoff) }
            val remaining = measureCacheBytes()
            if (remaining > CACHE_WARN_BYTES) {
                val mb = (remaining / (1024.0 * 1024.0)).toInt()
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    AlertDialog.Builder(this)
                        .setTitle("Cache sudah besar ($mb MB)")
                        .setMessage("File cache berumur > 3 hari sudah dibersihkan otomatis. Hapus sisa cache sekarang agar penyimpanan tetap lega?\n\nAkun login & daftar tab Anda tetap aman.")
                        .setPositiveButton("Hapus sekarang") { _, _ -> clearAllCache() }
                        .setNegativeButton("Nanti", null)
                        .show()
                }
            }
        }.start()
    }

    private fun clearAllCache() {
        tabs.forEach { it.web?.clearCache(true) }
        Thread {
            cacheDirs().forEach { deleteDirContents(it) }
            val leftMb = measureCacheBytes() / (1024.0 * 1024.0)
            runOnUiThread {
                if (!isFinishing && !isDestroyed) {
                    Toast.makeText(
                        this,
                        "Cache dibersihkan (sisa index %.1f MB)".format(leftMb),
                        Toast.LENGTH_LONG
                    ).show()
                }
            }
        }.start()
    }

    private fun setYouTubeQuality(w: WebView?, quality: String) {
        w ?: return
        val js = """
            (function(){
              var p=document.querySelector('.html5-video-player');
              if(p && p.setPlaybackQualityRange){
                try{p.setPlaybackQualityRange('$quality','$quality');}catch(e){}
              }
            })()
        """.trimIndent()
        w.evaluateJavascript(js, null)
    }

    private fun startMediaPolling() {
        if (!bgPlay || mediaPolling) return
        if (active.isHome() && !mediaActive && tabs.none { it.web != null && it.playing }) return
        mediaPolling = true
        mediaHandler.postDelayed(mediaPollTask, if (mediaActive) MEDIA_POLL_ACTIVE_MS else MEDIA_POLL_IDLE_MS)
    }

    private fun openFindBar() {
        if (active.isHome() || active.web == null) return
        findBar.visibility = View.VISIBLE
        findInput.requestFocus()
        getSystemService(InputMethodManager::class.java)?.showSoftInput(findInput, InputMethodManager.SHOW_IMPLICIT)
        updateBackCallback()
    }

    private fun closeFindBar() {
        if (findBar.visibility != View.VISIBLE) return
        findBar.visibility = View.GONE
        findInput.setText("")
        findCount.text = ""
        active.web?.clearMatches()
        getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(findInput.windowToken, 0)
        updateBackCallback()
    }

    private fun activateReaderMode() {
        val w = active.web ?: return
        val night = if (isNightMode()) "true" else "false"
        val js = """
            (function(){
              try{
                var dark=$night;
                var title=(document.querySelector('h1')&&document.querySelector('h1').innerText)||document.title||'Mode Baca';
                var root=document.querySelector('article')||document.querySelector('main');
                if(!root){
                  var best=null,bestScore=0;
                  var nodes=document.querySelectorAll('div,section');
                  for(var i=0;i<nodes.length;i++){
                    var ps=nodes[i].querySelectorAll(':scope > p');
                    var score=0;
                    for(var j=0;j<ps.length;j++){score+=(ps[j].innerText||'').trim().length;}
                    if(score>bestScore){bestScore=score;best=nodes[i];}
                  }
                  root=best||document.body;
                }
                var blocks=root.querySelectorAll('h1,h2,h3,p,blockquote,li,img');
                var wrap=document.createElement('div');
                wrap.style.cssText='max-width:720px;margin:0 auto;padding:18px 16px 48px;font-family:sans-serif;font-size:18px;line-height:1.68;word-wrap:break-word;';
                var note=document.createElement('div');
                note.textContent='Mode baca · Muat ulang untuk tampilan asli';
                note.style.cssText='font-size:12px;opacity:0.65;margin-bottom:14px;';
                wrap.appendChild(note);
                var h=document.createElement('h1');
                h.textContent=title.trim();
                h.style.cssText='font-size:24px;line-height:1.3;margin:0 0 16px;';
                wrap.appendChild(h);
                var added=0;
                for(var k=0;k<blocks.length;k++){
                  var el=blocks[k],tag=el.tagName.toLowerCase();
                  if(tag==='img'){
                    var src=el.currentSrc||el.src||'';
                    if(src && (src.indexOf('http://')===0||src.indexOf('https://')===0) && (el.naturalWidth||200)>=180){
                      var im=document.createElement('img');
                      im.src=src;
                      im.style.cssText='max-width:100%;height:auto;border-radius:8px;margin:12px 0;display:block;';
                      wrap.appendChild(im);
                      added++;
                    }
                    continue;
                  }
                  var txt=(el.innerText||'').trim();
                  if(txt.length<20 && tag==='p')continue;
                  if(!txt)continue;
                  var n=document.createElement(tag==='h1'?'h2':tag);
                  n.textContent=txt;
                  n.style.cssText=(tag[0]==='h'?'margin:18px 0 8px;font-size:20px;':'margin:0 0 12px;');
                  wrap.appendChild(n);
                  added++;
                }
                if(added===0)return;
                document.head.innerHTML='<meta name="viewport" content="width=device-width,initial-scale=1">';
                document.body.innerHTML='';
                document.body.style.cssText='margin:0;background:'+(dark?'#121519':'#fafbfc')+';color:'+(dark?'#e8ecf0':'#1b1f24')+';';
                document.body.appendChild(wrap);
                window.scrollTo(0,0);
              }catch(e){}
            })()
        """.trimIndent()
        w.evaluateJavascript(js, null)
    }

    private fun stopMediaPolling() {
        mediaPolling = false
        mediaHandler.removeCallbacks(mediaPollTask)
    }

    private fun syncBgPlayFlag(w: WebView?) {
        (w as? BackgroundWebView)?.keepAlive = bgPlay
        w?.evaluateJavascript("window.__brBgPlay=${if (bgPlay) "true" else "false"};", null)
    }

    private fun pollMediaState() {
        val now = SystemClock.elapsedRealtime()
        if (now < seekLockUntil) return
        val candidate = when {
            mediaTab?.web != null && (mediaTab?.playing == true || now < transitionLockUntil) -> mediaTab
            active.web != null -> active
            else -> tabs.firstOrNull { it.web != null && it.playing }
        }
        val w = candidate?.web
        if (candidate == null || w == null) {
            if (mediaActive && now >= transitionLockUntil) {
                mediaActive = false
                mediaTab = null
                emptyPollCount = 0
                MediaPlaybackService.stop(this)
            }
            return
        }
        val js = """
            (function(){
              var h=location.hostname,p=location.pathname;
              var isYt=/(^|\.)youtube(-nocookie)?\.com$/.test(h);
              var ytWatch=isYt && (p.indexOf('/watch')===0 || p.indexOf('/shorts')===0 || p.indexOf('/live')===0);
              var ytFeed=isYt && !ytWatch;
              var list=[].slice.call(document.querySelectorAll('video,audio'));
              var audible=list.find(function(x){return !x.paused && !x.ended && !x.muted && x.volume>0 && x.readyState>=2;});
              if(ytFeed && !audible) return JSON.stringify({has:false,hard:true});
              if(!list.length) return JSON.stringify({has:ytWatch,playing:false,pos:0,dur:-1,title:document.title||''});
              var m=audible || list.find(function(x){return !x.muted && x.volume>0 && isFinite(x.duration) && x.duration>0;}) || (ytWatch ? list[0] : null);
              if(!m) return JSON.stringify({has:false,hard:false});
              var pos=isFinite(m.currentTime)?Math.floor(m.currentTime*1000):0;
              var dur=(isFinite(m.duration)&&m.duration>0)?Math.floor(m.duration*1000):-1;
              return JSON.stringify({has:true,playing:Boolean(audible),pos:pos,dur:dur,title:document.title||''});
            })()
        """.trimIndent()
        w.evaluateJavascript(js) { raw ->
            if (!bgPlay || isDestroyed) return@evaluateJavascript
            if (raw.isNullOrBlank() || raw == "null") return@evaluateJavascript
            try {
                val unquoted = JSONTokener(raw).nextValue() as? String ?: return@evaluateJavascript
                val obj = JSONObject(unquoted)
                if (!obj.optBoolean("has", false)) {
                    val hard = obj.optBoolean("hard", false)
                    val inTransition = SystemClock.elapsedRealtime() < transitionLockUntil
                    if (!hard && inTransition) return@evaluateJavascript
                    emptyPollCount++
                    if (hard || emptyPollCount >= 3) {
                        candidate.playing = false
                        if (mediaActive && candidate === mediaTab) {
                            mediaActive = false
                            mediaTab = null
                            MediaPlaybackService.stop(this)
                        }
                        emptyPollCount = 0
                    }
                    return@evaluateJavascript
                }
                emptyPollCount = 0
                val playing = obj.optBoolean("playing", false)
                candidate.playing = playing
                if (playing) userPaused = false
                if (!playing && !mediaActive) return@evaluateJavascript
                mediaTab = candidate
                mediaActive = true
                val title = obj.optString("title").ifBlank { candidate.title.ifBlank { "Browseran" } }
                val host = try { Uri.parse(candidate.url).host ?: "Browseran" } catch (_: Exception) { "Browseran" }
                val pos = obj.optLong("pos", 0L).coerceAtLeast(0L)
                val dur = obj.optLong("dur", -1L)
                MediaPlaybackService.update(this, title, host, playing, pos, dur)
            } catch (_: Exception) {
                // Abaikan hasil JS sementara saat halaman berganti
            }
        }
    }

    private fun handleMediaCommand(cmd: String, seekMs: Long) {
        val w = mediaTab?.web ?: active.web ?: return
        when (cmd) {
            "play" -> {
                userPaused = false
                w.evaluateJavascript("var m=document.querySelector('video,audio');if(m){m.muted=false;if(m.volume===0)m.volume=1;m.play();}", null)
            }
            "pause" -> {
                userPaused = true
                w.evaluateJavascript("var m=document.querySelector('video,audio');if(m)m.pause();", null)
            }
            "prev" -> {
                userPaused = false
                emptyPollCount = 0
                transitionLockUntil = SystemClock.elapsedRealtime() + 6500L
                val js = """
                    (function(){
                      var m=document.querySelector('video,audio');
                      if(m && m.currentTime > 4){m.currentTime=0;m.muted=false;if(m.volume===0)m.volume=1;m.play();return;}
                      var b=document.querySelector('.ytp-prev-button,button[aria-label*="Previous" i],button[aria-label*="Sebelumnya" i]');
                      if(b && !b.disabled){b.click();return;}
                      if(history.length>1){history.back();}
                    })()
                """.trimIndent()
                w.evaluateJavascript(js, null)
            }
            "next" -> {
                userPaused = false
                emptyPollCount = 0
                transitionLockUntil = SystemClock.elapsedRealtime() + 6500L
                val js = """
                    (function(){
                      var b=document.querySelector('.ytp-next-button,a.ytp-next-button,button[aria-label*="Next video" i],button[aria-label*="Video berikutnya" i],button[aria-label*="Next" i],button[aria-label*="Berikutnya" i]');
                      if(b && !b.disabled){b.click();return;}
                      var cur=new URLSearchParams(location.search).get('v')||'';
                      var links=[].slice.call(document.querySelectorAll('a[href*="/watch?v="]'));
                      var nxt=links.find(function(a){return a.href && (!cur || a.href.indexOf('v='+cur)===-1);});
                      if(nxt){nxt.click();return;}
                      var m=document.querySelector('video,audio');
                      if(m && isFinite(m.duration) && m.duration>0){m.currentTime=m.duration;}
                    })()
                """.trimIndent()
                w.evaluateJavascript(js, null)
            }
            "seek_to" -> {
                seekLockUntil = SystemClock.elapsedRealtime() + 1800L
                val sec = (seekMs.coerceAtLeast(0L)) / 1000.0
                val wantPlay = if (!userPaused) "true" else "false"
                val js = """
                    (function(){
                      var list=[].slice.call(document.querySelectorAll('video,audio'));
                      var m=list.find(function(x){return !x.paused && !x.ended;}) || list.find(function(x){return isFinite(x.duration)&&x.duration>0;}) || list[0];
                      if(!m)return;
                      var resume=$wantPlay;
                      m.muted=false;
                      if(m.volume===0)m.volume=1;
                      var done=function(){
                        m.muted=false;
                        if(resume){var p=m.play();if(p&&p.catch)p.catch(function(){});}
                      };
                      m.addEventListener('seeked',done,{once:true});
                      m.currentTime=$sec;
                      if(resume){setTimeout(done,350);}
                    })()
                """.trimIndent()
                w.evaluateJavascript(js, null)
                mediaHandler.postDelayed({ if (bgPlay && !isDestroyed) pollMediaState() }, 1900L)
            }
            "stop" -> {
                userPaused = true
                emptyPollCount = 0
                transitionLockUntil = 0L
                w.evaluateJavascript("document.querySelectorAll('video,audio').forEach(function(m){m.pause();});", null)
                mediaTab?.playing = false
                mediaActive = false
                mediaTab = null
                MediaPlaybackService.stop(this)
            }
        }
    }

    private fun showOnboardingDialog() {
        val msg = """
            Agar Browseran berjalan maksimal di HP & Tablet:

            1. Izin Notifikasi (Android 13+)
               Wajib untuk kontrol & progress bar YouTube di layar terkunci serta status unduhan.

            2. Baterai → Tanpa pembatasan
               Wajib agar suara YouTube tidak berhenti saat layar mati (terutama di Xiaomi/HyperOS, Samsung, Oppo, Realme, Vivo).

            3. Tips:
               • Situs streaming banyak iklan: aktifkan ⋮ > Kunci domain.
               • Update aplikasi: buka ⋮ > Pengaturan & sistem > Cek update.
        """.trimIndent()

        AlertDialog.Builder(this)
            .setTitle("Selamat datang di Browseran")
            .setMessage(msg)
            .setPositiveButton("Mengerti") { _, _ ->
                prefs.edit().putBoolean("onboarding_done", true).apply()
            }
            .setNeutralButton("Izinkan Notifikasi") { _, _ ->
                prefs.edit().putBoolean("onboarding_done", true).apply()
                requestNotifPermission()
            }
            .setNegativeButton("Atur Baterai") { _, _ ->
                prefs.edit().putBoolean("onboarding_done", true).apply()
                openBatterySettings()
            }
            .show()
    }

    private fun requestNotifPermission() {
        if (Build.VERSION.SDK_INT >= 33) {
            if (checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF)
            } else {
                Toast.makeText(this, "Izin notifikasi sudah aktif", Toast.LENGTH_SHORT).show()
            }
        } else {
            Toast.makeText(this, "Izin notifikasi sudah aktif", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openBatterySettings() {
        try {
            val pm = getSystemService(PowerManager::class.java)
            if (pm != null && !pm.isIgnoringBatteryOptimizations(packageName)) {
                startActivity(
                    Intent(
                        Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS,
                        Uri.parse("package:$packageName")
                    )
                )
            } else {
                Toast.makeText(this, "Pengaturan baterai sudah tanpa pembatasan", Toast.LENGTH_SHORT).show()
            }
        } catch (_: Exception) {
            try {
                startActivity(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
            } catch (_: Exception) {
                Toast.makeText(this, "Buka Pengaturan > Aplikasi > Browseran > Baterai", Toast.LENGTH_LONG).show()
            }
        }
    }

    private fun restoreTabs() {
        val raw = prefs.getString("tabs", "").orEmpty()
        if (raw.isBlank()) return
        val restored = mutableListOf<String>()
        if (raw.trimStart().startsWith("[")) {
            try {
                val arr = JSONArray(raw)
                for (i in 0 until arr.length()) {
                    safeHttpUrl(arr.optString(i))?.let { restored.add(it) }
                }
            } catch (_: Exception) {
                // Abaikan format rusak
            }
        } else {
            raw.split("\n").forEach { line ->
                safeHttpUrl(line)?.let { restored.add(it) }
            }
        }
        restored.takeLast(MAX_TABS).forEach { tabs.add(Tab(it)) }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        safeHttpUrl(intent.dataString)?.let { newTab(it) }
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        updateLayoutMode()
        applyThemeColors()
        renderTabsUi()
        updateNavButtons()
        if (::active.isInitialized && active.isHome()) {
            holder.removeAllViews()
            holder.addView(buildHomeView())
        }
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::active.isInitialized || isDestroyed) return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_MODERATE) trim(forceLimit = 1)
    }

    private fun isSafePickerUri(uri: Uri?): Boolean {
        if (uri == null) return false
        val scheme = uri.scheme?.lowercase() ?: return false
        if (scheme != "content") return false
        return try {
            contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                val st = Os.fstat(pfd.fileDescriptor)
                st.st_uid != Process.myUid()
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    private fun cancelFileChooser() {
        fileCallback?.onReceiveValue(null)
        fileCallback = null
        fileTab = null
    }

    @Deprecated("Deprecated in Java")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        @Suppress("DEPRECATION")
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQ_FILE) {
            val cb = fileCallback
            fileCallback = null
            fileTab = null
            if (cb == null) return
            val rawUris: Array<Uri?> = if (resultCode == RESULT_OK && data?.clipData != null) {
                val clip = data.clipData!!
                Array(clip.itemCount) { i -> clip.getItemAt(i).uri }
            } else {
                WebChromeClient.FileChooserParams.parseResult(resultCode, data)
                    ?.map { it as Uri? }?.toTypedArray() ?: emptyArray()
            }
            val safe = rawUris.filterNotNull().filter { isSafePickerUri(it) }.toTypedArray()
            cb.onReceiveValue(if (safe.isNotEmpty()) safe else null)
        }
    }

    private fun isTablet(): Boolean = resources.configuration.smallestScreenWidthDp >= 600

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun syncAddress() {
        if (!::active.isInitialized || address.hasFocus()) return
        val current = if (active.isHome()) "" else (active.web?.url?.takeIf { it.isNotBlank() } ?: active.url)
        if (address.text.toString() != current) {
            address.setText(current)
        }
        updateNavButtons()
    }

    private fun renderTabsUi() {
        val countLabel = tabs.size.toString()
        botTabBtn.text = countLabel
        topTabBtn.text = countLabel
        if (!isTablet()) return

        val p = palette()
        tabStrip.removeAllViews()
        var activeChip: View? = null
        for (t in tabs) {
            val isCurrent = t === active
            val bg = GradientDrawable().apply {
                cornerRadius = dp(10).toFloat()
                setColor(if (isCurrent) p.chipActive else p.chipIdle)
                if (isCurrent) setStroke(1, p.accent)
            }
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = bg
                setPadding(dp(12), dp(4), dp(4), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(34)
                ).apply { setMargins(dp(3), dp(2), dp(3), dp(2)) }
            }
            val label = TextView(this).apply {
                val prefix = buildString {
                    if (t.lockDomain != null) append("🔒 ")
                    if (t.desktop) append("🖥️ ")
                    if (t.web == null && !isCurrent && !t.isHome()) append("💤 ")
                }
                text = prefix + t.title.ifBlank { if (t.isHome()) "Beranda" else t.url }
                textSize = 13f
                setTextColor(if (isCurrent) p.text else p.sub)
                maxWidth = dp(200)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                if (isCurrent) setTypeface(typeface, Typeface.BOLD)
                setOnClickListener { show(t) }
            }
            val close = ImageView(this).apply {
                setImageResource(R.drawable.ic_close)
                setColorFilter(p.sub)
                scaleType = ImageView.ScaleType.CENTER_INSIDE
                setPadding(dp(6), dp(6), dp(6), dp(6))
                layoutParams = LinearLayout.LayoutParams(dp(28), dp(28))
                applyBorderlessRipple(this)
                setOnClickListener { closeTab(t) }
            }
            chip.addView(label)
            chip.addView(close)
            tabStrip.addView(chip)
            if (isCurrent) activeChip = chip
        }
        activeChip?.let { chip ->
            tabStripScroll.post {
                val left = chip.left
                val right = chip.right
                val scrollX = tabStripScroll.scrollX
                val width = tabStripScroll.width
                if (left < scrollX) tabStripScroll.smoothScrollTo(left, 0)
                else if (right > scrollX + width) tabStripScroll.smoothScrollTo(right - width, 0)
            }
        }
    }

    private fun isBlockedHost(rawHost: String?): Boolean {
        if (!adblock) return false
        var host = rawHost?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() } ?: return false
        while (host.contains('.')) {
            if (host in blocked) return true
            host = host.substringAfter('.')
        }
        return false
    }

    private fun baseDomain(rawHost: String?): String? {
        val h = rawHost?.lowercase()?.trimEnd('.')?.takeIf { it.isNotEmpty() } ?: return null
        val parts = h.split('.')
        if (parts.size <= 2) return h
        val lastTwo = "${parts[parts.size - 2]}.${parts.last()}"
        val multiPart = setOf("co.id", "or.id", "ac.id", "go.id", "web.id", "co.uk", "org.uk", "com.au", "com.sg", "com.my")
        return if (lastTwo in multiPart && parts.size >= 3) {
            parts.takeLast(3).joinToString(".")
        } else {
            lastTwo
        }
    }

    private fun filter(r: WebResourceRequest): WebResourceResponse? {
        if (r.isForMainFrame) return null
        if (adblock && isBlockedHost(r.url.host)) {
            return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
        }
        if (lowData) {
            val path = r.url.path?.lowercase().orEmpty()
            if (path.endsWith(".woff2") || path.endsWith(".woff") || path.endsWith(".ttf") || path.endsWith(".otf") || path.endsWith(".eot")) {
                return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
            }
        }
        return null
    }

    private fun sanitizeFileName(raw: String): String {
        val cleaned = raw.replace(Regex("""[\\/:*?"<>|\r\n]+"""), "_").trim().trim('.')
        return cleaned.ifEmpty { "download.bin" }.take(120)
    }

    private fun confirmDownload(url: String, disposition: String?, mimeType: String?, referer: String?, userAgent: String?) {
        if (downloadDialogOpen || isFinishing || isDestroyed) return
        val name = sanitizeFileName(URLUtil.guessFileName(url, disposition, mimeType))
        val host = try { Uri.parse(url).host ?: url } catch (_: Exception) { url }
        downloadDialogOpen = true
        AlertDialog.Builder(this)
            .setTitle("Unduh file?")
            .setMessage("Simpan \"$name\" dari $host?")
            .setPositiveButton("Unduh") { _, _ -> startDownload(url, name, mimeType, referer, userAgent) }
            .setNegativeButton("Batal", null)
            .setOnDismissListener { downloadDialogOpen = false }
            .show()
    }

    private fun saveDataUrl(dataUrl: String) {
        val appContext = applicationContext
        Toast.makeText(this, "Menyimpan file…", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val comma = dataUrl.indexOf(',')
                if (comma <= 5) throw IllegalArgumentException("Format data tidak valid")
                val meta = dataUrl.substring(5, comma)
                val payload = dataUrl.substring(comma + 1)
                val mime = meta.substringBefore(';').ifBlank { "application/octet-stream" }
                val isBase64 = meta.endsWith(";base64", ignoreCase = true)
                val bytes = if (isBase64) Base64.decode(payload, Base64.DEFAULT) else Uri.decode(payload).toByteArray()
                val ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime) ?: "bin"
                val name = "download_${System.currentTimeMillis()}.$ext"
                val values = ContentValues().apply {
                    put(MediaStore.Downloads.DISPLAY_NAME, name)
                    put(MediaStore.Downloads.MIME_TYPE, mime)
                    put(MediaStore.Downloads.IS_PENDING, 1)
                }
                val resolver = appContext.contentResolver
                val target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                    ?: throw IllegalStateException("Gagal membuat file")
                try {
                    resolver.openOutputStream(target)?.use { it.write(bytes) }
                        ?: throw IllegalStateException("Gagal menulis file")
                    values.clear()
                    values.put(MediaStore.Downloads.IS_PENDING, 0)
                    resolver.update(target, values, null, null)
                } catch (e: Exception) {
                    resolver.delete(target, null, null)
                    throw e
                }
                runOnUiThread { Toast.makeText(appContext, "Tersimpan: $name", Toast.LENGTH_SHORT).show() }
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(appContext, "Gagal menyimpan file", Toast.LENGTH_SHORT).show() }
            }
        }.start()
    }

    private fun startDownload(url: String, name: String, mimeType: String?, referer: String?, userAgent: String?) {
        val ua = userAgent?.takeIf { it.isNotBlank() } ?: if (active.desktop) desktopUa else defaultUa
        val safeReferer = safeHttpUrl(referer)
        val cookie = if (webGlobalsReady) CookieManager.getInstance().getCookie(url) else null
        if (cookie.isNullOrEmpty()) {
            try {
                val req = DownloadManager.Request(Uri.parse(url))
                    .addRequestHeader("User-Agent", ua)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                if (safeReferer != null) req.addRequestHeader("Referer", safeReferer)
                if (!mimeType.isNullOrBlank()) req.setMimeType(mimeType)
                val dlId = getSystemService(DownloadManager::class.java).enqueue(req)
                pendingDownloads[dlId] = name
                Toast.makeText(this, "Mengunduh $name…", Toast.LENGTH_SHORT).show()
            } catch (_: Exception) {
                Toast.makeText(this, "Gagal mengunduh $name", Toast.LENGTH_SHORT).show()
            }
            return
        }

        // Unduhan dengan cookie ditangani sendiri agar Cookie tidak bocor saat redirect lintas domain atau HTTPS->HTTP
        Toast.makeText(this, "Mengunduh $name", Toast.LENGTH_SHORT).show()
        val appContext = applicationContext
        Thread {
            var current = try { URL(url) } catch (_: Exception) {
                runOnUiThread { Toast.makeText(appContext, "URL tidak valid", Toast.LENGTH_SHORT).show() }
                return@Thread
            }
            val initialOrigin = originKey(current)
            val initialHttps = current.protocol.equals("https", ignoreCase = true)
            var sendCookie = true
            var conn: HttpURLConnection? = null
            try {
                var hops = 0
                while (hops <= MAX_REDIRECTS) {
                    val scheme = current.protocol.lowercase()
                    if (scheme != "http" && scheme != "https") throw SecurityException("Skema ditolak")
                    val c = (current.openConnection() as HttpURLConnection).apply {
                        instanceFollowRedirects = false
                        connectTimeout = 15_000
                        readTimeout = 30_000
                        setRequestProperty("User-Agent", ua)
                        if (safeReferer != null) setRequestProperty("Referer", safeReferer)
                        if (sendCookie) setRequestProperty("Cookie", cookie)
                    }
                    conn = c
                    val code = c.responseCode
                    if (code in listOf(301, 302, 303, 307, 308)) {
                        val loc = c.getHeaderField("Location") ?: break
                        val next = URL(current, loc)
                        c.disconnect()
                        conn = null
                        val downgraded = initialHttps && next.protocol.equals("http", ignoreCase = true)
                        if (originKey(next) != initialOrigin || downgraded) sendCookie = false
                        current = next
                        hops++
                        continue
                    }
                    if (code !in 200..299) throw IllegalStateException("HTTP $code")

                    val resolvedMime = mimeType?.takeIf { it.isNotBlank() }
                        ?: c.contentType?.substringBefore(';')?.trim()?.takeIf { it.isNotBlank() }
                        ?: "application/octet-stream"
                    val values = ContentValues().apply {
                        put(MediaStore.Downloads.DISPLAY_NAME, name)
                        put(MediaStore.Downloads.MIME_TYPE, resolvedMime)
                        put(MediaStore.Downloads.IS_PENDING, 1)
                    }
                    val resolver = appContext.contentResolver
                    val target = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                        ?: throw IllegalStateException("Gagal membuat file unduhan")
                    try {
                        resolver.openOutputStream(target)?.use { out ->
                            c.inputStream.use { input -> input.copyTo(out) }
                        } ?: throw IllegalStateException("Gagal menulis file unduhan")
                        values.clear()
                        values.put(MediaStore.Downloads.IS_PENDING, 0)
                        resolver.update(target, values, null, null)
                    } catch (e: Exception) {
                        resolver.delete(target, null, null)
                        throw e
                    }
                    runOnUiThread { Toast.makeText(appContext, "Unduhan berhasil: $name (Downloads)", Toast.LENGTH_LONG).show() }
                    return@Thread
                }
                throw IllegalStateException("Terlalu banyak redirect")
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(appContext, "Unduhan gagal: $name", Toast.LENGTH_LONG).show() }
            } finally {
                conn?.disconnect()
            }
        }.start()
    }

    private fun originKey(u: URL): String {
        val port = if (u.port != -1) u.port else u.defaultPort
        return "${u.protocol.lowercase()}://${u.host.lowercase()}:$port"
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun create(tab: Tab): WebView = BackgroundWebView(this).also { w ->
        ensureWebViewGlobals()
        w.keepAlive = bgPlay
        tab.web = w
        CookieManager.getInstance().setAcceptThirdPartyCookies(w, false)
        w.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            allowFileAccess = false
            allowContentAccess = true
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW
            builtInZoomControls = true
            displayZoomControls = false
            useWideViewPort = true
            loadWithOverviewMode = tab.desktop
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            userAgentString = if (tab.desktop) desktopUa else defaultUa
        }
        applyNetworkMode(w)
        if (adblock && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            tab.script = WebViewCompat.addDocumentStartJavaScript(w, cleaner, setOf("*"))
        if (tab.desktop && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            tab.desktopScript = WebViewCompat.addDocumentStartJavaScript(w, DESKTOP_JS, setOf("*"))
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = filter(r)
            override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                val scheme = r.url.scheme?.lowercase()
                if (scheme != "http" && scheme != "https") return true
                if (r.isForMainFrame) {
                    val host = r.url.host
                    if (isBlockedHost(host)) {
                        Toast.makeText(this@MainActivity, "Redirect iklan diblokir", Toast.LENGTH_SHORT).show()
                        return true
                    }
                    val locked = tab.lockDomain
                    if (locked != null && baseDomain(host) != locked) {
                        Toast.makeText(this@MainActivity, "Redirect keluar diblokir", Toast.LENGTH_SHORT).show()
                        return true
                    }
                }
                return false
            }
            override fun onPageStarted(v: WebView, url: String, favicon: Bitmap?) {
                tab.url = url
                if (tab === active) {
                    syncAddress()
                    updateBackCallback()
                }
            }
            override fun doUpdateVisitedHistory(v: WebView, url: String, reload: Boolean) {
                tab.url = url
                if (tab === active) {
                    syncAddress()
                    updateBackCallback()
                }
            }
            override fun onPageFinished(v: WebView, url: String) {
                syncBgPlayFlag(v)
                if (tab.desktop && !WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT)) {
                    v.evaluateJavascript(DESKTOP_JS, null)
                }
                if (bgPlay) startMediaPolling()
                if (tab === active) {
                    progress.visibility = View.GONE
                    syncAddress()
                    updateBackCallback()
                }
            }
            override fun onReceivedError(v: WebView, r: WebResourceRequest, e: WebResourceError) {
                if (tab === active && r.isForMainFrame) {
                    progress.visibility = View.GONE
                    syncAddress()
                }
            }
            override fun onRenderProcessGone(v: WebView, d: RenderProcessGoneDetail): Boolean {
                tabs.forEach { it.state = null; destroy(it) }
                show(active)
                return true
            }
        }
        w.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(v: WebView?, newProgress: Int) {
                if (tab !== active) return
                if (newProgress in 1..99) {
                    progress.visibility = View.VISIBLE
                    progress.progress = newProgress
                } else {
                    progress.visibility = View.GONE
                }
            }
            override fun onReceivedTitle(v: WebView?, t: String?) {
                if (!t.isNullOrBlank()) {
                    tab.title = t
                    renderTabsUi()
                }
            }
            override fun onShowCustomView(view: View?, callback: CustomViewCallback?) {
                if (view == null || tab !== active || fullView != null) {
                    callback?.onCustomViewHidden()
                    return
                }
                fullView = view
                fullCallback = callback
                fullTab = tab
                (window.decorView as ViewGroup).addView(view, ViewGroup.LayoutParams(-1, -1))
                view.setBackgroundColor(Color.BLACK)
                hideSystemBars()
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                updateBackCallback()
            }
            override fun onHideCustomView() = exitFull()
            override fun onShowFileChooser(
                webView: WebView?,
                filePathCallback: ValueCallback<Array<Uri>>?,
                fileChooserParams: FileChooserParams?
            ): Boolean {
                if (tab !== active) {
                    filePathCallback?.onReceiveValue(null)
                    return false
                }
                cancelFileChooser()
                fileCallback = filePathCallback
                fileTab = tab
                val chooser = fileChooserParams?.createIntent() ?: run {
                    cancelFileChooser()
                    return false
                }
                return try {
                    @Suppress("DEPRECATION")
                    startActivityForResult(chooser, REQ_FILE)
                    true
                } catch (_: Exception) {
                    cancelFileChooser()
                    Toast.makeText(this@MainActivity, "Tidak ada pemilih file", Toast.LENGTH_SHORT).show()
                    false
                }
            }
            override fun onCreateWindow(
                view: WebView?,
                isDialog: Boolean,
                isUserGesture: Boolean,
                resultMsg: Message?
            ): Boolean {
                if (tab !== active || !isUserGesture || resultMsg == null) return false
                val transport = resultMsg.obj as? WebView.WebViewTransport ?: return false
                var handled = false
                val temp = WebView(this@MainActivity)
                temp.webViewClient = object : WebViewClient() {
                    override fun shouldOverrideUrlLoading(v: WebView, r: WebResourceRequest): Boolean {
                        if (!handled) {
                            handled = true
                            val target = safeHttpUrl(r.url.toString())
                            if (target != null) {
                                val targetHost = try { Uri.parse(target).host } catch (_: Exception) { null }
                                val locked = tab.lockDomain
                                when {
                                    isBlockedHost(targetHost) ->
                                        Toast.makeText(this@MainActivity, "Popup iklan diblokir", Toast.LENGTH_SHORT).show()
                                    locked != null && baseDomain(targetHost) != locked ->
                                        Toast.makeText(this@MainActivity, "Popup keluar diblokir", Toast.LENGTH_SHORT).show()
                                    else -> newTab(target)
                                }
                            }
                            v.destroy()
                        }
                        return true
                    }
                }
                transport.webView = temp
                resultMsg.sendToTarget()
                temp.postDelayed({ if (!handled) { handled = true; temp.destroy() } }, 3000)
                return true
            }
        }
        w.setOnLongClickListener {
            val hit = w.hitTestResult
            val link = when (hit.type) {
                WebView.HitTestResult.SRC_ANCHOR_TYPE,
                WebView.HitTestResult.SRC_IMAGE_ANCHOR_TYPE -> safeHttpUrl(hit.extra)
                else -> null
            } ?: return@setOnLongClickListener false
            AlertDialog.Builder(this)
                .setItems(arrayOf("Buka di tab baru", "Salin tautan")) { _, i ->
                    if (i == 0) newTab(link)
                    else {
                        val cm = getSystemService(android.content.ClipboardManager::class.java)
                        cm?.setPrimaryClip(android.content.ClipData.newPlainText("url", link))
                        Toast.makeText(this, "Tautan disalin", Toast.LENGTH_SHORT).show()
                    }
                }.show()
            true
        }
        w.setFindListener { activeMatchOrdinal, numberOfMatches, _ ->
            if (tab === active && findBar.visibility == View.VISIBLE) {
                findCount.text = if (numberOfMatches > 0) "${activeMatchOrdinal + 1}/$numberOfMatches" else "0/0"
            }
        }
        w.setDownloadListener { url, userAgent, disposition, type, _ ->
            if (tab !== active) return@setDownloadListener
            when {
                url.startsWith("data:", ignoreCase = true) -> saveDataUrl(url)
                url.startsWith("blob:", ignoreCase = true) ->
                    Toast.makeText(this, "Unduhan blob belum didukung di WebView", Toast.LENGTH_SHORT).show()
                else -> {
                    val safe = safeHttpUrl(url) ?: return@setDownloadListener
                    confirmDownload(safe, disposition, type, w.url, userAgent)
                }
            }
        }
        if (tab.state?.let { w.restoreState(it) } == null) w.loadUrl(tab.url)
    }

    private fun hideSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.let {
                it.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                it.hide(WindowInsets.Type.systemBars())
            }
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = (
                View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                )
        }
    }

    private fun showSystemBars() {
        if (Build.VERSION.SDK_INT >= 30) {
            window.insetsController?.show(WindowInsets.Type.systemBars())
        } else {
            @Suppress("DEPRECATION")
            window.decorView.systemUiVisibility = 0
        }
        applyThemeColors()
    }

    private fun show(tab: Tab) {
        val old = active
        if (old !== tab) {
            closeFindBar()
            if (fullTab === old) exitFull()
            if (fileTab === old) cancelFileChooser()
        }
        active = tab
        tab.used = SystemClock.elapsedRealtime()
        holder.removeAllViews()
        if (tab.isHome()) {
            holder.addView(buildHomeView())
            progress.visibility = View.GONE
        } else {
            val w = tab.web ?: create(tab)
            w.onResume()
            holder.addView(w)
            progress.visibility = if (w.progress in 1..99) View.VISIBLE else View.GONE
            progress.progress = w.progress
            if (bgPlay) startMediaPolling()
        }
        address.clearFocus()
        syncAddress()
        updateBackCallback()
        renderTabsUi()
        val previous = old.web
        if (old !== tab && previous != null) {
            previous.evaluateJavascript("[...document.querySelectorAll('video,audio')].some(m=>!m.paused&&!m.muted&&m.volume>0)") {
                old.playing = it == "true"
                if (!old.playing && old !== active) previous.takeIf { p -> p === old.web }?.onPause()
                trim()
            }
        } else trim()
    }

    private fun trim(forceLimit: Int? = null) {
        val info = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val limit = when {
            forceLimit != null -> forceLimit
            info.lowMemory -> 1
            else -> maxAlive
        }
        val idle = tabs.filter { it !== active && it.web != null && (info.lowMemory || !it.playing) }.sortedBy { it.used }
        var extra = tabs.count { it.web != null } - limit
        for (t in idle) {
            if (extra-- <= 0) break
            t.state = Bundle().also { t.web?.saveState(it) }
            destroy(t)
        }
        renderTabsUi()
    }

    private fun destroy(t: Tab) {
        if (fullTab === t) exitFull()
        if (fileTab === t) cancelFileChooser()
        try { t.script?.remove() } catch (_: Exception) {}
        try { t.desktopScript?.remove() } catch (_: Exception) {}
        t.web?.let { w ->
            try {
                w.stopLoading()
                w.onPause()
                w.loadUrl("about:blank")
                w.clearHistory()
                w.removeAllViews()
                (w.parent as? ViewGroup)?.removeView(w)
                w.destroy()
            } catch (_: Exception) {}
        }
        t.web = null
        t.script = null
        t.desktopScript = null
        t.playing = false
        if (tabs.none { it.web != null }) {
            Runtime.getRuntime().gc()
        }
    }

    private fun newTab(url: String) {
        val safe = if (url.isBlank()) "" else (safeHttpUrl(url) ?: "")
        val t = Tab(safe)
        tabs.add(t)
        show(t)
    }

    private fun closeTab(closing: Tab) {
        val wasActive = closing === active
        tabs.remove(closing)
        if (tabs.isEmpty()) tabs.add(Tab(""))
        if (wasActive) show(tabs.last()) else renderTabsUi()
        destroy(closing)
    }

    private fun navigateActive(url: String) {
        val safe = safeHttpUrl(url) ?: return
        active.url = safe
        active.title = try { Uri.parse(safe).host ?: safe } catch (_: Exception) { safe }
        address.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
        val existed = active.web != null
        val w = active.web ?: create(active).also {
            holder.removeAllViews()
            holder.addView(it)
        }
        if (existed) w.loadUrl(safe)
        if (bgPlay) startMediaPolling()
        syncAddress()
        renderTabsUi()
    }

    private fun go(input: String) {
        val s = input.trim()
        if (s.isEmpty()) return
        val url = when {
            s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true) -> s
            s.contains('.') && !s.contains(' ') -> "https://$s"
            else -> "https://www.google.com/search?q=" + Uri.encode(s)
        }
        navigateActive(url)
    }

    private fun showTabs() {
        val p = palette()
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(12), dp(8), dp(12), dp(4))
        }
        val ramBanner = TextView(this).apply {
            textSize = 12f
            setTextColor(p.sub)
            setPadding(dp(4), 0, dp(4), dp(6))
        }
        container.addView(ramBanner)
        val listLayout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
        }
        val scroll = ScrollView(this).apply {
            addView(listLayout)
        }
        container.addView(scroll, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))

        var dialog: AlertDialog? = null

        fun populate() {
            dialog?.setTitle("Tab (${tabs.size})")
            val aliveCount = tabs.count { it.web != null }
            val sleepCount = tabs.count { it.web == null && !it.isHome() }
            ramBanner.text = "RAM: ${getAppRamMb()} MB · Aktif memori: $aliveCount · 💤 $sleepCount"
            listLayout.removeAllViews()
            for (t in tabs.toList()) {
                val isCurrent = t === active
                val card = LinearLayout(this).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    background = GradientDrawable().apply {
                        cornerRadius = dp(12).toFloat()
                        setColor(if (isCurrent) p.chipActive else p.chipIdle)
                        if (isCurrent) setStroke(dp(1), p.accent)
                    }
                    setPadding(dp(12), dp(10), dp(6), dp(10))
                    layoutParams = LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        setMargins(0, dp(4), 0, dp(4))
                    }
                    setOnClickListener {
                        dialog?.dismiss()
                        show(t)
                    }
                }
                val infoCol = LinearLayout(this).apply {
                    orientation = LinearLayout.VERTICAL
                    layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                }
                val titleText = TextView(this).apply {
                    text = t.title.ifBlank { if (t.isHome()) "Beranda" else t.url }
                    textSize = 14.5f
                    setTextColor(p.text)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                    if (isCurrent) setTypeface(typeface, Typeface.BOLD)
                }
                val hostLabel = if (t.isHome()) "Halaman awal" else (try { Uri.parse(t.url).host ?: t.url } catch (_: Exception) { t.url })
                val badges = buildList {
                    if (isCurrent) add("Aktif")
                    if (t.desktop) add("🖥️ Desktop")
                    if (t.web == null && !isCurrent && !t.isHome()) add("💤 Hemat RAM")
                    if (t.lockDomain != null) add("🔒 Terkunci")
                }
                val subText = TextView(this).apply {
                    text = if (badges.isEmpty()) hostLabel else "$hostLabel · ${badges.joinToString(" · ")}"
                    textSize = 12f
                    setTextColor(p.sub)
                    maxLines = 1
                    ellipsize = TextUtils.TruncateAt.END
                }
                infoCol.addView(titleText)
                infoCol.addView(subText)

                val closeBtn = ImageView(this).apply {
                    setImageResource(R.drawable.ic_close)
                    setColorFilter(p.sub)
                    scaleType = ImageView.ScaleType.CENTER_INSIDE
                    setPadding(dp(10), dp(10), dp(10), dp(10))
                    layoutParams = LinearLayout.LayoutParams(dp(42), dp(42))
                    applyBorderlessRipple(this)
                    setOnClickListener {
                        closeTab(t)
                        populate()
                    }
                }
                card.addView(infoCol)
                card.addView(closeBtn)
                listLayout.addView(card)
            }
        }

        populate()
        dialog = AlertDialog.Builder(this)
            .setTitle("Tab (${tabs.size})")
            .setView(container)
            .setPositiveButton("+ Baru") { _, _ -> newTab("") }
            .setNeutralButton("Tutup semua") { _, _ ->
                tabs.toList().forEach { destroy(it) }
                tabs.clear()
                val home = Tab("")
                tabs.add(home)
                show(home)
            }
            .setNegativeButton("Tutup", null)
            .create()
        dialog.show()
        // Di HP: posisikan Tab Switcher di bawah agar terjangkau ibu jari
        if (!isTablet()) {
            dialog.window?.let { win ->
                win.setGravity(Gravity.BOTTOM)
                win.setLayout(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            }
        }
    }

    private fun readRamPairMb(): Pair<Int, Int> {
        return try {
            val mi = Debug.MemoryInfo()
            Debug.getMemoryInfo(mi)
            (mi.totalPss / 1024) to (mi.totalPrivateDirty / 1024)
        } catch (_: Exception) {
            val rt = Runtime.getRuntime()
            val h = ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)).toInt()
            h to h
        }
    }

    private fun getAppRamMb(): Int = readRamPairMb().first

    private fun showRamInfo() {
        val (pssMb, privateMb) = readRamPairMb()
        val rt = Runtime.getRuntime()
        val heapMb = ((rt.totalMemory() - rt.freeMemory()) / (1024 * 1024)).toInt()
        val memInfo = ActivityManager.MemoryInfo()
        getSystemService(ActivityManager::class.java)?.getMemoryInfo(memInfo)
        val availGb = memInfo.availMem / (1024.0 * 1024.0 * 1024.0)
        val totalGb = memInfo.totalMem / (1024.0 * 1024.0 * 1024.0)
        val apkMb = try {
            File(applicationInfo.sourceDir).length() / (1024.0 * 1024.0)
        } catch (_: Exception) {
            0.0
        }
        val totalTabs = tabs.size
        val aliveTabs = tabs.count { it.web != null }
        val homeTabs = tabs.count { it.isHome() }
        val sleepTabs = tabs.count { it.web == null && !it.isHome() }
        val baseMsg = buildString {
            appendLine("Ukuran APK terpasang: %.2f MB".format(apkMb))
            appendLine("RAM proses (PSS): $pssMb MB")
            appendLine("RAM pribadi (Private): $privateMb MB")
            appendLine("RAM heap Kotlin/Java: $heapMb MB")
            appendLine()
            appendLine("Tab terbuka: $totalTabs")
            appendLine("• Di memori (WebView): $aliveTabs (maks. $maxAlive)")
            appendLine("• Dibekukan (💤 Hemat RAM): $sleepTabs")
            appendLine("• Beranda instan (0 MB): $homeTabs")
            appendLine()
            appendLine("RAM perangkat tersedia: %.2f GB / %.2f GB".format(availGb, totalGb))
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle("Info RAM & Cache")
            .setMessage(baseMsg + "Cache tersimpan: menghitung…")
            .setPositiveButton("Tutup", null)
            .setNeutralButton("Hapus cache") { _, _ -> clearAllCache() }
            .setNegativeButton("Bekukan tab") { _, _ ->
                trim(forceLimit = 1)
                Toast.makeText(this, "Tab idle dibekukan (RAM: ${getAppRamMb()} MB)", Toast.LENGTH_SHORT).show()
            }
            .create()
        dialog.show()
        Thread {
            val cacheMb = measureCacheBytes() / (1024.0 * 1024.0)
            runOnUiThread {
                if (!isFinishing && !isDestroyed && dialog.isShowing) {
                    val note = if (cacheMb > 150.0) " (melebihi batas)" else ""
                    dialog.setMessage(baseMsg + "Cache tersimpan: %.2f MB$note\nAuto-hapus file cache > 3 hari".format(cacheMb))
                }
            }
        }.start()
    }

    private fun toggleDesktopMode() {
        if (active.isHome()) return
        active.desktop = !active.desktop
        val isDesk = active.desktop
        when {
            isDesk && active.url.contains("://m.youtube.com") -> {
                val u = active.url.replace("://m.youtube.com", "://www.youtube.com")
                active.url = if (u.contains("app=desktop")) u else if (u.contains("?")) "$u&app=desktop" else "$u?app=desktop"
            }
            !isDesk && active.url.contains("://www.youtube.com") -> {
                active.url = active.url.replace("://www.youtube.com", "://m.youtube.com")
                    .replace("?app=desktop&", "?")
                    .replace("&app=desktop", "")
                    .replace("?app=desktop", "")
            }
            isDesk && active.url.contains(".m.wikipedia.org") ->
                active.url = active.url.replace(".m.wikipedia.org", ".wikipedia.org")
            !isDesk && active.url.contains(".wikipedia.org") && !active.url.contains(".m.wikipedia.org") ->
                active.url = active.url.replace(".wikipedia.org", ".m.wikipedia.org")
        }
        try {
            ensureWebViewGlobals()
            val cm = CookieManager.getInstance()
            if (isDesk) cm.setCookie("https://www.youtube.com", "PREF=f6=400; Domain=.youtube.com; Path=/")
            cm.flush()
        } catch (_: Exception) {}
        active.state = null
        destroy(active)
        Toast.makeText(this, if (isDesk) "Mode desktop aktif di tab ini" else "Mode seluler aktif di tab ini", Toast.LENGTH_SHORT).show()
        show(active)
    }

    private fun showMenu() {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (!active.isHome()) {
            actions.add("Muat ulang" to { active.web?.reload() })
            actions.add("Mode baca" to { activateReaderMode() })
            actions.add("Cari di halaman" to { openFindBar() })
            actions.add("Sematkan ke Beranda" to { pinActiveToHome() })
            actions.add((if (active.desktop) "☑ Mode desktop (tab ini)" else "☐ Mode desktop (tab ini)") to { toggleDesktopMode() })
            actions.add((if (active.lockDomain != null) "☑ Kunci domain (anti-redirect)" else "☐ Kunci domain (anti-redirect)") to {
                if (active.lockDomain != null) {
                    active.lockDomain = null
                    Toast.makeText(this, "Kunci domain dimatikan", Toast.LENGTH_SHORT).show()
                } else {
                    val dom = baseDomain(try { Uri.parse(active.url).host } catch (_: Exception) { null })
                    if (dom != null) {
                        active.lockDomain = dom
                        Toast.makeText(this, "Tab dikunci di $dom", Toast.LENGTH_SHORT).show()
                    }
                }
                renderTabsUi()
                updateNavButtons()
            })
        }
        actions.add("Pengaturan & sistem ▸" to { showSettingsMenu() })
        actions.add("Tutup tab ini" to { closeTab(active) })

        val dialog = AlertDialog.Builder(this)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .create()
        dialog.show()
        if (!isTablet()) {
            dialog.window?.setGravity(Gravity.BOTTOM)
        }
    }

    private fun showSettingsMenu() {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        actions.add((if (adblock) "☑ Adblock aktif" else "☐ Adblock nonaktif") to {
            adblock = !adblock
            prefs.edit().putBoolean("adblock", adblock).apply()
            tabs.forEach { it.state = null; destroy(it) }
            show(active)
        })
        actions.add((if (bgPlay) "☑ Putar di background" else "☐ Putar di background") to {
            bgPlay = !bgPlay
            prefs.edit().putBoolean("bg_play", bgPlay).apply()
            tabs.forEach { syncBgPlayFlag(it.web) }
            if (bgPlay) {
                startMediaPolling()
                Toast.makeText(this, "Putar di background aktif", Toast.LENGTH_SHORT).show()
            } else {
                stopMediaPolling()
                mediaActive = false
                mediaTab = null
                MediaPlaybackService.stop(this)
                Toast.makeText(this, "Putar di background nonaktif", Toast.LENGTH_SHORT).show()
            }
        })
        actions.add((if (lowData) "☑ Mode sinyal lemah" else "☐ Mode sinyal lemah") to {
            lowData = !lowData
            prefs.edit().putBoolean("low_data", lowData).apply()
            tabs.forEach { applyNetworkMode(it.web) }
            active.web?.reload()
            Toast.makeText(
                this,
                if (lowData) "Mode sinyal lemah aktif (gambar & font diblokir)" else "Mode sinyal normal",
                Toast.LENGTH_SHORT
            ).show()
        })
        actions.add("Info RAM & cache" to { showRamInfo() })
        if (!active.isHome()) {
            actions.add("Buka di browser lain" to {
                val safe = safeHttpUrl(active.url)
                if (safe != null) {
                    try {
                        startActivity(Intent.createChooser(Intent(Intent.ACTION_VIEW, Uri.parse(safe)), "Buka dengan"))
                    } catch (_: ActivityNotFoundException) {
                        Toast.makeText(this, "Tidak ada aplikasi lain", Toast.LENGTH_SHORT).show()
                    }
                }
            })
        }
        actions.add("Panduan & izin" to { showOnboardingDialog() })
        actions.add("Cek update" to { checkForUpdate() })

        val dialog = AlertDialog.Builder(this)
            .setTitle("Pengaturan & sistem")
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .create()
        dialog.show()
        if (!isTablet()) {
            dialog.window?.setGravity(Gravity.BOTTOM)
        }
    }

    private fun parseVersion(text: String): List<Int>? {
        val m = Regex("""\d+(?:\.\d+)+""").find(text) ?: return null
        return m.value.split('.').mapNotNull { it.toIntOrNull() }
    }

    private fun isNewerVersion(remote: String, local: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val l = parseVersion(local) ?: return false
        val len = maxOf(r.size, l.size)
        for (i in 0 until len) {
            val rv = r.getOrElse(i) { 0 }
            val lv = l.getOrElse(i) { 0 }
            if (rv != lv) return rv > lv
        }
        return false
    }

    private fun checkForUpdate() {
        val currentVersion = try {
            packageManager.getPackageInfo(packageName, 0).versionName ?: "0.0"
        } catch (_: Exception) {
            "0.0"
        }
        Toast.makeText(this, "Memeriksa update…", Toast.LENGTH_SHORT).show()
        Thread {
            var conn: HttpURLConnection? = null
            try {
                conn = (URL(RELEASE_API).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 10_000
                    readTimeout = 10_000
                    setRequestProperty("Accept", "application/vnd.github+json")
                    setRequestProperty("User-Agent", "Browseran/$currentVersion")
                }
                if (conn.responseCode !in 200..299) throw IllegalStateException("HTTP ${conn.responseCode}")
                val body = conn.inputStream.bufferedReader().use { it.readText() }
                val json = JSONObject(body)
                val remoteTitle = json.optString("name").ifBlank { json.optString("tag_name") }
                var apkUrl: String? = null
                val assets = json.optJSONArray("assets")
                if (assets != null) {
                    for (i in 0 until assets.length()) {
                        val a = assets.optJSONObject(i) ?: continue
                        val n = a.optString("name")
                        if (n.endsWith(".apk", ignoreCase = true)) {
                            apkUrl = safeHttpUrl(a.optString("browser_download_url"))
                            break
                        }
                    }
                }
                runOnUiThread {
                    if (isFinishing || isDestroyed) return@runOnUiThread
                    if (apkUrl != null && isNewerVersion(remoteTitle, currentVersion)) {
                        AlertDialog.Builder(this)
                            .setTitle("Update tersedia")
                            .setMessage("Versi terpasang: v$currentVersion\nVersi terbaru: $remoteTitle\n\nUnduh APK terbaru sekarang?")
                            .setPositiveButton("Unduh") { _, _ ->
                                val fileName = "Browseran.apk"
                                try {
                                    val dlId = getSystemService(DownloadManager::class.java).enqueue(
                                        DownloadManager.Request(Uri.parse(apkUrl))
                                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                                    )
                                    pendingDownloads[dlId] = fileName
                                    Toast.makeText(this, "Mengunduh $fileName…", Toast.LENGTH_SHORT).show()
                                } catch (_: Exception) {
                                    Toast.makeText(this, "Gagal mengunduh update", Toast.LENGTH_SHORT).show()
                                }
                            }
                            .setNegativeButton("Nanti", null)
                            .show()
                    } else {
                        Toast.makeText(this, "Sudah versi terbaru (v$currentVersion)", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (_: Exception) {
                runOnUiThread {
                    if (!isFinishing && !isDestroyed) {
                        Toast.makeText(this, "Gagal memeriksa update", Toast.LENGTH_SHORT).show()
                    }
                }
            } finally {
                conn?.disconnect()
            }
        }.start()
    }

    private fun exitFull() {
        val v = fullView ?: return
        fullView = null
        fullTab = null
        (window.decorView as ViewGroup).removeView(v)
        showSystemBars()
        window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        fullCallback?.onCustomViewHidden()
        fullCallback = null
        updateBackCallback()
    }

    private fun handleBack() {
        when {
            fullView != null -> exitFull()
            findBar.visibility == View.VISIBLE -> closeFindBar()
            active.web?.canGoBack() == true -> active.web?.goBack()
        }
        updateBackCallback()
    }

    private fun updateBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return
        val need = fullView != null || findBar.visibility == View.VISIBLE || active.web?.canGoBack() == true
        val cb = backCallback ?: Api33.create { handleBack() }.also { backCallback = it }
        if (need && !backRegistered) {
            Api33.register(this, cb)
            backRegistered = true
        } else if (!need && backRegistered) {
            Api33.unregister(this, cb)
            backRegistered = false
        }
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (fullView != null || findBar.visibility == View.VISIBLE || active.web?.canGoBack() == true) {
            handleBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onStart() {
        super.onStart()
        tabs.forEach { t ->
            if (t.web != null && t.url.contains("youtube.com")) {
                setYouTubeQuality(t.web, "default")
            }
        }
        active.web?.let { applyNetworkMode(it) }
    }

    override fun onStop() {
        super.onStop()
        val ordered = (tabs.filter { it !== active } + active)
            .mapNotNull { safeHttpUrl(it.url) }
            .takeLast(MAX_TABS)
        val arr = JSONArray()
        ordered.forEach { arr.put(it) }
        prefs.edit().putString("tabs", arr.toString()).apply()

        trim(forceLimit = 1)

        val mt = mediaTab ?: active.takeIf { it.playing }
        val mw = mt?.web
        if (bgPlay && !userPaused && mt != null && mt.playing && mw != null) {
            if (mt.url.contains("youtube.com")) setYouTubeQuality(mw, "tiny")
            val resumeJs = "var m=document.querySelector('video,audio');if(m&&m.paused&&!m.ended)m.play();"
            mediaHandler.postDelayed({ if (bgPlay && !userPaused && !isDestroyed) mw.evaluateJavascript(resumeJs, null) }, 300L)
            mediaHandler.postDelayed({ if (bgPlay && !userPaused && !isDestroyed) mw.evaluateJavascript(resumeJs, null) }, 800L)
        }
    }

    override fun onDestroy() {
        stopMediaPolling()
        MediaPlaybackService.onCommand = null
        MediaPlaybackService.stop(this)
        try { unregisterReceiver(downloadReceiver) } catch (_: Exception) {}
        cancelFileChooser()
        if (fullView != null) exitFull()
        if (Build.VERSION.SDK_INT >= 33 && backRegistered) {
            backCallback?.let { Api33.unregister(this, it) }
            backRegistered = false
        }
        tabs.forEach { destroy(it) }
        super.onDestroy()
    }
}
