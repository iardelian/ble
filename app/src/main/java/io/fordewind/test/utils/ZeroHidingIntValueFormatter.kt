package io.fordewind.test.utils

import com.github.mikephil.charting.formatter.ValueFormatter
import com.github.mikephil.charting.data.BarEntry

/** Shows integers for >0, hides labels for 0. */
class ZeroHidingIntValueFormatter : ValueFormatter() {
    override fun getBarLabel(e: BarEntry?): String {
        val y = e?.y ?: return ""
        return if (y == 0f) "" else y.toInt().toString()
    }
    override fun getFormattedValue(value: Float): String {
        return if (value == 0f) "" else value.toInt().toString()
    }
}