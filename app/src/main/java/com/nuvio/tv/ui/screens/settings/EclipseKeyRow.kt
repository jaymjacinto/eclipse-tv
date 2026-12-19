package com.nuvio.tv.ui.screens.settings

import android.app.AlertDialog
import android.text.InputType
import android.view.WindowManager
import android.widget.EditText
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import com.nuvio.tv.core.tmdb.EclipseAccess
import kotlinx.coroutines.*

@Composable
internal fun EclipseKeyRow(viewModel: TmdbSettingsViewModel) {
    val context = LocalContext.current
    var open by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf(EclipseAccess.configured(context)) }
    SettingsActionRow(
        title = "TMDB access",
        subtitle = if (saved) "Saved on this TV for all profiles. Select to replace or remove."
            else "Use your API key or Read Access Token on this TV.",
        value = if (saved) "Saved" else "Set up",
        enabled = true,
        onClick = { open = true }
    )
    if (open) {
        val scope = rememberCoroutineScope()
        DisposableEffect(context) {
            val field = EditText(context).apply {
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
                isSaveEnabled = false
                setSingleLine()
                hint = "Enter key or token"
                imeOptions = android.view.inputmethod.EditorInfo.IME_ACTION_DONE
            }
            val dialog = AlertDialog.Builder(context)
                .setTitle("TMDB access")
                .setMessage("Test with TMDB and enable enrichment and credits for this profile. The key stays on this TV for all profiles.")
                .setView(field)
                .setPositiveButton("Test and save", null)
                .setNegativeButton("Cancel", null)
                .apply {
                    if (saved) setNeutralButton("Remove key") { _, _ ->
                        EclipseAccess.clear(context)
                        saved = false
                    }
                }.create()
            dialog.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
            dialog.setOnDismissListener { open = false }
            dialog.show()
            val button = dialog.getButton(AlertDialog.BUTTON_POSITIVE)
            button.setOnClickListener {
                val candidate = field.text.toString().trim().removePrefix("Bearer ").trim()
                button.isEnabled = false
                field.isEnabled = false
                dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = false
                dialog.setMessage("Checking TMDB…")
                scope.launch {
                    val error = withContext(Dispatchers.IO) { EclipseAccess.check(candidate) }
                    if (!dialog.isShowing) return@launch
                    if (error == null && runCatching { EclipseAccess.save(context, candidate) }.getOrDefault(false)) {
                        saved = true
                        viewModel.onEvent(TmdbSettingsEvent.ToggleEnabled(true))
                        viewModel.onEvent(TmdbSettingsEvent.ToggleCredits(true))
                        android.widget.Toast.makeText(context,"TMDB connected. Reopen the title.",android.widget.Toast.LENGTH_LONG).show()
                        dialog.dismiss()
                    } else {
                        dialog.setMessage(error ?: "Unable to store the key securely on this TV.")
                        button.isEnabled = true
                        field.isEnabled = true
                        dialog.getButton(AlertDialog.BUTTON_NEUTRAL)?.isEnabled = true
                        field.requestFocus()
                    }
                }
            }
            field.requestFocus()
            onDispose {
                field.text.clear()
                dialog.setOnDismissListener(null)
                dialog.dismiss()
            }
        }
    }
}
