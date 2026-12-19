package dev.jhks.f20obd.app

import android.app.Application
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import dev.jhks.f20obd.core.AccelTimer
import dev.jhks.f20obd.core.BmwProbe
import dev.jhks.f20obd.core.Elm327
import dev.jhks.f20obd.core.FakeElm327
import dev.jhks.f20obd.core.GForceMeter
import dev.jhks.f20obd.core.ObdLink
import dev.jhks.f20obd.core.ObdPoller
import dev.jhks.f20obd.core.Pids
import dev.jhks.f20obd.core.PollScheduler
import dev.jhks.f20obd.core.PollScheduler.Want
import dev.jhks.f20obd.core.SignalStore
import dev.jhks.f20obd.core.Vec3
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.concurrent.atomic.AtomicBoolean

enum class Tab(val title: String) { DASH("대시보드"), ACCEL("가속"), GFORCE("G-Force"), CONNECT("연결") }

sealed interface Connection {
    data object Off : Connection
    data class Connecting(val name: String) : Connection
    data class On(val name: String, val adapter: String, val supported: Int) : Connection
    data class Failed(val message: String) : Connection
}

data class UiState(
    val tab: Tab = Tab.CONNECT,
    val connection: Connection = Connection.Off,
    val values: Map<String, Double?> = emptyMap(),
    val boostBar: Double? = null,
    val runs: List<AccelTimer.RunState> = emptyList(),
    val runElapsedMs: List<Long?> = emptyList(),
    val g: GForceMeter.Reading? = null,
    val peaks: GForceMeter.Peaks = GForceMeter.Peaks(),
    val calibrating: Boolean = false,
    val calibrated: Boolean = false,
    val invertForward: Boolean = false,
    val probe: String? = null,
    val unanswered: List<String> = emptyList(),
)

class MainViewModel(app: Application) : AndroidViewModel(app), SensorEventListener {

    private val store = SignalStore()
    private val scheduler = PollScheduler()
    private val accel = AccelTimer()
    private val gMeter = GForceMeter()

    private val _ui = MutableStateFlow(UiState())
    val ui: StateFlow<UiState> = _ui.asStateFlow()

    @Volatile private var worker: Thread? = null
    /** Bumped on every connect and disconnect; a worker runs only while its own number is current. */
    @Volatile private var generation = 0
    private val probeRequested = AtomicBoolean(false)

    private val calibrationSamples = mutableListOf<Vec3>()
    @Volatile private var calibrating = false
    @Volatile private var lastG: GForceMeter.Reading? = null
    private var sensorsOn = false

    init {
        scheduler.setWanted(wantsFor(Tab.CONNECT))
        viewModelScope.launch {
            while (isActive) {
                refresh()
                delay(100)
            }
        }
    }

    fun selectTab(tab: Tab) {
        scheduler.setWanted(wantsFor(tab))
        _ui.update { it.copy(tab = tab) }
    }

    fun connectSimulator() = start("시뮬레이터") { FakeElm327() }

    fun connectBluetooth(name: String, address: String) =
        start(name) { BluetoothObd.open(getApplication(), address) }

    fun disconnect() {
        generation++
        worker?.interrupt()
        worker = null
        store.clearAll()
        _ui.update { it.copy(connection = Connection.Off) }
    }

    fun requestProbe() {
        probeRequested.set(true)
        _ui.update { it.copy(probe = "시험 중…") }
    }

    fun resetAccel() = accel.resetBest()

    fun resetPeaks() = gMeter.resetPeaks()

    fun calibrate() {
        synchronized(calibrationSamples) { calibrationSamples.clear() }
        calibrating = true
    }

    fun toggleInvert() {
        gMeter.invertForward = !gMeter.invertForward
    }

    private fun start(name: String, open: () -> ObdLink) {
        disconnect()
        val gen = generation
        _ui.update { it.copy(connection = Connection.Connecting(name), probe = null) }
        val thread = Thread({ runLink(gen, name, open) }, "obd")
        worker = thread
        thread.start()
    }

    private fun runLink(gen: Int, name: String, open: () -> ObdLink) {
        fun current() = generation == gen
        var link: ObdLink? = null
        try {
            link = open()
            val elm = Elm327(link)
            elm.initialize()
            val supported = elm.supportedPids()
            scheduler.reset()
            scheduler.setSupported(supported.ifEmpty { null })
            if (!current()) return
            _ui.update { it.copy(connection = Connection.On(name, elm.version, supported.size)) }

            val poller = ObdPoller(elm, scheduler, store)
            var lastSpeedAt = 0L
            while (current()) {
                if (probeRequested.getAndSet(false)) {
                    val text = describe(BmwProbe.run(elm))
                    _ui.update { it.copy(probe = text) }
                }
                val sent = poller.step()
                store.sample(Pids.SPEED.key)?.let { s ->
                    if (s.atMs > lastSpeedAt) {
                        lastSpeedAt = s.atMs
                        accel.feed(s.atMs, s.value)
                    }
                }
                if (!sent) Thread.sleep(10)
            }
        } catch (e: InterruptedException) {
            // disconnect() stopped us
        } catch (e: Exception) {
            if (current()) {
                _ui.update { it.copy(connection = Connection.Failed(e.message ?: e.javaClass.simpleName)) }
            }
        } finally {
            try { link?.close() } catch (_: Exception) {}
        }
    }

    private fun describe(r: BmwProbe.Result): String = when (r) {
        is BmwProbe.Result.Supported -> "가능: 엔진 ECU(0x12)가 BMW 확장주소 요청에 응답했습니다 (${r.reply}). DPF 데이터를 읽을 수 있습니다."
        is BmwProbe.Result.AdapterLacksCommand -> "불가: 어댑터가 ${r.command} 명령을 지원하지 않습니다. DPF 데이터에는 ENET Wi-Fi 어댑터나 정품급 ELM327이 필요합니다."
        is BmwProbe.Result.Refused -> "응답은 있으나 거부됨 (NRC 0x%02X). 어댑터는 됩니다.".format(r.nrc)
        is BmwProbe.Result.NoAnswer -> "응답 없음: ${r.detail}. 시동을 켠 상태에서 다시 시도하세요."
    }

    private fun refresh() {
        val now = System.currentTimeMillis()
        val values = Pids.ALL.associate { it.key to store.get(it.key, now, maxAgeFor(it.key)) }
        val map = values[Pids.MAP.key]
        val baro = values[Pids.BARO.key]
        val boost = if (map != null) (map - (baro ?: 101.3)) / 100.0 else null
        val runs = accel.states()
        _ui.update {
            it.copy(
                values = values,
                boostBar = boost,
                runs = runs,
                runElapsedMs = runs.indices.map { i -> accel.elapsed(i, now) },
                g = lastG,
                peaks = gMeter.peaks,
                calibrating = calibrating,
                calibrated = gMeter.isCalibrated,
                invertForward = gMeter.invertForward,
                unanswered = scheduler.dropped().mapNotNull { pid -> Pids.of(pid)?.label },
            )
        }
    }

    private fun maxAgeFor(key: String): Long = when (key) {
        Pids.BARO.key, Pids.FUEL_LEVEL.key, Pids.AMBIENT.key -> 60_000
        Pids.COOLANT.key, Pids.OIL_TEMP.key, Pids.INTAKE_TEMP.key, Pids.VOLTAGE.key -> 10_000
        else -> 2_000
    }

    private fun wantsFor(tab: Tab): List<Want> = when (tab) {
        Tab.DASH -> listOf(
            Want(Pids.RPM.pid, 150), Want(Pids.SPEED.pid, 200), Want(Pids.MAP.pid, 200),
            Want(Pids.ENGINE_LOAD.pid, 300), Want(Pids.MAF.pid, 500), Want(Pids.FUEL_RATE.pid, 1000),
            Want(Pids.COOLANT.pid, 2000), Want(Pids.OIL_TEMP.pid, 2000), Want(Pids.INTAKE_TEMP.pid, 2000),
            Want(Pids.VOLTAGE.pid, 2000), Want(Pids.BARO.pid, 10_000), Want(Pids.FUEL_LEVEL.pid, 10_000),
            Want(Pids.AMBIENT.pid, 10_000),
        )
        // The timer wants speed as often as the adapter can deliver it.
        Tab.ACCEL -> listOf(Want(Pids.SPEED.pid, 0))
        Tab.GFORCE -> listOf(Want(Pids.SPEED.pid, 500))
        Tab.CONNECT -> listOf(Want(Pids.SPEED.pid, 1000), Want(Pids.VOLTAGE.pid, 2000))
    }

    // Accelerometer for the G-Force page.

    fun startSensors() {
        if (sensorsOn) return
        val sm = getApplication<Application>().getSystemService(SensorManager::class.java) ?: return
        val sensor = sm.getDefaultSensor(Sensor.TYPE_ACCELEROMETER) ?: return
        sensorsOn = sm.registerListener(this, sensor, SensorManager.SENSOR_DELAY_GAME)
    }

    fun stopSensors() {
        if (!sensorsOn) return
        getApplication<Application>().getSystemService(SensorManager::class.java)?.unregisterListener(this)
        sensorsOn = false
    }

    override fun onSensorChanged(event: SensorEvent) {
        val v = Vec3(event.values[0].toDouble(), event.values[1].toDouble(), event.values[2].toDouble())
        if (calibrating) {
            val done = synchronized(calibrationSamples) {
                calibrationSamples += v
                if (calibrationSamples.size >= 100) {
                    gMeter.calibrate(calibrationSamples.toList())
                    true
                } else false
            }
            if (done) calibrating = false
            return
        }
        gMeter.feed(v)?.let { lastG = it }
    }

    override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) {}

    override fun onCleared() {
        disconnect()
        stopSensors()
    }
}
