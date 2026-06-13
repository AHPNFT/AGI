package ai.frankenai.nativeapp.overlay

import android.annotation.SuppressLint
import android.animation.ValueAnimator
import android.app.AlertDialog
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.RectF
import android.graphics.Typeface
import android.os.Build
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import ai.frankenai.nativeapp.voice.VoiceEngineManager
import ai.frankenai.nativeapp.voice.VoiceListeningService
import ai.frankenai.nativeapp.agiDataStore
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class FloatingBallState {
    LOW_POWER_LISTENING,
    WAITING_COMMAND,
    TASK_RUNNING,
    DISABLED
}

class FloatingBallService : Service() {

    private var windowManager: WindowManager? = null
    private var floatingView: View? = null
    private var params: WindowManager.LayoutParams? = null
    private var expandView: View? = null
    private var expandParams: WindowManager.LayoutParams? = null
    private var initialX = 0
    private var initialY = 0
    private var initialTouchX = 0f
    private var initialTouchY = 0f
    private var isDragging = false
    private var hasMoved = false
    private var touchStartTime = 0L

    private var ballState = FloatingBallState.DISABLED
    private var displayText = ""
    private var isExpanded = false
    private var isSpeechBarVisible = false
    private var speechBarView: View? = null
    private var speechBarParams: WindowManager.LayoutParams? = null
    private var speechBarTextView: TextView? = null

    private var currentSpeechJob: kotlinx.coroutines.Job? = null
    private val scope = CoroutineScope(Dispatchers.Main)

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        instance = this
        isRunning = true
        Log.i(TAG, "FloatingBallService onCreate")

        if (!Settings.canDrawOverlays(this)) {
            Log.w(TAG, "No overlay permission, stopping service")
            stopSelf()
            return
        }

        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        if (!ai.frankenai.nativeapp.FrankenAIApplication.isAppInForeground()) {
            createFloatingView()
        }
    }

    private fun removeFloatingView() {
        if (floatingView != null) {
            try {
                windowManager?.removeView(floatingView)
                floatingView = null
            } catch (e: Exception) {
                Log.w(TAG, "Error removing view: ${e.message}")
            }
        }
        removeExpandView()
        hideSpeechBar()
    }

    private fun removeExpandView() {
        if (expandView != null) {
            try {
                windowManager?.removeView(expandView)
                expandView = null
                isExpanded = false
            } catch (_: Exception) {}
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun createFloatingView() {
        if (floatingView != null) return

        try {
            windowManager = getSystemService(WINDOW_SERVICE) as WindowManager

            val ballView = FloatingBallView(this)

            val density = resources.displayMetrics.density
            val ballSize = (44 * density).toInt()

            val displayMetrics = resources.displayMetrics
            val screenWidth = displayMetrics.widthPixels
            val screenHeight = displayMetrics.heightPixels

            params = WindowManager.LayoutParams(
                ballSize,
                ballSize,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                        WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                        WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.START
                x = screenWidth - ballSize - 16
                y = screenHeight / 2 - ballSize / 2
            }

            floatingView = ballView

            ballView.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params?.x ?: 0
                        initialY = params?.y ?: 0
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        isDragging = false
                        hasMoved = false
                        touchStartTime = System.currentTimeMillis()
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - initialTouchX
                        val dy = event.rawY - initialTouchY
                        if (dx * dx + dy * dy > 225) {
                            isDragging = true
                            hasMoved = true
                        }
                        if (isDragging) {
                            params?.x = initialX + dx.toInt()
                            params?.y = initialY + dy.toInt()
                            try {
                                windowManager?.updateViewLayout(floatingView, params)
                            } catch (_: Exception) {}
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!hasMoved) {
                            val pressDuration = System.currentTimeMillis() - touchStartTime
                            if (pressDuration > 500) {
                                toggleQuickSettings()
                            } else {
                                openChatScreen()
                            }
                        } else {
                            val displayMetrics = resources.displayMetrics
                            val screenWidth = displayMetrics.widthPixels
                            val centerX = params?.x ?: 0
                            val ballSize = (44 * resources.displayMetrics.density).toInt()
                            if (centerX < screenWidth / 2) {
                                params?.x = 0
                            } else {
                                params?.x = screenWidth - ballSize
                            }
                            try {
                                windowManager?.updateViewLayout(floatingView, params)
                            } catch (_: Exception) {}
                        }
                        isDragging = false
                        true
                    }
                    else -> false
                }
            }

            windowManager?.addView(floatingView, params)
            Log.i(TAG, "Floating ball view added to window")
        } catch (e: Exception) {
            Log.e(TAG, "Failed to create floating ball", e)
            stopSelf()
        }
    }

    private fun toggleQuickSettings() {
        if (isExpanded) {
            removeExpandView()
        } else {
            showQuickSettings()
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showQuickSettings() {
        if (expandView != null) removeExpandView()
        if (floatingView == null) return

        val density = resources.displayMetrics.density
        val panelWidth = (200 * density).toInt()

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E01A1A2E"))
            setPadding(
                (16 * density).toInt(),
                (12 * density).toInt(),
                (16 * density).toInt(),
                (12 * density).toInt()
            )
        }

        val titleView = TextView(this).apply {
            text = "快捷设置"
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 14f
            typeface = Typeface.DEFAULT_BOLD
            setPadding(0, 0, 0, (8 * density).toInt())
        }
        layout.addView(titleView)

        val continuousListenBtn = TextView(this).apply {
            text = if (ballState != FloatingBallState.DISABLED) "关闭常驻监听" else "开启常驻监�?
            setTextColor(Color.parseColor("#4CAF50"))
            textSize = 14f
            setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
            setOnClickListener {
                toggleContinuousListen()
                removeExpandView()
            }
        }
        layout.addView(continuousListenBtn)

        val openAppBtn = TextView(this).apply {
            text = "打开AGI"
            setTextColor(Color.parseColor("#64B5F6"))
            textSize = 14f
            setPadding(0, (8 * density).toInt(), 0, (8 * density).toInt())
            setOnClickListener {
                openChatScreen()
                removeExpandView()
            }
        }
        layout.addView(openAppBtn)

        val stateLabel = TextView(this).apply {
            text = when (ballState) {
                FloatingBallState.LOW_POWER_LISTENING -> "状�? 低能耗监听中"
                FloatingBallState.WAITING_COMMAND -> "状�? 等待指令"
                FloatingBallState.TASK_RUNNING -> "状�? 执行任务�?
                FloatingBallState.DISABLED -> "状�? 未启�?
            }
            setTextColor(Color.parseColor("#999999"))
            textSize = 11f
            setPadding(0, (8 * density).toInt(), 0, 0)
        }
        layout.addView(stateLabel)

        expandParams = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            val ballX = params?.x ?: 0
            val ballY = params?.y ?: 0
            x = ballX - panelWidth - 8
            y = ballY
        }

        expandView = layout
        isExpanded = true

        try {
            windowManager?.addView(expandView, expandParams)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show quick settings: ${e.message}")
            expandView = null
            isExpanded = false
        }
    }

    private fun toggleContinuousListen() {
        scope.launch(Dispatchers.IO) {
            try {
                val dataStore = applicationContext.agiDataStore
                val key = booleanPreferencesKey("continuous_listen_enabled")
                val current = dataStore.data.first()[key] ?: false
                dataStore.edit { it[key] = !current }
                if (!current) {
                    VoiceListeningService.reloadWakeWord()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Toggle continuous listen failed: ${e.message}")
            }
        }
    }

    private fun updateBallState() {
        val view = floatingView
        if (view != null && view is FloatingBallView && view.isAttachedToWindow) {
            view.post { view.setState(ballState) }
        }
    }

    private fun openChatScreen() {
        val intent = Intent(this, ai.frankenai.nativeapp.MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        intent.putExtra("navigate_to", "chat")
        startActivity(intent)
    }

    fun showText(text: String) {
        displayText = text
        val view = floatingView
        if (view != null && view is FloatingBallView && view.isAttachedToWindow) {
            view.post { view.setDisplayText(text) }
        }
    }

    fun appendText(text: String) {
        displayText += text
        val view = floatingView
        if (view != null && view is FloatingBallView && view.isAttachedToWindow) {
            view.post { view.setDisplayText(displayText) }
        }
    }

    fun clearText() {
        displayText = ""
        val view = floatingView
        if (view != null && view is FloatingBallView && view.isAttachedToWindow) {
            view.post { view.setDisplayText("") }
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showSpeechBar(text: String) {
        if (isSpeechBarVisible && speechBarTextView != null) {
            speechBarTextView?.text = text
            return
        }

        if (floatingView == null) return
        removeExpandView()

        val density = resources.displayMetrics.density
        val screenWidth = resources.displayMetrics.widthPixels
        val maxBarHeight = (120 * density).toInt()
        val margin = (12 * density).toInt()

        val textView = TextView(this).apply {
            this.text = text
            setTextColor(Color.parseColor("#E0E0E0"))
            textSize = 13f
            setPadding(0, 0, 0, 0)
            maxLines = 5
        }
        speechBarTextView = textView

        val scrollView = ScrollView(this).apply {
            addView(textView)
        }

        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            setBackgroundColor(Color.parseColor("#E01A1A2E"))
            setPadding(
                (12 * density).toInt(),
                (8 * density).toInt(),
                (12 * density).toInt(),
                (8 * density).toInt()
            )
        }

        val indicator = View(this).apply {
            setBackgroundColor(Color.parseColor("#E53935"))
            val lp = LinearLayout.LayoutParams((3 * density).toInt(), LinearLayout.LayoutParams.MATCH_PARENT)
            lp.setMargins(0, 0, (8 * density).toInt(), 0)
            layoutParams = lp
        }
        layout.addView(indicator)
        layout.addView(scrollView, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))

        val ballY = params?.y ?: 0
        val ballSize = (44 * density).toInt()

        speechBarParams = WindowManager.LayoutParams(
            screenWidth - margin * 2,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = margin
            y = ballY - maxBarHeight - (8 * density).toInt()
        }

        speechBarView = layout
        isSpeechBarVisible = true

        try {
            windowManager?.addView(speechBarView, speechBarParams)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to show speech bar: ${e.message}")
            speechBarView = null
            isSpeechBarVisible = false
            speechBarTextView = null
        }
    }

    private fun updateSpeechBarText(text: String) {
        if (isSpeechBarVisible && speechBarTextView != null) {
            try {
                speechBarTextView?.text = text
            } catch (_: Exception) {}
        }
    }

    private fun hideSpeechBar() {
        if (speechBarView != null) {
            try {
                windowManager?.removeView(speechBarView)
            } catch (_: Exception) {}
            speechBarView = null
            speechBarTextView = null
            isSpeechBarVisible = false
        }
    }

    fun speak(text: String) {
        if (ai.frankenai.nativeapp.FrankenAIApplication.isAppInForeground()) return
        currentSpeechJob?.cancel()
        currentSpeechJob = scope.launch {
            ballState = FloatingBallState.TASK_RUNNING
            displayText = text
            updateBallState()
            showSpeechBar(text)
            try {
                VoiceEngineManager.speak(text)
                while (VoiceEngineManager.isSpeaking.value) {
                    delay(100)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Speech failed: ${e.message}")
            } finally {
                displayText = ""
                hideSpeechBar()
                ballState = FloatingBallState.LOW_POWER_LISTENING
                updateBallState()
            }
        }
    }

    fun interruptSpeech() {
        currentSpeechJob?.cancel()
        currentSpeechJob = null
        VoiceEngineManager.stopSpeaking()
        displayText = ""
        hideSpeechBar()
        ballState = FloatingBallState.LOW_POWER_LISTENING
        updateBallState()
    }

    fun setListeningState(listening: Boolean) {
        if (ai.frankenai.nativeapp.FrankenAIApplication.isAppInForeground()) return
        if (listening) {
            ballState = FloatingBallState.LOW_POWER_LISTENING
        } else {
            ballState = FloatingBallState.DISABLED
        }
        updateBallState()
    }

    fun setTaskRunning(running: Boolean) {
        if (running) {
            ballState = FloatingBallState.TASK_RUNNING
        } else if (ballState == FloatingBallState.TASK_RUNNING) {
            ballState = FloatingBallState.LOW_POWER_LISTENING
        }
        updateBallState()
    }

    fun setSpeakingState(speaking: Boolean) {
        if (speaking) {
            ballState = FloatingBallState.TASK_RUNNING
        } else if (ballState == FloatingBallState.TASK_RUNNING) {
            ballState = FloatingBallState.LOW_POWER_LISTENING
        }
        updateBallState()
    }

    fun setWaitingCommand() {
        ballState = FloatingBallState.WAITING_COMMAND
        updateBallState()
    }

    override fun onDestroy() {
        super.onDestroy()
        instance = null
        isRunning = false
        try {
            (floatingView as? FloatingBallView)?.stopAnimation()
            removeExpandView()
            hideSpeechBar()
            floatingView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {}
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (!Settings.canDrawOverlays(this)) {
            stopSelf()
            return START_NOT_STICKY
        }
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification())

        if (intent != null) {
            when (intent.action) {
                ACTION_SHOW_TEXT -> {
                    val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
                    if (text.isNotBlank()) showText(text)
                }
                ACTION_APPEND_TEXT -> {
                    val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
                    if (text.isNotBlank()) appendText(text)
                }
                ACTION_CLEAR_TEXT -> clearText()
                ACTION_SPEAK -> {
                    val text = intent.getStringExtra(EXTRA_TEXT) ?: ""
                    if (text.isNotBlank()) speak(text)
                }
            }
        }

        if (floatingView == null && !ai.frankenai.nativeapp.FrankenAIApplication.isAppInForeground()) {
            createFloatingView()
        }
        return START_STICKY
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(CHANNEL_ID, "frankenAI Floating Ball", NotificationManager.IMPORTANCE_LOW).apply {
                description = "frankenAI floating ball is running"
                setShowBadge(false)
            }
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val launchIntent = Intent(this, ai.frankenai.nativeapp.MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(this, 0, launchIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
                .setContentTitle("frankenAI")
                .setContentText("Floating ball active")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("frankenAI")
                .setContentText("Floating ball active")
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentIntent(pendingIntent)
                .setOngoing(true)
                .build()
        }
    }

    companion object {
        var isRunning = false
            private set

        var instance: FloatingBallService? = null
            private set

        private const val TAG = "FloatingBallService"
        private const val CHANNEL_ID = "agi_floating_ball"
        private const val NOTIFICATION_ID = 2001

        const val ACTION_SHOW_TEXT = "ai.frankenai.nativeapp.SHOW_TEXT"
        const val ACTION_APPEND_TEXT = "ai.frankenai.nativeapp.APPEND_TEXT"
        const val ACTION_CLEAR_TEXT = "ai.frankenai.nativeapp.CLEAR_TEXT"
        const val ACTION_SPEAK = "ai.frankenai.nativeapp.SPEAK"
        const val EXTRA_TEXT = "text"

        fun showFloatingView() {
            val inst = instance
            if (inst != null) {
                inst.createFloatingView()
            } else {
                val app = ai.frankenai.nativeapp.FrankenAIApplication.instance ?: return
                if (!Settings.canDrawOverlays(app)) return
                try {
                    val intent = Intent(app, FloatingBallService::class.java)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                        app.startForegroundService(intent)
                    } else {
                        app.startService(intent)
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "showFloatingView failed: ${e.message}")
                }
            }
        }

        fun hideFloatingView() {
            instance?.removeFloatingView()
        }

        fun setListeningState(listening: Boolean) {
            instance?.setListeningState(listening)
        }

        fun setTaskRunning(running: Boolean) {
            instance?.setTaskRunning(running)
        }

        fun setSpeakingState(speaking: Boolean) {
            instance?.setSpeakingState(speaking)
        }

        fun setWaitingCommand() {
            instance?.setWaitingCommand()
        }

        fun showText(context: android.content.Context, text: String) {
            val intent = Intent(context, FloatingBallService::class.java)
            intent.action = ACTION_SHOW_TEXT
            intent.putExtra(EXTRA_TEXT, text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun appendText(context: android.content.Context, text: String) {
            val intent = Intent(context, FloatingBallService::class.java)
            intent.action = ACTION_APPEND_TEXT
            intent.putExtra(EXTRA_TEXT, text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun clearText(context: android.content.Context) {
            if (!isRunning) return
            val intent = Intent(context, FloatingBallService::class.java)
            intent.action = ACTION_CLEAR_TEXT
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun speakText(context: android.content.Context, text: String) {
            val intent = Intent(context, FloatingBallService::class.java)
            intent.action = ACTION_SPEAK
            intent.putExtra(EXTRA_TEXT, text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun interruptSpeech() {
            instance?.interruptSpeech()
        }
    }
}

private class FloatingBallView(context: android.content.Context) : View(context) {

    private val greenColor = Color.parseColor("#4CAF50")
    private val greenLight = Color.parseColor("#81C784")
    private val orangeColor = Color.parseColor("#FF9800")
    private val orangeLight = Color.parseColor("#FFB74D")
    private val redColor = Color.parseColor("#E53935")
    private val redLight = Color.parseColor("#EF5350")
    private val grayColor = Color.parseColor("#757575")
    private val grayLight = Color.parseColor("#9E9E9E")
    private val bgColor = Color.parseColor("#1A1A2E")
    private val textColor = Color.parseColor("#E0E0E0")

    private var animProgress = 0.5f
    private var ballState = FloatingBallState.DISABLED
    private var displayText = ""

    private val density = context.resources.displayMetrics.density

    private val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = bgColor
    }

    private val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = 2f * density
    }

    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = textColor
        textSize = 9f * density
        typeface = Typeface.DEFAULT_BOLD
    }

    private val indicatorPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }

    private val animator = ValueAnimator.ofFloat(0f, 1f).apply {
        duration = 2000
        repeatMode = ValueAnimator.REVERSE
        repeatCount = ValueAnimator.INFINITE
        addUpdateListener { anim ->
            animProgress = anim.animatedValue as Float
            invalidate()
        }
    }

    init {
        setWillNotDraw(false)
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        animator.start()
    }

    fun stopAnimation() {
        animator.cancel()
    }

    fun setState(state: FloatingBallState) {
        ballState = state
        animator.duration = when (state) {
            FloatingBallState.LOW_POWER_LISTENING -> 2000L
            FloatingBallState.WAITING_COMMAND -> 800L
            FloatingBallState.TASK_RUNNING -> 600L
            FloatingBallState.DISABLED -> 3000L
        }
    }

    fun setDisplayText(text: String) {
        displayText = text
        invalidate()
    }

    private fun getActiveColor(): Int = when (ballState) {
        FloatingBallState.LOW_POWER_LISTENING -> greenColor
        FloatingBallState.WAITING_COMMAND -> orangeColor
        FloatingBallState.TASK_RUNNING -> redColor
        FloatingBallState.DISABLED -> grayColor
    }

    private fun getActiveLightColor(): Int = when (ballState) {
        FloatingBallState.LOW_POWER_LISTENING -> greenLight
        FloatingBallState.WAITING_COMMAND -> orangeLight
        FloatingBallState.TASK_RUNNING -> redLight
        FloatingBallState.DISABLED -> grayLight
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)

        val w = width.toFloat()
        val h = height.toFloat()
        val radius = w / 2f

        val activeColor = getActiveColor()
        val activeLightColor = getActiveLightColor()

        bgPaint.alpha = ((0.85f + animProgress * 0.15f) * 255).toInt()
        canvas.drawCircle(w / 2f, h / 2f, radius, bgPaint)

        borderPaint.color = activeColor
        borderPaint.alpha = ((0.5f + animProgress * 0.5f) * 255).toInt()
        canvas.drawCircle(w / 2f, h / 2f, radius - 1.5f * density, borderPaint)

        glowPaint.color = activeLightColor
        glowPaint.alpha = ((0.1f + animProgress * 0.2f) * 255).toInt()
        canvas.drawCircle(w / 2f, h / 2f, radius * 0.7f, glowPaint)

        indicatorPaint.color = activeColor
        indicatorPaint.alpha = ((0.7f + animProgress * 0.3f) * 255).toInt()

        if (displayText.isNotBlank()) {
            val maxTextWidth = w - 8f * density
            textPaint.textSize = 8f * density
            var text = displayText
            while (textPaint.measureText(text) > maxTextWidth && text.length > 1) {
                text = text.dropLast(1)
            }
            if (text != displayText) text += "�?
            val textWidth = textPaint.measureText(text)
            canvas.drawText(text, (w - textWidth) / 2f, h / 2f - (textPaint.descent() + textPaint.ascent()) / 2f, textPaint)
        } else {
            val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.FILL
                color = activeColor
                textSize = 10f * density
                typeface = Typeface.DEFAULT_BOLD
                alpha = ((0.6f + animProgress * 0.4f) * 255).toInt()
            }
            val label = when (ballState) {
                FloatingBallState.LOW_POWER_LISTENING -> "�?
                FloatingBallState.WAITING_COMMAND -> "�?
                FloatingBallState.TASK_RUNNING -> "�?
                FloatingBallState.DISABLED -> "�?
            }
            val labelWidth = labelPaint.measureText(label)
            canvas.drawText(label, (w - labelWidth) / 2f, h / 2f - (labelPaint.descent() + labelPaint.ascent()) / 2f, labelPaint)
        }
    }
}
