package com.nuvio.tv

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color

import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.tv.material3.Text


// The profile picker is shown before a viewer is chosen. Keep scenery device-wide.
private val gradients = listOf(
    "Ink" to Color(0xFF020203),
    "Graphite" to Color(0xFF35373D),
    "Midnight" to Color(0xFF104344),
    "Obsidian" to Color(0xFF291D41),
    "Carbon" to Color(0xFF24384B)
)
@Composable
private fun scenery(profile: Boolean): MutableIntState {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("halo_scenery", 0) }
    val key = if (profile) "gradient_profiles" else "gradient_collections"
    val choice = remember(prefs, key) { mutableIntStateOf(prefs.getInt(key, if (profile) 1 else 2)) }
    DisposableEffect(choice) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { store, name ->
            if (name == key) choice.intValue = store.getInt(key, if (profile) 1 else 2)
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return choice
}

@Composable
internal fun ScenePicker(profile: Boolean) {
    val prefs = LocalContext.current.getSharedPreferences("halo_scenery", 0)
    val choice = scenery(profile)
    Text(if (profile) "Profiles  ·  Background on this TV" else "Collections  ·  Background on this TV", color = Color.White)
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        gradients.forEachIndexed { index, (label, _) ->
            EclipseChoice(label, selected = choice.intValue == index) {
                prefs.edit().putInt(if (profile) "gradient_profiles" else "gradient_collections", index).apply()
            }
        }
    }
}

@Composable
internal fun HaloSky(profile: Boolean) {
    val index = scenery(profile).intValue
    val shade = gradients.getOrNull(index)?.second ?: Spotlight.ink
    Box(Modifier.fillMaxSize().background(Spotlight.ink).then(
        if (index == 0) Modifier else Modifier.background(Brush.linearGradient(
            0f to Spotlight.ink, .52f to Spotlight.panel, 1f to shade,
            start = androidx.compose.ui.geometry.Offset(0f, Float.POSITIVE_INFINITY),
            end = androidx.compose.ui.geometry.Offset(Float.POSITIVE_INFINITY, 0f)
        ))
    ))
}
