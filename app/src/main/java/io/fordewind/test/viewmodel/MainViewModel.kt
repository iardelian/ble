package io.fordewind.test.viewmodel

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import io.fordewind.test.bluetooth.BleManager
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import com.github.mikephil.charting.data.BarEntry
import kotlinx.coroutines.delay
import java.util.concurrent.ConcurrentLinkedQueue

data class RgbState(val connected: Boolean, val power: Boolean) {
    val statusText: String
        get() = when {
            !connected -> "Searching…"
            !power -> "Connected (OFF)"
            else -> "Connected (ON)"
        }
}


class MainViewModel(app: Application) : AndroidViewModel(app) {

    private val ble = BleManager(app.applicationContext)

    private val _state = MutableStateFlow(RgbState(false, false))
    val state: StateFlow<RgbState> = _state.asStateFlow()

    private val windowMs = 60_000L
    private val presses = ConcurrentLinkedQueue<Long>()

    private val _bars = MutableStateFlow<List<BarEntry>>(emptyList())
    val bars: StateFlow<List<BarEntry>> = _bars.asStateFlow()

    init {
        viewModelScope.launch {
            ble.state.collect { s ->
                _state.value = RgbState(s.connected, s.power)
            }
        }

        viewModelScope.launch {
            ble.presses.collect { ts ->
                presses.add(ts)
            }
        }

        viewModelScope.launch {
            while (true) {
                recompute()
                delay(1000)
            }
        }
    }

    fun start() = viewModelScope.launch { ble.start() }
    fun stop() = viewModelScope.launch { ble.stop() }

    fun togglePower() = viewModelScope.launch {
        val s = _state.value
        if (s.connected) ble.writePower(!s.power)
    }

    fun setRed() = viewModelScope.launch { if (_state.value.connected) ble.writeRgb(255, 0, 0) }
    fun setGreen() = viewModelScope.launch { if (_state.value.connected) ble.writeRgb(0, 255, 0) }
    fun setBlue() = viewModelScope.launch { if (_state.value.connected) ble.writeRgb(0, 0, 255) }

    private fun recompute() {
        val now = System.currentTimeMillis()
        while (true) {
            val head = presses.peek() ?: break
            if (now - head > windowMs) presses.poll() else break
        }

        val counts = IntArray(60)
        for (t in presses) {
            val ageSec = ((now - t) / 1000).toInt()
            if (ageSec in 0..59) counts[59 - ageSec]++
        }
        _bars.value = counts.mapIndexed { i, v -> BarEntry(i.toFloat(), v.toFloat()) }
    }

    override fun onCleared() {
        super.onCleared()
        ble.stop()
    }
}
