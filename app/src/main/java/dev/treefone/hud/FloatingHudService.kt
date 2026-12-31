package dev.treefone.hud

import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.TextView
import android.widget.Toast
import androidx.core.app.NotificationCompat
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import kotlin.math.abs

class FloatingHudService : Service() {

    private lateinit var windowManager: WindowManager
    private lateinit var prefs: AppPrefs
    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private var bubbleView: View? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleBadge: View? = null

    private var panelView: View? = null
    private var panelParams: WindowManager.LayoutParams? = null
    private var txtLatestNotice: TextView? = null
    private var btnToggleScreen: TextView? = null

    private var isPanelOpen = false
    private var isRunning = false

    private val pollRunnable = object : Runnable {
        override fun run() {
            if (!isRunning) return
            if (prefs.bgNotify) {
                serviceScope.launch {
                    val result = NoticeWorker.checkOnce(applicationContext, emitNotification = true)
                    if (result != null) {
                        if (result.latestBody.isNotBlank()) {
                            txtLatestNotice?.text = result.latestBody
                        }
                        if (result.hasNew) {
                            bubbleBadge?.visibility = View.VISIBLE
                        }
                    }
                }
            }
            handler.postDelayed(this, POLL_INTERVAL_MS)
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        prefs = AppPrefs(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            prefs.overlayEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        if (!canDrawOverlays(this)) {
            prefs.overlayEnabled = false
            stopSelf()
            return START_NOT_STICKY
        }

        if (!isRunning) {
            isRunning = true
            startAsForeground()
            showBubble()
            handler.postDelayed(pollRunnable, 4000L)
        } else {
            updateKeepScreenFlag()
        }
        return START_STICKY
    }

    override fun onDestroy() {
        isRunning = false
        handler.removeCallbacksAndMessages(null)
        serviceScope.cancel()
        removePanel()
        removeBubble()
        super.onDestroy()
    }

    private fun startAsForeground() {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        val openPi = PendingIntent.getActivity(
            this, 1, openIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val stopIntent = Intent(this, FloatingHudService::class.java).apply { action = ACTION_STOP }
        val stopPi = PendingIntent.getService(
            this, 2, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification: Notification = NotificationCompat.Builder(this, TreeFoneApp.CHANNEL_SERVICE)
            .setSmallIcon(R.drawable.ic_notif)
            .setContentTitle("TreeFone HUD đang chạy nổi")
            .setContentText("Chạm bong bóng để mở nhanh Script, Minecraft, Client & giữ sáng màn hình.")
            .setOngoing(true)
            .setSilent(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setContentIntent(openPi)
            .addAction(R.drawable.ic_close, "Tắt HUD", stopPi)
            .build()

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            )
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun baseFlags(): Int {
        var f = WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        if (prefs.keepScreenOn) {
            f = f or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        }
        return f
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showBubble() {
        if (bubbleView != null) return
        val themed = ContextThemeWrapper(this, R.style.Theme_TreeFoneHud)
        val view = LayoutInflater.from(themed).inflate(R.layout.layout_floating_bubble, null)
        bubbleBadge = view.findViewById(R.id.bubbleBadge)

        val dm = resources.displayMetrics
        val defaultX = dm.widthPixels - dpToPx(66)
        val startX = if (prefs.bubbleX in 0..dm.widthPixels) prefs.bubbleX else defaultX
        val startY = prefs.bubbleY.coerceIn(dpToPx(48), dm.heightPixels - dpToPx(120))

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            baseFlags(),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = startX
            y = startY
        }

        var downRawX = 0f
        var downRawY = 0f
        var startParamX = 0
        var startParamY = 0
        var moved = false

        view.setOnTouchListener { _, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downRawX = event.rawX
                    downRawY = event.rawY
                    startParamX = params.x
                    startParamY = params.y
                    moved = false
                    true
                }

                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downRawX).toInt()
                    val dy = (event.rawY - downRawY).toInt()
                    if (abs(dx) > 10 || abs(dy) > 10) moved = true
                    params.x = (startParamX + dx).coerceIn(0, dm.widthPixels - dpToPx(58))
                    params.y = (startParamY + dy).coerceIn(dpToPx(24), dm.heightPixels - dpToPx(80))
                    if (bubbleView != null) {
                        runCatching { windowManager.updateViewLayout(view, params) }
                    }
                    true
                }

                MotionEvent.ACTION_UP -> {
                    if (!moved) {
                        togglePanel()
                    } else {
                        snapToEdge(view, params, dm.widthPixels)
                    }
                    true
                }

                else -> false
            }
        }

        bubbleView = view
        bubbleParams = params
        runCatching { windowManager.addView(view, params) }
    }

    private fun snapToEdge(view: View, params: WindowManager.LayoutParams, screenWidth: Int) {
        val margin = dpToPx(6)
        val targetX = if (params.x + dpToPx(29) < screenWidth / 2) {
            margin
        } else {
            screenWidth - dpToPx(64)
        }
        val anim = ValueAnimator.ofInt(params.x, targetX).apply {
            duration = 200
            interpolator = DecelerateInterpolator()
            addUpdateListener {
                params.x = it.animatedValue as Int
                if (bubbleView != null) {
                    runCatching { windowManager.updateViewLayout(view, params) }
                }
            }
        }
        anim.start()
        prefs.bubbleX = targetX
        prefs.bubbleY = params.y
    }

    private fun togglePanel() {
        if (isPanelOpen) {
            removePanel()
        } else {
            bubbleBadge?.visibility = View.GONE
            showPanel()
        }
    }

    private fun showPanel() {
        if (panelView != null) return
        val themed = ContextThemeWrapper(this, R.style.Theme_TreeFoneHud)
        val view = LayoutInflater.from(themed).inflate(R.layout.layout_floating_panel, null)

        txtLatestNotice = view.findViewById(R.id.txtLatestNotice)
        btnToggleScreen = view.findViewById(R.id.btnToggleScreen)

        val savedBody = prefs.lastNoticeBody
        if (savedBody.isNotBlank()) {
            txtLatestNotice?.text = savedBody
        }
        updateScreenButtonText()

        view.findViewById<View>(R.id.btnClosePanel).setOnClickListener { removePanel() }
        txtLatestNotice?.setOnClickListener { jumpToApp("notices") }

        btnToggleScreen?.setOnClickListener {
            prefs.keepScreenOn = !prefs.keepScreenOn
            updateKeepScreenFlag()
            updateScreenButtonText()
            Toast.makeText(
                this,
                if (prefs.keepScreenOn) "Đã bật giữ sáng màn hình" else "Đã tắt giữ sáng màn hình",
                Toast.LENGTH_SHORT
            ).show()
        }

        view.findViewById<View>(R.id.chipScript).setOnClickListener { jumpToApp("script") }
        view.findViewById<View>(R.id.chipMc).setOnClickListener { jumpToApp("mc") }
        view.findViewById<View>(R.id.chipClient).setOnClickListener { jumpToApp("client") }
        view.findViewById<View>(R.id.chipHistory).setOnClickListener { jumpToApp("history") }
        view.findViewById<View>(R.id.btnOpenApp).setOnClickListener { jumpToApp("home") }

        view.findViewById<View>(R.id.btnCheckNotices).setOnClickListener {
            txtLatestNotice?.text = "Đang kiểm tra thông báo..."
            serviceScope.launch {
                val res = NoticeWorker.checkOnce(applicationContext, emitNotification = true)
                txtLatestNotice?.text = when {
                    res == null -> "Mở app đăng nhập để đồng bộ thông báo."
                    res.latestBody.isBlank() -> "Chưa có thông báo nào."
                    else -> res.latestBody
                }
            }
        }

        view.findViewById<View>(R.id.btnStopOverlay).setOnClickListener {
            prefs.overlayEnabled = false
            stopSelf()
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            baseFlags(),
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.CENTER
        }

        panelView = view
        panelParams = params
        isPanelOpen = true
        runCatching { windowManager.addView(view, params) }
    }

    private fun updateScreenButtonText() {
        btnToggleScreen?.text = if (prefs.keepScreenOn) {
            "Giữ sáng màn hình: BẬT"
        } else {
            "Giữ sáng màn hình: TẮT"
        }
    }

    private fun updateKeepScreenFlag() {
        bubbleView?.let { v ->
            bubbleParams?.let { p ->
                p.flags = baseFlags()
                runCatching { windowManager.updateViewLayout(v, p) }
            }
        }
        panelView?.let { v ->
            panelParams?.let { p ->
                p.flags = baseFlags()
                runCatching { windowManager.updateViewLayout(v, p) }
            }
        }
        updateScreenButtonText()
    }

    private fun jumpToApp(viewName: String) {
        removePanel()
        val intent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_NAV_VIEW, viewName)
        }
        startActivity(intent)
    }

    private fun removePanel() {
        panelView?.let { runCatching { windowManager.removeView(it) } }
        panelView = null
        panelParams = null
        txtLatestNotice = null
        btnToggleScreen = null
        isPanelOpen = false
    }

    private fun removeBubble() {
        bubbleView?.let { runCatching { windowManager.removeView(it) } }
        bubbleView = null
        bubbleParams = null
        bubbleBadge = null
    }

    private fun dpToPx(dp: Int): Int = (dp * resources.displayMetrics.density).toInt()

    companion object {
        private const val NOTIFICATION_ID = 7701
        private const val POLL_INTERVAL_MS = 180_000L
        const val ACTION_STOP = "dev.treefone.hud.STOP_OVERLAY"

        fun canDrawOverlays(context: Context): Boolean =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Settings.canDrawOverlays(context)
            } else {
                true
            }

        fun start(context: Context) {
            val intent = Intent(context, FloatingHudService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, FloatingHudService::class.java))
        }
    }
}
