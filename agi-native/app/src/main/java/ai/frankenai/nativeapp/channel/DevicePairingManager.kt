package ai.frankenai.nativeapp.channel

import android.content.Context
import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class DevicePairingRequest(
    val requestId: String = UUID.randomUUID().toString(),
    val deviceId: String,
    val deviceName: String,
    val deviceType: DeviceType,
    val role: DeviceRole,
    val requestedScopes: List<String>,
    val ipAddress: String,
    val createdAt: Long = System.currentTimeMillis(),
    val expiresAt: Long = System.currentTimeMillis() + (60 * 60 * 1000)
)

data class PairedDevice(
    val deviceId: String,
    val deviceName: String,
    val deviceType: DeviceType,
    val role: DeviceRole,
    val approvedScopes: List<String>,
    val token: String,
    val pairedAt: Long = System.currentTimeMillis(),
    val lastConnectedAt: Long = 0
)

enum class DeviceType {
    IOS, ANDROID, MACOS, WINDOWS, LINUX, HEADLESS
}

enum class DeviceRole {
    NODE, OPERATOR, BROWSER, CONTROL_UI, WEBCHAT
}

data class DevicePairingConfig(
    val autoApproveCidrs: List<String> = emptyList(),
    val pendingExpirationMs: Long = 60 * 60 * 1000,
    val maxPendingRequests: Int = 10
)

interface DevicePairingManager {
    suspend fun createPairingRequest(request: DevicePairingRequest): DevicePairingRequest?
    suspend fun listPendingRequests(): List<DevicePairingRequest>
    suspend fun approveDevice(requestId: String): PairedDevice?
    suspend fun rejectDevice(requestId: String): Boolean
    suspend fun listPairedDevices(): List<PairedDevice>
    suspend fun removeDevice(deviceId: String): Boolean
    suspend fun updateDeviceScopes(deviceId: String, newScopes: List<String>): Boolean
    fun isAutoApprovable(request: DevicePairingRequest): Boolean
    suspend fun generateSetupCode(deviceId: String): String
    suspend fun validateSetupCode(code: String): DevicePairingRequest?
}

class AGIDevicePairingManager(private val context: Context) : DevicePairingManager {
    
    companion object {
        private const val TAG = "AGIDevicePairingManager"
        private const val DEVICES_DIR_NAME = "devices"
        private const val PENDING_FILE = "pending.json"
        private const val PAIRED_FILE = "paired.json"
    }
    
    private val devicesDir: File
        get() {
            val dir = File(context.filesDir, DEVICES_DIR_NAME)
            if (!dir.exists()) {
                dir.mkdirs()
            }
            return dir
        }
    
    private val pendingFile: File
        get() = File(devicesDir, PENDING_FILE)
    
    private val pairedFile: File
        get() = File(devicesDir, PAIRED_FILE)
    
    private val config = DevicePairingConfig()
    private val setupCodes = mutableMapOf<String, DevicePairingRequest>()
    
    override suspend fun createPairingRequest(request: DevicePairingRequest): DevicePairingRequest? = withContext(Dispatchers.IO) {
        if (isAutoApprovable(request)) {
            val pairedDevice = PairedDevice(
                deviceId = request.deviceId,
                deviceName = request.deviceName,
                deviceType = request.deviceType,
                role = request.role,
                approvedScopes = emptyList(),
                token = generateToken()
            )
            addPairedDevice(pairedDevice)
            return@withContext request
        }
        
        val pendingRequests = loadPendingRequests()
        
        val existingIndex = pendingRequests.indexOfFirst { it.deviceId == request.deviceId }
        if (existingIndex >= 0) {
            val updated = pendingRequests.toMutableList()
            updated[existingIndex] = request
            savePendingRequests(updated)
            return@withContext request
        }
        
        if (pendingRequests.size >= config.maxPendingRequests) {
            val pruned = pendingRequests.filter { it.expiresAt > System.currentTimeMillis() }
            if (pruned.size >= config.maxPendingRequests) {
                Log.w(TAG, "Max pending requests reached")
                return@withContext null
            }
            savePendingRequests(pruned)
        }
        
        val updated = pendingRequests.toMutableList()
        updated.add(request)
        savePendingRequests(updated)
        
        request
    }
    
    override suspend fun listPendingRequests(): List<DevicePairingRequest> = withContext(Dispatchers.IO) {
        val pending = loadPendingRequests()
        val valid = pending.filter { it.expiresAt > System.currentTimeMillis() }
        if (valid.size != pending.size) {
            savePendingRequests(valid)
        }
        valid
    }
    
    override suspend fun approveDevice(requestId: String): PairedDevice? = withContext(Dispatchers.IO) {
        val pending = loadPendingRequests()
        val request = pending.find { it.requestId == requestId }
        
        if (request == null) {
            Log.w(TAG, "Pairing request not found: $requestId")
            return@withContext null
        }
        
        val pairedDevice = PairedDevice(
            deviceId = request.deviceId,
            deviceName = request.deviceName,
            deviceType = request.deviceType,
            role = request.role,
            approvedScopes = request.requestedScopes,
            token = generateToken()
        )
        
        addPairedDevice(pairedDevice)
        
        val updated = pending.filter { it.requestId != requestId }
        savePendingRequests(updated)
        
        Log.i(TAG, "Device approved: ${request.deviceName}")
        pairedDevice
    }
    
    override suspend fun rejectDevice(requestId: String): Boolean = withContext(Dispatchers.IO) {
        val pending = loadPendingRequests()
        val updated = pending.filter { it.requestId != requestId }
        
        if (updated.size == pending.size) {
            return@withContext false
        }
        
        savePendingRequests(updated)
        Log.i(TAG, "Device rejected: $requestId")
        true
    }
    
    override suspend fun listPairedDevices(): List<PairedDevice> = withContext(Dispatchers.IO) {
        loadPairedDevices()
    }
    
    override suspend fun removeDevice(deviceId: String): Boolean = withContext(Dispatchers.IO) {
        val devices = loadPairedDevices()
        val updated = devices.filter { it.deviceId != deviceId }
        
        if (updated.size == devices.size) {
            return@withContext false
        }
        
        savePairedDevices(updated)
        Log.i(TAG, "Device removed: $deviceId")
        true
    }
    
    override suspend fun updateDeviceScopes(deviceId: String, newScopes: List<String>): Boolean = withContext(Dispatchers.IO) {
        val devices = loadPairedDevices()
        val device = devices.find { it.deviceId == deviceId }
        
        if (device == null) {
            return@withContext false
        }
        
        val updated = devices.map {
            if (it.deviceId == deviceId) {
                it.copy(approvedScopes = newScopes)
            } else {
                it
            }
        }
        
        savePairedDevices(updated)
        Log.i(TAG, "Device scopes updated: $deviceId")
        true
    }
    
    override fun isAutoApprovable(request: DevicePairingRequest): Boolean {
        if (request.role != DeviceRole.NODE) {
            return false
        }
        
        if (request.requestedScopes.isNotEmpty()) {
            return false
        }
        
        for (cidr in config.autoApproveCidrs) {
            if (isIpInCidr(request.ipAddress, cidr)) {
                return true
            }
        }
        
        return false
    }
    
    override suspend fun generateSetupCode(deviceId: String): String = withContext(Dispatchers.IO) {
        val code = UUID.randomUUID().toString().take(8).uppercase()
        val request = DevicePairingRequest(
            deviceId = deviceId,
            deviceName = "Unknown Device",
            deviceType = DeviceType.ANDROID,
            role = DeviceRole.NODE,
            requestedScopes = emptyList(),
            ipAddress = "unknown"
        )
        setupCodes[code] = request
        code
    }
    
    override suspend fun validateSetupCode(code: String): DevicePairingRequest? = withContext(Dispatchers.IO) {
        val request = setupCodes[code]
        if (request != null && request.expiresAt > System.currentTimeMillis()) {
            setupCodes.remove(code)
            return@withContext request
        }
        null
    }
    
    private fun loadPendingRequests(): List<DevicePairingRequest> {
        return try {
            if (pendingFile.exists()) {
                val json = pendingFile.readText()
                val array = org.json.JSONArray(json)
                (0 until array.length()).map { index ->
                    val obj = array.getJSONObject(index)
                    DevicePairingRequest(
                        requestId = obj.getString("requestId"),
                        deviceId = obj.getString("deviceId"),
                        deviceName = obj.getString("deviceName"),
                        deviceType = DeviceType.valueOf(obj.getString("deviceType")),
                        role = DeviceRole.valueOf(obj.getString("role")),
                        requestedScopes = parseStringList(obj, "requestedScopes"),
                        ipAddress = obj.getString("ipAddress"),
                        createdAt = obj.getLong("createdAt"),
                        expiresAt = obj.getLong("expiresAt")
                    )
                }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load pending requests", e)
            emptyList()
        }
    }
    
    private fun savePendingRequests(requests: List<DevicePairingRequest>) {
        try {
            val array = org.json.JSONArray()
            for (request in requests) {
                val obj = JSONObject().apply {
                    put("requestId", request.requestId)
                    put("deviceId", request.deviceId)
                    put("deviceName", request.deviceName)
                    put("deviceType", request.deviceType.name)
                    put("role", request.role.name)
                    put("requestedScopes", org.json.JSONArray(request.requestedScopes))
                    put("ipAddress", request.ipAddress)
                    put("createdAt", request.createdAt)
                    put("expiresAt", request.expiresAt)
                }
                array.put(obj)
            }
            pendingFile.writeText(array.toString(2))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save pending requests", e)
        }
    }
    
    private fun loadPairedDevices(): List<PairedDevice> {
        return try {
            if (pairedFile.exists()) {
                val json = pairedFile.readText()
                val array = org.json.JSONArray(json)
                (0 until array.length()).map { index ->
                    val obj = array.getJSONObject(index)
                    PairedDevice(
                        deviceId = obj.getString("deviceId"),
                        deviceName = obj.getString("deviceName"),
                        deviceType = DeviceType.valueOf(obj.getString("deviceType")),
                        role = DeviceRole.valueOf(obj.getString("role")),
                        approvedScopes = parseStringList(obj, "approvedScopes"),
                        token = obj.getString("token"),
                        pairedAt = obj.getLong("pairedAt"),
                        lastConnectedAt = obj.optLong("lastConnectedAt", 0)
                    )
                }
            } else {
                emptyList()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to load paired devices", e)
            emptyList()
        }
    }
    
    private fun addPairedDevice(device: PairedDevice) {
        val devices = loadPairedDevices().toMutableList()
        devices.add(device)
        savePairedDevices(devices)
    }
    
    private fun savePairedDevices(devices: List<PairedDevice>) {
        try {
            val array = org.json.JSONArray()
            for (device in devices) {
                val obj = JSONObject().apply {
                    put("deviceId", device.deviceId)
                    put("deviceName", device.deviceName)
                    put("deviceType", device.deviceType.name)
                    put("role", device.role.name)
                    put("approvedScopes", org.json.JSONArray(device.approvedScopes))
                    put("token", device.token)
                    put("pairedAt", device.pairedAt)
                    put("lastConnectedAt", device.lastConnectedAt)
                }
                array.put(obj)
            }
            pairedFile.writeText(array.toString(2))
        } catch (e: Exception) {
            Log.e(TAG, "Failed to save paired devices", e)
        }
    }
    
    private fun parseStringList(obj: JSONObject, key: String): List<String> {
        return try {
            val array = obj.getJSONArray(key)
            (0 until array.length()).map { index -> array.getString(index) }
        } catch (e: Exception) {
            emptyList()
        }
    }
    
    private fun generateToken(): String {
        return UUID.randomUUID().toString()
    }
    
    private fun isIpInCidr(ip: String, cidr: String): Boolean {
        return try {
            val parts = cidr.split("/")
            if (parts.size != 2) return false
            
            val networkIp = parts[0]
            val prefixLength = parts[1].toInt()
            
            val ipLong = ipToLong(ip)
            val networkLong = ipToLong(networkIp)
            val mask = (-1 shl (32 - prefixLength))
            
            (ipLong and mask.toLong()) == (networkLong and mask.toLong())
        } catch (e: Exception) {
            false
        }
    }
    
    private fun ipToLong(ip: String): Long {
        val parts = ip.split(".")
        if (parts.size != 4) return 0
        
        return parts.foldIndexed(0L) { index, acc, part ->
            acc or (part.toLong() shl (24 - index * 8))
        }
    }
}
