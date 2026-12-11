package com.example.pianoapp.midi

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothManager
import android.bluetooth.le.ScanCallback
import android.bluetooth.le.ScanResult
import android.bluetooth.le.ScanSettings
import android.content.Context
import android.content.pm.PackageManager
import android.location.LocationManager
import android.os.Build
import android.os.ParcelUuid
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import java.util.UUID

/**
 * Một thiết bị tìm thấy khi quét.
 * [advertisesMidi]: thiết bị có quảng bá service BLE-MIDI. Nếu false, thiết bị chỉ hiện vì tên giống đàn
 * (hoặc người dùng bật "Hiện mọi thiết bị"), có thể không kết nối MIDI được.
 */
data class BleMidiDevice(
    val device: BluetoothDevice,
    val name: String,
    val address: String,
    val rssi: Int,
    val advertisesMidi: Boolean,
)

/** Quét thiết bị BLE-MIDI. */
class BleMidiScanner(private val context: Context) {

    private val adapter get() = context.getSystemService(BluetoothManager::class.java)?.adapter

    val isBluetoothSupported: Boolean get() = adapter != null
    val isBluetoothOn: Boolean get() = adapter?.isEnabled == true

    /**
     * Android 11 trở xuống: quét Bluetooth LE trả về rỗng (không báo lỗi) nếu Vị trí đang tắt.
     * Android 12+ dùng quyền BLUETOOTH_SCAN nên không cần Vị trí.
     */
    val needsLocationOn: Boolean
        get() = Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            context.getSystemService(LocationManager::class.java)?.let { !LocationManagerCompat.isLocationEnabled(it) } == true

    fun hasPermissions(): Boolean = requiredPermissions().all {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    /**
     * Danh sách thiết bị tìm thấy, cập nhật mỗi khi có thiết bị mới hoặc RSSI thay đổi.
     * Dừng quét khi collector bị huỷ.
     *
     * Quét KHÔNG dùng bộ lọc phần cứng theo service UUID: một số đàn (và một số chip Bluetooth của điện thoại)
     * đặt UUID MIDI trong gói scan response nên bộ lọc phần cứng bỏ sót. Thay vào đó lọc trong code:
     * giữ thiết bị có quảng bá UUID MIDI, hoặc tên giống đàn/thiết bị MIDI, hoặc mọi thiết bị nếu [showAll].
     */
    @SuppressLint("MissingPermission") // đã kiểm tra hasPermissions() trước khi gọi
    fun scan(showAll: Boolean = false): Flow<List<BleMidiDevice>> = callbackFlow {
        val scanner = adapter?.bluetoothLeScanner
        if (scanner == null || !hasPermissions()) {
            close(IllegalStateException("Bluetooth chưa bật hoặc chưa được cấp quyền"))
            return@callbackFlow
        }
        val found = linkedMapOf<String, BleMidiDevice>()
        val callback = object : ScanCallback() {
            override fun onScanResult(callbackType: Int, result: ScanResult) {
                val d = result.device
                val name = result.scanRecord?.deviceName ?: runCatching { d.name }.getOrNull()
                val midi = result.scanRecord?.serviceUuids?.contains(MIDI_SERVICE) == true
                val prev = found[d.address]
                val isMidi = midi || prev?.advertisesMidi == true
                val shownName = name ?: prev?.name?.takeIf { it != d.address }
                if (!isMidi && !showAll && !looksLikeMidiName(shownName)) return
                found[d.address] = BleMidiDevice(d, shownName ?: d.address, d.address, result.rssi, isMidi)
                trySend(sorted(found.values))
            }

            override fun onScanFailed(errorCode: Int) {
                close(IllegalStateException("Quét Bluetooth thất bại (mã $errorCode). Thử tắt rồi bật lại Bluetooth."))
            }
        }
        val settings = ScanSettings.Builder().setScanMode(ScanSettings.SCAN_MODE_LOW_LATENCY).build()
        scanner.startScan(null, settings, callback)
        trySend(emptyList())
        awaitClose { runCatching { scanner.stopScan(callback) } }
    }

    @SuppressLint("MissingPermission")
    fun remoteDevice(address: String): BluetoothDevice? =
        runCatching { adapter?.getRemoteDevice(address) }.getOrNull()

    companion object {
        val MIDI_SERVICE_UUID: UUID = UUID.fromString("03B80E5A-EDE8-4B33-A751-6CE34EC4C700")
        private val MIDI_SERVICE = ParcelUuid(MIDI_SERVICE_UUID)

        /** Tên thường gặp của đàn điện / thiết bị MIDI Bluetooth (ví dụ Roland FP-30X hiện là "FP-30X"). */
        private val MIDI_NAME = Regex(
            "midi|piano|roland|yamaha|casio|kawai|korg|kurzweil|nord|\\bfp-|\\brd-|\\bhp\\d|\\blx\\d|\\bf-\\d|\\bgo:|" +
                "\\bp-\\d|\\bdgx|\\bpsr|\\bclp|\\bcvp|\\bpx-|\\bcdp|\\bap-|\\bes\\d|\\bca\\d|\\bmp\\d|widi|md-bt|puc",
            RegexOption.IGNORE_CASE,
        )

        fun looksLikeMidiName(name: String?): Boolean = name != null && MIDI_NAME.containsMatchIn(name)

        private fun sorted(list: Collection<BleMidiDevice>) =
            list.sortedWith(compareByDescending<BleMidiDevice> { it.advertisesMidi }.thenByDescending { it.rssi })

        fun requiredPermissions(): Array<String> =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                arrayOf(Manifest.permission.BLUETOOTH_SCAN, Manifest.permission.BLUETOOTH_CONNECT)
            } else {
                arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
            }
    }
}
