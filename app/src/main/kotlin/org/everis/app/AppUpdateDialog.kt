package org.everis.app

import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import androidx.lifecycle.withResumed
import androidx.core.net.toUri
import org.everis.app.updates.*

@Composable
internal fun AppUpdateDialog(update: AppUpdate, transfer: UpdateTransfer, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val installer = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { }
    fun install() {
        val file = transfer.artifact(update)
        if (!file.isFile) { transfer.move(UpdateStage.FAILED); return }
        if (!context.packageManager.canRequestPackageInstalls()) { transfer.move(UpdateStage.PERMISSION); return }
        transfer.move(UpdateStage.READY)
        try {
            val uri = FileProvider.getUriForFile(context, context.packageName + ".updates", file)
            installer.launch(Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
        } catch (_: RuntimeException) { transfer.move(UpdateStage.FAILED) }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        if (context.packageManager.canRequestPackageInstalls()) install()
    }
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    LaunchedEffect(update.version, transfer.stage, owner) {
        if (transfer.stage == UpdateStage.DOWNLOADED) owner.lifecycle.withResumed { install() }
    }
    UpdatePanel(update, transfer.stage, transfer.percent, onDismiss) {
        when (transfer.stage) {
            UpdateStage.OFFER, UpdateStage.FAILED -> transfer.start(update)
            UpdateStage.PERMISSION -> if (context.packageManager.canRequestPackageInstalls()) install() else try {
                permission.launch(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, "package:${context.packageName}".toUri()))
            } catch (_: RuntimeException) { transfer.move(UpdateStage.FAILED) }
            UpdateStage.READY -> install()
            else -> Unit
        }
    }
}

@Composable
internal fun UpdatePanel(update: AppUpdate, stage: UpdateStage, percent: Int, onDismiss: () -> Unit, onAction: () -> Unit) {
    val language = uiLocale(LocalConfiguration.current).language
    val notes = remember(update.notes, language) { localizedReleaseNotes(update.notes, language) }
    val busy = stage == UpdateStage.DOWNLOADING || stage == UpdateStage.DOWNLOADED
    EverisAlertDialog(onDismissRequest = onDismiss, title = { Text(stringResource(R.string.update_available), fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 360.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                Text(stringResource(R.string.app_version, update.version), style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
                AnimatedContent(stage, label = "update status") { page ->
                    when (page) {
                        UpdateStage.OFFER -> Text(notes.ifBlank { stringResource(R.string.no_release_notes) })
                        UpdateStage.DOWNLOADING -> Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            Text(stringResource(R.string.apk_downloading))
                            if (percent < 0) LinearProgressIndicator(Modifier.fillMaxWidth())
                            else {
                                val fraction by animateFloatAsState(percent / 100f, label = "APK progress")
                                LinearProgressIndicator(progress = { fraction }, modifier = Modifier.fillMaxWidth())
                                Text("$percent%", style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        UpdateStage.PERMISSION -> Text(stringResource(R.string.apk_permission))
                        UpdateStage.FAILED -> Text(stringResource(R.string.apk_failed), color = MaterialTheme.colorScheme.error)
                        UpdateStage.DOWNLOADED, UpdateStage.READY -> Text(stringResource(R.string.apk_ready))
                    }
                }
            }
        }, confirmButton = {
            if (!busy) EverisButton(onClick = onAction) {
                Text(stringResource(when (stage) {
                    UpdateStage.PERMISSION -> R.string.settings
                    UpdateStage.READY -> R.string.apk_install
                    UpdateStage.FAILED -> R.string.retry
                    else -> R.string.update_action
                }))
            }
        }, dismissButton = { EverisTextButton(onClick = onDismiss) {
            Text(stringResource(if (stage == UpdateStage.OFFER) R.string.remind_later else R.string.cancel))
        } })
}
