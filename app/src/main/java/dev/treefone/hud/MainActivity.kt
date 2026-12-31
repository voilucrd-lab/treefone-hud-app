package dev.treefone.hud

import android.Manifest
import android.annotation.SuppressLint
import android.app.DownloadManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.res.ColorStateList
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.view.WindowManager
import android.webkit.CookieManager
import android.webkit.URLUtil
import android.webkit.ValueCallback
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.lifecycleScope
import androidx.swiperefreshlayout.widget.SwipeRefreshLayout
import com.google.android.material.bottomsheet.BottomSheetDialog
import com.google.android.material.materialswitch.MaterialSwitch
import kotlinx.coroutines.launch
import java.net.URLDecoder

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: AppPrefs
    private lateinit var webView: WebView
    private lateinit var swipeRefresh: SwipeRefreshLayout
    private lateinit var progressBar: ProgressBar
    private lateinit var offlineView: View
    private lateinit var splashOverlay: View
    private lateinit var bottomPill: LinearLayout
    private lateinit var fabHudGuest: View

    private lateinit var tabHome: View
    private lateinit var tabScript: View
    private lateinit var tabMc: View
    private lateinit var tabClient: View
    private lateinit var tabHud: View

    private lateinit var iconHome: ImageView
    private lateinit var iconScript: ImageView
    private lateinit var iconMc: ImageView
    private lateinit var iconClient: ImageView
    private lateinit var labelHome: TextView
    private lateinit var labelScript: TextView
    private lateinit var labelMc: TextView
    private lateinit var labelClient: TextView

    private var filePathCallback: ValueCallback<Array<Uri>>? = null
    private var pendingDownload: PendingDownload? = null
    private var pendingNavView: String? = null
    private var isDarkMode = false
    private var hasLoadedOnce = false
    private var isPageError = false
    private var lastBackPressMs = 0L

    private data class PendingDownload(
        val url: String,
        val userAgent: String,
        val contentDisposition: String,
        val mimeType: String
    )

    private val fileChooserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val callback = filePathCallback ?: return@registerForActivityResult
        filePathCallback = null
        val uris = WebChromeClient.FileChooserParams.parseResult(result.resultCode, result.data)
        callback.onReceiveValue(uris)
    }

    private val notifPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            Toast.makeText(this, "Đã bật quyền thông báo!", Toast.LENGTH_SHORT).show()
            if (prefs.bgNotify) NoticeWorker.schedule(this)
        } else {
            Toast.makeText(this, "Bạn có thể bật thông báo trong Cài đặt.", Toast.LENGTH_SHORT).show()
        }
    }

    private val storagePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        val pending = pendingDownload
        pendingDownload = null
        if (granted && pending != null) {
            enqueueDownload(pending.url, pending.userAgent, pending.contentDisposition, pending.mimeType)
        } else if (!granted) {
            Toast.makeText(this, "Cần quyền bộ nhớ để tải file về máy.", Toast.LENGTH_SHORT).show()
        }
    }

    private val overlayPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        if (FloatingHudService.canDrawOverlays(this)) {
            prefs.overlayEnabled = true
            FloatingHudService.start(this)
            Toast.makeText(this, "Đã bật cửa sổ nổi TreeFone HUD!", Toast.LENGTH_SHORT).show()
        } else {
            prefs.overlayEnabled = false
            Toast.makeText(this, "Chưa cấp quyền hiển thị trên ứng dụng khác.", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)
        prefs = AppPrefs(this)

        bindViews()
        applyKeepScreenOn(prefs.keepScreenOn)
        setupWebView()
        setupBottomBar()
        setupBackNavigation()

        pendingNavView = intent?.getStringExtra(EXTRA_NAV_VIEW)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU && prefs.bgNotify) {
            val hasNotif = ContextCompat.checkSelfPermission(
                this, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!hasNotif) {
                notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }

        if (prefs.overlayEnabled && FloatingHudService.canDrawOverlays(this)) {
            FloatingHudService.start(this)
        }

        loadSite()
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        val target = intent.getStringExtra(EXTRA_NAV_VIEW)
        if (!target.isNullOrBlank()) {
            pendingNavView = target
            if (hasLoadedOnce && !isPageError) {
                navigateWebView(target)
                pendingNavView = null
            }
        }
    }

    override fun onPause() {
        super.onPause()
        CookieManager.getInstance().flush()
    }

    private fun bindViews() {
        webView = findViewById(R.id.webView)
        swipeRefresh = findViewById(R.id.swipeRefresh)
        progressBar = findViewById(R.id.progressBar)
        offlineView = findViewById(R.id.offlineView)
        splashOverlay = findViewById(R.id.splashOverlay)
        bottomPill = findViewById(R.id.bottomPill)
        fabHudGuest = findViewById(R.id.fabHudGuest)

        tabHome = findViewById(R.id.tabHome)
        tabScript = findViewById(R.id.tabScript)
        tabMc = findViewById(R.id.tabMc)
        tabClient = findViewById(R.id.tabClient)
        tabHud = findViewById(R.id.tabHud)

        iconHome = findViewById(R.id.iconHome)
        iconScript = findViewById(R.id.iconScript)
        iconMc = findViewById(R.id.iconMc)
        iconClient = findViewById(R.id.iconClient)
        labelHome = findViewById(R.id.labelHome)
        labelScript = findViewById(R.id.labelScript)
        labelMc = findViewById(R.id.labelMc)
        labelClient = findViewById(R.id.labelClient)

        findViewById<View>(R.id.btnRetry).setOnClickListener {
            isPageError = false
            offlineView.visibility = View.GONE
            webView.visibility = View.VISIBLE
            loadSite()
        }

        swipeRefresh.setColorSchemeColors(
            ContextCompat.getColor(this, R.color.brand_teal),
            ContextCompat.getColor(this, R.color.brand_teal_bright),
            ContextCompat.getColor(this, R.color.brand_sky)
        )
        swipeRefresh.setOnRefreshListener {
            isPageError = false
            webView.reload()
        }
        // Only enable pull-to-refresh when WebView is scrolled to top
        swipeRefresh.setOnChildScrollUpCallback { _, _ ->
            webView.scrollY > 0
        }

        fabHudGuest.setOnClickListener { showHudSheet() }
    }

    @SuppressLint("SetJavaScriptEnabled")
    private fun setupWebView() {
        val cookieManager = CookieManager.getInstance()
        cookieManager.setAcceptCookie(true)
        cookieManager.setAcceptThirdPartyCookies(webView, true)

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            databaseEnabled = true
            allowFileAccess = true
            allowContentAccess = true
            useWideViewPort = true
            loadWithOverviewMode = true
            setSupportZoom(false)
            cacheMode = WebSettings.LOAD_DEFAULT
            mediaPlaybackRequiresUserGesture = false
            mixedContentMode = WebSettings.MIXED_CONTENT_NEVER_ALLOW

            // Strip "; wv" so Google OAuth works cleanly inside the integrated WebView
            val cleanUa = userAgentString
                .replace("; wv", "")
                .replace(Regex("Version/\\d+\\.\\d+\\s*"), "")
            userAgentString = cleanUa
        }

        webView.addJavascriptInterface(
            HudBridge(this) { isDark, loggedIn, currentView ->
                updateNativeTheme(isDark)
                bottomPill.visibility = if (loggedIn) View.VISIBLE else View.GONE
                fabHudGuest.visibility = if (loggedIn) View.GONE else View.VISIBLE
                updateActiveTab(currentView)
            },
            "TreeFoneBridge"
        )

        webView.setDownloadListener { url, userAgent, contentDisposition, mimeType, _ ->
            val download = PendingDownload(url, userAgent, contentDisposition, mimeType)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.Q) {
                val granted = ContextCompat.checkSelfPermission(
                    this, Manifest.permission.WRITE_EXTERNAL_STORAGE
                ) == PackageManager.PERMISSION_GRANTED
                if (!granted) {
                    pendingDownload = download
                    storagePermissionLauncher.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    return@setDownloadListener
                }
            }
            enqueueDownload(url, userAgent, contentDisposition, mimeType)
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress in 1..99) {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                } else {
                    progressBar.visibility = View.GONE
                }
            }

            override fun onShowFileChooser(
                webView: WebView?,
                callback: ValueCallback<Array<Uri>>?,
                params: FileChooserParams?
            ): Boolean {
                filePathCallback?.onReceiveValue(null)
                filePathCallback = callback

                val accept = params?.acceptTypes?.joinToString(",")?.lowercase().orEmpty()
                val isImageOnly = accept.contains("image") &&
                    !accept.contains(".zip") &&
                    !accept.contains(".apk") &&
                    !accept.contains(".jar") &&
                    !accept.contains(".mc")

                val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                    addCategory(Intent.CATEGORY_OPENABLE)
                    // Use */* for mod/client packages so .mcaddon/.mcpack/.mcworld/.apk are selectable
                    type = if (isImageOnly) "image/*" else "*/*"
                }
                return try {
                    fileChooserLauncher.launch(Intent.createChooser(intent, "Chọn tệp"))
                    true
                } catch (_: ActivityNotFoundException) {
                    filePathCallback = null
                    Toast.makeText(this@MainActivity, "Không tìm thấy trình chọn tệp.", Toast.LENGTH_SHORT).show()
                    false
                }
            }
        }

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val uri = request?.url ?: return false
                val scheme = uri.scheme?.lowercase().orEmpty()
                val host = uri.host?.lowercase().orEmpty()

                if (scheme == "http" || scheme == "https") {
                    val isInternal = host == "treefone-hud.treefone.workers.dev" ||
                        host == "accounts.google.com" ||
                        host.endsWith(".google.com") && uri.path.orEmpty().contains("oauth") ||
                        host == "discord.com" && (
                            uri.path.orEmpty().startsWith("/oauth2") ||
                                uri.path.orEmpty().startsWith("/api/oauth2") ||
                                uri.path.orEmpty().startsWith("/login")
                            ) ||
                        host == "discordapp.com"
                    if (isInternal) return false

                    // Open Discord invites & external download links outside the WebView
                    openExternal(uri)
                    return true
                }

                // Handle discord://, intent://, etc.
                openExternal(uri)
                return true
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                swipeRefresh.isRefreshing = false
                CookieManager.getInstance().flush()

                val isAppHost = url?.startsWith(BuildConfig.BASE_URL) == true
                if (isAppHost && !isPageError) {
                    webView.evaluateJavascript(WebEnhancer.INJECT_JS, null)
                    hasLoadedOnce = true
                    splashOverlay.animate()
                        .alpha(0f)
                        .setDuration(260)
                        .withEndAction { splashOverlay.visibility = View.GONE }
                        .start()

                    val target = pendingNavView
                    if (!target.isNullOrBlank()) {
                        pendingNavView = null
                        webView.postDelayed({ navigateWebView(target) }, 350L)
                    }

                    // Silently prime latest notice ID so background alerts only notify for new ones
                    lifecycleScope.launch {
                        NoticeWorker.checkOnce(applicationContext, emitNotification = false)
                    }
                } else if (!isPageError) {
                    splashOverlay.visibility = View.GONE
                }
            }

            override fun onReceivedError(
                view: WebView?,
                request: WebResourceRequest?,
                error: WebResourceError?
            ) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    isPageError = true
                    swipeRefresh.isRefreshing = false
                    splashOverlay.visibility = View.GONE
                    webView.visibility = View.GONE
                    offlineView.visibility = View.VISIBLE
                }
            }
        }
    }

    private fun setupBottomBar() {
        tabHome.setOnClickListener { navigateWebView("home") }
        tabScript.setOnClickListener { navigateWebView("script") }
        tabMc.setOnClickListener { navigateWebView("mc") }
        tabClient.setOnClickListener { navigateWebView("client") }
        tabHud.setOnClickListener { showHudSheet() }
    }

    private fun navigateWebView(target: String) {
        val js = when (target) {
            "notices" -> """
                (function(){
                  var b = document.querySelector('header button[title="Thông báo"], header button[title="Announcements"]');
                  if (b) b.click();
                })();
            """.trimIndent()

            "home", "script", "mc", "client", "history", "account", "admin" -> """
                (function(){
                  if (typeof me !== 'undefined' && me && typeof draw === 'function') {
                    view = '$target';
                    var nav = document.getElementById('nav');
                    if (nav) nav.className = '';
                    draw();
                    window.scrollTo({top: 0, behavior: 'smooth'});
                  }
                })();
            """.trimIndent()

            else -> return
        }
        webView.evaluateJavascript(js, null)
    }

    private fun updateNativeTheme(dark: Boolean) {
        if (isDarkMode == dark) return
        isDarkMode = dark

        val bg = if (dark) Color.parseColor("#0B1110") else Color.parseColor("#F1F5F3")
        val pillBg = if (dark) Color.parseColor("#E6121E1C") else Color.parseColor("#E6FFFFFF")
        val pillStroke = if (dark) Color.parseColor("#332DD4BF") else Color.parseColor("#CFE6DF")

        window.statusBarColor = bg
        window.navigationBarColor = bg
        val controller = WindowInsetsControllerCompat(window, window.decorView)
        controller.isAppearanceLightStatusBars = !dark
        controller.isAppearanceLightNavigationBars = !dark

        findViewById<View>(R.id.rootContainer).setBackgroundColor(bg)
        val drawable = bottomPill.background.mutate()
        if (drawable is android.graphics.drawable.GradientDrawable) {
            drawable.setColor(pillBg)
            drawable.setStroke((1 * resources.displayMetrics.density).toInt(), pillStroke)
        }
        refreshTabColors(currentSelectedTab)
    }

    private var currentSelectedTab = "home"

    private fun updateActiveTab(viewName: String) {
        currentSelectedTab = viewName
        refreshTabColors(viewName)
    }

    private fun refreshTabColors(viewName: String) {
        val activeColor = if (isDarkMode) Color.parseColor("#2DD4BF") else Color.parseColor("#0F766E")
        val idleColor = if (isDarkMode) Color.parseColor("#99B0AA") else Color.parseColor("#5B6B67")
        val activeBg = if (isDarkMode) Color.parseColor("#173A36") else Color.parseColor("#E4F3F0")

        val items = listOf(
            Triple("home", tabHome, Pair(iconHome, labelHome)),
            Triple("script", tabScript, Pair(iconScript, labelScript)),
            Triple("mc", tabMc, Pair(iconMc, labelMc)),
            Triple("client", tabClient, Pair(iconClient, labelClient))
        )

        for ((key, container, pair) in items) {
            val active = viewName == key
            if (active) {
                val bg = android.graphics.drawable.GradientDrawable().apply {
                    cornerRadius = 18 * resources.displayMetrics.density
                    setColor(activeBg)
                }
                container.background = bg
            } else {
                container.background = null
            }
            pair.first.imageTintList = ColorStateList.valueOf(if (active) activeColor else idleColor)
            pair.second.setTextColor(if (active) activeColor else idleColor)
            pair.second.paint.isFakeBoldText = active
        }
    }

    private fun showHudSheet() {
        val dialog = BottomSheetDialog(this, R.style.Theme_TreeFoneHud_BottomSheet)
        val view = LayoutInflater.from(this).inflate(R.layout.sheet_hud_controls, null)
        dialog.setContentView(view)

        view.findViewById<TextView>(R.id.txtVersion).text = "v${BuildConfig.VERSION_NAME}"

        val swKeep = view.findViewById<MaterialSwitch>(R.id.switchKeepScreen)
        val swOverlay = view.findViewById<MaterialSwitch>(R.id.switchOverlay)
        val swNotify = view.findViewById<MaterialSwitch>(R.id.switchNotify)

        swKeep.isChecked = prefs.keepScreenOn
        swOverlay.isChecked = prefs.overlayEnabled && FloatingHudService.canDrawOverlays(this)
        swNotify.isChecked = prefs.bgNotify

        swKeep.setOnCheckedChangeListener { _, checked ->
            prefs.keepScreenOn = checked
            applyKeepScreenOn(checked)
            if (prefs.overlayEnabled && FloatingHudService.canDrawOverlays(this)) {
                FloatingHudService.start(this)
            }
            Toast.makeText(
                this,
                if (checked) "Đã bật giữ sáng màn hình" else "Đã tắt giữ sáng màn hình",
                Toast.LENGTH_SHORT
            ).show()
        }

        swOverlay.setOnCheckedChangeListener { buttonView, checked ->
            if (!buttonView.isPressed) return@setOnCheckedChangeListener
            if (checked) {
                if (FloatingHudService.canDrawOverlays(this)) {
                    prefs.overlayEnabled = true
                    FloatingHudService.start(this)
                    Toast.makeText(this, "Đã bật cửa sổ nổi TreeFone HUD!", Toast.LENGTH_SHORT).show()
                } else {
                    swOverlay.isChecked = false
                    requestOverlayPermission()
                }
            } else {
                prefs.overlayEnabled = false
                FloatingHudService.stop(this)
                Toast.makeText(this, "Đã tắt cửa sổ nổi.", Toast.LENGTH_SHORT).show()
            }
        }

        swNotify.setOnCheckedChangeListener { _, checked ->
            prefs.bgNotify = checked
            if (checked) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    val hasNotif = ContextCompat.checkSelfPermission(
                        this, Manifest.permission.POST_NOTIFICATIONS
                    ) == PackageManager.PERMISSION_GRANTED
                    if (!hasNotif) {
                        notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                    }
                }
                NoticeWorker.schedule(this)
                Toast.makeText(this, "Đã bật thông báo nền!", Toast.LENGTH_SHORT).show()
            } else {
                NoticeWorker.cancel(this)
                Toast.makeText(this, "Đã tắt thông báo nền.", Toast.LENGTH_SHORT).show()
            }
        }

        view.findViewById<View>(R.id.btnOpenDownloads).setOnClickListener {
            dialog.dismiss()
            openExternal(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        }

        view.findViewById<View>(R.id.btnReloadPage).setOnClickListener {
            dialog.dismiss()
            isPageError = false
            offlineView.visibility = View.GONE
            webView.visibility = View.VISIBLE
            webView.reload()
        }

        view.findViewById<View>(R.id.btnClearCache).setOnClickListener {
            dialog.dismiss()
            webView.clearCache(true)
            Toast.makeText(this, "Đã xoá cache & đang tải lại...", Toast.LENGTH_SHORT).show()
            loadSite()
        }

        view.findViewById<View>(R.id.btnCheckUpdates).setOnClickListener {
            dialog.dismiss()
            openExternal(Uri.parse(BuildConfig.REPO_URL))
        }

        dialog.show()
    }

    private fun requestOverlayPermission() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            Toast.makeText(
                this,
                "Bật 'Hiển thị trên ứng dụng khác' cho TreeFone Hud nhé!",
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            overlayPermissionLauncher.launch(intent)
        }
    }

    private fun applyKeepScreenOn(enabled: Boolean) {
        if (enabled) {
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    private fun enqueueDownload(
        url: String,
        userAgent: String,
        contentDisposition: String,
        mimeType: String
    ) {
        try {
            val filename = parseFilename(contentDisposition, url, mimeType)
            val cookie = CookieManager.getInstance().getCookie(url)
            val request = DownloadManager.Request(Uri.parse(url)).apply {
                setTitle(filename)
                setDescription("Đang tải từ TreeFone Hud...")
                if (!cookie.isNullOrBlank()) addRequestHeader("Cookie", cookie)
                if (userAgent.isNotBlank()) addRequestHeader("User-Agent", userAgent)
                setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
                setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, filename)
                if (mimeType.isNotBlank() && mimeType != "application/octet-stream") {
                    setMimeType(mimeType)
                }
            }
            val dm = getSystemService(Context.DOWNLOAD_SERVICE) as DownloadManager
            dm.enqueue(request)
            Toast.makeText(this, "Đang tải: $filename", Toast.LENGTH_LONG).show()
        } catch (e: Throwable) {
            Toast.makeText(this, "Không tải được file: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun parseFilename(cd: String?, url: String, mimeType: String?): String {
        if (!cd.isNullOrBlank()) {
            val utf8Match = Regex("filename\\*\\s*=\\s*UTF-8''([^;]+)", RegexOption.IGNORE_CASE).find(cd)
            if (utf8Match != null) {
                runCatching {
                    return URLDecoder.decode(utf8Match.groupValues[1].trim(), "UTF-8")
                        .replace(Regex("[/\\\\:*?\"<>|]"), "_")
                }
            }
            val plainMatch = Regex("filename\\s*=\\s*\"?([^\";]+)\"?", RegexOption.IGNORE_CASE).find(cd)
            if (plainMatch != null) {
                return plainMatch.groupValues[1].trim().replace(Regex("[/\\\\:*?\"<>|]"), "_")
            }
        }
        return URLUtil.guessFileName(url, cd, mimeType)
    }

    private fun setupBackNavigation() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                // Close drawer/popup/dropdown inside the web app first
                webView.evaluateJavascript(
                    """
                    (function(){
                      var pop = document.getElementById('pop');
                      if (pop && pop.open) { pop.close(); return 'closed'; }
                      var nav = document.getElementById('nav');
                      if (nav && nav.classList.contains('open')) { nav.classList.remove('open'); return 'closed'; }
                      var drop = document.getElementById('drop');
                      if (drop && !drop.hidden) { drop.hidden = true; if (typeof opened !== 'undefined') opened = ''; return 'closed'; }
                      if (typeof me !== 'undefined' && me && typeof view !== 'undefined' && view !== 'home') {
                        view = 'home'; if (typeof draw === 'function') draw(); return 'home';
                      }
                      return 'exit';
                    })();
                    """.trimIndent()
                ) { result ->
                    if (result != "\"exit\"") return@evaluateJavascript
                    if (webView.canGoBack()) {
                        webView.goBack()
                    } else {
                        val now = System.currentTimeMillis()
                        if (now - lastBackPressMs < 2000L) {
                            finish()
                        } else {
                            lastBackPressMs = now
                            Toast.makeText(
                                this@MainActivity,
                                "Nhấn quay lại lần nữa để thoát",
                                Toast.LENGTH_SHORT
                            ).show()
                        }
                    }
                }
            }
        })
    }

    private fun loadSite() {
        webView.loadUrl(BuildConfig.BASE_URL)
    }

    private fun openExternal(uri: Uri) {
        openExternal(Intent(Intent.ACTION_VIEW, uri))
    }

    private fun openExternal(intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            startActivity(intent)
        } catch (_: Throwable) {
            Toast.makeText(this, "Không tìm thấy ứng dụng hỗ trợ.", Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        const val EXTRA_NAV_VIEW = "extra_nav_view"
    }
}
