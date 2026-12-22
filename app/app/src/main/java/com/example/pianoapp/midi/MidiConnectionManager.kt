package com.example.pianoapp.midi

import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.content.Context
import android.media.midi.MidiDevice
import android.media.midi.MidiDeviceInfo
import android.media.midi.MidiManager
import android.media.midi.MidiOutputPort
import android.media.midi.MidiReceiver
import android.os.Handler
import android.os.Looper
import android.util.Log
import com.example.pianoapp.data.SavedMidiDevice
import com.example.pianoapp.data.SettingsStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

sealed interface MidiConnectionState {
    data object Disconnected : MidiConnectionState
    data class Connecting(val name: String) : MidiConnectionState
    data class Connected(val name: String, val isBluetooth: Boolean) : MidiConnectionState
    data class Reconnecting(val name: String, val attempt: Int) : MidiConnectionState
    data class Error(val message: String) : MidiConnectionState
}

/** Đồng hồ chung cho sự kiện phím và engine Play mode (ms, đơn điệu). */
fun nowMs(): Double = System.nanoTime() / 1_000_000.0

/**
 * Kết nối MIDI (yeu-cau 3.4): BLE-MIDI qua `MidiManager.openBluetoothDevice`, USB MIDI qua cùng API.
 * - Lưu thiết bị Bluetooth gần nhất, tự kết nối lại khi mở app.
 * - Mất kết nối (không phải do người dùng ngắt) thì thử lại với backoff 1s, 2s, 5s, 10s...
 * - Cắm USB MIDI khi đang không kết nối thì tự kết nối.
 */
class MidiConnectionManager(
    private val context: Context,
    private val settings: SettingsStore,
    private val scanner: BleMidiScanner,
    private val scope: CoroutineScope,
) {
    private val midiManager: MidiManager? = context.getSystemService(MidiManager::class.java)
    private val handler = Handler(Looper.getMainLooper())

    private val _state = MutableStateFlow<MidiConnectionState>(MidiConnectionState.Disconnected)
    val state: StateFlow<MidiConnectionState> = _state

    private val _noteInputs = MutableSharedFlow<NoteInput>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Sự kiện phím từ đàn thật. */
    val noteInputs: SharedFlow<NoteInput> = _noteInputs

    private val _pedalInputs = MutableSharedFlow<PedalInput>(extraBufferCapacity = 256, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    /** Pedal giữ tiếng từ đàn thật. */
    val pedalInputs: SharedFlow<PedalInput> = _pedalInputs

    val isMidiSupported: Boolean get() = midiManager != null

    private var device: MidiDevice? = null
    private var outputPort: MidiOutputPort? = null
    private var reconnectJob: Job? = null
    private var userDisconnected = false

    private val receiver = object : MidiReceiver() {
        private val parser = MidiEventParser()
        override fun onSend(msg: ByteArray, offset: Int, count: Int, timestamp: Long) {
            // timestamp của MidiReceiver cùng gốc System.nanoTime(); 0 nghĩa là "ngay bây giờ"
            val t = if (timestamp > 0) timestamp / 1_000_000.0 else nowMs()
            synchronized(parser) { parser.parse(msg, offset, count, t) { _pedalInputs.tryEmit(it) } }
                .forEach { _noteInputs.tryEmit(it) }
        }
    }

    init {
        midiManager?.registerDeviceCallback(object : MidiManager.DeviceCallback() {
            override fun onDeviceRemoved(info: MidiDeviceInfo) {
                if (info.id == device?.info?.id) onConnectionLost()
            }

            override fun onDeviceAdded(info: MidiDeviceInfo) {
                if (info.type == MidiDeviceInfo.TYPE_USB && device == null && reconnectJob?.isActive != true) connectUsb(info)
            }
        }, handler)
    }

    /** Gọi khi mở app: kết nối USB nếu đang cắm, nếu không thì thử thiết bị Bluetooth gần nhất. */
    fun autoConnect() {
        if (midiManager == null || device != null) return
        usbDevices().firstOrNull()?.let { connectUsb(it); return }
        scope.launch {
            val saved = settings.lastMidiDevice() ?: return@launch
            if (!scanner.hasPermissions() || !scanner.isBluetoothOn) return@launch
            startReconnectLoop(saved, firstAttemptNow = true)
        }
    }

    fun connectBle(bt: BluetoothDevice, name: String) {
        reconnectJob?.cancel()
        userDisconnected = false
        scope.launch {
            val saved = SavedMidiDevice(bt.address, name)
            _state.value = MidiConnectionState.Connecting(name)
            if (openBle(bt, name)) settings.saveMidiDevice(saved)
            else _state.value = MidiConnectionState.Error(
                "Không kết nối được $name. Đóng app khác đang kết nối với đàn, tắt đàn bật lại rồi thử lần nữa.",
            )
        }
    }

    fun connectUsb(info: MidiDeviceInfo) {
        val mm = midiManager ?: return
        reconnectJob?.cancel()
        userDisconnected = false
        val name = info.properties.getString(MidiDeviceInfo.PROPERTY_NAME) ?: "USB MIDI"
        _state.value = MidiConnectionState.Connecting(name)
        mm.openDevice(info, { d ->
            if (d == null || !attach(d, name, isBluetooth = false)) _state.value = MidiConnectionState.Error("Không mở được $name")
        }, handler)
    }

    /** Người dùng chủ động ngắt: không tự kết nối lại. */
    fun disconnect(forget: Boolean = false) {
        userDisconnected = true
        reconnectJob?.cancel()
        closeDevice()
        _state.value = MidiConnectionState.Disconnected
        if (forget) scope.launch { settings.clearMidiDevice() }
    }

    @Suppress("DEPRECATION")
    fun usbDevices(): List<MidiDeviceInfo> =
        midiManager?.devices?.filter { it.type == MidiDeviceInfo.TYPE_USB && it.outputPortCount > 0 }.orEmpty()

    // ---------------------------------------------------------------------------------------

    private fun onConnectionLost() {
        val name = (state.value as? MidiConnectionState.Connected)?.name ?: "đàn"
        val wasBluetooth = (state.value as? MidiConnectionState.Connected)?.isBluetooth == true
        closeDevice()
        _state.value = MidiConnectionState.Disconnected
        if (userDisconnected || !wasBluetooth) return
        scope.launch {
            val saved = settings.lastMidiDevice() ?: SavedMidiDevice("", name)
            if (saved.address.isNotEmpty()) startReconnectLoop(saved, firstAttemptNow = false)
        }
    }

    private fun startReconnectLoop(saved: SavedMidiDevice, firstAttemptNow: Boolean) {
        reconnectJob?.cancel()
        reconnectJob = scope.launch {
            var attempt = 0
            while (device == null && !userDisconnected) {
                attempt++
                if (attempt > 1 || !firstAttemptNow) {
                    _state.value = MidiConnectionState.Reconnecting(saved.name, attempt)
                    delay(BACKOFF_MS[minOf(attempt - 1, BACKOFF_MS.lastIndex)])
                }
                _state.value = MidiConnectionState.Reconnecting(saved.name, attempt)
                val bt = scanner.remoteDevice(saved.address)
                if (bt != null && scanner.hasPermissions() && scanner.isBluetoothOn && openBle(bt, saved.name)) return@launch
                if (attempt >= MAX_ATTEMPTS) {
                    _state.value = MidiConnectionState.Error("Không kết nối lại được ${saved.name}")
                    return@launch
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private suspend fun openBle(bt: BluetoothDevice, name: String): Boolean {
        val mm = midiManager ?: return false
        val opened = withTimeoutOrNull(OPEN_TIMEOUT_MS) {
            suspendCancellableCoroutine<MidiDevice?> { cont ->
                try {
                    mm.openBluetoothDevice(bt, { d -> if (cont.isActive) cont.resume(d) }, handler)
                } catch (e: SecurityException) {
                    if (cont.isActive) cont.resume(null)
                }
            }
        } ?: return false
        return attach(opened, name, isBluetooth = true)
    }

    private fun attach(d: MidiDevice, name: String, isBluetooth: Boolean): Boolean {
        if (d.info.outputPortCount == 0) { runCatching { d.close() }; return false }
        val port = d.openOutputPort(0) ?: run { runCatching { d.close() }; return false }
        closeDevice()
        port.connect(receiver)
        device = d
        outputPort = port
        _state.value = MidiConnectionState.Connected(name, isBluetooth)
        Log.i(TAG, "Connected to $name")
        return true
    }

    private fun closeDevice() {
        runCatching { outputPort?.disconnect(receiver) }
        runCatching { outputPort?.close() }
        runCatching { device?.close() }
        outputPort = null
        device = null
    }

    private companion object {
        const val TAG = "MidiConnection"
        val BACKOFF_MS = longArrayOf(1_000, 2_000, 5_000, 10_000)
        const val MAX_ATTEMPTS = 30
        const val OPEN_TIMEOUT_MS = 10_000L
    }
}
