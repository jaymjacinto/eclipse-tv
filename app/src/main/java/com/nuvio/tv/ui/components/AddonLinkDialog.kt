package com.nuvio.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import com.nuvio.tv.R
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionButton
import com.nuvio.tv.ui.screens.settings.SettingsDialogActionRow
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/** Asks before a link from another app or a web page installs an addon. */
@Composable
internal fun AddonLinkDialog(address: String, onInstall: () -> Unit, onDismiss: () -> Unit) {
    NuvioDialog(
        onDismiss = onDismiss,
        title = stringResource(R.string.addon_install_title),
        // Only the server: the rest of the address can hold a key.
        subtitle = stringResource(R.string.addon_link_message, address.toHttpUrlOrNull()?.host ?: address)
    ) {
        SettingsDialogActionRow {
            SettingsDialogActionButton(text = stringResource(R.string.action_cancel), onClick = onDismiss)
            SettingsDialogActionButton(
                text = stringResource(R.string.addon_install_btn),
                onClick = onInstall,
                primary = true
            )
        }
    }
}
