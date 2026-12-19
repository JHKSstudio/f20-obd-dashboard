package dev.jhks.f20obd.app

import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContent {
            MaterialTheme(colorScheme = darkColorScheme(primary = Accent, background = Color.Black, surface = Color.Black)) {
                Surface(Modifier.fillMaxSize(), color = Color.Black) { App(vm) }
            }
        }
    }
}

val Accent = Color(0xFF1C69D4)

@Composable
fun App(vm: MainViewModel) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    Row(Modifier.fillMaxSize()) {
        Column(
            Modifier.fillMaxHeight().width(150.dp).background(Color(0xFF101114)).padding(vertical = 12.dp),
        ) {
            for (tab in Tab.entries) {
                val selected = tab == ui.tab
                TextButton(onClick = { vm.selectTab(tab) }, modifier = Modifier.fillMaxWidth().height(64.dp)) {
                    Text(
                        tab.title,
                        fontSize = 20.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        color = if (selected) Accent else Color(0xFFB0B4BA),
                    )
                }
            }
            Spacer(Modifier.weight(1f))
            Text(
                statusLine(ui.connection),
                color = Color(0xFF80858C),
                fontSize = 13.sp,
                modifier = Modifier.padding(horizontal = 12.dp),
            )
        }
        Box(Modifier.fillMaxSize().padding(16.dp)) {
            when (ui.tab) {
                Tab.DASH -> DashboardScreen(ui)
                Tab.ACCEL -> AccelScreen(ui, vm)
                Tab.GFORCE -> GForceScreen(ui, vm)
                Tab.CONNECT -> ConnectScreen(ui, vm)
            }
        }
    }
}

fun statusLine(c: Connection): String = when (c) {
    Connection.Off -> "연결 안 됨"
    is Connection.Connecting -> "연결 중: ${c.name}"
    is Connection.On -> "연결됨: ${c.name}"
    is Connection.Failed -> "연결 실패"
}
