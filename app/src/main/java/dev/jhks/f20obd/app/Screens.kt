package dev.jhks.f20obd.app

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import dev.jhks.f20obd.core.AccelTimer
import dev.jhks.f20obd.core.Pids
import kotlin.math.abs
import kotlin.math.min

private val Dim = Color(0xFF80858C)
private val Panel = Color(0xFF15171B)
private val Warn = Color(0xFFE5484D)

private fun fmt(v: Double?, decimals: Int = 0): String =
    if (v == null) "--" else "%.${decimals}f".format(v)

// ---------------------------------------------------------------- Dashboard

@Composable
fun DashboardScreen(ui: UiState) {
    val v = ui.values
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().weight(1.1f), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Gauge("RPM", v[Pids.RPM.key], 0.0, 5000.0, redFrom = 4500.0, text = fmt(v[Pids.RPM.key]), unit = "rpm", Modifier.weight(1f))
            Gauge("속도", v[Pids.SPEED.key], 0.0, 240.0, redFrom = null, text = fmt(v[Pids.SPEED.key]), unit = "km/h", Modifier.weight(1f))
            Gauge("부스트", ui.boostBar, -0.2, 2.0, redFrom = 1.8, text = fmt(ui.boostBar, 2), unit = "bar", Modifier.weight(1f))
        }
        Spacer(Modifier.height(12.dp))
        val tiles = listOf(
            Pids.COOLANT, Pids.OIL_TEMP, Pids.ENGINE_LOAD, Pids.INTAKE_TEMP,
            Pids.VOLTAGE, Pids.FUEL_RATE, Pids.FUEL_LEVEL, Pids.AMBIENT,
        )
        LazyVerticalGrid(
            columns = GridCells.Fixed(4),
            modifier = Modifier.fillMaxWidth().weight(1f),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            items(tiles) { def ->
                val decimals = when (def) { Pids.VOLTAGE, Pids.FUEL_RATE -> 1; else -> 0 }
                Tile(def.label, fmt(v[def.key], decimals), def.unit, missing = def.label in ui.unanswered)
            }
        }
    }
}

@Composable
private fun Tile(label: String, value: String, unit: String, missing: Boolean) {
    Column(
        Modifier.fillMaxWidth().height(96.dp).background(Panel, RoundedCornerShape(12.dp)).padding(12.dp),
    ) {
        Text(label, color = Dim, fontSize = 15.sp)
        Row(verticalAlignment = Alignment.Bottom) {
            Text(value, color = Color.White, fontSize = 34.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(6.dp))
            Text(unit, color = Dim, fontSize = 15.sp, modifier = Modifier.padding(bottom = 6.dp))
        }
        if (missing) Text("차량이 응답 안 함", color = Dim, fontSize = 11.sp)
    }
}

@Composable
private fun Gauge(
    label: String, value: Double?, min: Double, max: Double, redFrom: Double?,
    text: String, unit: String, modifier: Modifier,
) {
    Box(modifier.fillMaxHeight().background(Panel, RoundedCornerShape(16.dp)), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize().padding(18.dp)) {
            val d = min(size.width, size.height)
            val topLeft = Offset((size.width - d) / 2, (size.height - d) / 2)
            val stroke = d * 0.07f
            val arc = Size(d, d)
            drawArc(Color(0xFF2A2D33), 135f, 270f, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            if (redFrom != null) {
                val start = 135f + 270f * ((redFrom - min) / (max - min)).toFloat()
                drawArc(Warn.copy(alpha = 0.45f), start, 405f - start, false, topLeft, arc, style = Stroke(stroke))
            }
            if (value != null) {
                val f = ((value - min) / (max - min)).coerceIn(0.0, 1.0).toFloat()
                val color = if (redFrom != null && value >= redFrom) Warn else Accent
                drawArc(color, 135f, 270f * f, false, topLeft, arc, style = Stroke(stroke, cap = StrokeCap.Round))
            }
        }
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(text, color = Color.White, fontSize = 44.sp, fontWeight = FontWeight.Bold)
            Text(unit, color = Dim, fontSize = 16.sp)
            Text(label, color = Dim, fontSize = 16.sp)
        }
    }
}

// ---------------------------------------------------------------- Acceleration timer

@Composable
fun AccelScreen(ui: UiState, vm: MainViewModel) {
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Column(Modifier.weight(0.8f).fillMaxHeight(), verticalArrangement = Arrangement.Center) {
            Text(fmt(ui.values[Pids.SPEED.key]), color = Color.White, fontSize = 110.sp, fontWeight = FontWeight.Bold)
            Text("km/h", color = Dim, fontSize = 22.sp)
            Spacer(Modifier.height(24.dp))
            Text(
                "정차한 뒤 출발하면 0–100이, 해당 속도 아래에서 가속하면 100–200, 80–120이 자동으로 측정됩니다. " +
                    "OBD 속도는 1초에 몇 번, 1 km/h 단위로만 와서 ±0.2초 정도 오차가 있습니다. 서킷이나 안전한 곳에서만 측정하세요.",
                color = Dim, fontSize = 14.sp,
            )
            Spacer(Modifier.height(16.dp))
            OutlinedButton(onClick = vm::resetAccel) { Text("기록 초기화") }
        }
        Column(Modifier.weight(1.2f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterVertically)) {
            ui.runs.forEachIndexed { i, run -> RunRow(run, ui.runElapsedMs.getOrNull(i)) }
        }
    }
}

private fun seconds(ms: Long?): String = if (ms == null) "--" else "%.2f".format(ms / 1000.0)

@Composable
private fun RunRow(run: AccelTimer.RunState, elapsedMs: Long?) {
    val status = when (run.phase) {
        AccelTimer.Phase.WAITING -> "대기"
        AccelTimer.Phase.ARMED -> "준비됨"
        AccelTimer.Phase.RUNNING -> "측정 중 ${seconds(elapsedMs)} s"
    }
    Row(
        Modifier.fillMaxWidth().background(Panel, RoundedCornerShape(12.dp)).padding(16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(run.run.label, color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
            Text(status, color = if (run.phase == AccelTimer.Phase.RUNNING) Accent else Dim, fontSize = 15.sp)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(120.dp)) {
            Text("최근", color = Dim, fontSize = 13.sp)
            Text(seconds(run.lastMs), color = Color.White, fontSize = 28.sp)
        }
        Column(horizontalAlignment = Alignment.End, modifier = Modifier.width(120.dp)) {
            Text("최고", color = Dim, fontSize = 13.sp)
            Text(seconds(run.bestMs), color = Accent, fontSize = 28.sp, fontWeight = FontWeight.Bold)
        }
    }
}

// ---------------------------------------------------------------- G-Force

@Composable
fun GForceScreen(ui: UiState, vm: MainViewModel) {
    DisposableEffect(Unit) {
        vm.startSensors()
        onDispose { vm.stopSensors() }
    }
    Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
        Box(Modifier.fillMaxHeight().aspectRatio(1f), contentAlignment = Alignment.Center) {
            Canvas(Modifier.fillMaxSize()) {
                val r = size.minDimension / 2
                val c = center
                val scale = r / 1.2f // the edge is 1.2 g
                drawCircle(Panel, r, c)
                for (ring in listOf(0.5f, 1.0f)) drawCircle(Color(0xFF2A2D33), ring * scale, c, style = Stroke(2f))
                drawLine(Color(0xFF2A2D33), Offset(c.x - r, c.y), Offset(c.x + r, c.y), 2f)
                drawLine(Color(0xFF2A2D33), Offset(c.x, c.y - r), Offset(c.x, c.y + r), 2f)
                ui.g?.let { g ->
                    // Up on screen = braking (the body is thrown forward), right = right turn.
                    val p = Offset(
                        c.x + (g.lateralG.toFloat() * scale).coerceIn(-r, r),
                        c.y + (g.longitudinalG.toFloat() * scale).coerceIn(-r, r),
                    )
                    drawCircle(if (g.magnitude >= 1.0) Warn else Accent, r * 0.07f, p)
                }
            }
        }
        Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterVertically)) {
            val g = ui.g
            Text(if (g == null) "-- g" else "%.2f g".format(g.magnitude), color = Color.White, fontSize = 64.sp, fontWeight = FontWeight.Bold)
            Text(
                if (g == null) "" else "앞뒤 %+.2f g · 좌우 %+.2f g".format(g.longitudinalG, g.lateralG),
                color = Dim, fontSize = 16.sp,
            )
            Text("최대값", color = Dim, fontSize = 15.sp)
            Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                Peak("가속", ui.peaks.accel); Peak("제동", ui.peaks.brake)
                Peak("좌", ui.peaks.left); Peak("우", ui.peaks.right)
            }
            if (!ui.calibrated) {
                Text("차가 평지에 정차한 상태에서 '보정'을 눌러 주세요.", color = Warn, fontSize = 15.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = vm::calibrate, enabled = !ui.calibrating) { Text(if (ui.calibrating) "보정 중…" else "보정") }
                OutlinedButton(onClick = vm::toggleInvert) { Text(if (ui.invertForward) "앞뒤 반전: 켜짐" else "앞뒤 반전: 꺼짐") }
                OutlinedButton(onClick = vm::resetPeaks) { Text("최대값 초기화") }
            }
            val kmh = ui.values[Pids.SPEED.key]
            if (kmh != null && abs(kmh) > 0.5 && ui.calibrating) Text("움직이는 중에는 보정이 틀어집니다", color = Warn)
        }
    }
}

@Composable
private fun Peak(label: String, v: Double) {
    Column {
        Text(label, color = Dim, fontSize = 13.sp)
        Text("%.2f".format(v), color = if (v >= 1.0) Warn else Color.White, fontSize = 24.sp)
    }
}

// ---------------------------------------------------------------- Connection

@Composable
fun ConnectScreen(ui: UiState, vm: MainViewModel) {
    val context = LocalContext.current
    var permissionTick by remember { mutableIntStateOf(0) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { permissionTick++ }
    val hasPermission = remember(permissionTick) { BluetoothObd.hasPermission(context) }
    val paired = remember(permissionTick, hasPermission) { BluetoothObd.pairedDevices(context) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text("OBD 어댑터 연결", color = Color.White, fontSize = 26.sp, fontWeight = FontWeight.Bold)
        Text(
            when (val c = ui.connection) {
                Connection.Off -> "연결 안 됨. 시동(또는 점화)을 켜고 어댑터를 고르세요."
                is Connection.Connecting -> "${c.name}에 연결하는 중…"
                is Connection.On -> "${c.name} 연결됨 · ${c.adapter} · 지원 PID ${c.supported}개"
                is Connection.Failed -> "연결 실패: ${c.message}"
            },
            color = if (ui.connection is Connection.Failed) Warn else Dim, fontSize = 16.sp,
        )

        if (!hasPermission) {
            Button(onClick = { launcher.launch(android.Manifest.permission.BLUETOOTH_CONNECT) }) {
                Text("블루투스(근처 기기) 권한 허용")
            }
        } else if (paired.isEmpty()) {
            Text("페어링된 블루투스 기기가 없습니다. 안드로이드 설정에서 어댑터(OBDII 등, PIN 보통 1234)를 먼저 페어링하세요.", color = Dim)
        }
        for (d in paired) {
            OutlinedButton(onClick = { vm.connectBluetooth(d.name, d.address) }, modifier = Modifier.fillMaxWidth()) {
                Text("${d.name}  (${d.address})")
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = vm::connectSimulator) { Text("시뮬레이터로 연결") }
            OutlinedButton(onClick = vm::disconnect) { Text("연결 끊기") }
        }

        Spacer(Modifier.height(8.dp))
        Text("BMW 전용 데이터(DPF) 가능 여부 시험", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        Text(
            "엔진 ECU에 읽기 요청 하나(현재 진단 세션 조회)만 보냅니다. 아무것도 바꾸지 않습니다.",
            color = Dim, fontSize = 14.sp,
        )
        Button(onClick = vm::requestProbe, enabled = ui.connection is Connection.On) { Text("시험하기") }
        ui.probe?.let { Text(it, color = Color.White, fontSize = 16.sp) }
        if (ui.unanswered.isNotEmpty()) {
            Text("차량이 응답하지 않은 항목: ${ui.unanswered.joinToString(", ")}", color = Dim, fontSize = 14.sp)
        }
    }
}
