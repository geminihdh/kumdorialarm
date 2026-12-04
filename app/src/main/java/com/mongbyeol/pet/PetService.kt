package com.mongbyeol.pet

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager

/** 다른 앱 위에 캐릭터를 띄우는 서비스 (PC 버전의 트레이 아이콘 역할은 알림이 대신한다) */
class PetService : Service() {

    private lateinit var wm: WindowManager
    private lateinit var settings: Settings
    private val views = LinkedHashMap<String, PetView>()
    private val params = HashMap<String, WindowManager.LayoutParams>()
    private val handler = Handler(Looper.getMainLooper())
    private var hidden = false
    private var lastActive = SystemClock.uptimeMillis()
    private var lastChatter = SystemClock.uptimeMillis()
    private var wasAsleep: Boolean? = null

    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            lastActive = SystemClock.uptimeMillis()
        }
    }

    private var syncCount = 0
    private val syncing = java.util.concurrent.atomic.AtomicBoolean(false)

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            if (++syncCount % 4 == 0) syncCloud()   // 15초 x 4 = 1분마다
            handler.postDelayed(this, 15_000)
        }
    }

    /** 구글시트 공유가 켜져 있으면 다른 사람이 바꾼 캐릭터를 가져와 다시 그린다 */
    private fun syncCloud() {
        if (settings.cloudUrl.isBlank() || !syncing.compareAndSet(false, true)) return
        val app = applicationContext
        Thread {
            val changed = try { Cloud.sync(app) } catch (e: Exception) { false }
            syncing.set(false)
            if (changed) handler.post {
                if (!running) return@post
                settings = Settings(this)
                buildViews()
                wasAsleep = null
                tick()
            }
        }.start()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        running = true
        wm = getSystemService(WINDOW_SERVICE) as WindowManager
        settings = Settings(this)
        createChannel()
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTI_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTI_ID, n)
        }
        val f = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_ON)
            addAction(Intent.ACTION_USER_PRESENT)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, f, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(screenReceiver, f)
        }
        buildViews()
        handler.postDelayed(ticker, 1_000)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> { stopSelf(); return START_NOT_STICKY }
            ACTION_TOGGLE -> toggle()
            ACTION_RELOAD -> { settings = Settings(this); buildViews(); wasAsleep = null; tick() }
        }
        return START_STICKY
    }

    override fun onDestroy() {
        running = false
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(screenReceiver) } catch (_: Exception) {}
        removeViews()
        super.onDestroy()
    }

    // ---------- 캐릭터 창 ----------

    private fun removeViews() {
        for (v in views.values) {
            try { wm.removeView(v) } catch (_: Exception) {}
        }
        views.clear()
        params.clear()
    }

    private fun buildViews() {
        removeViews()
        val density = resources.displayMetrics.density
        val sizePx = (settings.sizeDp * density).toInt()
        val all = settings.chars
        CustomChar.loadAll(this, all)
        val pets = all.filter { it.show && (it.kind != "custom" || CustomChar.sprite(it.id) != null) }
        val dm = resources.displayMetrics
        pets.forEachIndexed { i, ch ->
            val v = PetView(this, ch, sizePx, true)
            v.amp = when (settings.motion) { 0 -> 0.5f; 2 -> 1.6f; else -> 1f }
            v.captionsOn = settings.captions
            v.alpha = settings.opacity / 100f
            v.visibility = if (hidden) View.GONE else View.VISIBLE
            val lp = WindowManager.LayoutParams(
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.WRAP_CONTENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT,
            )
            lp.gravity = Gravity.TOP or Gravity.START
            val sx = settings.posX(ch.id)
            val sy = settings.posY(ch.id)
            val defX = dm.widthPixels - v.contentW() * (i + 1)
            val defY = dm.heightPixels - v.contentH() - (120 * density).toInt()
            lp.x = clamp(if (sx >= 0) sx else defX, 0, dm.widthPixels - v.contentW())
            lp.y = clamp(if (sy >= 0) sy else defY, 0, dm.heightPixels - v.contentH())
            v.onDrag = { dx, dy ->
                lp.x = clamp(lp.x + dx, 0, dm.widthPixels - v.contentW())
                lp.y = clamp(lp.y + dy, 0, dm.heightPixels - v.contentH())
                try { wm.updateViewLayout(v, lp) } catch (_: Exception) {}
            }
            v.onDragEnd = { settings.savePos(ch.id, lp.x, lp.y) }
            v.onTouched = { lastActive = SystemClock.uptimeMillis() }
            try {
                wm.addView(v, lp)
                views[ch.id] = v
                params[ch.id] = lp
            } catch (_: Exception) {
                // 다른 앱 위에 표시 권한이 없으면 추가되지 않는다
            }
        }
        if (views.isEmpty()) {
            // 보여줄 캐릭터가 없거나 권한이 없으면 서비스 종료
            if (pets.isNotEmpty()) stopSelf()
        }
    }

    private fun clamp(v: Int, lo: Int, hi: Int): Int = v.coerceIn(lo, maxOf(lo, hi))

    private fun toggle() {
        hidden = !hidden
        for (v in views.values) v.visibility = if (hidden) View.GONE else View.VISIBLE
        (getSystemService(NOTIFICATION_SERVICE) as NotificationManager).notify(NOTI_ID, buildNotification())
    }

    // ---------- 근무/졸음 판단 ----------

    private fun tick() {
        val work = settings.isWorkTime()
        val idle = settings.idleMin > 0 &&
            SystemClock.uptimeMillis() - lastActive > settings.idleMin * 60_000L
        val asleep = !work || idle
        val prev = wasAsleep
        for (v in views.values) v.asleep = asleep
        if (prev != null && prev != asleep && !hidden) {
            val msg = when {
                !asleep -> Lines.goWork.random()
                !work -> Lines.goSleep.random()
                else -> Lines.napping.random()
            }
            views.values.firstOrNull()?.say(msg, 4500)
        } else if (!asleep && !hidden && settings.captions &&
            SystemClock.uptimeMillis() - lastChatter > 90_000
        ) {
            lastChatter = SystemClock.uptimeMillis()
            val v = views.values.toList().randomOrNull()
            v?.say(Lines.work.random())
        }
        wasAsleep = asleep
    }

    // ---------- 알림(트레이 대용) ----------

    private fun createChannel() {
        val nm = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "펫 실행 중", NotificationManager.IMPORTANCE_LOW),
        )
    }

    private fun serviceIntent(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code,
            Intent(this, PetService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

    private fun buildNotification(): Notification {
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, SettingsActivity::class.java),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat)
            .setContentTitle("캐릭터들이 함께 있어요")
            .setContentText(if (hidden) "지금은 숨겨져 있어요" else "화면 위에서 놀고 있어요")
            .setContentIntent(open)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, if (hidden) "보이기" else "숨기기", serviceIntent(ACTION_TOGGLE, 1)).build())
            .addAction(Notification.Action.Builder(null, "설정", open).build())
            .addAction(Notification.Action.Builder(null, "종료", serviceIntent(ACTION_STOP, 2)).build())
            .build()
    }

    companion object {
        const val ACTION_STOP = "com.mongbyeol.pet.STOP"
        const val ACTION_TOGGLE = "com.mongbyeol.pet.TOGGLE"
        const val ACTION_RELOAD = "com.mongbyeol.pet.RELOAD"
        private const val CHANNEL = "pet"
        private const val NOTI_ID = 11
        @Volatile var running = false

        fun start(ctx: Context) {
            ctx.startForegroundService(Intent(ctx, PetService::class.java))
        }

        fun stop(ctx: Context) {
            ctx.stopService(Intent(ctx, PetService::class.java))
        }

        /** 설정이 바뀌면 실행 중인 서비스에 알려 새로 그리게 한다 */
        fun reload(ctx: Context) {
            if (running) {
                ctx.startService(Intent(ctx, PetService::class.java).setAction(ACTION_RELOAD))
            }
        }
    }
}
