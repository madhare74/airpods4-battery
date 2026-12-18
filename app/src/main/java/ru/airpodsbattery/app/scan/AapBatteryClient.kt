package ru.airpodsbattery.app.scan

import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothSocket
import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.airpodsbattery.app.l2cap.HiddenApiBypass
import ru.airpodsbattery.app.model.AirPodsSnapshot
import ru.airpodsbattery.app.model.LidState
import ru.airpodsbattery.app.model.PodModel
import ru.airpodsbattery.app.protocol.AapProtocol
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

data class AapReadResult(val snapshot: AirPodsSnapshot?, val note: String)

/**
 * Прямое подключение к сопряжённым AirPods по протоколу AAP (AACP) через BR/EDR L2CAP CoC,
 * PSM 0x1001 — тот же путь, что используют iPhone, CAPod и LibrePods.
 *
 * Начиная с Android 17 (API 37) доступен публичный API BluetoothSocketSettings
 * (setSocketType(3) + setL2capPsm(0x1001), BluetoothDevice.createUsingSocketSettings),
 * поэтому root не нужен. Вызываем его через рефлексию, чтобы код собирался и на старых SDK.
 *
 * Подключение живёт только на время чтения: connect → handshake → несколько секунд чтения
 * (батарея приходит с точностью 1%) → socket.close(). Никаких фоновых служб.
 */
object AapBatteryClient {
    private const val PSM_AAP = 0x1001
    private const val SOCKET_TYPE_L2CAP = 3
    private const val CONNECT_TIMEOUT_MS = 3000L
    private const val READ_TIMEOUT_MS = 6000L
    private const val GRACE_AFTER_BATTERY_MS = 500L
    private const val FAST_CLOSE_MS = 150L

    // Connect (handshake) + включение уведомлений + InitExt — как в CAPod (DefaultAapDeviceProfile)
    private val HANDSHAKE = byteArrayOf(
        0x00, 0x00, 0x04, 0x00, 0x01, 0x00, 0x02, 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    )
    private val NOTIFY_1 = byteArrayOf(
        0x04, 0x00, 0x04, 0x00, 0x0F, 0x00,
        0xFF.toByte(), 0xFF.toByte(), 0xEF.toByte(), 0xFF.toByte(),
    )
    private val NOTIFY_2 = byteArrayOf(
        0x04, 0x00, 0x04, 0x00, 0x0F, 0x00,
        0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(), 0xFF.toByte(),
    )
    private val INIT_EXT = byteArrayOf(
        0x04, 0x00, 0x04, 0x00, 0x4D, 0x00, 0xD7.toByte(), 0x00,
        0x00, 0x00, 0x00, 0x00, 0x00, 0x00,
    )

    suspend fun readBattery(context: Context): AapReadResult = withContext(Dispatchers.IO) {
        if (!hasScanPermissions(context)) {
            return@withContext AapReadResult(null, "нет разрешения Bluetooth")
        }
        val adapter = try {
            context.getSystemService(BluetoothManager::class.java)?.adapter
        } catch (_: Exception) {
            null
        } ?: return@withContext AapReadResult(null, "Bluetooth недоступен")
        if (!isEnabled(adapter)) {
            return@withContext AapReadResult(null, "Bluetooth выключен")
        }

        val bonded = try {
            adapter.bondedDevices.orEmpty()
        } catch (_: SecurityException) {
            emptyList()
        }
        val device = bonded.firstOrNull { d ->
            val name = try {
                d.name
            } catch (_: SecurityException) {
                null
            }
            name != null && name.contains("AirPods", ignoreCase = true)
        } ?: return@withContext AapReadResult(null, "нет сопряжённых AirPods")
        val bondedName = try {
            device.name
        } catch (_: SecurityException) {
            null
        }

        val created = createL2capSocket(device)
        val socket = created.first
            ?: return@withContext AapReadResult(null, "не удалось создать L2CAP-сокет (${created.second})")

        val scheduler = Executors.newSingleThreadScheduledExecutor()
        val closed = AtomicBoolean(false)
        fun closeQuietly() {
            if (closed.compareAndSet(false, true)) {
                try {
                    socket.close()
                } catch (_: Exception) {
                }
            }
        }

        try {
            if (!connectWithTimeout(socket, CONNECT_TIMEOUT_MS)) {
                return@withContext AapReadResult(
                    null,
                    "не удалось подключиться к AirPods (наушники должны быть подключены к телефону по Bluetooth)",
                )
            }
            val out = socket.outputStream
            out.write(HANDSHAKE)
            out.write(NOTIFY_1)
            out.write(NOTIFY_2)
            out.write(INIT_EXT)
            out.flush()

            val closeTask = Runnable { closeQuietly() }
            scheduler.schedule(closeTask, READ_TIMEOUT_MS, TimeUnit.MILLISECONDS)

            val batteries = mutableMapOf<Int, AapProtocol.BatteryEntry>()
            var primaryPlacement: Int? = null
            var secondaryPlacement: Int? = null
            var budRole: Int? = null
            var modelNumber: String? = null
            var graceScheduled = false
            var fastCloseScheduled = false
            var notificationsResent = false
            val exchange = mutableListOf<String>()
            var reads = 0
            var endReason = "таймаут ${READ_TIMEOUT_MS} мс"

            val input = socket.inputStream
            val buf = ByteArray(2048)
            while (true) {
                val len = try {
                    input.read(buf)
                } catch (e: Exception) {
                    endReason = "обрыв чтения: ${e.javaClass.simpleName}"
                    break
                }
                if (len < 0) {
                    endReason = "поток закрыт наушниками"
                    break
                }
                if (len == 0) continue
                reads++
                val raw = buf.copyOfRange(0, len)
                if (exchange.size < 8) exchange += describeFrame(raw)

                val packetType = AapProtocol.readLe16(raw, 0)
                when (packetType) {
                    AapProtocol.PACKET_TYPE_MESSAGE -> {
                        val message = AapProtocol.parseMessage(raw) ?: continue
                        when (message.commandType) {
                            AapProtocol.CMD_BATTERY_INFO -> {
                                val entries = AapProtocol.parseBattery(message.payload)
                                if (entries.isNotEmpty()) {
                                    entries.forEach { batteries[it.type] = it }
                                    val hasMain = batteries.keys.any {
                                        it == AapProtocol.BATTERY_LEFT ||
                                            it == AapProtocol.BATTERY_RIGHT ||
                                            it == AapProtocol.BATTERY_SINGLE
                                    }
                                    if (hasMain && !fastCloseScheduled) {
                                        // Основные данные получены — закрываем сессию почти сразу
                                        fastCloseScheduled = true
                                        scheduler.schedule(closeTask, FAST_CLOSE_MS, TimeUnit.MILLISECONDS)
                                    } else if (!graceScheduled) {
                                        graceScheduled = true
                                        scheduler.schedule(closeTask, GRACE_AFTER_BATTERY_MS, TimeUnit.MILLISECONDS)
                                    }
                                }
                            }

                            AapProtocol.CMD_EAR_DETECTION -> {
                                AapProtocol.parseEarDetection(message.payload)?.let {
                                    primaryPlacement = it.primary
                                    secondaryPlacement = it.secondary
                                }
                            }

                            AapProtocol.CMD_BUD_ROLE -> {
                                budRole = AapProtocol.parseBudRole(message.payload) ?: budRole
                            }

                            AapProtocol.CMD_INFORMATION -> {
                                modelNumber = AapProtocol.parseDeviceInfoModelNumber(message.payload) ?: modelNumber
                            }
                        }
                    }

                    0x0001 -> { // Connect Response: status le16 по смещению 4
                        val status = if (raw.size >= 6) AapProtocol.readLe16(raw, 4) else -1
                        if (status != 0) {
                            endReason = "ConnectResponse status=$status"
                        } else if (!notificationsResent && batteries.isEmpty()) {
                            // На случай, если ранние уведомления потерялись до готовности сессии
                            notificationsResent = true
                            try {
                                out.write(NOTIFY_1)
                                out.write(NOTIFY_2)
                                out.flush()
                            } catch (_: Exception) {
                            }
                        }
                    }

                    0x0002 -> { // Disconnect от наушников
                        val status = if (raw.size >= 6) AapProtocol.readLe16(raw, 4) else -1
                        endReason = "Disconnect от AirPods (status=$status)"
                    }
                }
            }

            if (batteries.isEmpty()) {
                val summary = buildString {
                    append("подключение OK, но батареи нет; ответов: $reads")
                    if (exchange.isNotEmpty()) append(" [${exchange.joinToString(", ")}]")
                    append("; конец: $endReason")
                }
                return@withContext AapReadResult(null, summary.take(320))
            }
            val snapshot = buildSnapshot(
                batteries = batteries,
                primaryPlacement = primaryPlacement,
                secondaryPlacement = secondaryPlacement,
                budRole = budRole,
                modelNumber = modelNumber,
                bondedName = bondedName,
            )
            AapReadResult(snapshot, "прямое подключение: данные получены")
        } catch (e: Exception) {
            AapReadResult(null, "ошибка соединения: ${e.javaClass.simpleName}")
        } finally {
            scheduler.shutdownNow()
            closeQuietly()
        }
    }

    private fun buildSnapshot(
        batteries: Map<Int, AapProtocol.BatteryEntry>,
        primaryPlacement: Int?,
        secondaryPlacement: Int?,
        budRole: Int?,
        modelNumber: String?,
        bondedName: String?,
    ): AirPodsSnapshot {
        val single = batteries[AapProtocol.BATTERY_SINGLE]
        val left = batteries[AapProtocol.BATTERY_LEFT] ?: single
        val right = batteries[AapProtocol.BATTERY_RIGHT] ?: single
        val case = batteries[AapProtocol.BATTERY_CASE]

        var leftPlacement: Int? = null
        var rightPlacement: Int? = null
        if (primaryPlacement != null && secondaryPlacement != null) {
            when (budRole) {
                0x01 -> {
                    leftPlacement = primaryPlacement
                    rightPlacement = secondaryPlacement
                }

                0x02 -> {
                    rightPlacement = primaryPlacement
                    leftPlacement = secondaryPlacement
                }
            }
        }

        val displayModel = AapProtocol.displayNameForModelNumber(modelNumber)
        val model = if (displayModel == "AirPods 3") PodModel.AIRPODS_3 else PodModel.UNKNOWN
        val title = displayModel
            ?: modelNumber?.let { "AirPods ($it)" }
            ?: bondedName?.takeIf { it.isNotBlank() }
            ?: "AirPods"

        return AirPodsSnapshot(
            model = model,
            leftPercent = left?.percent,
            rightPercent = right?.percent,
            casePercent = case?.percent,
            leftCharging = left?.isCharging ?: false,
            rightCharging = right?.isCharging ?: false,
            caseCharging = case?.isCharging ?: false,
            leftInEar = leftPlacement == AapProtocol.PLACEMENT_IN_EAR,
            rightInEar = rightPlacement == AapProtocol.PLACEMENT_IN_EAR,
            bothInCase = leftPlacement == AapProtocol.PLACEMENT_IN_CASE &&
                rightPlacement == AapProtocol.PLACEMENT_IN_CASE,
            caseLid = LidState.UNKNOWN,
            updatedAt = System.currentTimeMillis(),
            deviceName = title,
        )
    }

    private fun isEnabled(adapter: BluetoothAdapter): Boolean = try {
        adapter.isEnabled
    } catch (_: SecurityException) {
        false
    }

    private fun describeFrame(raw: ByteArray): String {
        if (raw.size < 4) return "len=${raw.size}"
        val packetType = AapProtocol.readLe16(raw, 0)
        return when (packetType) {
            0x0001 -> "ConnectResp(status=${if (raw.size >= 6) AapProtocol.readLe16(raw, 4) else -1})"
            0x0002 -> "Disconnect(status=${if (raw.size >= 6) AapProtocol.readLe16(raw, 4) else -1})"
            0x0003 -> "DisconnectResp"
            AapProtocol.PACKET_TYPE_MESSAGE -> {
                if (raw.size >= 6) {
                    "Msg(cmd=0x%04X,len=%d)".format(AapProtocol.readLe16(raw, 4), raw.size)
                } else {
                    "Msg(len=${raw.size})"
                }
            }

            else -> "type=0x%04X,len=%d".format(packetType, raw.size)
        }
    }

    /**
     * Создаёт BR/EDR L2CAP CoC сокет на PSM 0x1001.
     *
     * Публичный BluetoothSocketSettings (API 36+) рассчитан на LE PSM 128..255 и 0x1001 не принимает,
     * поэтому основной путь — скрытый метод BluetoothDevice.createInsecureL2capSocket(int),
     * открытый через HiddenApiBypass (как в CAPod). Публичный API пробуем вторым на случай,
     * если прошивка его поддерживает.
     *
     * Возвращает пару: сокет или null и текст ошибки для диагностики.
     */
    @SuppressLint("MissingPermission")
    private fun createL2capSocket(device: BluetoothDevice): Pair<BluetoothSocket?, String?> {
        val errors = mutableListOf<String>()

        // Путь 1: скрытый BR/EDR API + обход ограничений скрытого API
        try {
            HiddenApiBypass.setExemptions("Landroid/bluetooth/")
            val method = BluetoothDevice::class.java.getDeclaredMethod(
                "createInsecureL2capSocket",
                Int::class.javaPrimitiveType,
            )
            val socket = method.invoke(device, PSM_AAP) as? BluetoothSocket
            if (socket != null) return socket to "hidden"
            errors += "hidden: null"
        } catch (e: Exception) {
            val cause = if (e is java.lang.reflect.InvocationTargetException) e.cause ?: e else e
            errors += "hidden: ${cause.javaClass.simpleName}: ${cause.message}"
        }

        // Путь 2: публичный BluetoothSocketSettings (обычно отклоняет PSM 0x1001)
        try {
            val settingsClass = Class.forName("android.bluetooth.BluetoothSocketSettings")
            val builderClass = Class.forName("android.bluetooth.BluetoothSocketSettings\$Builder")
            val builder = builderClass.getDeclaredConstructor().newInstance()
            builderClass.getMethod("setSocketType", Int::class.javaPrimitiveType).invoke(builder, SOCKET_TYPE_L2CAP)
            builderClass.getMethod("setL2capPsm", Int::class.javaPrimitiveType).invoke(builder, PSM_AAP)
            builderClass.getMethod("setAuthenticationRequired", Boolean::class.javaPrimitiveType).invoke(builder, false)
            builderClass.getMethod("setEncryptionRequired", Boolean::class.javaPrimitiveType).invoke(builder, false)
            val settings = builderClass.getMethod("build").invoke(builder)
            val create = BluetoothDevice::class.java.getMethod("createUsingSocketSettings", settingsClass)
            val socket = create.invoke(device, settings) as? BluetoothSocket
            if (socket != null) return socket to "public"
            errors += "public: null"
        } catch (e: Exception) {
            val cause = if (e is java.lang.reflect.InvocationTargetException) e.cause ?: e else e
            errors += "public: ${cause.javaClass.simpleName}: ${cause.message}"
        }

        return null to errors.joinToString("; ").take(220)
    }

    private fun connectWithTimeout(socket: BluetoothSocket, timeoutMs: Long): Boolean {
        val latch = CountDownLatch(1)
        val ok = AtomicBoolean(false)
        Thread {
            try {
                socket.connect()
                ok.set(true)
            } catch (_: Exception) {
            } finally {
                latch.countDown()
            }
        }.apply {
            isDaemon = true
            name = "AAP-L2CAP-connect"
            start()
        }
        val finished = try {
            latch.await(timeoutMs, TimeUnit.MILLISECONDS)
        } catch (_: InterruptedException) {
            false
        }
        if (!finished) {
            try {
                socket.close()
            } catch (_: Exception) {
            }
            return false
        }
        return ok.get()
    }
}
