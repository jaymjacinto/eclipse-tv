package com.nuvio.tv.ui.screens.home

import android.content.Context
import androidx.compose.runtime.mutableIntStateOf

// Backdrop budget belongs to the TV, independent of the signed-in viewer.
internal object EclipsePreferences {
    private val selection = mutableIntStateOf(-1)
    private const val KEY = "backdrop"
    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences("eclipse_display", Context.MODE_PRIVATE)

    fun mode(context: Context): Int {
        if (selection.intValue < 0) selection.intValue = prefs(context).getInt(KEY, 0).coerceIn(0, 4)
        return selection.intValue
    }

    fun select(context: Context, value: Int) {
        require(value in 0..4)
        selection.intValue = value
        prefs(context).edit().putInt(KEY, value).apply()
    }
}
