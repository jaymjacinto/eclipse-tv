@file:OptIn(ExperimentalTvMaterial3Api::class)

package com.nuvio.tv.ui.screens.settings

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.Power
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.res.stringResource
import androidx.tv.material3.ExperimentalTvMaterial3Api
import com.nuvio.tv.R
import com.nuvio.tv.ui.theme.NuvioTheme

@Composable
internal fun ContentDiscoverySettingsContent(
    onNavigateToAddons: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    showPlugins: Boolean,
    initialFocusRequester: FocusRequester?
) {
    var focusPluginsOnReturn by rememberSaveable { mutableStateOf(false) }
    ContentDiscoveryHub(
        onNavigateToAddons = {
            focusPluginsOnReturn = false
            onNavigateToAddons()
        },
        onNavigateToPlugins = {
            focusPluginsOnReturn = true
            onNavigateToPlugins()
        },
        showPlugins = showPlugins,
        initialFocusRequester = initialFocusRequester,
        focusPluginsOnReturn = focusPluginsOnReturn && showPlugins,
    )
}

@Composable
internal fun MediaServerDirectory() {
    var connection by rememberSaveable { mutableStateOf<String?>(null) }
    val serversRequester = remember { FocusRequester() }
    val serverRequester = remember { FocusRequester() }
    BackHandler(enabled = connection != null) { connection = null }
    val id = connection
    if (id == null) {
        MediaServersSettingsContent(serversRequester, onOpenServer = { connection = it })
    } else {
        MediaServerSettingsContent(
            connectionId = id,
            initialFocusRequester = serverRequester,
            onOpenServer = { connection = it },
            onBack = { connection = null }
        )
    }
    LaunchedEffect(id) {
        val target = if (id == null) serversRequester else serverRequester
        repeat(6) {
            androidx.compose.runtime.withFrameNanos { }
            if (target.trySettingsFocus()) return@LaunchedEffect
        }
    }
}

@Composable
private fun ContentDiscoveryHub(
    onNavigateToAddons: () -> Unit,
    onNavigateToPlugins: () -> Unit,
    showPlugins: Boolean,
    initialFocusRequester: FocusRequester?,
    focusPluginsOnReturn: Boolean,
) {
    Column(
        modifier = Modifier.fillMaxSize(),
        verticalArrangement = Arrangement.spacedBy(NuvioTheme.spacing.md)
    ) {
        SettingsDetailHeader(
            title = stringResource(R.string.settings_content_discovery),
            subtitle = stringResource(R.string.settings_content_discovery_subtitle)
        )
        SettingsGroupCard(modifier = Modifier.fillMaxWidth()) {
            SettingsActionRow(
                title = stringResource(R.string.addon_title),
                subtitle = stringResource(R.string.settings_content_discovery_addons_subtitle),
                onClick = onNavigateToAddons,
                leadingIcon = Icons.Default.Extension,
                modifier = if (initialFocusRequester != null && !focusPluginsOnReturn) {
                    Modifier.focusRequester(initialFocusRequester)
                } else {
                    Modifier
                }
            )
            if (showPlugins) {
                SettingsActionRow(
                    title = stringResource(R.string.plugin_title),
                    subtitle = stringResource(R.string.settings_content_discovery_plugins_subtitle),
                    onClick = onNavigateToPlugins,
                    leadingIcon = Icons.Default.Power,
                    modifier = if (initialFocusRequester != null && focusPluginsOnReturn) {
                        Modifier.focusRequester(initialFocusRequester)
                    } else {
                        Modifier
                    }
                )
            }
        }
    }
}
