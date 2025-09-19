package io.fordewind.test.bluetooth

import android.annotation.SuppressLint
import android.bluetooth.*
import android.bluetooth.le.*
import android.content.Context
import android.os.Build
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import java.util.UUID

@SuppressLint("MissingPermission")
class BleManager(private val context: Context) {

    data class DeviceState(
        val connected: Boolean = false,
        val power: Boolean = false,
        val r: Int = 0,
        val g: Int = 0,
        val b: Int = 0
    )

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val btMgr: BluetoothManager = context.getSystemService(BluetoothManager::class.java)
    private val adapter: BluetoothAdapter = btMgr.adapter
    private val scanner: BluetoothLeScanner? get() = adapter.bluetoothLeScanner

    private var gatt: BluetoothGatt? = null
    private var rgbChar: BluetoothGattCharacteristic? = null

    private val _state = MutableStateFlow(DeviceState())
    val state: StateFlow<DeviceState> = _state

    private var evtChar: BluetoothGattCharacteristic? = null
    private val _presses = MutableSharedFlow<Long>(extraBufferCapacity = 64)
    val presses: SharedFlow<Long> = _presses

    private val SVC_UUID: UUID = UUID.fromString("000000FF-0000-1000-8000-00805F9B34FB")
    private val CHR_UUID: UUID = UUID.fromString("0000FF01-0000-1000-8000-00805F9B34FB")
    private val CCCD_UUID: UUID = UUID.fromString("00002902-0000-1000-8000-00805F9B34FB")
    private val CHR_EVT_UUID: UUID = UUID.fromString("0000FF10-0000-1000-8000-00805F9B34FB")
    private val DEVICE_NAME = "FORDEWIND"

    fun start() = scope.launch {
        if (!adapter.isEnabled) return@launch
        startScanForDevice()
    }

    fun stop() {
        try { scanner?.stopScan(scanCb) } catch (e: Exception) {
            e.printStackTrace()
        }
        gatt?.close()
        gatt = null
        rgbChar = null
        _state.value = DeviceState()
    }

    fun writePower(on: Boolean) {
        write(bytesOfPower(on))
    }

    fun writeRgb(r: Int, g: Int, b: Int) {
        write(byteArrayOf(
            r.toByte(),
            g.toByte(),
            b.toByte()
        ))
    }

    private fun startScanForDevice() {
        val filter = ScanFilter.Builder()
            .setDeviceName(DEVICE_NAME)
            .build()
        val settings = ScanSettings.Builder()
            .setScanMode(ScanSettings.SCAN_MODE_BALANCED)
            .build()
        scanner?.startScan(listOf(filter), settings, scanCb)
    }

    private val scanCb = object : ScanCallback() {
        override fun onScanResult(callbackType: Int, result: ScanResult) {
            try { scanner?.stopScan(this) } catch (e: Exception) {
                e.printStackTrace()
            }
            result.device.connectGatt(context, false, gattCb, BluetoothDevice.TRANSPORT_LE)
        }
        override fun onBatchScanResults(results: MutableList<ScanResult>) {}
        override fun onScanFailed(errorCode: Int) {
            scope.launch { startScanForDevice() }
        }
    }

    private enum class SubscribeStage { NONE, RGB_DONE, ALL_DONE }
    private var subscribeStage = SubscribeStage.NONE


    private val gattCb = object : BluetoothGattCallback() {

        override fun onConnectionStateChange(g: BluetoothGatt, status: Int, newState: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) {
                _state.value = DeviceState()
                g.close()
                scope.launch { startScanForDevice() }
                return
            }
            if (newState == BluetoothProfile.STATE_CONNECTED) {
                gatt = g
                _state.value = _state.value.copy(connected = true)
                g.discoverServices()
            } else if (newState == BluetoothProfile.STATE_DISCONNECTED) {
                _state.value = DeviceState()
                g.close()
                scope.launch { startScanForDevice() }
            }
        }


        override fun onServicesDiscovered(g: BluetoothGatt, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return
            val svc = g.getService(SVC_UUID) ?: return
            rgbChar = svc.getCharacteristic(CHR_UUID)
            evtChar = svc.getCharacteristic(CHR_EVT_UUID)

            subscribeStage = SubscribeStage.NONE
            enableNotifications(rgbChar)

            rgbChar?.let { g.readCharacteristic(it) }
        }

        override fun onCharacteristicChanged(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic) {
            when (characteristic.uuid) {
                CHR_UUID -> parseAndPublish(characteristic.value)
                CHR_EVT_UUID -> parsePressEvent(characteristic.value)
            }
        }

        override fun onCharacteristicRead(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {
            if (status == BluetoothGatt.GATT_SUCCESS && characteristic.uuid == CHR_UUID) {
                parseAndPublish(characteristic.value)
            }
        }

        override fun onCharacteristicWrite(g: BluetoothGatt, characteristic: BluetoothGattCharacteristic, status: Int) {}

        override fun onDescriptorWrite(g: BluetoothGatt, d: BluetoothGattDescriptor, status: Int) {
            if (status != BluetoothGatt.GATT_SUCCESS) return
            val which = d.characteristic.uuid
            if (which == CHR_UUID && subscribeStage == SubscribeStage.NONE) {
                subscribeStage = SubscribeStage.RGB_DONE
                enableNotifications(evtChar)
            } else if (which == CHR_EVT_UUID && subscribeStage == SubscribeStage.RGB_DONE) {
                subscribeStage = SubscribeStage.ALL_DONE
            }
        }
    }

    @Suppress("DEPRECATION")
    private fun enableNotifications(c: BluetoothGattCharacteristic?) {
        val mainGatt = gatt ?: return
        val characteristic = c ?: return
        mainGatt.setCharacteristicNotification(characteristic, true)
        val descriptor = characteristic.getDescriptor(CCCD_UUID) ?: return
        if (Build.VERSION.SDK_INT >= 33) {
            mainGatt.writeDescriptor(descriptor, BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE)
        } else {
            descriptor.value = BluetoothGattDescriptor.ENABLE_NOTIFICATION_VALUE
            mainGatt.writeDescriptor(descriptor)
        }
    }

    private fun parsePressEvent(bytes: ByteArray?) {
        if (bytes == null || bytes.size < 5) return
        val type = bytes[0].toInt() and 0xFF
        if (type != 0x01) return
        _presses.tryEmit(System.currentTimeMillis())
    }

    private fun parseAndPublish(bytes: ByteArray?) {
        if (bytes == null || bytes.size < 4) return
        val p = bytes[0].toInt() and 0xFF
        val r = bytes[1].toInt() and 0xFF
        val g = bytes[2].toInt() and 0xFF
        val b = bytes[3].toInt() and 0xFF
        _state.value = _state.value.copy(power = (p != 0), r = r, g = g, b = b)
    }

    private fun bytesOfPower(on: Boolean): ByteArray = byteArrayOf(if (on) 1 else 0)

    @Suppress("DEPRECATION")
    private fun write(payload: ByteArray) {
        val mainGatt = gatt ?: return
        val characteristic = rgbChar ?: return

        if (Build.VERSION.SDK_INT >= 33) {
            mainGatt.writeCharacteristic(characteristic, payload, BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT)
        } else {
            run {
                characteristic.writeType = BluetoothGattCharacteristic.WRITE_TYPE_DEFAULT
                characteristic.value = payload
                mainGatt.writeCharacteristic(characteristic)
            }
        }
    }

}
