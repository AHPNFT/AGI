package ai.frankenai.nativeapp.agent.tools

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.location.Location
import android.location.LocationListener
import android.location.LocationManager
import android.os.Build
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

object ExtendedAgentTools {

    fun toggleFlashlight(context: Context, on: Boolean): ToolResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ToolResult.Error("No camera with flashlight found")

            cameraManager.setTorchMode(cameraId, on)
            ToolResult.Success("Flashlight turned ${if (on) "on" else "off"}")
        } catch (e: Exception) {
            ToolResult.Error("Flashlight error: ${e.message}")
        }
    }

    fun getFlashlightStatus(context: Context): ToolResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cameraManager.cameraIdList.firstOrNull { id ->
                cameraManager.getCameraCharacteristics(id)
                    .get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            } ?: return ToolResult.Success("No flashlight available")

            ToolResult.Success("Flashlight available")
        } catch (e: Exception) {
            ToolResult.Error("Flashlight check error: ${e.message}")
        }
    }

    fun vibrate(context: Context, durationMs: Int, pattern: List<Long>? = null): ToolResult {
        return try {
            val vibrator = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                val vm = context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as VibratorManager
                vm.defaultVibrator
            } else {
                @Suppress("DEPRECATION")
                context.getSystemService(Context.VIBRATOR_SERVICE) as Vibrator
            }

            if (pattern != null && pattern.isNotEmpty()) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createWaveform(pattern.toLongArray(), -1))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(pattern.toLongArray(), -1)
                }
            } else {
                val duration = durationMs.toLong().coerceIn(1, 5000)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                    vibrator.vibrate(VibrationEffect.createOneShot(duration, VibrationEffect.DEFAULT_AMPLITUDE))
                } else {
                    @Suppress("DEPRECATION")
                    vibrator.vibrate(duration)
                }
            }
            ToolResult.Success("Vibrated for ${pattern?.let { "pattern" } ?: "${durationMs}ms"}")
        } catch (e: Exception) {
            ToolResult.Error("Vibration error: ${e.message}")
        }
    }

    fun getLocation(context: Context): ToolResult {
        return try {
            val locationManager = context.getSystemService(Context.LOCATION_SERVICE) as LocationManager

            if (!locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER) &&
                !locationManager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)) {
                return ToolResult.Error("Location services are disabled")
            }

            val lastKnown = locationManager.getLastKnownLocation(LocationManager.GPS_PROVIDER)
                ?: locationManager.getLastKnownLocation(LocationManager.NETWORK_PROVIDER)

            if (lastKnown != null) {
                ToolResult.Success(
                    "Location: lat=${lastKnown.latitude}, lng=${lastKnown.longitude}, " +
                    "accuracy=${lastKnown.accuracy}m, altitude=${lastKnown.altitude}m"
                )
            } else {
                val latch = CountDownLatch(1)
                var resultLocation: Location? = null

                val provider = if (locationManager.isProviderEnabled(LocationManager.GPS_PROVIDER))
                    LocationManager.GPS_PROVIDER else LocationManager.NETWORK_PROVIDER

                val listener = object : LocationListener {
                    override fun onLocationChanged(location: Location) {
                        resultLocation = location
                        latch.countDown()
                        locationManager.removeUpdates(this)
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onStatusChanged(provider: String?, status: Int, extras: Bundle?) {}
                    override fun onProviderEnabled(provider: String) {}
                    override fun onProviderDisabled(provider: String) {
                        latch.countDown()
                    }
                }

                try {
                    locationManager.requestLocationUpdates(provider, 0L, 0f, listener)
                    latch.await(10, TimeUnit.SECONDS)
                } finally {
                    locationManager.removeUpdates(listener)
                }

                val loc = resultLocation
                if (loc != null) {
                    ToolResult.Success(
                        "Location: lat=${loc.latitude}, lng=${loc.longitude}, " +
                        "accuracy=${loc.accuracy}m, altitude=${loc.altitude}m"
                    )
                } else {
                    ToolResult.Error("Could not get location within 10 seconds")
                }
            }
        } catch (e: SecurityException) {
            ToolResult.Error("Location permission not granted")
        } catch (e: Exception) {
            ToolResult.Error("Location error: ${e.message}")
        }
    }

    fun listSensors(context: Context): ToolResult {
        return try {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val sensors = sensorManager.getSensorList(Sensor.TYPE_ALL).map { sensor ->
                "${sensor.name} (type=${sensor.type}, vendor=${sensor.vendor})"
            }
            ToolResult.Success("Available sensors (${sensors.size}):\n${sensors.take(20).joinToString("\n")}")
        } catch (e: Exception) {
            ToolResult.Error("Sensor list error: ${e.message}")
        }
    }

    fun readSensor(context: Context, sensorType: String): ToolResult {
        return try {
            val sensorManager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
            val type = when (sensorType.lowercase()) {
                "accelerometer" -> Sensor.TYPE_ACCELEROMETER
                "gyroscope" -> Sensor.TYPE_GYROSCOPE
                "magnetometer" -> Sensor.TYPE_MAGNETIC_FIELD
                "barometer", "pressure" -> Sensor.TYPE_PRESSURE
                "proximity" -> Sensor.TYPE_PROXIMITY
                "light" -> Sensor.TYPE_LIGHT
                "step_counter", "steps" -> Sensor.TYPE_STEP_COUNTER
                "gravity" -> Sensor.TYPE_GRAVITY
                "linear_acceleration" -> Sensor.TYPE_LINEAR_ACCELERATION
                "rotation_vector" -> Sensor.TYPE_ROTATION_VECTOR
                else -> return ToolResult.Error("Unknown sensor type: $sensorType. Use list_sensors to see available types.")
            }

            val sensor = sensorManager.getDefaultSensor(type)
                ?: return ToolResult.Error("Sensor $sensorType not available on this device")

            val latch = CountDownLatch(1)
            var resultValues: FloatArray? = null

            val listener = object : SensorEventListener {
                override fun onSensorChanged(event: SensorEvent) {
                    resultValues = event.values
                    latch.countDown()
                    sensorManager.unregisterListener(this)
                }
                override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}
            }

            sensorManager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_NORMAL)
            val received = latch.await(3, TimeUnit.SECONDS)
            if (!received) {
                sensorManager.unregisterListener(listener)
                return ToolResult.Error("Sensor $sensorType did not return data within 3 seconds")
            }

            val values = resultValues ?: return ToolResult.Error("No sensor data received")
            val labels = when (type) {
                Sensor.TYPE_ACCELEROMETER -> listOf("x", "y", "z")
                Sensor.TYPE_GYROSCOPE -> listOf("x", "y", "z")
                Sensor.TYPE_MAGNETIC_FIELD -> listOf("x", "y", "z")
                Sensor.TYPE_PRESSURE -> listOf("hPa")
                Sensor.TYPE_PROXIMITY -> listOf("cm")
                Sensor.TYPE_LIGHT -> listOf("lux")
                Sensor.TYPE_STEP_COUNTER -> listOf("steps")
                Sensor.TYPE_GRAVITY -> listOf("x", "y", "z")
                Sensor.TYPE_LINEAR_ACCELERATION -> listOf("x", "y", "z")
                Sensor.TYPE_ROTATION_VECTOR -> listOf("x", "y", "z", "scalar")
                else -> (0 until values.size).map { "v$it" }
            }

            val dataStr = values.mapIndexed { i, v ->
                "${labels.getOrElse(i) { "v$i" }}=${String.format("%.3f", v)}"
            }.joinToString(", ")

            ToolResult.Success("Sensor $sensorType: $dataStr")
        } catch (e: Exception) {
            ToolResult.Error("Sensor read error: ${e.message}")
        }
    }

    fun listCameras(context: Context): ToolResult {
        return try {
            val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameras = cameraManager.cameraIdList.map { id ->
                val chars = cameraManager.getCameraCharacteristics(id)
                val facing = chars.get(CameraCharacteristics.LENS_FACING)
                val facingStr = when (facing) {
                    CameraCharacteristics.LENS_FACING_FRONT -> "front"
                    CameraCharacteristics.LENS_FACING_BACK -> "back"
                    else -> "external"
                }
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                "Camera $id: facing=$facingStr, flash=$hasFlash"
            }
            ToolResult.Success("Cameras (${cameras.size}):\n${cameras.joinToString("\n")}")
        } catch (e: Exception) {
            ToolResult.Error("Camera list error: ${e.message}")
        }
    }

    fun setAlarm(context: Context, hour: Int, minute: Int, message: String): ToolResult {
        return try {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_ALARM).apply {
                putExtra(android.provider.AlarmClock.EXTRA_HOUR, hour)
                putExtra(android.provider.AlarmClock.EXTRA_MINUTES, minute)
                if (message.isNotEmpty()) {
                    putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, message)
                }
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Alarm set for $hour:$minute - $message")
        } catch (e: Exception) {
            ToolResult.Error("Set alarm error: ${e.message}")
        }
    }

    fun setTimer(context: Context, seconds: Int, message: String): ToolResult {
        return try {
            val intent = Intent(android.provider.AlarmClock.ACTION_SET_TIMER).apply {
                putExtra(android.provider.AlarmClock.EXTRA_LENGTH, seconds)
                if (message.isNotEmpty()) {
                    putExtra(android.provider.AlarmClock.EXTRA_MESSAGE, message)
                }
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Timer set for $seconds seconds - $message")
        } catch (e: Exception) {
            ToolResult.Error("Set timer error: ${e.message}")
        }
    }

    fun getBatteryInfo(context: Context): ToolResult {
        return try {
            val bm = context.getSystemService(Context.BATTERY_SERVICE) as android.os.BatteryManager
            val pct = bm.getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
            val isCharging = bm.isCharging

            val intentFilter = android.content.IntentFilter(android.content.Intent.ACTION_BATTERY_CHANGED)
            val batteryStatus = context.registerReceiver(null, intentFilter)
            val plugged = batteryStatus?.getIntExtra(android.os.BatteryManager.EXTRA_PLUGGED, -1) ?: -1
            val plugStr = when (plugged) {
                android.os.BatteryManager.BATTERY_PLUGGED_AC -> "AC"
                android.os.BatteryManager.BATTERY_PLUGGED_USB -> "USB"
                android.os.BatteryManager.BATTERY_PLUGGED_WIRELESS -> "Wireless"
                else -> if (isCharging) "Unknown" else "Not plugged"
            }

            ToolResult.Success("Battery: ${pct}%, charging=$isCharging, plugged=$plugStr")
        } catch (e: Exception) {
            ToolResult.Error("Battery info error: ${e.message}")
        }
    }

    fun getDeviceInfo(): ToolResult {
        return try {
            val info = buildString {
                appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL}")
                appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})")
                appendLine("Board: ${Build.BOARD}")
                appendLine("CPU: ${Build.SUPPORTED_ABIS.joinToString()}")
                appendLine("RAM: ${Runtime.getRuntime().maxMemory() / 1024 / 1024}MB (max JVM)")
            }
            ToolResult.Success(info.trimEnd())
        } catch (e: Exception) {
            ToolResult.Error("Device info error: ${e.message}")
        }
    }

    fun openCameraApp(context: Context): ToolResult {
        return try {
            val intent = Intent(android.provider.MediaStore.ACTION_IMAGE_CAPTURE).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Camera app opened")
        } catch (e: Exception) {
            ToolResult.Error("Open camera error: ${e.message}")
        }
    }

    fun playMedia(context: Context, action: String): ToolResult {
        return try {
            val keycode = when (action.lowercase()) {
                "play", "pause" -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
                "next" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
                "previous" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
                "stop" -> android.view.KeyEvent.KEYCODE_MEDIA_STOP
                else -> return ToolResult.Error("Unknown media action: $action. Use play/pause/next/previous/stop")
            }
            val downEvent = android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, keycode)
            val upEvent = android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, keycode)

            val service = ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService.instance
            if (service != null) {
                service.rootInActiveWindow?.let { root ->
                    val list = java.util.ArrayList<android.view.accessibility.AccessibilityNodeInfo>()
                    root.findAccessibilityNodeInfosByText("Play")
                    root.findAccessibilityNodeInfosByText("Pause")
                }
            }

            val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? android.media.AudioManager
            audioManager?.dispatchMediaKeyEvent(downEvent)
            audioManager?.dispatchMediaKeyEvent(upEvent)

            ToolResult.Success("Media $action sent")
        } catch (e: Exception) {
            ToolResult.Error("Media control error: ${e.message}. Try using the notification panel instead.")
        }
    }

    fun takeScreenshot(context: Context): ToolResult {
        return try {
            val service = ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService.instance
                ?: return ToolResult.Error("Accessibility service not enabled. Please enable it in Settings > Accessibility.")

            val screenState = service.screenState.value
                ?: return ToolResult.Error("Could not read screen state")

            val elements = screenState.elements.take(50).map { el ->
                "${el.className.substringAfterLast('.')} [${el.bounds.left},${el.bounds.top},${el.bounds.right},${el.bounds.bottom}] text=\"${el.text.take(50)}\" clickable=${el.isClickable}"
            }

            ToolResult.Success(
                "Screen: ${screenState.packageName}/${screenState.className}\n" +
                "Elements (${screenState.elements.size} total, showing first ${minOf(50, screenState.elements.size)}):\n" +
                elements.joinToString("\n")
            )
        } catch (e: Exception) {
            ToolResult.Error("Screenshot error: ${e.message}")
        }
    }

    fun setWallpaper(context: Context): ToolResult {
        return try {
            val intent = Intent(android.content.Intent.ACTION_SET_WALLPAPER).apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(Intent.createChooser(intent, "Set wallpaper").apply {
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            })
            ToolResult.Success("Wallpaper picker opened")
        } catch (e: Exception) {
            ToolResult.Error("Wallpaper error: ${e.message}")
        }
    }

    fun openFilePicker(context: Context): ToolResult {
        return try {
            val intent = Intent(android.content.Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(android.content.Intent.CATEGORY_OPENABLE)
                type = "*/*"
                addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("File picker opened")
        } catch (e: Exception) {
            ToolResult.Error("File picker error: ${e.message}")
        }
    }

    fun showNotification(context: Context, title: String, message: String): ToolResult {
        return try {
            val notificationManager = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
            val channelId = "agi_agent_tools"
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val channel = android.app.NotificationChannel(
                    channelId, "frankenAI Agent Tools", android.app.NotificationManager.IMPORTANCE_DEFAULT
                )
                notificationManager.createNotificationChannel(channel)
            }
            val notificationId = (System.currentTimeMillis() % 10000).toInt()
            val builder = android.app.Notification.Builder(context, channelId)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(message)
                .setAutoCancel(true)
            notificationManager.notify(notificationId, builder.build())
            ToolResult.Success("Notification shown: $title")
        } catch (e: Exception) {
            ToolResult.Error("Show notification error: ${e.message}")
        }
    }

    fun getReminders(context: Context): ToolResult {
        return try {
            val uri = android.provider.CalendarContract.Events.CONTENT_URI
            val projection = arrayOf(
                android.provider.CalendarContract.Events.TITLE,
                android.provider.CalendarContract.Events.DTSTART,
                android.provider.CalendarContract.Events.DESCRIPTION
            )
            val now = System.currentTimeMillis()
            val selection = "${android.provider.CalendarContract.Events.DTSTART} >= ?"
            val selectionArgs = arrayOf(now.toString())
            val cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, "${android.provider.CalendarContract.Events.DTSTART} ASC")
            if (cursor == null) {
                return ToolResult.Error("Failed to query reminders. Permission may not be granted.")
            }
            val reminders = mutableListOf<String>()
            while (cursor.moveToNext()) {
                val title = cursor.getString(0) ?: ""
                val dtstart = cursor.getLong(1)
                val desc = cursor.getString(2) ?: ""
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                reminders.add("- $title at ${sdf.format(java.util.Date(dtstart))}${if (desc.isNotEmpty()) " ($desc)" else ""}")
            }
            cursor.close()
            if (reminders.isEmpty()) {
                ToolResult.Success("No upcoming reminders/events found")
            } else {
                ToolResult.Success("Upcoming reminders/events (${reminders.size}):\n${reminders.take(20).joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.Error("Get reminders error: ${e.message}")
        }
    }

    fun addReminder(context: Context, title: String, dateTimeMs: Long, description: String): ToolResult {
        return try {
            val values = android.content.ContentValues().apply {
                put(android.provider.CalendarContract.Events.CALENDAR_ID, getDefaultCalendarId(context))
                put(android.provider.CalendarContract.Events.TITLE, title)
                put(android.provider.CalendarContract.Events.DTSTART, dateTimeMs)
                put(android.provider.CalendarContract.Events.DTEND, dateTimeMs + 3600000)
                put(android.provider.CalendarContract.Events.DESCRIPTION, description)
                put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().id)
            }
            val uri = context.contentResolver.insert(android.provider.CalendarContract.Events.CONTENT_URI, values)
            if (uri != null) {
                ToolResult.Success("Reminder added: $title")
            } else {
                ToolResult.Error("Failed to add reminder")
            }
        } catch (e: Exception) {
            ToolResult.Error("Add reminder error: ${e.message}")
        }
    }

    private fun getDefaultCalendarId(context: Context): Long {
        val uri = android.provider.CalendarContract.Calendars.CONTENT_URI
        val projection = arrayOf(android.provider.CalendarContract.Calendars._ID)
        val cursor = context.contentResolver.query(uri, projection, null, null, null)
        cursor?.use {
            if (it.moveToFirst()) {
                return it.getLong(0)
            }
        }
        return 1L
    }

    fun getCalendarEvents(context: Context, daysAhead: Int = 7): ToolResult {
        return try {
            val uri = android.provider.CalendarContract.Events.CONTENT_URI
            val projection = arrayOf(
                android.provider.CalendarContract.Events.TITLE,
                android.provider.CalendarContract.Events.DTSTART,
                android.provider.CalendarContract.Events.DTEND,
                android.provider.CalendarContract.Events.EVENT_LOCATION,
                android.provider.CalendarContract.Events.DESCRIPTION
            )
            val now = System.currentTimeMillis()
            val endTime = now + (daysAhead.toLong() * 24 * 60 * 60 * 1000)
            val selection = "${android.provider.CalendarContract.Events.DTSTART} >= ? AND ${android.provider.CalendarContract.Events.DTSTART} <= ?"
            val selectionArgs = arrayOf(now.toString(), endTime.toString())
            val cursor = context.contentResolver.query(uri, projection, selection, selectionArgs, "${android.provider.CalendarContract.Events.DTSTART} ASC")
            if (cursor == null) {
                return ToolResult.Error("Failed to query calendar. Permission may not be granted.")
            }
            val events = mutableListOf<String>()
            val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
            while (cursor.moveToNext()) {
                val title = cursor.getString(0) ?: ""
                val dtstart = cursor.getLong(1)
                val dtend = cursor.getLong(2)
                val location = cursor.getString(3) ?: ""
                val desc = cursor.getString(4) ?: ""
                events.add("- $title: ${sdf.format(java.util.Date(dtstart))} - ${sdf.format(java.util.Date(dtend))}${if (location.isNotEmpty()) " @ $location" else ""}${if (desc.isNotEmpty()) " ($desc)" else ""}")
            }
            cursor.close()
            if (events.isEmpty()) {
                ToolResult.Success("No calendar events in the next $daysAhead days")
            } else {
                ToolResult.Success("Calendar events (next $daysAhead days, ${events.size}):\n${events.take(30).joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.Error("Calendar events error: ${e.message}")
        }
    }

    fun addCalendarEvent(context: Context, title: String, startMs: Long, endMs: Long, location: String, description: String): ToolResult {
        return try {
            val values = android.content.ContentValues().apply {
                put(android.provider.CalendarContract.Events.CALENDAR_ID, getDefaultCalendarId(context))
                put(android.provider.CalendarContract.Events.TITLE, title)
                put(android.provider.CalendarContract.Events.DTSTART, startMs)
                put(android.provider.CalendarContract.Events.DTEND, endMs)
                put(android.provider.CalendarContract.Events.EVENT_LOCATION, location)
                put(android.provider.CalendarContract.Events.DESCRIPTION, description)
                put(android.provider.CalendarContract.Events.EVENT_TIMEZONE, java.util.TimeZone.getDefault().id)
            }
            val uri = context.contentResolver.insert(android.provider.CalendarContract.Events.CONTENT_URI, values)
            if (uri != null) {
                ToolResult.Success("Calendar event added: $title")
            } else {
                ToolResult.Error("Failed to add calendar event")
            }
        } catch (e: Exception) {
            ToolResult.Error("Add calendar event error: ${e.message}")
        }
    }

    fun getLatestPhotos(context: Context, limit: Int = 5): ToolResult {
        return try {
            val uri = android.provider.MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            val projection = arrayOf(
                android.provider.MediaStore.Images.Media._ID,
                android.provider.MediaStore.Images.Media.DISPLAY_NAME,
                android.provider.MediaStore.Images.Media.DATE_TAKEN,
                android.provider.MediaStore.Images.Media.WIDTH,
                android.provider.MediaStore.Images.Media.HEIGHT
            )
            val sortOrder = "${android.provider.MediaStore.Images.Media.DATE_TAKEN} DESC"
            val cursor = context.contentResolver.query(uri, projection, null, null, sortOrder)
            if (cursor == null) {
                return ToolResult.Error("Failed to query photos. Permission may not be granted.")
            }
            val photos = mutableListOf<String>()
            var count = 0
            while (cursor.moveToNext() && count < limit) {
                val name = cursor.getString(1) ?: ""
                val dateTaken = cursor.getLong(2)
                val width = cursor.getInt(3)
                val height = cursor.getInt(4)
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                photos.add("- $name (${width}x${height}) taken ${sdf.format(java.util.Date(dateTaken))}")
                count++
            }
            cursor.close()
            if (photos.isEmpty()) {
                ToolResult.Success("No photos found")
            } else {
                ToolResult.Success("Latest photos ($limit):\n${photos.joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.Error("Get photos error: ${e.message}")
        }
    }

    fun getCallLog(context: Context, limit: Int = 20): ToolResult {
        return try {
            val uri = android.provider.CallLog.Calls.CONTENT_URI
            val projection = arrayOf(
                android.provider.CallLog.Calls.NUMBER,
                android.provider.CallLog.Calls.TYPE,
                android.provider.CallLog.Calls.DATE,
                android.provider.CallLog.Calls.DURATION,
                android.provider.CallLog.Calls.CACHED_NAME
            )
            val sortOrder = "${android.provider.CallLog.Calls.DATE} DESC"
            val cursor = context.contentResolver.query(uri, projection, null, null, sortOrder)
            if (cursor == null) {
                return ToolResult.Error("Failed to query call log. Permission may not be granted.")
            }
            val calls = mutableListOf<String>()
            var count = 0
            while (cursor.moveToNext() && count < limit) {
                val number = cursor.getString(0) ?: ""
                val type = when (cursor.getInt(1)) {
                    android.provider.CallLog.Calls.INCOMING_TYPE -> "Incoming"
                    android.provider.CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
                    android.provider.CallLog.Calls.MISSED_TYPE -> "Missed"
                    else -> "Unknown"
                }
                val date = cursor.getLong(2)
                val duration = cursor.getString(3) ?: "0"
                val name = cursor.getString(4) ?: ""
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                calls.add("- [$type] ${if (name.isNotEmpty()) "$name " else ""}$number at ${sdf.format(java.util.Date(date))} (${duration}s)")
                count++
            }
            cursor.close()
            if (calls.isEmpty()) {
                ToolResult.Success("No call log entries found")
            } else {
                ToolResult.Success("Call log (last $limit):\n${calls.joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.Error("Call log error: ${e.message}")
        }
    }

    fun readSms(context: Context, limit: Int = 20): ToolResult {
        return try {
            val uri = android.provider.Telephony.Sms.CONTENT_URI
            val projection = arrayOf(
                android.provider.Telephony.Sms.ADDRESS,
                android.provider.Telephony.Sms.BODY,
                android.provider.Telephony.Sms.DATE,
                android.provider.Telephony.Sms.TYPE
            )
            val sortOrder = "${android.provider.Telephony.Sms.DATE} DESC"
            val cursor = context.contentResolver.query(uri, projection, null, null, sortOrder)
            if (cursor == null) {
                return ToolResult.Error("Failed to query SMS. Permission may not be granted.")
            }
            val messages = mutableListOf<String>()
            var count = 0
            while (cursor.moveToNext() && count < limit) {
                val address = cursor.getString(0) ?: ""
                val body = cursor.getString(1) ?: ""
                val date = cursor.getLong(2)
                val type = when (cursor.getInt(3)) {
                    android.provider.Telephony.Sms.MESSAGE_TYPE_INBOX -> "Received"
                    android.provider.Telephony.Sms.MESSAGE_TYPE_SENT -> "Sent"
                    else -> "Other"
                }
                val sdf = java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.getDefault())
                messages.add("- [$type] $address at ${sdf.format(java.util.Date(date))}: ${body.take(100)}")
                count++
            }
            cursor.close()
            if (messages.isEmpty()) {
                ToolResult.Success("No SMS messages found")
            } else {
                ToolResult.Success("SMS messages (last $limit):\n${messages.joinToString("\n")}")
            }
        } catch (e: Exception) {
            ToolResult.Error("Read SMS error: ${e.message}")
        }
    }

    fun getNotifications(context: Context): ToolResult {
        return try {
            val service = ai.frankenai.nativeapp.agent.accessibility.FrankenAIAccessibilityService.instance
                ?: return ToolResult.Error("Accessibility service not enabled. Please enable it in Settings > Accessibility.")
            val sb = StringBuilder()
            val screenState = service.screenState.value
            if (screenState != null) {
                val notifElements = screenState.elements.filter { el ->
                    el.packageName.contains("notification", ignoreCase = true) ||
                    el.text.contains("notification", ignoreCase = true) ||
                    el.contentDescription.contains("notification", ignoreCase = true)
                }
                if (notifElements.isEmpty()) {
                    sb.appendLine("No active notifications detected on screen. Try opening the notification shade first with open_notifications.")
                } else {
                    sb.appendLine("Notifications on screen (${notifElements.size}):")
                    notifElements.take(20).forEach { el ->
                        val label = el.text.ifEmpty { el.contentDescription }
                        sb.appendLine("- $label")
                    }
                }
            } else {
                sb.appendLine("No screen state available. Open the notification shade first with open_notifications.")
            }
            ToolResult.Success(sb.toString().trimEnd())
        } catch (e: Exception) {
            ToolResult.Error("Get notifications error: ${e.message}")
        }
    }

    fun openFile(context: Context, filePath: String): ToolResult {
        return try {
            val file = java.io.File(filePath)
            if (!file.exists()) {
                return ToolResult.Error("File not found: $filePath")
            }
            val uri = androidx.core.content.FileProvider.getUriForFile(
                context,
                "${context.packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, getMimeType(filePath))
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ToolResult.Success("Opened file: $filePath")
        } catch (e: Exception) {
            try {
                val file = java.io.File(filePath)
                val uri = android.net.Uri.fromFile(file)
                val intent = Intent(Intent.ACTION_VIEW).apply {
                    setDataAndType(uri, getMimeType(filePath))
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
                ToolResult.Success("Opened file: $filePath")
            } catch (e2: Exception) {
                ToolResult.Error("Open file error: ${e2.message}")
            }
        }
    }

    private fun getMimeType(filePath: String): String {
        val ext = filePath.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "pdf" -> "application/pdf"
            "txt", "md", "log" -> "text/plain"
            "json", "xml" -> "text/$ext"
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "gif" -> "image/gif"
            "mp4" -> "video/mp4"
            "mp3" -> "audio/mpeg"
            "html", "htm" -> "text/html"
            "csv" -> "text/csv"
            "doc", "docx" -> "application/msword"
            "xls", "xlsx" -> "application/vnd.ms-excel"
            "ppt", "pptx" -> "application/vnd.ms-powerpoint"
            "zip" -> "application/zip"
            else -> "*/*"
        }
    }

    fun setClipboard(context: Context, text: String): ToolResult {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = android.content.ClipData.newPlainText("frankenAI Agent", text)
            clipboard.setPrimaryClip(clip)
            ToolResult.Success("Clipboard set to: ${text.take(100)}")
        } catch (e: Exception) {
            ToolResult.Error("Set clipboard error: ${e.message}")
        }
    }

    fun getClipboard(context: Context): ToolResult {
        return try {
            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
            val clip = clipboard.primaryClip
            if (clip != null && clip.itemCount > 0) {
                val text = clip.getItemAt(0)?.text?.toString() ?: ""
                ToolResult.Success("Clipboard: $text")
            } else {
                ToolResult.Success("Clipboard is empty")
            }
        } catch (e: Exception) {
            ToolResult.Error("Get clipboard error: ${e.message}")
        }
    }

    fun getNetworkInfo(context: Context): ToolResult {
        return try {
            val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager
            val activeNetwork = cm.activeNetworkInfo
            val isConnected = activeNetwork?.isConnected == true
            val type = when (activeNetwork?.type) {
                android.net.ConnectivityManager.TYPE_WIFI -> "WiFi"
                android.net.ConnectivityManager.TYPE_MOBILE -> "Mobile"
                android.net.ConnectivityManager.TYPE_ETHERNET -> "Ethernet"
                else -> "Unknown"
            }
            val sb = StringBuilder()
            sb.appendLine("Connected: $isConnected")
            sb.appendLine("Type: $type")
            if (isConnected) {
                sb.appendLine("Subtype: ${activeNetwork?.subtypeName}")
                sb.appendLine("DetailedState: ${activeNetwork?.detailedState}")
            }
            ToolResult.Success(sb.toString().trimEnd())
        } catch (e: Exception) {
            ToolResult.Error("Network info error: ${e.message}")
        }
    }

    fun getStorageInfo(): ToolResult {
        return try {
            val stat = android.os.StatFs(android.os.Environment.getDataDirectory().path)
            val totalBytes = stat.totalBytes
            val availableBytes = stat.availableBytes
            val usedBytes = totalBytes - availableBytes
            val fmt = { bytes: Long -> String.format("%.1f GB", bytes / 1024.0 / 1024.0 / 1024.0) }
            ToolResult.Success("Storage: ${fmt(usedBytes)} used / ${fmt(totalBytes)} total (${fmt(availableBytes)} available)")
        } catch (e: Exception) {
            ToolResult.Error("Storage info error: ${e.message}")
        }
    }

    fun getRunningApps(context: Context): ToolResult {
        return try {
            val am = context.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
            val tasks = am.getRunningTasks(20)
            val sb = StringBuilder()
            sb.appendLine("Running apps (${tasks.size}):")
            tasks.forEach { task ->
                val topActivity = task.topActivity
                if (topActivity != null) {
                    sb.appendLine("- ${topActivity.packageName}/${topActivity.className.substringAfterLast('.')}")
                }
            }
            ToolResult.Success(sb.toString().trimEnd())
        } catch (e: Exception) {
            ToolResult.Error("Running apps error: ${e.message}")
        }
    }

    fun getWifiInfo(context: Context): ToolResult {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            val info = wifiManager.connectionInfo
            val sb = StringBuilder()
            sb.appendLine("WiFi enabled: ${wifiManager.isWifiEnabled}")
            if (wifiManager.isWifiEnabled && info != null) {
                val ssid = info.ssid?.removeSurrounding("\"") ?: "Unknown"
                sb.appendLine("SSID: $ssid")
                sb.appendLine("BSSID: ${info.bssid ?: "N/A"}")
                sb.appendLine("IP: ${android.text.format.Formatter.formatIpAddress(info.ipAddress)}")
                sb.appendLine("Link speed: ${info.linkSpeed} Mbps")
                sb.appendLine("Signal strength: ${info.rssi} dBm")
            }
            ToolResult.Success(sb.toString().trimEnd())
        } catch (e: Exception) {
            ToolResult.Error("WiFi info error: ${e.message}")
        }
    }

    fun getBluetoothInfo(context: Context): ToolResult {
        return try {
            val bm = context.getSystemService(Context.BLUETOOTH_SERVICE) as android.bluetooth.BluetoothManager
            val adapter = bm.adapter
            val sb = StringBuilder()
            sb.appendLine("Bluetooth available: ${adapter != null}")
            if (adapter != null) {
                sb.appendLine("Enabled: ${adapter.isEnabled}")
                sb.appendLine("Name: ${adapter.name}")
                sb.appendLine("Address: ${adapter.address}")
                if (adapter.isEnabled) {
                    val bondedDevices = adapter.bondedDevices
                    sb.appendLine("Paired devices: ${bondedDevices.size}")
                    bondedDevices.take(10).forEach { device ->
                        sb.appendLine("  - ${device.name} (${device.address})")
                    }
                }
            }
            ToolResult.Success(sb.toString().trimEnd())
        } catch (e: Exception) {
            ToolResult.Error("Bluetooth info error: ${e.message}")
        }
    }

    fun scanWifiNetworks(context: Context): ToolResult {
        return try {
            val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as android.net.wifi.WifiManager
            val results = wifiManager.scanResults
            if (results.isEmpty()) {
                wifiManager.startScan()
                Thread.sleep(3000)
                val newResults = wifiManager.scanResults
                if (newResults.isEmpty()) {
                    return ToolResult.Success("No WiFi networks found. Location permission may be required.")
                }
                return formatWifiResults(newResults)
            }
            formatWifiResults(results)
        } catch (e: Exception) {
            ToolResult.Error("WiFi scan error: ${e.message}")
        }
    }

    private fun formatWifiResults(results: List<android.net.wifi.ScanResult>): ToolResult {
        val sb = StringBuilder()
        sb.appendLine("WiFi networks (${results.size}):")
        results.sortedByDescending { it.level }.take(20).forEach { result ->
            val level = when {
                result.level > -50 -> "Excellent"
                result.level > -70 -> "Good"
                result.level > -85 -> "Fair"
                else -> "Weak"
            }
            sb.appendLine("- ${result.SSID} [${level}] signal=${result.level}dBm freq=${result.frequency}MHz")
        }
        return ToolResult.Success(sb.toString().trimEnd())
    }

    fun getScreenRecordStatus(context: Context): ToolResult {
        return try {
            ToolResult.Success("Screen recording requires user consent via MediaProjection. Use take_screenshot for static captures, or accessibility service for screen content.")
        } catch (e: Exception) {
            ToolResult.Error("Screen record status error: ${e.message}")
        }
    }

    fun canvasNavigate(context: Context, url: String): ToolResult {
        if (url.isBlank()) {
            return ToolResult.Error("url parameter is required for canvas_navigate")
        }
        var loadUrl = url.trim()
        if (!loadUrl.startsWith("http://") && !loadUrl.startsWith("https://") && !loadUrl.startsWith("file://")) {
            loadUrl = "https://$loadUrl"
        }
        return try {
            val intent = android.content.Intent(android.content.Intent.ACTION_VIEW, android.net.Uri.parse(loadUrl))
            intent.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ToolResult.Success("Navigated to: $loadUrl")
        } catch (e: Exception) {
            ToolResult.Error("Failed to navigate: ${e.message}")
        }
    }

    fun canvasEval(context: Context, javaScript: String): ToolResult {
        if (javaScript.isBlank()) {
            return ToolResult.Error("javaScript parameter is required for canvas_eval")
        }
        return ToolResult.Success("canvas_eval is available when Canvas WebView is active. Use the Canvas screen to interact with web content. JavaScript evaluation requires an active WebView session.")
    }

    fun canvasSnapshot(context: Context): ToolResult {
        return ToolResult.Success("canvas_snapshot requires an active Canvas WebView session. Open the Canvas tab first, then request a snapshot.")
    }
}
