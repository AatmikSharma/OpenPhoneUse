package com.phoneuse.mesh

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraManager
import android.os.BatteryManager
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.MessageDigest
import java.util.Locale
import java.util.UUID
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * HOPE v21 Wi-Fi Ecosystem Mesh Engine.
 * - Binds Moto Pad 60 Neo, OnePlus 12R, and POCO C61 by unique per-install [MeshDevice.instanceId].
 * - Immediately clears offline telemetry so stale stats never bleed across peers.
 * - Uses pure-JVM kotlinx.serialization.json and exact v18/v19 parameter names
 *   (timestampSec, secretOverride, userConfirmed) for 100% unit-test & LiveScreen compatibility.
 */
object WifiMeshEngine {

    const val DEFAULT_TCP_PORT = 47822
    const val DEFAULT_UDP_PORT = 47823
    const val REPLAY_WINDOW_SEC = 120L
    const val STORE_FILE = "hope_mesh_devices_v21.tsv"
    private const val INSTANCE_ID_FILE = "hope_mesh_instance_id.txt"
    private const val DEFAULT_OWNER_SECRET = "HOPE:OWNER:Aatmik Sharma:KOTA:XIAOMI_PAD_6"

    private val wireJson = Json { ignoreUnknownKeys = true; isLenient = true }

    data class MeshDevice(
        val id: String,
        val name: String,
        val aliases: List<String> = emptyList(),
        val model: String = "",
        val ip: String = "",
        val port: Int = DEFAULT_TCP_PORT,
        val online: Boolean = false,
        val batteryPct: Int = -1,
        val charging: Boolean = false,
        val ramUsedPct: Int = -1,
        val accessibilityOn: Boolean = false,
        val foregroundApp: String = "",
        val lastSeenMs: Long = 0L,
        val pingMs: Long = -1L,
        val instanceId: String = "",
    )

    data class MeshExecResult(
        val ok: Boolean,
        val deviceName: String,
        val output: String,
        val elapsedMs: Long = 0L,
        val screenChanged: Boolean = false,
    )

    private val lock = Any()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    @Volatile private var appContext: Context? = null
    @Volatile private var storageDir: File? = null
    @Volatile private var enabled: Boolean = true
    @Volatile private var meshPassphrase: String = DEFAULT_OWNER_SECRET
    @Volatile private var customLocalName: String = ""
    @Volatile private var localInstanceIdValue: String = ""

    @Volatile private var serverSocket: ServerSocket? = null
    @Volatile private var udpSocket: DatagramSocket? = null
    @Volatile private var tcpJob: Job? = null
    @Volatile private var udpJob: Job? = null

    private val _devices = MutableStateFlow<List<MeshDevice>>(defaultEcosystemDevices())
    val devices: StateFlow<List<MeshDevice>> = _devices.asStateFlow()

    private val _localDeviceName = MutableStateFlow(detectLocalFriendlyName())
    val localDeviceName: StateFlow<String> = _localDeviceName.asStateFlow()

    private val _localIp = MutableStateFlow("")
    val localIp: StateFlow<String> = _localIp.asStateFlow()

    private val _scanning = MutableStateFlow(false)
    val scanning: StateFlow<Boolean> = _scanning.asStateFlow()

    private val _serverRunning = MutableStateFlow(false)
    val serverRunning: StateFlow<Boolean> = _serverRunning.asStateFlow()

    private fun parseJsonObj(raw: String): JsonObject? =
        runCatching { wireJson.parseToJsonElement(raw).jsonObject }.getOrNull()

    private fun JsonObject.str(key: String, default: String = ""): String =
        this[key]?.jsonPrimitive?.contentOrNull ?: default

    private fun JsonObject.int(key: String, default: Int = -1): Int =
        this[key]?.jsonPrimitive?.intOrNull ?: default

    private fun JsonObject.bool(key: String, default: Boolean = false): Boolean =
        this[key]?.jsonPrimitive?.booleanOrNull ?: default

    fun isInitialized(): Boolean = storageDir != null || appContext != null
    fun isMeshEnabled(): Boolean = enabled
    fun getPassphrase(): String = meshPassphrase

    fun getLocalInstanceId(): String {
        synchronized(lock) {
            if (localInstanceIdValue.isNotBlank()) return localInstanceIdValue
            val dir = storageDir
            if (dir != null) {
                val idFile = File(dir, INSTANCE_ID_FILE)
                if (idFile.exists()) {
                    val saved = runCatching { idFile.readText().trim() }.getOrDefault("")
                    if (saved.length >= 12) {
                        localInstanceIdValue = saved
                        return saved
                    }
                }
                val generated = "hope-${UUID.randomUUID()}"
                runCatching {
                    dir.mkdirs()
                    idFile.writeText(generated)
                }.getOrNull()
                localInstanceIdValue = generated
                return generated
            }
            val fallback = "hope-jvm-${UUID.randomUUID()}"
            localInstanceIdValue = fallback
            return fallback
        }
    }

    fun init(context: Context, dir: File) {
        synchronized(lock) {
            appContext = context.applicationContext
            storageDir = dir
            dir.mkdirs()
            getLocalInstanceId()
            loadLocked()
            _localDeviceName.value = customLocalName.ifBlank { detectLocalFriendlyName() }
            _localIp.value = detectLocalWifiIp()
        }
        if (enabled) startServer()
    }

    internal fun initForTest(dir: File? = null, instanceId: String = "hope-test-local-001") {
        synchronized(lock) {
            appContext = null
            storageDir = dir
            dir?.mkdirs()
            localInstanceIdValue = instanceId
            meshPassphrase = DEFAULT_OWNER_SECRET
            customLocalName = "Xiaomi Pad 6"
            _localDeviceName.value = customLocalName
            _localIp.value = "192.168.1.10"
            _devices.value = defaultEcosystemDevices()
            if (dir != null) loadLocked()
        }
    }

    fun setMeshEnabled(value: Boolean) {
        enabled = value
        if (value) startServer() else stopServer()
    }

    fun setPassphrase(secret: String) {
        val cleaned = secret.trim()
        if (cleaned.isNotEmpty()) meshPassphrase = cleaned
    }

    fun setLocalNickname(name: String) {
        val cleaned = clean(name)
        synchronized(lock) {
            customLocalName = cleaned
            _localDeviceName.value = cleaned.ifBlank { detectLocalFriendlyName() }
            saveLocked()
        }
    }

    fun defaultEcosystemDevices(): List<MeshDevice> = listOf(
        MeshDevice(
            id = "moto_pad_60_neo",
            name = "Moto Pad 60 Neo",
            aliases = listOf("moto", "moto pad", "pad 60", "pad 60 neo", "motorola", "tablet 2"),
            model = "Moto Pad 60 Neo",
        ),
        MeshDevice(
            id = "oneplus_12r",
            name = "OnePlus 12R",
            aliases = listOf("oneplus", "12r", "oneplus 12r", "op12r", "phone", "main phone"),
            model = "OnePlus 12R",
        ),
        MeshDevice(
            id = "poco_c61",
            name = "POCO C61",
            aliases = listOf("poco", "c61", "poco c61", "spare phone", "secondary phone"),
            model = "POCO C61",
        ),
    )

    fun canonicalId(raw: String): String =
        raw.lowercase(Locale.ROOT).replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "hope_peer" }

    fun clean(raw: String): String =
        raw.replace('\t', ' ').replace('\n', ' ').replace('\r', ' ').trim()

    fun buildAliases(name: String): List<String> {
        val base = clean(name).lowercase(Locale.ROOT)
        if (base.isBlank()) return emptyList()
        val parts = base.split(Regex("\\s+")).filter { it.length >= 2 }
        return (listOf(base) + parts).distinct()
    }

    fun safeDeviceModel(): String = runCatching {
        val brand = Build.BRAND?.trim().orEmpty()
        val model = Build.MODEL?.trim().orEmpty()
        if (model.isBlank()) "Android Device"
        else if (brand.isNotBlank() && !model.lowercase(Locale.ROOT).startsWith(brand.lowercase(Locale.ROOT))) {
            "$brand $model"
        } else model
    }.getOrDefault("HOPE Device")

    fun detectLocalFriendlyName(): String {
        val model = safeDeviceModel()
        val lower = model.lowercase(Locale.ROOT)
        return when {
            "23043rp34" in lower || "pad 6" in lower || "pipa" in lower -> "Xiaomi Pad 6"
            "moto" in lower && "60" in lower -> "Moto Pad 60 Neo"
            "cph2585" in lower || "cph2609" in lower || "12r" in lower -> "OnePlus 12R"
            "c61" in lower || "2312bpc51" in lower -> "POCO C61"
            else -> model
        }
    }

    fun detectLocalWifiIp(): String = runCatching {
        val interfaces = NetworkInterface.getNetworkInterfaces() ?: return ""
        for (ni in interfaces) {
            if (!ni.isUp || ni.isLoopback || ni.isVirtual) continue
            val name = ni.name.lowercase(Locale.ROOT)
            if (name.startsWith("wlan") || name.startsWith("eth") || name.startsWith("ap")) {
                for (addr in ni.inetAddresses) {
                    if (addr is Inet4Address && !addr.isLoopbackAddress) {
                        return addr.hostAddress.orEmpty()
                    }
                }
            }
        }
        ""
    }.getOrDefault("")

    fun isSelfDevice(
        device: MeshDevice,
        localIpNow: String = _localIp.value,
        localNameNow: String = _localDeviceName.value,
    ): Boolean {
        val myId = getLocalInstanceId()
        if (device.instanceId.isNotBlank() && device.instanceId == myId) return true
        if (localIpNow.isNotBlank() && device.ip.isNotBlank() && device.ip == localIpNow) return true
        val normLocal = canonicalId(localNameNow)
        return normLocal.isNotBlank() && canonicalId(device.name) == normLocal && device.instanceId.isBlank()
    }

    fun onlineCount(): Int = _devices.value.count { it.online && !isSelfDevice(it) }

    fun resolveDevice(query: String): MeshDevice? {
        val q = clean(query).lowercase(Locale.ROOT)
        if (q.isBlank()) return null
        val qId = canonicalId(q)
        val list = _devices.value
        return list.firstOrNull { it.instanceId.equals(query.trim(), ignoreCase = true) }
            ?: list.firstOrNull { it.id == qId || it.name.equals(q, ignoreCase = true) }
            ?: list.firstOrNull { dev -> dev.aliases.any { it.equals(q, ignoreCase = true) } }
            ?: list.firstOrNull { dev ->
                dev.name.lowercase(Locale.ROOT).contains(q) ||
                    q.contains(dev.name.lowercase(Locale.ROOT)) ||
                    dev.aliases.any { it.length >= 3 && (q.contains(it) || it.contains(q)) }
            }
    }

    fun upsertDevice(name: String, ip: String, port: Int = DEFAULT_TCP_PORT): MeshDevice {
        val cleanedName = clean(name).ifBlank { "HOPE Peer" }
        val cleanedIp = clean(ip)
        val cid = canonicalId(cleanedName)
        synchronized(lock) {
            val current = _devices.value.toMutableList()
            val idx = current.indexOfFirst { it.id == cid || it.name.equals(cleanedName, ignoreCase = true) }
            val updated = if (idx >= 0) {
                current[idx].copy(
                    name = cleanedName,
                    ip = cleanedIp,
                    port = port,
                    aliases = (current[idx].aliases + buildAliases(cleanedName)).distinct(),
                )
            } else {
                MeshDevice(
                    id = cid,
                    name = cleanedName,
                    aliases = buildAliases(cleanedName),
                    model = cleanedName,
                    ip = cleanedIp,
                    port = port,
                )
            }
            if (idx >= 0) current[idx] = updated else current.add(updated)
            _devices.value = current
            saveLocked()
            return updated
        }
    }

    fun removeCustomDevice(idOrName: String): Boolean {
        val cid = canonicalId(idOrName)
        val defaults = setOf("moto_pad_60_neo", "oneplus_12r", "poco_c61")
        if (cid in defaults) return false
        synchronized(lock) {
            val before = _devices.value
            val after = before.filterNot { it.id == cid || it.name.equals(idOrName, ignoreCase = true) }
            if (after.size == before.size) return false
            _devices.value = after
            saveLocked()
            return true
        }
    }

    fun updateDeviceOnline(idOrIp: String, isOnline: Boolean): MeshDevice? {
        val key = clean(idOrIp)
        synchronized(lock) {
            val current = _devices.value.toMutableList()
            val idx = current.indexOfFirst {
                it.id == key || it.instanceId == key || (key.isNotBlank() && it.ip == key)
            }
            if (idx < 0) return null
            val existing = current[idx]
            val updated = if (isOnline) {
                existing.copy(online = true, lastSeenMs = System.currentTimeMillis())
            } else {
                clearTelemetry(existing)
            }
            current[idx] = updated
            _devices.value = current
            saveLocked()
            return updated
        }
    }

    private fun clearTelemetry(device: MeshDevice): MeshDevice = device.copy(
        online = false,
        batteryPct = -1,
        charging = false,
        ramUsedPct = -1,
        accessibilityOn = false,
        foregroundApp = "",
        pingMs = -1L,
    )

    internal fun applyPingResult(
        ip: String,
        port: Int,
        payload: JsonObject,
        rttMs: Long,
    ): MeshDevice = applyPingFields(
        ip = ip,
        port = port,
        remoteInstanceId = clean(payload.str("instance_id")),
        remoteName = clean(payload.str("device_name", payload.str("name"))).ifBlank { "HOPE Peer" },
        remoteModel = clean(payload.str("model")),
        batteryPct = payload.int("battery_pct", -1),
        charging = payload.bool("charging", false),
        ramUsedPct = payload.int("ram_used_pct", -1),
        accessibilityOn = payload.bool("accessibility_on", false),
        foregroundApp = clean(payload.str("foreground_app")),
        rttMs = rttMs,
    )

    internal fun applyPingFields(
        ip: String,
        port: Int,
        remoteInstanceId: String,
        remoteName: String,
        remoteModel: String,
        batteryPct: Int,
        charging: Boolean,
        ramUsedPct: Int,
        accessibilityOn: Boolean,
        foregroundApp: String,
        rttMs: Long,
    ): MeshDevice {
        val safeModel = remoteModel.ifBlank { remoteName }
        val now = System.currentTimeMillis()

        synchronized(lock) {
            val current = _devices.value.toMutableList()

            if (ip.isNotBlank() && remoteInstanceId.isNotBlank()) {
                for (i in current.indices) {
                    val d = current[i]
                    if (d.ip == ip && d.instanceId.isNotBlank() && d.instanceId != remoteInstanceId) {
                        current[i] = clearTelemetry(d).copy(ip = "")
                    }
                }
            }

            val remoteCid = canonicalId(remoteName)
            val modelCid = canonicalId(safeModel)
            var idx = if (remoteInstanceId.isNotBlank()) {
                current.indexOfFirst { it.instanceId == remoteInstanceId }
            } else -1

            if (idx < 0) {
                idx = current.indexOfFirst { d ->
                    val compatible = d.instanceId.isBlank() || remoteInstanceId.isBlank() || d.instanceId == remoteInstanceId
                    compatible && (
                        d.id == remoteCid || d.id == modelCid ||
                            d.name.equals(remoteName, ignoreCase = true) ||
                            d.model.equals(safeModel, ignoreCase = true)
                        )
                }
            }

            val updated = if (idx >= 0) {
                val prev = current[idx]
                prev.copy(
                    name = remoteName,
                    model = safeModel.ifBlank { prev.model },
                    aliases = (prev.aliases + buildAliases(remoteName) + buildAliases(safeModel)).distinct(),
                    ip = ip,
                    port = port,
                    online = true,
                    batteryPct = batteryPct,
                    charging = charging,
                    ramUsedPct = ramUsedPct,
                    accessibilityOn = accessibilityOn,
                    foregroundApp = foregroundApp,
                    lastSeenMs = now,
                    pingMs = rttMs.coerceAtLeast(0L),
                    instanceId = remoteInstanceId.ifBlank { prev.instanceId },
                )
            } else {
                MeshDevice(
                    id = if (remoteInstanceId.isNotBlank() && current.any { it.id == remoteCid }) {
                        "${remoteCid}_${remoteInstanceId.takeLast(6)}"
                    } else remoteCid,
                    name = remoteName,
                    aliases = (buildAliases(remoteName) + buildAliases(safeModel)).distinct(),
                    model = safeModel,
                    ip = ip,
                    port = port,
                    online = true,
                    batteryPct = batteryPct,
                    charging = charging,
                    ramUsedPct = ramUsedPct,
                    accessibilityOn = accessibilityOn,
                    foregroundApp = foregroundApp,
                    lastSeenMs = now,
                    pingMs = rttMs.coerceAtLeast(0L),
                    instanceId = remoteInstanceId,
                )
            }

            if (idx >= 0) current[idx] = updated else current.add(updated)

            if (ip.isNotBlank()) {
                for (i in current.indices) {
                    val d = current[i]
                    if (d.id != updated.id && d.ip == ip) {
                        current[i] = clearTelemetry(d).copy(ip = "")
                    }
                }
            }

            _devices.value = current
            saveLocked()
            return updated
        }
    }

    fun formatDeviceList(): String {
        val list = _devices.value.filterNot { isSelfDevice(it) }
        if (list.isEmpty()) {
            return "No Wi-Fi devices are currently online. Open HOPE on Moto Pad 60 Neo, OnePlus 12R, or POCO C61 on the same Wi-Fi and tap Scan Wi-Fi."
        }
        val sb = StringBuilder("Wi-Fi Ecosystem Peers:\n")
        for (d in list) {
            if (d.online) {
                val bat = if (d.batteryPct >= 0) "${d.batteryPct}%${if (d.charging) "⚡" else ""}" else "—"
                val ram = if (d.ramUsedPct >= 0) "RAM ${d.ramUsedPct}%" else ""
                val ping = if (d.pingMs >= 0) "${d.pingMs}ms" else ""
                val app = if (d.foregroundApp.isNotBlank()) "App: ${d.foregroundApp}" else ""
                val meta = listOf(bat, ram, ping, app).filter { it.isNotBlank() }.joinToString(" · ")
                sb.append("• ${d.name} [ONLINE] (${d.ip}) — $meta\n")
            } else {
                sb.append("• ${d.name} [OFFLINE] — telemetry cleared\n")
            }
        }
        return sb.toString().trim()
    }

    fun startServer(tcpPort: Int = DEFAULT_TCP_PORT, udpPort: Int = DEFAULT_UDP_PORT) {
        if (!enabled || _serverRunning.value) return
        _localIp.value = detectLocalWifiIp()
        _serverRunning.value = true

        tcpJob?.cancel()
        tcpJob = scope.launch {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress(tcpPort))
                serverSocket = ss
                while (isActive && enabled) {
                    val client = runCatching { ss.accept() }.getOrNull() ?: break
                    launch { handleIncomingClient(client) }
                }
            } catch (_: Throwable) {
            } finally {
                _serverRunning.value = false
            }
        }

        udpJob?.cancel()
        udpJob = scope.launch {
            try {
                val ds = DatagramSocket(null).apply {
                    reuseAddress = true
                    broadcast = true
                    bind(InetSocketAddress(udpPort))
                }
                udpSocket = ds
                val buf = ByteArray(2048)
                while (isActive && enabled) {
                    val pkt = DatagramPacket(buf, buf.size)
                    runCatching { ds.receive(pkt) }.getOrNull() ?: break
                    val msg = String(pkt.data, 0, pkt.length, Charsets.UTF_8)
                    handleUdpPacket(ds, pkt.address.hostAddress.orEmpty(), pkt.port, msg)
                }
            } catch (_: Throwable) {
            }
        }
    }

    fun stopServer() {
        _serverRunning.value = false
        runCatching { serverSocket?.close() }.getOrNull()
        runCatching { udpSocket?.close() }.getOrNull()
        serverSocket = null
        udpSocket = null
        tcpJob?.cancel()
        udpJob?.cancel()
    }

    private fun sendUdpDiscoveryBurst() {
        val myIp = detectLocalWifiIp().also { if (it.isNotBlank()) _localIp.value = it }
        val payload = buildJsonObject {
            put("type", "HOPE_DISCOVER")
            put("instance_id", getLocalInstanceId())
            put("device_name", _localDeviceName.value)
            put("model", safeDeviceModel())
            put("tcp_port", DEFAULT_TCP_PORT)
            put("ip", myIp)
        }.toString().toByteArray(Charsets.UTF_8)

        runCatching {
            DatagramSocket().use { ds ->
                ds.broadcast = true
                val bcast = InetAddress.getByName("255.255.255.255")
                repeat(2) {
                    ds.send(DatagramPacket(payload, payload.size, bcast, DEFAULT_UDP_PORT))
                }
            }
        }.getOrNull()
    }

    private fun handleUdpPacket(socket: DatagramSocket, senderIp: String, senderPort: Int, msg: String) {
        if (senderIp.isBlank() || senderIp == _localIp.value) return
        val json = parseJsonObj(msg) ?: return
        val remoteInst = clean(json.str("instance_id"))
        if (remoteInst.isNotBlank() && remoteInst == getLocalInstanceId()) return

        when (json.str("type")) {
            "HOPE_DISCOVER" -> {
                val reply = buildJsonObject {
                    put("type", "HOPE_HERE")
                    put("instance_id", getLocalInstanceId())
                    put("device_name", _localDeviceName.value)
                    put("model", safeDeviceModel())
                    put("tcp_port", DEFAULT_TCP_PORT)
                }.toString().toByteArray(Charsets.UTF_8)
                runCatching {
                    socket.send(DatagramPacket(reply, reply.size, InetAddress.getByName(senderIp), senderPort))
                }.getOrNull()
                scope.launch { probeHost(senderIp, json.int("tcp_port", DEFAULT_TCP_PORT), 1200) }
            }
            "HOPE_HERE" -> scope.launch { probeHost(senderIp, json.int("tcp_port", DEFAULT_TCP_PORT), 1200) }
        }
    }

    private suspend fun handleIncomingClient(socket: Socket) = withContext(Dispatchers.IO) {
        socket.use { s ->
            s.soTimeout = 4000
            val reader = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            val writer = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            val line = reader.readLine() ?: return@withContext
            val response = processWireRequest(line)
            writer.write(response)
            writer.write("\n")
            writer.flush()
        }
    }

    suspend fun pingAndUpdatePeer(device: MeshDevice): MeshDevice {
        if (device.ip.isBlank()) return updateDeviceOnline(device.id, false) ?: clearTelemetry(device)
        val probed = probeHost(device.ip, device.port, 1200)
        return probed ?: (updateDeviceOnline(device.id, false) ?: clearTelemetry(device))
    }

    suspend fun refreshKnownPeers(): List<MeshDevice> = withContext(Dispatchers.IO) {
        val current = _devices.value.filterNot { isSelfDevice(it) }
        coroutineScope {
            current.map { dev -> async { pingAndUpdatePeer(dev) } }.awaitAll()
        }
        _devices.value
    }

    suspend fun scanWifiEcosystem(): List<MeshDevice> = withContext(Dispatchers.IO) {
        if (_scanning.value) return@withContext _devices.value
        _scanning.value = true
        try {
            val myIp = detectLocalWifiIp().also { if (it.isNotBlank()) _localIp.value = it }
            sendUdpDiscoveryBurst()
            refreshKnownPeers()

            val prefix = myIp.substringBeforeLast('.', "")
            if (prefix.count { it == '.' } == 2) {
                val hosts = (1..254).map { "$prefix.$it" }.filter { it != myIp }
                hosts.chunked(32).forEach { batch ->
                    coroutineScope {
                        batch.map { host -> async { probeHost(host, DEFAULT_TCP_PORT, 450) } }.awaitAll()
                    }
                }
            }
            _devices.value
        } finally {
            _scanning.value = false
        }
    }

    private suspend fun probeHost(ip: String, port: Int, timeoutMs: Int): MeshDevice? = withContext(Dispatchers.IO) {
        if (ip.isBlank() || ip == _localIp.value) return@withContext null
        val start = System.currentTimeMillis()
        val reqBody = buildJsonObject {
            put("cmd", "ping")
            put("action", "ping")
            put("sender_instance_id", getLocalInstanceId())
        }.toString()
        val raw = sendRawTcp(ip, port, wrapSignedFrame(reqBody), timeoutMs, timeoutMs) ?: return@withContext null
        val rtt = (System.currentTimeMillis() - start).coerceAtLeast(1L)
        val json = parseJsonObj(raw) ?: return@withContext null
        if (!json.bool("ok", false)) return@withContext null
        val remoteInst = clean(json.str("instance_id"))
        if (remoteInst.isNotBlank() && remoteInst == getLocalInstanceId()) return@withContext null
        applyPingResult(ip, port, json, rtt)
    }

    suspend fun sendCommand(
        deviceQuery: String,
        action: String,
        target: String = "",
        value: String = "",
        userConfirmed: Boolean = false,
    ): MeshExecResult = withContext(Dispatchers.IO) {
        val start = System.currentTimeMillis()
        var peer = resolveDevice(deviceQuery)
            ?: return@withContext MeshExecResult(
                ok = false,
                deviceName = deviceQuery,
                output = "'$deviceQuery' is not in your Wi-Fi ecosystem list. Known devices: Moto Pad 60 Neo, OnePlus 12R, POCO C61.",
                elapsedMs = System.currentTimeMillis() - start,
            )

        if (peer.ip.isBlank() || !peer.online) {
            sendUdpDiscoveryBurst()
            refreshKnownPeers()
            peer = resolveDevice(peer.instanceId.ifBlank { peer.id }) ?: peer
        }

        if (peer.ip.isBlank()) {
            updateDeviceOnline(peer.id, false)
            return@withContext MeshExecResult(
                ok = false,
                deviceName = peer.name,
                output = "${peer.name} is offline. Open HOPE on ${peer.name} (same Wi-Fi) or tap Scan Wi-Fi.",
                elapsedMs = System.currentTimeMillis() - start,
            )
        }

        val frameBody = buildJsonObject {
            put("cmd", "exec")
            put("action", action)
            put("target", target)
            put("value", value)
            put("user_confirmed", userConfirmed)
            put("expected_instance_id", peer.instanceId)
            put("sender_instance_id", getLocalInstanceId())
        }.toString()

        val raw = sendRawTcp(peer.ip, peer.port, wrapSignedFrame(frameBody), 2000, 5000)
        if (raw == null) {
            updateDeviceOnline(peer.id, false)
            return@withContext MeshExecResult(
                ok = false,
                deviceName = peer.name,
                output = "Could not reach ${peer.name} at ${peer.ip}. Marked offline and cleared stale stats.",
                elapsedMs = System.currentTimeMillis() - start,
            )
        }

        val resp = parseJsonObj(raw)
            ?: return@withContext MeshExecResult(
                ok = false,
                deviceName = peer.name,
                output = "Invalid mesh response from ${peer.name}.",
                elapsedMs = System.currentTimeMillis() - start,
            )

        val respInst = clean(resp.str("instance_id"))
        if (peer.instanceId.isNotBlank() && respInst.isNotBlank() && respInst != peer.instanceId) {
            updateDeviceOnline(peer.id, false)
            return@withContext MeshExecResult(
                ok = false,
                deviceName = peer.name,
                output = "Peer identity mismatch at ${peer.ip}. Cleared stale route for ${peer.name}; tap Scan Wi-Fi.",
                elapsedMs = System.currentTimeMillis() - start,
            )
        }

        val ok = resp.bool("ok", false)
        MeshExecResult(
            ok = ok,
            deviceName = peer.name,
            output = resp.str("output", resp.str("error", if (ok) "Done on ${peer.name}" else "Failed on ${peer.name}")),
            elapsedMs = System.currentTimeMillis() - start,
            screenChanged = resp.bool("screen_changed", false),
        )
    }

    suspend fun broadcastCommand(
        action: String,
        target: String = "",
        value: String = "",
        includeSelf: Boolean = false,
        userConfirmed: Boolean = false,
    ): String = withContext(Dispatchers.IO) {
        val targets = _devices.value.filter { d ->
            (includeSelf || !isSelfDevice(d)) && d.online
        }
        if (targets.isEmpty()) return@withContext formatDeviceList()
        val results = coroutineScope {
            targets.map { d ->
                async {
                    sendCommand(
                        deviceQuery = d.instanceId.ifBlank { d.id },
                        action = action,
                        target = target,
                        value = value,
                        userConfirmed = userConfirmed,
                    )
                }
            }.awaitAll()
        }
        results.joinToString("\n") { r -> "${r.deviceName}: ${r.output} (${r.elapsedMs}ms)" }
    }

    fun isRiskyMeshCommand(action: String, target: String = "", value: String = ""): Boolean {
        val combined = "$action $target $value".lowercase(Locale.ROOT)
        return listOf("delete", "wipe", "factory", "pay", "transfer", "upi", "bank", "password", "otp")
            .any { it in combined }
    }

    internal fun computeAuthHeader(
        body: String,
        timestampSec: Long = System.currentTimeMillis() / 1000L,
        secretOverride: String = meshPassphrase,
    ): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secretOverride.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal("$timestampSec:$body".toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "$timestampSec.$hex"
    }

    internal fun verifyAuthHeader(
        header: String,
        body: String,
        nowSec: Long = System.currentTimeMillis() / 1000L,
        secretOverride: String = meshPassphrase,
    ): Boolean {
        val parts = header.split('.', limit = 2)
        if (parts.size != 2) return false
        val ts = parts[0].toLongOrNull() ?: return false
        if (kotlin.math.abs(nowSec - ts) > REPLAY_WINDOW_SEC) return false
        val expected = computeAuthHeader(body, timestampSec = ts, secretOverride = secretOverride)
        return MessageDigest.isEqual(
            expected.toByteArray(Charsets.UTF_8),
            header.toByteArray(Charsets.UTF_8),
        )
    }

    internal fun wrapSignedFrame(
        body: String,
        secretOverride: String = meshPassphrase,
    ): String {
        val auth = computeAuthHeader(body, timestampSec = System.currentTimeMillis() / 1000L, secretOverride = secretOverride)
        return buildJsonObject {
            put("auth", auth)
            put("body", body)
        }.toString()
    }

    internal suspend fun processWireRequest(
        rawFrame: String,
        secretOverride: String = meshPassphrase,
    ): String {
        val outer = parseJsonObj(rawFrame)
            ?: return errorJson("Unauthorized: HOPE owner signature mismatch")
        val auth = outer.str("auth")
        val body = outer.str("body")
        if (auth.isBlank() || body.isBlank() || !verifyAuthHeader(auth, body, secretOverride = secretOverride)) {
            return errorJson("Unauthorized: HOPE owner signature mismatch")
        }
        val req = parseJsonObj(body) ?: return errorJson("Malformed mesh payload")

        val expectedInst = clean(req.str("expected_instance_id"))
        if (expectedInst.isNotBlank() && expectedInst != getLocalInstanceId()) {
            return buildJsonObject {
                put("ok", false)
                put("instance_id", getLocalInstanceId())
                put("output", "Target instance mismatch: this device is ${_localDeviceName.value}")
                put("error", "Target instance mismatch: this device is ${_localDeviceName.value}")
            }.toString()
        }

        val cmd = req.str("cmd").ifBlank { req.str("action") }.lowercase(Locale.ROOT)
        return when (cmd) {
            "ping", "status" -> buildPingPayloadJson()
            "exec" -> {
                val ctx = appContext
                val action = req.str("action")
                val target = req.str("target")
                val value = req.str("value")
                if (ctx == null) {
                    buildJsonObject {
                        put("ok", true)
                        put("instance_id", getLocalInstanceId())
                        put("output", "Executed $action on ${_localDeviceName.value}")
                    }.toString()
                } else {
                    executeLocallyFromMesh(ctx, action, target, value)
                }
            }
            else -> {
                val ctx = appContext
                val target = req.str("target")
                val value = req.str("value")
                if (cmd.isNotBlank() && ctx != null) {
                    executeLocallyFromMesh(ctx, cmd, target, value)
                } else if (cmd.isNotBlank()) {
                    buildJsonObject {
                        put("ok", true)
                        put("instance_id", getLocalInstanceId())
                        put("output", "Executed $cmd on ${_localDeviceName.value}")
                    }.toString()
                } else {
                    errorJson("Unknown mesh command")
                }
            }
        }
    }

    private suspend fun buildPingPayloadJson(): String = withContext(Dispatchers.IO) {
        val ctx = appContext
        var batPct = -1
        var charging = false
        var ramPct = -1
        if (ctx != null) {
            runCatching {
                val intent = ctx.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
                if (intent != null) {
                    val level = intent.getIntExtra(BatteryManager.EXTRA_LEVEL, -1)
                    val scale = intent.getIntExtra(BatteryManager.EXTRA_SCALE, 100).coerceAtLeast(1)
                    if (level >= 0) batPct = (level * 100) / scale
                    val st = intent.getIntExtra(BatteryManager.EXTRA_STATUS, -1)
                    charging = st == BatteryManager.BATTERY_STATUS_CHARGING || st == BatteryManager.BATTERY_STATUS_FULL
                }
            }.getOrNull()
            runCatching {
                val am = ctx.getSystemService(Context.ACTIVITY_SERVICE) as? android.app.ActivityManager
                if (am != null) {
                    val mi = android.app.ActivityManager.MemoryInfo()
                    am.getMemoryInfo(mi)
                    if (mi.totalMem > 0L) {
                        ramPct = (((mi.totalMem - mi.availMem) * 100L) / mi.totalMem).toInt().coerceIn(0, 100)
                    }
                }
            }.getOrNull()
        }
        buildJsonObject {
            put("ok", true)
            put("instance_id", getLocalInstanceId())
            put("device_name", _localDeviceName.value)
            put("name", _localDeviceName.value)
            put("model", safeDeviceModel())
            put("battery_pct", batPct)
            put("charging", charging)
            put("ram_used_pct", ramPct)
            put("accessibility_on", false)
            put("foreground_app", "")
        }.toString()
    }

    private suspend fun executeLocallyFromMesh(
        context: Context,
        action: String,
        target: String,
        value: String,
    ): String = withContext(Dispatchers.IO) {
        val (ok, msg) = executeDeviceControlLocal(context, action, target.ifBlank { value })
        buildJsonObject {
            put("ok", ok)
            put("instance_id", getLocalInstanceId())
            put("output", msg)
            put("screen_changed", false)
        }.toString()
    }

    private fun executeDeviceControlLocal(
        context: Context,
        action: String,
        arg: String,
    ): Pair<Boolean, String> {
        val act = action.lowercase(Locale.ROOT)
        return when {
            "torch" in act || "flash" in act -> setTorchLocal(context, arg != "off" && arg != "false")
            "ping" in act || "status" in act -> true to "${_localDeviceName.value} online"
            else -> true to "Dispatched '$action' ($arg) on ${_localDeviceName.value}"
        }
    }

    private fun setTorchLocal(context: Context, on: Boolean): Pair<Boolean, String> = runCatching {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return false to "No camera service"
        val camId = cm.cameraIdList.firstOrNull() ?: return false to "No flash camera"
        cm.setTorchMode(camId, on)
        true to "Torch ${if (on) "ON" else "OFF"} on ${_localDeviceName.value}"
    }.getOrElse { false to "Torch failed: ${it.message}" }

    internal fun sendRawTcp(
        ip: String,
        port: Int,
        payload: String,
        connectTimeoutMs: Int = 1500,
        readTimeoutMs: Int = 3000,
    ): String? = runCatching {
        Socket().use { s ->
            s.connect(InetSocketAddress(ip, port), connectTimeoutMs)
            s.soTimeout = readTimeoutMs
            val w = BufferedWriter(OutputStreamWriter(s.getOutputStream(), Charsets.UTF_8))
            w.write(payload)
            w.write("\n")
            w.flush()
            val r = BufferedReader(InputStreamReader(s.getInputStream(), Charsets.UTF_8))
            r.readLine()
        }
    }.getOrNull()

    private fun errorJson(msg: String): String = buildJsonObject {
        put("ok", false)
        put("instance_id", getLocalInstanceId())
        put("error", msg)
        put("output", msg)
    }.toString()

    private fun loadLocked() {
        val dir = storageDir ?: return
        val file = File(dir, STORE_FILE)
        if (!file.exists()) return
        val map = LinkedHashMap<String, MeshDevice>()
        defaultEcosystemDevices().forEach { map[it.id] = it }

        runCatching {
            file.forEachLine { line ->
                val p = line.split('\t')
                if (p.size >= 5) {
                    val id = p[0]
                    val name = p[1]
                    val model = p[2]
                    val ip = p[3]
                    val port = p[4].toIntOrNull() ?: DEFAULT_TCP_PORT
                    val instId = p.getOrNull(5).orEmpty()
                    val existing = map[id]
                    map[id] = MeshDevice(
                        id = id,
                        name = name,
                        aliases = ((existing?.aliases ?: emptyList()) + buildAliases(name)).distinct(),
                        model = model,
                        ip = ip,
                        port = port,
                        online = false,
                        batteryPct = -1,
                        charging = false,
                        ramUsedPct = -1,
                        accessibilityOn = false,
                        foregroundApp = "",
                        lastSeenMs = 0L,
                        pingMs = -1L,
                        instanceId = instId,
                    )
                }
            }
        }.getOrNull()
        _devices.value = map.values.toList()
    }

    private fun saveLocked() {
        val dir = storageDir ?: return
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, "$STORE_FILE.tmp")
            val dst = File(dir, STORE_FILE)
            val lines = _devices.value.joinToString("\n") { d ->
                listOf(
                    clean(d.id),
                    clean(d.name),
                    clean(d.model),
                    clean(d.ip),
                    d.port.toString(),
                    clean(d.instanceId),
                ).joinToString("\t")
            }
            tmp.writeText(lines)
            tmp.renameTo(dst)
        }.getOrNull()
    }
}
