package ai.frankenai.nativeapp.voice

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioManager
import android.os.Build
import android.os.IBinder
import android.telephony.PhoneStateListener
import android.telephony.TelephonyManager
import ai.frankenai.nativeapp.MainActivity
import ai.frankenai.nativeapp.R
import ai.frankenai.nativeapp.agent.AgentOrchestratorManager
import ai.frankenai.nativeapp.util.RuntimeLogger
import kotlinx.coroutines.*
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.booleanPreferencesKey
import ai.frankenai.nativeapp.agiDataStore

sealed class VoiceEvent {
    data class UserMessage(val text: String) : VoiceEvent()
    data class AssistantMessage(val text: String) : VoiceEvent()
    data class AssistantStreamToken(val text: String) : VoiceEvent()
}

enum class VoiceServiceState {
    STOPPED, STARTING, LISTENING, PROCESSING, SPEAKING, ERROR
}

class VoiceListeningService : Service() {

    companion object {
        private const val TAG = "VoiceListeningService"
        private const val NOTIFICATION_ID = 10002
        private const val CHANNEL_ID = "voice_listening_channel"

        private var isRunning = false
        private var scope: CoroutineScope? = null
        private var isPaused = false
        private var isDetectionLoopRunning = false
        private var instance: VoiceListeningService? = null
        private var pauseRequested = false

        private val _serviceState = MutableStateFlow(VoiceServiceState.STOPPED)
        val serviceState: StateFlow<VoiceServiceState> = _serviceState.asStateFlow()

        private val _voiceEvents = MutableSharedFlow<VoiceEvent>(extraBufferCapacity = 64)
        val voiceEvents = _voiceEvents.asSharedFlow()

        fun emitVoiceEvent(event: VoiceEvent) {
            _voiceEvents.tryEmit(event)
        }

        fun isServiceRunning(): Boolean = isRunning

        fun start(context: Context) {
            val intent = Intent(context, VoiceListeningService::class.java)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, VoiceListeningService::class.java)
            context.stopService(intent)
        }

        fun pause() {
            isPaused = true
            pauseRequested = true
            val service = instance
            if (service != null) {
                service.wakeWordDetector?.stopDetection()
                service.continuousListenJob?.cancel()
                service.isInContinuousMode = false
            }
            RuntimeLogger.i(TAG, "VoiceListeningService paused, stopDetection called")
        }

        fun resume() {
            isPaused = false
            pauseRequested = false
            RuntimeLogger.i(TAG, "VoiceListeningService resumed, detectionLoopRunning=$isDetectionLoopRunning")
            val service = instance ?: return
            if (!isDetectionLoopRunning) {
                RuntimeLogger.i(TAG, "Detection loop not running, restarting...")
                service.restartDetection()
            }
        }

        fun isPaused(): Boolean = isPaused

        fun reloadWakeWord() {
            val service = instance ?: return
            RuntimeLogger.i(TAG, "reloadWakeWord requested, restarting detection...")
            service.restartDetection()
        }
    }

    private var wakeWordDetector: WakeWordDetector? = null
    private var voiceEngine: VoiceEngine? = null
    private val serviceScope = CoroutineScope(Dispatchers.IO + SupervisorJob())
    private var isListeningForVoice = false
    private var isInContinuousMode = false
    @Volatile
    private var wakeWordTriggered = false
    private var lastVoiceActivityTime = 0L
    private val continuousListenTimeoutMs = 60000L
    private val silenceTimeoutMs = 4000L
    private var wakeWord: String = ""
    private var detectionJob: Job? = null
    private var continuousListenJob: Job? = null
    private var audioFocusLost = false
    private var isInCall = false

    @Volatile
    private var detectionGeneration = 0L

    private val audioFocusChangeListener = AudioManager.OnAudioFocusChangeListener { focusChange ->
        when (focusChange) {
            AudioManager.AUDIOFOCUS_LOSS -> {
                RuntimeLogger.i(TAG, "Audio focus lost (permanent), pausing detection")
                audioFocusLost = true
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                RuntimeLogger.i(TAG, "Audio focus lost (transient), pausing detection")
                audioFocusLost = true
                pause()
            }
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> {
                RuntimeLogger.i(TAG, "Audio focus lost (duck), continuing with lower volume")
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                if (audioFocusLost) {
                    RuntimeLogger.i(TAG, "Audio focus regained, resuming detection")
                    audioFocusLost = false
                    resume()
                }
            }
        }
    }

    private fun restartDetection() {
        RuntimeLogger.i(TAG, "[restartDetection] 重新启动检测循�? 旧generation=$detectionGeneration")
        detectionGeneration++
        val currentGen = detectionGeneration
        RuntimeLogger.i(TAG, "[restartDetection] 新generation=$currentGen")
        detectionJob?.cancel()
        detectionJob = null
        wakeWordDetector?.stopDetection()
        wakeWordDetector?.release()
        wakeWordDetector = null
        isDetectionLoopRunning = false
        serviceScope.launch {
            loadWakeWord()
            startLowPowerDetection(currentGen)
        }
    }

    @Suppress("DEPRECATION")
    private val phoneStateListener = object : PhoneStateListener() {
        override fun onCallStateChanged(state: Int, phoneNumber: String?) {
            when (state) {
                TelephonyManager.CALL_STATE_RINGING,
                TelephonyManager.CALL_STATE_OFFHOOK -> {
                    if (!isInCall) {
                        RuntimeLogger.i(TAG, "Phone call started, pausing detection")
                        isInCall = true
                        pause()
                    }
                }
                TelephonyManager.CALL_STATE_IDLE -> {
                    if (isInCall) {
                        RuntimeLogger.i(TAG, "Phone call ended, resuming detection")
                        isInCall = false
                        resume()
                    }
                }
            }
        }
    }

    private suspend fun loadWakeWord() {
        try {
            val context = applicationContext
            val dataStore = context.agiDataStore
            val wakeWordKey = stringPreferencesKey("wake_word")
            val rawValue = dataStore.data.map { it[wakeWordKey] ?: "Hi,frankenAI" }.first()
            wakeWord = rawValue.trim()
            RuntimeLogger.i(TAG, "[唤醒词] DataStore原始�? '$rawValue', trim�? '$wakeWord', 长度=${wakeWord.length}, chars=${wakeWord.map { "${it.code}" }.joinToString(",")}")
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[唤醒词] 加载失败", e)
            wakeWord = ""
        }
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        RuntimeLogger.i(TAG, "Service created")
        createNotificationChannel()
        registerAudioFocusListener()
        registerPhoneStateListener()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        RuntimeLogger.i(TAG, "Service start command received")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            startForeground(
                NOTIFICATION_ID,
                createNotification(),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
            )
        } else {
            startForeground(NOTIFICATION_ID, createNotification())
        }

        if (isRunning) {
            RuntimeLogger.i(TAG, "Service already running, checking detection loop state...")
            if (!isDetectionLoopRunning) {
                RuntimeLogger.i(TAG, "Detection loop not running, restarting...")
                serviceScope.launch {
                    loadWakeWord()
                    startLowPowerDetection()
                }
            }
            return START_STICKY
        }

        isRunning = true
        scope = serviceScope
        _serviceState.value = VoiceServiceState.STARTING

        if (ai.frankenai.nativeapp.FrankenAIApplication.isAppInForeground()) {
            isPaused = true
            RuntimeLogger.i(TAG, "App is in foreground, starting in paused mode")
        } else {
            isPaused = false
            RuntimeLogger.i(TAG, "App is in background, starting in active mode")
        }

        serviceScope.launch {
            try {
                initializeVoiceEngine()
                loadWakeWord()
                startLowPowerDetection()
                _serviceState.value = VoiceServiceState.LISTENING
                RuntimeLogger.i(TAG, "Voice listening service started (VAD+STT mode)")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "Failed to start voice listening service", e)
                _serviceState.value = VoiceServiceState.ERROR
            }
        }

        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onDestroy() {
        super.onDestroy()
        RuntimeLogger.i(TAG, "Service destroyed")
        instance = null
        isRunning = false
        isPaused = false
        isDetectionLoopRunning = false
        pauseRequested = false
        isListeningForVoice = false
        isInContinuousMode = false
        _serviceState.value = VoiceServiceState.STOPPED
        detectionJob?.cancel()
        continuousListenJob?.cancel()
        wakeWordDetector?.stopDetection()
        wakeWordDetector?.release()
        wakeWordDetector = null
        voiceEngine?.stopListening()
        unregisterAudioFocusListener()
        unregisterPhoneStateListener()
        scope?.cancel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "语音监听服务",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "保持语音监听功能运行"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        }
    }

    private fun updateNotification(text: String) {
        try {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            val notification = createNotification(text)
            manager.notify(NOTIFICATION_ID, notification)
        } catch (_: Exception) {}
    }

    private fun createNotification(statusText: String = "准备�?.."): Notification {
        val intent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            Notification.Builder(this)
        }

        return builder
            .setContentTitle("frankenAI 语音监听")
            .setContentText(statusText)
            .setSmallIcon(android.R.drawable.ic_btn_speak_now)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    private fun registerAudioFocusListener() {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val result = audioManager.requestAudioFocus(
                audioFocusChangeListener,
                AudioManager.STREAM_VOICE_CALL,
                AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
            )
            if (result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED) {
                RuntimeLogger.i(TAG, "Audio focus granted")
            } else {
                RuntimeLogger.w(TAG, "Audio focus request failed: $result")
            }
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "Failed to register audio focus listener: ${e.message}", e)
        }
    }

    private fun unregisterAudioFocusListener() {
        try {
            val audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
            audioManager.abandonAudioFocus(audioFocusChangeListener)
            RuntimeLogger.i(TAG, "Audio focus abandoned")
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "Failed to unregister audio focus listener: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun registerPhoneStateListener() {
        try {
            val telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_CALL_STATE)
            RuntimeLogger.i(TAG, "Phone state listener registered")
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "Failed to register phone state listener: ${e.message}")
        }
    }

    @Suppress("DEPRECATION")
    private fun unregisterPhoneStateListener() {
        try {
            val telephonyManager = getSystemService(Context.TELEPHONY_SERVICE) as TelephonyManager
            telephonyManager.listen(phoneStateListener, PhoneStateListener.LISTEN_NONE)
            RuntimeLogger.i(TAG, "Phone state listener unregistered")
        } catch (e: Exception) {
            RuntimeLogger.w(TAG, "Failed to unregister phone state listener: ${e.message}")
        }
    }

    private suspend fun initializeVoiceEngine() {
        VoiceEngineManager.initialize(applicationContext)
        delay(500)
        voiceEngine = VoiceEngineManager.getCurrentEngine()
        if (voiceEngine == null) {
            RuntimeLogger.e(TAG, "No voice engine available after initialization")
            return
        }
        RuntimeLogger.i(TAG, "Voice engine initialized: ${voiceEngine?.javaClass?.simpleName}")
    }

    private fun startLowPowerDetection(expectedGeneration: Long = 0) {
        if (isDetectionLoopRunning) {
            RuntimeLogger.i(TAG, "Detection loop already running, skipping")
            return
        }

        val job = serviceScope.launch {
            val myGeneration = expectedGeneration
            isDetectionLoopRunning = true
            try {
                if (!VoiceEngineManager.isEngineReady.value) {
                    RuntimeLogger.i(TAG, "[检测循环] 等待VoiceEngineManager初始�?..")
                    var waitCount = 0
                    while (!VoiceEngineManager.isEngineReady.value && waitCount < 30) {
                        delay(1000)
                        waitCount++
                    }
                    if (!VoiceEngineManager.isEngineReady.value) {
                        RuntimeLogger.w(TAG, "[检测循环] VoiceEngineManager未初始化，回退到STT循环模式")
                        isDetectionLoopRunning = false
                        startSttLoopFallback()
                        return@launch
                    }
                }

                var detector = WakeWordDetector(applicationContext)
                detector.setWakeWord(wakeWord)
                wakeWordDetector = detector

                val initialized = detector.initialize()
                if (!initialized) {
                    RuntimeLogger.w(TAG, "WakeWordDetector init failed, falling back to STT loop mode")
                    isDetectionLoopRunning = false
                    startSttLoopFallback()
                    return@launch
                }

                detector.setOnWakeWordDetected { keyword ->
                    RuntimeLogger.i(TAG, "Wake word detected by VAD+STT: '$keyword', switching to STT mode")
                    serviceScope.launch {
                        onWakeWordDetected()
                    }
                }

                RuntimeLogger.i(TAG, "[检测循环] 开始运�? generation=$myGeneration")
                updateNotification("准备�?..")

                while (serviceScope.isActive) {
                    if (myGeneration != detectionGeneration) {
                        RuntimeLogger.i(TAG, "[检测循环] generation已过�?my=$myGeneration, current=$detectionGeneration)，退出循�?)
                        break
                    }

                    if (isPaused) {
                        detector.stopDetection()
                        ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(false)
                        updateNotification("已暂�?)
                        RuntimeLogger.i(TAG, "[检测循环] 已暂停，等待恢复...")
                        while (isPaused && serviceScope.isActive) {
                            if (myGeneration != detectionGeneration) {
                                RuntimeLogger.i(TAG, "[检测循环] 暂停中generation已过期，退�?)
                                break
                            }
                            delay(200)
                        }
                        if (myGeneration != detectionGeneration) break
                        if (!serviceScope.isActive) break
                        RuntimeLogger.i(TAG, "[检测循环] 已恢复，重新开始检�?)

                        detector.release()
                        val newDetector = WakeWordDetector(applicationContext)
                        newDetector.setWakeWord(wakeWord)
                        val initOk = newDetector.initialize()
                        if (!initOk) {
                            RuntimeLogger.e(TAG, "[检测循环] 恢复后WakeWordDetector初始化失�?)
                            delay(3000)
                            continue
                        }
                        newDetector.setOnWakeWordDetected { keyword ->
                            RuntimeLogger.i(TAG, "Wake word detected by VAD+STT: '$keyword', switching to STT mode")
                            serviceScope.launch {
                                onWakeWordDetected()
                            }
                        }
                        wakeWordDetector = newDetector
                        detector = newDetector
                        delay(300)
                    }

                    if (myGeneration != detectionGeneration) break

                    if (isInContinuousMode) {
                        delay(500)
                        continue
                    }

                    if (VoiceEngineManager.isListening.value) {
                        delay(1000)
                        continue
                    }

                    val started = detector.startDetection()
                    if (!started) {
                        RuntimeLogger.w(TAG, "WakeWordDetector start failed, retrying in 5s...")
                        ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(false)
                        updateNotification("检测启动失败，重试�?..")
                        delay(5000)
                        continue
                    }

                    _serviceState.value = VoiceServiceState.LISTENING
                    ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(true)
                    updateNotification("低功耗监听中...")
                    RuntimeLogger.i(TAG, "[检测循环] 检测已启动，悬浮球设为绿色")

                    detector.detectLoop()

                    ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(false)

                    if (myGeneration != detectionGeneration) break

                    if (isInContinuousMode || wakeWordTriggered) {
                        wakeWordTriggered = false
                        RuntimeLogger.i(TAG, "[检测循环] 唤醒词触发，等待持续监听结束...")
                        while (isInContinuousMode && serviceScope.isActive) {
                            delay(500)
                        }
                        RuntimeLogger.i(TAG, "[检测循环] 持续监听结束，重新开始检�?)
                        delay(500)
                        continue
                    }

                    if (isPaused) {
                        RuntimeLogger.i(TAG, "[检测循环] 检测因暂停而停�?)
                    } else if (serviceScope.isActive) {
                        RuntimeLogger.w(TAG, "[检测循环] 异常退出，2秒后重试...")
                        delay(2000)
                    }
                }

                detector.release()
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[检测循环] 异常退�? ${e.message}", e)
            } finally {
                isDetectionLoopRunning = false
                RuntimeLogger.i(TAG, "[检测循环] 已退�? generation=$myGeneration")
            }
        }
        detectionJob = job
    }

    private suspend fun onWakeWordDetected() {
        RuntimeLogger.i(TAG, "[唤醒] 唤醒词检测成功！停止检测，切换到持续监听模�?)
        wakeWordTriggered = true
        wakeWordDetector?.stopDetection()
        ai.frankenai.nativeapp.overlay.FloatingBallService.setWaitingCommand()
        _serviceState.value = VoiceServiceState.LISTENING
        isInContinuousMode = true
        lastVoiceActivityTime = System.currentTimeMillis()

        RuntimeLogger.i(TAG, "[唤醒] 开始播�?我在'...")
        VoiceEngineManager.speak("我在")
        delay(800)
        VoiceEngineManager.stopSpeaking()
        RuntimeLogger.i(TAG, "[唤醒] '我在'播放完毕，启动持续监�?)

        continuousListenJob?.cancel()
        continuousListenJob = serviceScope.launch {
            continuousListen()
        }
    }

    private suspend fun continuousListen() {
        RuntimeLogger.i(TAG, "[持续监听] 进入持续监听模式")

        while (isInContinuousMode && serviceScope.isActive && !isPaused) {
            var commandReceived = false
            var recognizedText = ""
            var lastPartialText = ""
            var lastPartialTime = 0L
            var listenStartTime = System.currentTimeMillis()

            val callback: (VoiceResult) -> Unit = { result ->
                when (result) {
                    is VoiceResult.FinalText -> {
                        RuntimeLogger.i(TAG, "[持续监听] FinalText: '${result.text}'")
                        if (result.text.isNotBlank()) {
                            val inputText = stripWakeWord(result.text, wakeWord)
                            RuntimeLogger.i(TAG, "[持续监听] 去除唤醒词后: '$inputText'")
                            if (inputText.isNotBlank()) {
                                recognizedText = inputText
                                commandReceived = true
                                lastVoiceActivityTime = System.currentTimeMillis()
                            }
                        } else {
                            lastVoiceActivityTime = System.currentTimeMillis()
                        }
                    }
                    is VoiceResult.PartialText -> {
                        if (result.text.isNotBlank()) {
                            lastPartialText = result.text
                            lastPartialTime = System.currentTimeMillis()
                            lastVoiceActivityTime = System.currentTimeMillis()
                            RuntimeLogger.i(TAG, "[持续监听] PartialText: '${result.text}'")
                        }
                    }
                    is VoiceResult.Error -> {
                        RuntimeLogger.e(TAG, "[持续监听] STT error: ${result.message}")
                        commandReceived = true
                    }
                }
            }

            VoiceEngineManager.setVoiceCallback { result -> callback(result) }

            try {
                RuntimeLogger.i(TAG, "[持续监听] 调用 VoiceEngineManager.startListening()...")
                val listenJob = serviceScope.launch {
                    VoiceEngineManager.startListening()
                }
                listenStartTime = System.currentTimeMillis()
                RuntimeLogger.i(TAG, "[持续监听] startListening() 已在子协程中启动，等待语音输�?..")

                while (!commandReceived && isInContinuousMode && serviceScope.isActive && !isPaused) {
                    val now = System.currentTimeMillis()

                    if (lastPartialTime > 0 && (now - lastPartialTime) > silenceTimeoutMs && !commandReceived) {
                        RuntimeLogger.i(TAG, "[持续监听] 静音超时(${silenceTimeoutMs}ms)，停止当前识�?)
                        VoiceEngineManager.stopListening()
                        break
                    }

                    if ((now - listenStartTime) > continuousListenTimeoutMs && lastPartialTime == 0L) {
                        RuntimeLogger.i(TAG, "[持续监听] 总超�?${continuousListenTimeoutMs}ms)无语音输�?)
                        VoiceEngineManager.stopListening()
                        break
                    }

                    delay(100)
                }

                listenJob.cancel()
            } catch (e: Exception) {
                if (e is kotlinx.coroutines.CancellationException) {
                    RuntimeLogger.i(TAG, "[持续监听] 协程被取消（正常行为�?)
                } else {
                    RuntimeLogger.e(TAG, "[持续监听] error: ${e.message}", e)
                }
            } finally {
                VoiceEngineManager.stopListening()
            }

            if (commandReceived && recognizedText.isNotBlank()) {
                processVoiceInput(recognizedText)
                lastVoiceActivityTime = System.currentTimeMillis()
                RuntimeLogger.i(TAG, "[持续监听] 指令处理完毕，继续监听（2分钟无新指令将回到唤醒词模式�?)
            }

            if (!isInContinuousMode || isPaused || !serviceScope.isActive) break

            val silenceSinceLastActivity = System.currentTimeMillis() - lastVoiceActivityTime
            if (silenceSinceLastActivity > continuousListenTimeoutMs) {
                RuntimeLogger.i(TAG, "[持续监听] 长时间无语音输入(${silenceSinceLastActivity}ms)，回到唤醒词模式")
                break
            }

            delay(300)
        }

        exitContinuousMode()
    }

    private suspend fun exitContinuousMode() {
        isInContinuousMode = false
        RuntimeLogger.i(TAG, "[持续监听] 退出持续监听模式，回到唤醒词检�?)
    }

    private fun startSttLoopFallback() {
        RuntimeLogger.i(TAG, "Starting STT loop fallback mode")
        serviceScope.launch {
            isDetectionLoopRunning = true
            try {
                var consecutiveQuickReturns = 0
                var wakeWordDetectedInPartial = false

                while (serviceScope.isActive) {
                    if (isPaused) {
                        VoiceEngineManager.stopListening()
                        ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(false)
                        while (isPaused && serviceScope.isActive) {
                            delay(200)
                        }
                        if (!serviceScope.isActive) break
                        delay(300)
                    }

                    isListeningForVoice = true
                    var pendingAction: String? = null
                    wakeWordDetectedInPartial = false

                    val callback: (VoiceResult) -> Unit = { result ->
                        if (isListeningForVoice) {
                            when (result) {
                                is VoiceResult.FinalText -> {
                                    if (result.text.isNotBlank()) {
                                        RuntimeLogger.i(TAG, "Voice recognized (final): ${result.text}")
                                        val shouldProcess = wakeWord.isEmpty() || wakeWordDetectedInPartial || ai.frankenai.nativeapp.util.PinyinMatcher.matchesPinyin(result.text, wakeWord)
                                        if (shouldProcess) {
                                            val inputText = stripWakeWord(result.text, wakeWord)
                                            if (inputText.isNotBlank()) {
                                                pendingAction = "process:$inputText"
                                                isListeningForVoice = false
                                                VoiceEngineManager.stopListening()
                                            } else {
                                                RuntimeLogger.i(TAG, "Wake word detected, waiting for command...")
                                                pendingAction = "wait_command"
                                                isListeningForVoice = false
                                                VoiceEngineManager.stopListening()
                                            }
                                        } else {
                                            RuntimeLogger.i(TAG, "Wake word not detected: '$wakeWord' not in '${result.text}', ignoring")
                                            pendingAction = "restart"
                                            isListeningForVoice = false
                                            VoiceEngineManager.stopListening()
                                        }
                                    }
                                }
                                is VoiceResult.PartialText -> {
                                    if (!wakeWordDetectedInPartial && wakeWord.isNotEmpty() && result.text.isNotBlank()) {
                                        if (ai.frankenai.nativeapp.util.PinyinMatcher.matchesPinyin(result.text, wakeWord)) {
                                            RuntimeLogger.i(TAG, "Wake word detected in partial: ${result.text}")
                                            wakeWordDetectedInPartial = true
                                        }
                                    }
                                }
                                is VoiceResult.Error -> {
                                    RuntimeLogger.e(TAG, "Voice error: ${result.message}")
                                    pendingAction = "error"
                                    isListeningForVoice = false
                                    VoiceEngineManager.stopListening()
                                }
                            }
                        }
                    }

                    VoiceEngineManager.setVoiceCallback { result -> callback(result) }

                    if (VoiceEngineManager.isListening.value) {
                        delay(1000)
                        continue
                    }

                    ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(true)
                    val listenStartTime = System.currentTimeMillis()
                    RuntimeLogger.i(TAG, "Starting voice engine listening (fallback)...")
                    VoiceEngineManager.startListening()

                    while (isListeningForVoice && serviceScope.isActive && !isPaused) {
                        delay(100)
                    }

                    val listenDuration = System.currentTimeMillis() - listenStartTime
                    RuntimeLogger.i(TAG, "Voice engine listening ended, pendingAction=$pendingAction, duration=${listenDuration}ms")

                    ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(false)

                    if (isPaused) continue

                    if (listenDuration < 2000 && (pendingAction == null || pendingAction == "error")) {
                        consecutiveQuickReturns++
                        val backoffDelay = minOf(3000L * consecutiveQuickReturns, 15000L)
                        RuntimeLogger.w(TAG, "Listening returned quickly (${listenDuration}ms), backing off ${backoffDelay}ms")
                        delay(backoffDelay)
                    } else {
                        consecutiveQuickReturns = 0
                        when (pendingAction) {
                            "restart" -> delay(300)
                            "error" -> delay(3000)
                            "wait_command" -> {
                                RuntimeLogger.i(TAG, "Wake word detected, entering continuous listen mode...")
                                ai.frankenai.nativeapp.overlay.FloatingBallService.setWaitingCommand()
                                VoiceEngineManager.speak("我在")
                                delay(800)
                                VoiceEngineManager.stopSpeaking()
                                isInContinuousMode = true
                                lastVoiceActivityTime = System.currentTimeMillis()
                                continuousListen()
                            }
                            null -> delay(500)
                            else -> {
                                if (pendingAction!!.startsWith("process:")) {
                                    val inputText = pendingAction!!.substringAfter("process:")
                                    processVoiceInput(inputText)
                                    delay(500)
                                }
                            }
                        }
                    }

                    if (isPaused) VoiceEngineManager.stopListening()
                }
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "STT fallback loop error", e)
            } finally {
                isDetectionLoopRunning = false
                RuntimeLogger.i(TAG, "[STT fallback] 已退�?)
            }
        }
    }

    private fun stripWakeWord(text: String, wakeWord: String): String {
        if (wakeWord.isEmpty()) return text
        val stripped = text.replace(wakeWord, "", ignoreCase = true)
            .replace(Regex("[�?、\\s]+$"), "")
            .replace(Regex("^[�?、\\s]+"), "")
            .trim()
        if (stripped.isNotBlank()) return stripped
        val wakePinyin = ai.frankenai.nativeapp.util.PinyinMatcher.toPinyin(wakeWord)
        val textPinyin = ai.frankenai.nativeapp.util.PinyinMatcher.toPinyin(text)
        val pinyinStripped = textPinyin.replace(wakePinyin, "").trim()
        if (pinyinStripped.isNotBlank()) {
            val wakeCharCount = wakeWord.filter { it.code > 127 }.length
            val remaining = text.drop(wakeCharCount)
                .replace(Regex("[�?、\\s]+$"), "")
                .replace(Regex("^[�?、\\s]+"), "")
                .trim()
            if (remaining.isNotBlank()) return remaining
        }
        return ""
    }

    private suspend fun processVoiceInput(text: String) {
        _serviceState.value = VoiceServiceState.PROCESSING
        try {
            ai.frankenai.nativeapp.overlay.FloatingBallService.setTaskRunning(true)
        } catch (_: Exception) {}

        try {
            RuntimeLogger.i(TAG, "[处理] 开始处理语音输�? '$text'")
            emitVoiceEvent(VoiceEvent.UserMessage(text))

            val orchestrator = AgentOrchestratorManager.getInstance()
            if (orchestrator == null) {
                RuntimeLogger.e(TAG, "[处理] AgentOrchestrator not ready")
                emitVoiceEvent(VoiceEvent.AssistantMessage("语音助手未就绪，请稍后再�?))
                _serviceState.value = VoiceServiceState.LISTENING
                return
            }

            try {
                val prefs = applicationContext.agiDataStore.data.first()
                val cloudEnabled = prefs[booleanPreferencesKey("cloud_enabled")] ?: false
                val localModelEnabled = prefs[booleanPreferencesKey("local_model_enabled")] ?: true
                orchestrator.setCloudEnabled(cloudEnabled)
                orchestrator.setLocalModelEnabled(localModelEnabled)

                val activeCloudConfig = ai.frankenai.nativeapp.llm.cloud.CloudConfigLoader.getActiveCloudConfig()
                val apiKey = activeCloudConfig?.apiKey ?: prefs[stringPreferencesKey("cloud_api_key")] ?: ""
                val apiUrl = activeCloudConfig?.apiUrl ?: prefs[stringPreferencesKey("cloud_api_url")] ?: "https://generativelanguage.googleapis.com/v1beta"
                val cloudModel = activeCloudConfig?.model ?: prefs[stringPreferencesKey("cloud_model")] ?: "gemini-2.0-flash"
                val cloudProviderId = activeCloudConfig?.provider ?: prefs[stringPreferencesKey("cloud_provider_id")] ?: ""
                val localModelPath = if (localModelEnabled) (prefs[stringPreferencesKey("local_model_path")] ?: "") else ""

                orchestrator.updateConfig(
                    ai.frankenai.nativeapp.llm.LlmConfig(
                        localModelPath = localModelPath,
                        cloudApiKey = apiKey,
                        cloudApiUrl = apiUrl,
                        cloudModel = cloudModel,
                        cloudProviderId = cloudProviderId,
                        preferLocal = true
                    )
                )
                RuntimeLogger.i(TAG, "[处理] 配置已更�? cloudEnabled=$cloudEnabled, cloudModel=$cloudModel")
            } catch (e: Exception) {
                RuntimeLogger.e(TAG, "[处理] 更新配置失败", e)
            }

            try {
                ai.frankenai.nativeapp.overlay.FloatingBallService.interruptSpeech()
            } catch (_: Exception) {}
            VoiceEngineManager.stopSpeaking()

            RuntimeLogger.i(TAG, "[处理] 发送消息给LLM...")
            val response = StringBuilder()
            var toolCallCount = 0
            var toolResultCount = 0
            orchestrator.sendMessage(text).collect { event ->
                when (event) {
                    is ai.frankenai.nativeapp.agent.AgentEvent.Text -> {
                        response.append(event.text)
                        emitVoiceEvent(VoiceEvent.AssistantStreamToken(event.text))
                    }
                    is ai.frankenai.nativeapp.agent.AgentEvent.Token -> {
                        response.append(event.text)
                    }
                    is ai.frankenai.nativeapp.agent.AgentEvent.ToolCalling -> {
                        toolCallCount++
                        RuntimeLogger.i(TAG, "[处理] 工具调用: ${event.name} (${toolCallCount})")
                        try { ai.frankenai.nativeapp.overlay.FloatingBallService.setTaskRunning(true) } catch (_: Exception) {}
                    }
                    is ai.frankenai.nativeapp.agent.AgentEvent.ToolResult -> {
                        toolResultCount++
                        RuntimeLogger.i(TAG, "[处理] 工具结果: ${event.name} (${toolResultCount})")
                    }
                    is ai.frankenai.nativeapp.agent.AgentEvent.Error -> {
                        RuntimeLogger.e(TAG, "[处理] Agent错误: ${event.message}")
                    }
                }
            }
            RuntimeLogger.i(TAG, "[处理] LLM处理完毕 (工具调用=${toolCallCount}, 工具结果=${toolResultCount})")

            val replyText = response.toString().trim()
            RuntimeLogger.i(TAG, "[处理] LLM回复(${replyText.length}�?: '${replyText.take(100)}'")

            if (replyText.isNotEmpty()) {
                emitVoiceEvent(VoiceEvent.AssistantMessage(replyText))

                val speechChunks = simplifyForSpeech(replyText)
                val autoSpeak = try {
                    applicationContext.agiDataStore.data.map { it[booleanPreferencesKey("voice_output_enabled")] ?: true }.first()
                } catch (_: Exception) { true }
                RuntimeLogger.i(TAG, "[处理] TTS�?{speechChunks.size}段播�? 自动朗读=$autoSpeak")
                _serviceState.value = VoiceServiceState.SPEAKING
                try { ai.frankenai.nativeapp.overlay.FloatingBallService.setTaskRunning(true) } catch (_: Exception) {}
                try { ai.frankenai.nativeapp.overlay.FloatingBallService.showText(applicationContext, replyText) } catch (_: Exception) {}
                if (autoSpeak) {
                    for (chunk in speechChunks) {
                        VoiceEngineManager.speak(chunk)
                        while (VoiceEngineManager.isSpeaking.value) {
                            delay(100)
                        }
                        delay(200)
                    }
                    VoiceEngineManager.stopSpeaking()
                    delay(500)
                }
                try { ai.frankenai.nativeapp.overlay.FloatingBallService.clearText(applicationContext) } catch (_: Exception) {}
            } else {
                RuntimeLogger.w(TAG, "[处理] LLM回复为空")
                emitVoiceEvent(VoiceEvent.AssistantMessage("抱歉，我无法处理这个请求�?))
            }

            RuntimeLogger.i(TAG, "[处理] 处理完成，恢复监听，isInContinuousMode=$isInContinuousMode")
            lastVoiceActivityTime = System.currentTimeMillis()
            _serviceState.value = VoiceServiceState.LISTENING
            try { ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(true) } catch (_: Exception) {}
        } catch (e: Exception) {
            RuntimeLogger.e(TAG, "[处理] 处理语音输入失败", e)
            emitVoiceEvent(VoiceEvent.AssistantMessage("处理出错: ${e.message}"))
            lastVoiceActivityTime = System.currentTimeMillis()
            _serviceState.value = VoiceServiceState.LISTENING
            try { ai.frankenai.nativeapp.overlay.FloatingBallService.setListeningState(true) } catch (_: Exception) {}
        }
    }

    private fun simplifyForSpeech(text: String): List<String> {
        val thinkStart = "\uDBB8\uDC36"
        val thinkEnd = "\uDBB8\uDC37"
        val cleaned = text
            .replace(Regex(Regex.escape(thinkStart) + "[\\s\\S]*?" + Regex.escape(thinkEnd)), "")
            .replace(Regex("<think[^>]*>[\\s\\S]*?</think>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("<thinking[^>]*>[\\s\\S]*?</thinking>", setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)), "")
            .replace(Regex("\\[\\w+:.*?\\]"), "")
            .replace(Regex("<<tool_call:.*?>>"), "")
            .replace(Regex("\\*\\*(.*?)\\*\\*"), "$1")
            .replace(Regex("```[\\s\\S]*?```"), "")
            .replace(Regex("`([^`]+)`"), "$1")
            .replace(Regex("#+\\s*"), "")
            .replace(Regex("\\n{2,}"), ". ")
            .replace(Regex("\\n"), ". ")
            .replace(Regex("\\s+"), " ")
            .trim()

        val chunks = mutableListOf<String>()
        var remaining = cleaned
        while (remaining.isNotEmpty()) {
            if (remaining.length <= 200) {
                chunks.add(remaining)
                break
            }
            val cutPoint = remaining.lastIndexOf('�?, 200)
                .takeIf { it > 100 }
                ?: remaining.lastIndexOf('.', 200)
                    .takeIf { it > 100 }
                ?: remaining.lastIndexOf('�?, 200)
                    .takeIf { it > 100 }
                ?: remaining.lastIndexOf(',', 200)
                    .takeIf { it > 100 }
                ?: remaining.lastIndexOf(' ', 200)
                    .takeIf { it > 100 }
                ?: 200
            chunks.add(remaining.substring(0, cutPoint + 1).trim())
            remaining = remaining.substring(cutPoint + 1).trim()
        }
        return chunks
    }
}
