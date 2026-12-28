package id.ajian.browser

import android.annotation.SuppressLint
import android.annotation.TargetApi
import android.app.*
import android.content.ActivityNotFoundException
import android.content.ComponentCallbacks2
import android.content.ContentValues
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.system.Os
import android.text.InputType
import android.text.TextUtils
import android.util.Base64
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
import java.io.ByteArrayInputStream
import java.net.HttpURLConnection
import java.net.URL

private const val REQ_FILE = 1001
private const val MAX_TABS = 30
private const val MAX_REDIRECTS = 5
private const val RELEASE_API = "https://api.github.com/repos/ajianndaru99/browser-ajian/releases/latest"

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

class Tab(var url: String) {
    var title = url
    var web: WebView? = null
    var script: ScriptHandler? = null
    var state: Bundle? = null
    var playing = false
    var used = 0L
    var lockDomain: String? = null
}

class MainActivity : Activity() {
    private val tabs = mutableListOf<Tab>()
    private lateinit var active: Tab
    private lateinit var address: EditText
    private lateinit var tabButton: Button
    private lateinit var tabStripScroll: HorizontalScrollView
    private lateinit var tabStrip: LinearLayout
    private lateinit var progress: ProgressBar
    private lateinit var holder: FrameLayout
    private var fullView: View? = null
    private var fullCallback: WebChromeClient.CustomViewCallback? = null
    private var fullTab: Tab? = null
    private var fileCallback: ValueCallback<Array<Uri>>? = null
    private var fileTab: Tab? = null
    private var downloadDialogOpen = false
    private var adblock = true
    private var desktop = false
    private var maxAlive = 2
    private var backCallback: Any? = null
    private var backRegistered = false

    private val defaultUa by lazy { WebSettings.getDefaultUserAgent(this) }
    private val desktopUa by lazy {
        val chrome = Regex("Chrome/[0-9.]+").find(defaultUa)?.value ?: "Chrome/130.0.0.0"
        "Mozilla/5.0 (X11; Linux x86_64) AppleWebKit/537.36 (KHTML, like Gecko) $chrome Safari/537.36"
    }
    private val blocked by lazy {
        assets.open("blocklist.txt").bufferedReader().useLines { lines ->
            lines.map { it.trim().lowercase() }.filter { it.isNotEmpty() }.toHashSet()
        }
    }
    private val cleaner by lazy { assets.open("adclean.js").bufferedReader().use { it.readText() } }
    private val prefs by lazy { getSharedPreferences("app", MODE_PRIVATE) }

    private fun homeUrl(): String = if (desktop) "https://www.youtube.com/" else "https://m.youtube.com/"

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
        maxAlive = if (mem.totalMem < 5_000_000_000L) 2 else 3
        adblock = prefs.getBoolean("adblock", true)
        desktop = prefs.getBoolean("desktop", false)

        address = EditText(this).apply {
            setSingleLine()
            hint = "Cari atau ketik alamat"
            textDirection = View.TEXT_DIRECTION_LTR
            textAlignment = View.TEXT_ALIGNMENT_VIEW_START
            setSelectAllOnFocus(true)
            imeOptions = EditorInfo.IME_ACTION_GO
            inputType = InputType.TYPE_TEXT_VARIATION_URI or InputType.TYPE_CLASS_TEXT
            setOnEditorActionListener { _, _, _ -> go(text.toString()); true }
            setOnFocusChangeListener { _, hasFocus -> if (!hasFocus) syncAddress() }
        }

        val bar = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), dp(2), dp(4), dp(2))
        }
        bar.addView(address, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        fun makeButton(label: String, action: () -> Unit): Button = Button(this).apply {
            text = label
            isAllCaps = false
            minWidth = dp(40)
            minimumWidth = dp(40)
            minHeight = dp(40)
            minimumHeight = dp(40)
            setPadding(dp(8), 0, dp(8), 0)
            setOnClickListener { action() }
        }.also { bar.addView(it) }

        tabButton = makeButton("Tab") { showTabs() }
        makeButton("+") { newTab(homeUrl()) }
        makeButton("⋮") { showMenu() }

        tabStrip = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(4), 0, dp(4), dp(2))
        }
        tabStripScroll = HorizontalScrollView(this).apply {
            isHorizontalScrollBarEnabled = false
            addView(tabStrip)
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        val divider = View(this).apply {
            setBackgroundColor(Color.argb(0x26, 0x88, 0x88, 0x88))
        }
        holder = FrameLayout(this)

        setContentView(LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            addView(bar)
            addView(tabStripScroll, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            addView(progress, LinearLayout.LayoutParams(-1, dp(2)))
            addView(divider, LinearLayout.LayoutParams(-1, 1))
            addView(holder, LinearLayout.LayoutParams(-1, 0, 1f))
        })

        CookieManager.getInstance().setAcceptCookie(true)
        ServiceWorkerController.getInstance().setServiceWorkerClient(object : ServiceWorkerClient() {
            override fun shouldInterceptRequest(request: WebResourceRequest) = filter(request)
        })

        restoreTabs()
        if (saved == null) {
            safeHttpUrl(intent?.dataString)?.let { url ->
                if (tabs.size >= MAX_TABS) tabs.removeAt(0)
                tabs.add(Tab(url))
            }
        }
        if (tabs.isEmpty()) tabs.add(Tab(homeUrl()))
        active = tabs.last()
        updateLayoutMode()
        show(active)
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
        renderTabsUi()
    }

    override fun onTrimMemory(level: Int) {
        super.onTrimMemory(level)
        if (!::active.isInitialized || isDestroyed) return
        if (level >= ComponentCallbacks2.TRIM_MEMORY_RUNNING_LOW) trim()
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

    private fun updateLayoutMode() {
        tabStripScroll.visibility = if (isTablet()) View.VISIBLE else View.GONE
    }

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun syncAddress() {
        if (!::active.isInitialized || address.hasFocus()) return
        val current = active.web?.url?.takeIf { it.isNotBlank() } ?: active.url
        if (address.text.toString() != current) {
            address.setText(current)
        }
    }

    private fun renderTabsUi() {
        val tablet = isTablet()
        tabButton.text = if (tablet) "Tab" else "Tab (${tabs.size})"
        if (!tablet) return

        tabStrip.removeAllViews()
        var activeChip: View? = null
        for (t in tabs) {
            val isCurrent = t === active
            val bg = GradientDrawable().apply {
                cornerRadius = dp(6).toFloat()
                setColor(
                    if (isCurrent) Color.argb(0x3D, 0x4A, 0x90, 0xE2)
                    else Color.argb(0x18, 0x88, 0x88, 0x88)
                )
            }
            val chip = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = bg
                setPadding(dp(10), dp(4), dp(4), dp(4))
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    dp(34)
                ).apply { setMargins(dp(2), dp(2), dp(2), dp(2)) }
            }
            val label = TextView(this).apply {
                val prefix = if (t.web == null && !isCurrent) "💤 " else ""
                text = prefix + t.title.ifBlank { t.url }
                maxWidth = dp(190)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                if (isCurrent) setTypeface(typeface, Typeface.BOLD)
                setOnClickListener { show(t) }
            }
            val close = TextView(this).apply {
                text = " × "
                textSize = 16f
                setPadding(dp(6), 0, dp(6), 0)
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

    private fun isBlockedUrl(rawUrl: String): Boolean {
        val host = try { Uri.parse(rawUrl).host } catch (_: Exception) { null }
        return isBlockedHost(host)
    }

    private fun filter(r: WebResourceRequest): WebResourceResponse? {
        if (!adblock || r.isForMainFrame) return null
        if (isBlockedHost(r.url.host)) return WebResourceResponse("text/plain", "utf-8", ByteArrayInputStream(ByteArray(0)))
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
        val ua = userAgent?.takeIf { it.isNotBlank() } ?: if (desktop) desktopUa else defaultUa
        val safeReferer = safeHttpUrl(referer)
        val cookie = CookieManager.getInstance().getCookie(url)
        if (cookie.isNullOrEmpty()) {
            try {
                val req = DownloadManager.Request(Uri.parse(url))
                    .addRequestHeader("User-Agent", ua)
                    .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                    .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, name)
                if (safeReferer != null) req.addRequestHeader("Referer", safeReferer)
                if (!mimeType.isNullOrBlank()) req.setMimeType(mimeType)
                getSystemService(DownloadManager::class.java).enqueue(req)
                Toast.makeText(this, "Mengunduh $name", Toast.LENGTH_SHORT).show()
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
                    runOnUiThread { Toast.makeText(appContext, "Selesai mengunduh $name", Toast.LENGTH_SHORT).show() }
                    return@Thread
                }
                throw IllegalStateException("Terlalu banyak redirect")
            } catch (_: Exception) {
                runOnUiThread { Toast.makeText(appContext, "Gagal mengunduh $name", Toast.LENGTH_SHORT).show() }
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
    private fun create(tab: Tab): WebView = WebView(this).also { w ->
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
            loadWithOverviewMode = desktop
            setSupportMultipleWindows(true)
            javaScriptCanOpenWindowsAutomatically = false
            userAgentString = if (desktop) desktopUa else defaultUa
        }
        if (adblock && WebViewFeature.isFeatureSupported(WebViewFeature.DOCUMENT_START_SCRIPT))
            tab.script = WebViewCompat.addDocumentStartJavaScript(w, cleaner, setOf("*"))
        w.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(v: WebView, r: WebResourceRequest) = filter(r)
            // Skema selain http/https diabaikan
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
                // Blokir tab baru/popup otomatis dari iklan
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
    }

    private fun show(tab: Tab) {
        val old = active
        if (old !== tab) {
            if (fullTab === old) exitFull()
            if (fileTab === old) cancelFileChooser()
        }
        active = tab
        tab.used = SystemClock.elapsedRealtime()
        holder.removeAllViews()
        val w = tab.web ?: create(tab)
        w.onResume()
        holder.addView(w)
        address.clearFocus()
        syncAddress()
        progress.visibility = if (w.progress in 1..99) View.VISIBLE else View.GONE
        progress.progress = w.progress
        updateBackCallback()
        renderTabsUi()
        val previous = old.web
        if (old !== tab && previous != null) {
            previous.evaluateJavascript("[...document.querySelectorAll('video,audio')].some(m=>!m.paused)") {
                old.playing = it == "true"
                if (!old.playing && old !== active) previous.takeIf { p -> p === old.web }?.onPause()
                trim()
            }
        } else trim()
    }

    // Hancurkan WebView yang paling lama tidak dipakai
    private fun trim() {
        val info = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
        val limit = if (info.lowMemory) 1 else maxAlive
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
        t.web?.let { (it.parent as? ViewGroup)?.removeView(it); it.destroy() }
        t.web = null
        t.script = null
        t.playing = false
    }

    private fun newTab(url: String) {
        val safe = safeHttpUrl(url) ?: homeUrl()
        val t = Tab(safe)
        tabs.add(t)
        show(t)
    }

    private fun closeTab(closing: Tab) {
        val wasActive = closing === active
        tabs.remove(closing)
        if (tabs.isEmpty()) tabs.add(Tab(homeUrl()))
        if (wasActive) show(tabs.last()) else renderTabsUi()
        destroy(closing)
    }

    private fun go(input: String) {
        val s = input.trim()
        if (s.isEmpty()) return
        val url = when {
            s.startsWith("http://", ignoreCase = true) || s.startsWith("https://", ignoreCase = true) -> s
            s.contains('.') && !s.contains(' ') -> "https://$s"
            else -> "https://www.google.com/search?q=" + Uri.encode(s)
        }
        val safe = safeHttpUrl(url) ?: return
        address.clearFocus()
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(address.windowToken, 0)
        val w = active.web ?: create(active).also {
            holder.removeAllViews()
            holder.addView(it)
        }
        w.loadUrl(safe)
    }

    private fun showTabs() {
        val names = tabs.map { (if (it === active) "▶ " else if (it.web == null) "💤 " else "") + it.title }
        AlertDialog.Builder(this).setTitle("Tab (${tabs.size})")
            .setItems(names.toTypedArray()) { _, i -> show(tabs[i]) }
            .setNegativeButton("Tutup tab ini") { _, _ -> closeTab(active) }
            .show()
    }

    private fun toggleDesktopMode() {
        desktop = !desktop
        prefs.edit().putBoolean("desktop", desktop).apply()
        tabs.forEach { t ->
            if (desktop && t.url.startsWith("https://m.youtube.com/")) {
                t.url = "https://www.youtube.com/" + t.url.removePrefix("https://m.youtube.com/")
            } else if (!desktop && t.url.startsWith("https://www.youtube.com/")) {
                t.url = "https://m.youtube.com/" + t.url.removePrefix("https://www.youtube.com/")
            }
            t.state = null
            destroy(t)
        }
        show(active)
    }

    private fun showMenu() {
        val canForward = active.web?.canGoForward() == true
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        if (canForward) actions.add("Maju →" to { active.web?.goForward() })
        actions.add("Muat ulang" to { active.web?.reload() })
        actions.add((if (desktop) "☑ Mode desktop" else "☐ Mode desktop") to { toggleDesktopMode() })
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
        })
        actions.add((if (adblock) "☑ Adblock aktif" else "☐ Adblock nonaktif") to {
            adblock = !adblock
            prefs.edit().putBoolean("adblock", adblock).apply()
            tabs.forEach { it.state = null; destroy(it) }
            show(active)
        })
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
        actions.add("Cek update" to { checkForUpdate() })
        actions.add("Tutup tab ini" to { closeTab(active) })

        AlertDialog.Builder(this)
            .setItems(actions.map { it.first }.toTypedArray()) { _, i -> actions[i].second() }
            .show()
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
                    setRequestProperty("User-Agent", "BrowserRingan/$currentVersion")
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
                                val fileName = "BrowserRingan.apk"
                                try {
                                    getSystemService(DownloadManager::class.java).enqueue(
                                        DownloadManager.Request(Uri.parse(apkUrl))
                                            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                                            .setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, fileName)
                                    )
                                    Toast.makeText(this, "Mengunduh $fileName", Toast.LENGTH_SHORT).show()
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
            active.web?.canGoBack() == true -> active.web?.goBack()
        }
        updateBackCallback()
    }

    private fun updateBackCallback() {
        if (Build.VERSION.SDK_INT < 33) return
        val need = fullView != null || active.web?.canGoBack() == true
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
        if (fullView != null || active.web?.canGoBack() == true) {
            handleBack()
        } else {
            @Suppress("DEPRECATION")
            super.onBackPressed()
        }
    }

    override fun onStop() {
        super.onStop()
        val ordered = (tabs.filter { it !== active } + active)
            .mapNotNull { safeHttpUrl(it.url) }
            .takeLast(MAX_TABS)
        val arr = JSONArray()
        ordered.forEach { arr.put(it) }
        prefs.edit().putString("tabs", arr.toString()).apply()
    }

    override fun onDestroy() {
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
