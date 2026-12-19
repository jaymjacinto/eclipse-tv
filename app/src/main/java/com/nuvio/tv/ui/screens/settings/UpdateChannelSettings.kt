package com.nuvio.tv.ui.screens.settings

import androidx.activity.ComponentActivity
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.OpenInNew
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nuvio.tv.updater.EclipseFeed
import com.nuvio.tv.R
import com.nuvio.tv.updater.UpdateChannel
import com.nuvio.tv.updater.UpdateViewModel

@Composable
internal fun UpdateChannelSettings(
    initialFocusRequester: FocusRequester?,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val viewModel: UpdateViewModel = hiltViewModel(context as ComponentActivity)
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var origin by androidx.compose.runtime.remember { mutableStateOf(EclipseFeed.read(context)) }
    var showChannelDialog by rememberSaveable { mutableStateOf(false) }
    val channelName = when (state.updateChannel) {
        UpdateChannel.STABLE -> stringResource(R.string.update_channel_stable)
        UpdateChannel.BETA -> stringResource(R.string.update_channel_beta)
    }

    SettingsActionRow(
        title = stringResource(R.string.about_update_channel_title),
        subtitle = stringResource(R.string.about_update_channel_subtitle),
        value = channelName,
        onClick = { showChannelDialog = true },
        modifier = modifier.then(
            if (initialFocusRequester != null) Modifier.focusRequester(initialFocusRequester)
            else Modifier
        )
    )

    SettingsToggleRow(
        title = stringResource(R.string.about_update_banner_title),
        subtitle = if (origin.isEmpty()) "Add an update address to enable startup checks" else "Check when Eclipse starts and show available updates",
        checked = state.updateBannerEnabled,
        onToggle = {
            viewModel.setUpdateBannerEnabled(!state.updateBannerEnabled)
        }
    )

    SettingsActionRow(
        title = "Eclipse update address",
        subtitle = when (origin) {
            "" -> "Manual installation · Select to add an HTTPS host"
            EclipseFeed.DEFAULT_ORIGIN -> "Eclipse server · Select to view or change"
            else -> origin
        },
        enabled = !state.isDownloading,
        onClick = {
            val input = android.widget.EditText(context).apply {
                setSingleLine()
                inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_VARIATION_URI
                hint = "https://updates.example.com"
                setText(origin)
            }
            val dialog = android.app.AlertDialog.Builder(context)
                .setTitle("Eclipse update address")
                .setMessage("Enter a trusted HTTPS host. Leave blank to disconnect. No passwords or tokens.")
                .setNeutralButton("Restore default", null)
                .setView(input).setNegativeButton("Cancel", null).setPositiveButton("Save", null).show()
            dialog.getButton(android.app.AlertDialog.BUTTON_NEUTRAL).setOnClickListener {
                input.setText(EclipseFeed.DEFAULT_ORIGIN)
            }
            dialog.getButton(android.app.AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val next = EclipseFeed.normalize(input.text.toString())
                if (next == null) {
                    input.error = "Use only a host name, without a path or port"
                } else {
                    EclipseFeed.save(context, next)
                    origin = next
                    dialog.dismiss()
                    viewModel.checkForUpdates(force = true, showNoUpdateFeedback = next.isNotEmpty())
                }
            }
            input.requestFocus()
        }
    )

    SettingsActionRow(
        title = stringResource(R.string.about_check_updates),
        subtitle = when {
            origin.isEmpty() -> "Set the update address above first"
            state.isChecking -> "Checking…"
            state.isDownloading -> "Downloading…"
            state.isUpdateAvailable -> "Update available"
            else -> "Check the $channelName channel"
        },
        enabled = origin.isNotEmpty() && !state.isDownloading && !state.isChecking,
        trailingIcon = Icons.AutoMirrored.Filled.OpenInNew,
        onClick = {
            viewModel.checkForUpdates(force = true, showNoUpdateFeedback = true)
        }
    )

    if (showChannelDialog) {
        SettingsSingleChoiceDialog(
            title = stringResource(R.string.about_update_channel_title),
            subtitle = stringResource(R.string.update_channel_dialog_subtitle),
            options = listOf(
                SettingsPickerOption(
                    value = UpdateChannel.STABLE,
                    title = stringResource(R.string.update_channel_stable),
                    description = stringResource(R.string.update_channel_stable_description)
                ),
                SettingsPickerOption(
                    value = UpdateChannel.BETA,
                    title = stringResource(R.string.update_channel_beta),
                    description = stringResource(R.string.update_channel_beta_description)
                )
            ),
            selectedValue = state.updateChannel,
            onOptionSelected = { channel ->
                viewModel.setUpdateChannel(channel)
                showChannelDialog = false
            },
            onDismiss = { showChannelDialog = false },
            width = 500.dp,
            maxHeight = 320.dp
        )
    }
}
