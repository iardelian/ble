package io.fordewind.test.ui

import android.Manifest
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothManager
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import io.fordewind.test.R
import io.fordewind.test.viewmodel.MainViewModel
import kotlinx.coroutines.launch
import com.github.mikephil.charting.charts.BarChart
import com.github.mikephil.charting.data.BarData
import com.github.mikephil.charting.data.BarDataSet
import com.github.mikephil.charting.formatter.DefaultValueFormatter
import io.fordewind.test.ble.BleForegroundService
import io.fordewind.test.utils.ZeroHidingIntValueFormatter

class MainActivity : AppCompatActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val tv = findViewById<TextView>(R.id.tvStatus)
        val btnPower = findViewById<Button>(R.id.btnPower)
        val btnRed = findViewById<Button>(R.id.btnRed)
        val btnGreen = findViewById<Button>(R.id.btnGreen)
        val btnBlue = findViewById<Button>(R.id.btnBlue)
        val chart = findViewById<BarChart>(R.id.barChart)

        chart.axisLeft.axisMinimum = 0f
        chart.description.isEnabled = false
        chart.axisRight.isEnabled = false
        chart.xAxis.setDrawGridLines(false)
        chart.axisLeft.granularity = 1f
        chart.legend.isEnabled = false


        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                launch {
                    vm.state.collect { s ->
                        tv.text = s.statusText
                        btnPower.text = if (s.power) "TURN OFF" else "TURN ON"
                    }
                }
                launch {
                    vm.bars.collect { entries ->
                        val dataSet = (chart.data?.getDataSetByIndex(0) as? BarDataSet)?.apply {
                            values = entries
                            valueFormatter = ZeroHidingIntValueFormatter()
                            setDrawValues(true)
                        } ?: BarDataSet(entries, "Clicks/min").apply {
                            valueFormatter = ZeroHidingIntValueFormatter()
                            valueTextSize = 12f
                            setDrawValues(true)
                        }

                        val data = BarData(dataSet).apply {
                            barWidth = 0.8f
                            setValueFormatter(ZeroHidingIntValueFormatter())
                            setDrawValues(true)
                        }

                        chart.data = data
                        chart.notifyDataSetChanged()
                        chart.invalidate()
                    }
                }
            }
        }

        btnPower.setOnClickListener { vm.togglePower() }
        btnRed.setOnClickListener { vm.setRed() }
        btnGreen.setOnClickListener { vm.setGreen() }
        btnBlue.setOnClickListener { vm.setBlue() }

        checkPermissionsStartBt()
    }


    private val enableBtLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        checkPermissionsStartBt()
    }

    private fun checkPermissionsStartBt() {
        if (!isBluetoothEnabled()) {
            requestEnableBluetooth()
            return
        }
        if (!hasAllBlePermissions()) {
            permLauncher.launch(requiredBlePermissions())
            return
        }
        BleForegroundService.start(this)

        vm.start()
    }

    private fun isBluetoothEnabled(): Boolean {
        val mgr = getSystemService(BluetoothManager::class.java)
        return mgr.adapter?.isEnabled == true
    }

    private fun requestEnableBluetooth() {
        val intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)
        enableBtLauncher.launch(intent)
    }

    private fun requiredBlePermissions(): Array<String> {
        return when {
            Build.VERSION.SDK_INT >= 33 -> arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.POST_NOTIFICATIONS
            )
            Build.VERSION.SDK_INT >= 31 -> arrayOf(
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_CONNECT
            )
            else -> arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    private fun hasAllBlePermissions(): Boolean {
        return requiredBlePermissions().all {
            ContextCompat.checkSelfPermission(this, it) == PackageManager.PERMISSION_GRANTED
        }
    }

    private val permLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        val granted = results.values.all { it }
        if (granted) {
            checkPermissionsStartBt()
        } else {
            Toast.makeText(this, "Bluetooth permissions required", Toast.LENGTH_SHORT).show()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        vm.stop()
        BleForegroundService.stop(this)
    }

}