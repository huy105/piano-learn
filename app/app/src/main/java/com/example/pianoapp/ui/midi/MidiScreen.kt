package com.example.pianoapp.ui.midi

import android.media.midi.MidiDeviceInfo
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Usb
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.pianoapp.AppContainer
import com.example.pianoapp.midi.BleMidiDevice
import com.example.pianoapp.midi.BleMidiScanner
import com.example.pianoapp.midi.MidiConnectionState
import com.example.pianoapp.ui.common.MidiStatusChip
import kotlinx.coroutines.Job
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/** Màn hình quét và kết nối thiết bị MIDI (yeu-cau 3.4). */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MidiScreen(container: AppContainer, onBack: () -> Unit) {
    val midi = container.midi
    val scanner = container.bleScanner
    val state by midi.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var devices by remember { mutableStateOf<List<BleMidiDevice>>(emptyList()) }
    var scanning by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var scanJob by remember { mutableStateOf<Job?>(null) }
    var usbDevices by remember { mutableStateOf(midi.usbDevices()) }
    var showAll by remember { mutableStateOf(false) }

    fun startScan() {
        message = null
        devices = emptyList()
        if (!scanner.isBluetoothSupported) { message = "Máy không hỗ trợ Bluetooth"; return }
        if (!scanner.isBluetoothOn) { message = "Hãy bật Bluetooth rồi thử lại"; return }
        if (scanner.needsLocationOn) { message = "Android 11 trở xuống cần bật Vị trí (GPS) thì mới tìm được thiết bị Bluetooth. Hãy bật Vị trí rồi thử lại."; return }
        scanJob?.cancel()
        scanJob = scope.launch {
            scanning = true
            try {
                // Hết thời gian quét thì withTimeoutOrNull trả null, không ném lỗi
                withTimeoutOrNull(SCAN_DURATION_MS) {
                    scanner.scan(showAll).collect { devices = it }
                }
            } catch (e: CancellationException) {
                throw e // người dùng bấm kết nối / rời màn hình: không phải lỗi
            } catch (e: Exception) {
                message = e.message
            } finally {
                scanning = false
            }
            if (devices.isEmpty() && message == null) message = NOT_FOUND_HELP
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { result ->
        if (result.values.all { it }) startScan() else message = "Cần quyền Bluetooth để tìm đàn"
    }

    DisposableEffect(Unit) { onDispose { scanJob?.cancel() } }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Kết nối đàn", fontWeight = FontWeight.SemiBold) },
                navigationIcon = { IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, "Quay lại") } },
                actions = { MidiStatusChip(state, onClick = {}, Modifier.padding(end = 12.dp)) },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.fillMaxSize().padding(padding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (!midi.isMidiSupported) {
                item { InfoCard("Máy này không hỗ trợ MIDI. Bạn vẫn luyện được bằng bàn phím ảo trên màn hình.") }
            }

            item {
                CurrentConnectionCard(
                    state = state,
                    onDisconnect = { midi.disconnect() },
                    onForget = { midi.disconnect(forget = true) },
                )
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Đàn Bluetooth", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Button(
                        enabled = !scanning && midi.isMidiSupported,
                        onClick = {
                            if (scanner.hasPermissions()) startScan()
                            else permissionLauncher.launch(BleMidiScanner.requiredPermissions())
                        },
                    ) {
                        if (scanning) {
                            CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                            Spacer(Modifier.width(8.dp))
                            Text("Đang tìm…")
                        } else Text("Tìm đàn")
                    }
                }
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = showAll, onCheckedChange = { showAll = it }, enabled = !scanning)
                    Text(
                        "Hiện mọi thiết bị Bluetooth (dùng khi không thấy đàn trong danh sách)",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }

            message?.let { item { InfoCard(it) } }

            items(devices, key = { it.address }) { d ->
                DeviceRow(
                    icon = { Icon(Icons.Default.Bluetooth, null) },
                    title = d.name,
                    subtitle = if (d.advertisesMidi) "Bluetooth MIDI · ${d.rssi} dBm"
                    else "${d.address} · ${d.rssi} dBm · không báo là thiết bị MIDI, có thể không kết nối được",
                    onClick = {
                        scanJob?.cancel(); scanning = false
                        midi.connectBle(d.device, d.name)
                    },
                )
            }

            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("Đàn USB", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    OutlinedButton(onClick = { usbDevices = midi.usbDevices() }) { Text("Làm mới") }
                }
            }
            if (usbDevices.isEmpty()) {
                item { Text("Chưa có đàn USB nào được cắm.", color = MaterialTheme.colorScheme.onSurfaceVariant) }
            }
            items(usbDevices, key = { it.id }) { info ->
                val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "USB MIDI"
                DeviceRow(icon = { Icon(Icons.Default.Usb, null) }, title = name, subtitle = "USB", onClick = { midi.connectUsb(info) })
            }
        }
    }
}

@Composable
private fun CurrentConnectionCard(state: MidiConnectionState, onDisconnect: () -> Unit, onForget: () -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Trạng thái", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                when (state) {
                    is MidiConnectionState.Connected -> "Đã kết nối: ${state.name}"
                    is MidiConnectionState.Connecting -> "Đang kết nối ${state.name}…"
                    is MidiConnectionState.Reconnecting -> "Mất kết nối, đang thử lại ${state.name} (lần ${state.attempt})…"
                    is MidiConnectionState.Error -> state.message
                    MidiConnectionState.Disconnected -> "Chưa kết nối đàn nào"
                },
                style = MaterialTheme.typography.titleMedium,
            )
            if (state is MidiConnectionState.Connected || state is MidiConnectionState.Reconnecting) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilledTonalButton(onClick = onDisconnect) { Text("Ngắt kết nối") }
                    OutlinedButton(onClick = onForget) { Text("Quên đàn này") }
                }
            }
        }
    }
}

@Composable
private fun DeviceRow(icon: @Composable () -> Unit, title: String, subtitle: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHigh),
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(14.dp)) {
            icon()
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Text("Kết nối", color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun InfoCard(text: String) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
        Text(text, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSecondaryContainer)
    }
}

private const val SCAN_DURATION_MS = 15_000L

private val NOT_FOUND_HELP = """
    Không tìm thấy đàn. Hãy kiểm tra:
    • Bluetooth trên đàn đang bật (với Roland FP-30X: đèn Bluetooth trên đàn sáng).
    • Đàn không đang kết nối MIDI với app khác (ví dụ Roland Piano Every Day) hay điện thoại khác: đàn chỉ nhận một kết nối MIDI một lúc. Hãy đóng app đó hoặc tắt Bluetooth ở máy kia.
    • Không cần ghép đôi đàn trong Cài đặt Bluetooth của điện thoại. Nếu đã ghép đôi để dùng MIDI mà vẫn không thấy, hãy "Quên thiết bị" đó rồi tìm lại ở đây.
    • Để điện thoại gần đàn, rồi tắt đàn bật lại và bấm "Tìm đàn" lần nữa.
    • Vẫn không thấy: tick "Hiện mọi thiết bị Bluetooth" rồi tìm lại.
""".trimIndent()
