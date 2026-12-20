package io.github.pringless01.ailesaglik.ui.circle

import android.content.ClipData
import android.content.ClipboardManager
import android.os.PersistableBundle
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import io.github.pringless01.ailesaglik.R
import io.github.pringless01.ailesaglik.data.local.FamilyCircleEntity
import io.github.pringless01.ailesaglik.sync.RemoteCircleInvite
import io.github.pringless01.ailesaglik.sync.RemoteInviteException
import io.github.pringless01.ailesaglik.sync.RemoteInviteStatus
import kotlinx.coroutines.CancellationException

@Composable
internal fun OfferInviteCodeDialog(
    circle: FamilyCircleEntity,
    offer: suspend (String, (String) -> Unit) -> RemoteInviteStatus,
    onClose: () -> Unit
) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    var generation by remember { mutableIntStateOf(0) }
    var code by remember { mutableStateOf<String?>(null) }
    var copied by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<RemoteInviteStatus?>(null) }

    LaunchedEffect(circle.circleId, generation) {
        code = null
        copied = false
        status = null
        status = try {
            offer(circle.circleId) { code = it }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            RemoteInviteStatus.UNAVAILABLE
        }
        code = null
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.circle_create_code)) },
        text = {
            val message = when (status) {
                RemoteInviteStatus.SENT -> R.string.circle_code_sent
                RemoteInviteStatus.EXPIRED -> R.string.circle_code_expired
                RemoteInviteStatus.UNAVAILABLE, RemoteInviteStatus.INVALID -> R.string.circle_code_offer_failed
                null -> R.string.circle_code_offer_hint
            }
            Text(stringResource(message))
        },
        confirmButton = {
            val currentCode = code
            val label = stringResource(R.string.circle_code_label)
            when {
                currentCode != null && clipboard != null -> Button(
                    onClick = {
                        val clip = ClipData.newPlainText(label, currentCode)
                        clip.description.extras = PersistableBundle().apply {
                            putBoolean("android.content.extra.IS_SENSITIVE", true)
                        }
                        clipboard.setPrimaryClip(clip)
                        copied = true
                    }
                ) {
                    Text(stringResource(if (copied) R.string.circle_code_copied else R.string.circle_code_copy))
                }
                status != null -> Button(onClick = { generation++ }) {
                    Text(stringResource(R.string.circle_create_code))
                }
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.circle_qr_dialog_close)) }
        }
    )
}

@Composable
internal fun JoinInviteCodeDialog(join: suspend (String) -> Unit, onClose: () -> Unit) {
    val clipboard = LocalContext.current.getSystemService(ClipboardManager::class.java)
    var code by remember { mutableStateOf("") }
    var submittedCode by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<RemoteInviteStatus?>(null) }
    val busy = submittedCode != null

    LaunchedEffect(submittedCode) {
        val attempt = submittedCode ?: return@LaunchedEffect
        try {
            join(attempt)
            onClose()
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (rejected: RemoteInviteException) {
            error = rejected.status
        } catch (_: Exception) {
            error = RemoteInviteStatus.UNAVAILABLE
        } finally {
            submittedCode = null
        }
    }

    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.circle_join_code)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = code,
                    onValueChange = {
                        code = it.trim().take(RemoteCircleInvite.MAX_CODE_LENGTH + 1)
                        error = null
                    },
                    label = { Text(stringResource(R.string.circle_code_label)) },
                    enabled = !busy,
                    maxLines = 3,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    isError = error != null,
                    modifier = Modifier.fillMaxWidth()
                )
                TextButton(
                    enabled = !busy && clipboard != null,
                    onClick = {
                        val clip = clipboard?.primaryClip
                        val pasted = if (clip != null && clip.itemCount > 0) clip.getItemAt(0).text else null
                        if (pasted.isNullOrBlank()) {
                            error = RemoteInviteStatus.INVALID
                        } else {
                            code = pasted.toString().trim().take(RemoteCircleInvite.MAX_CODE_LENGTH + 1)
                            error = null
                        }
                    }
                ) {
                    Text(stringResource(R.string.circle_code_paste))
                }
                val message = when (error) {
                    RemoteInviteStatus.INVALID -> R.string.circle_code_invalid
                    RemoteInviteStatus.EXPIRED -> R.string.circle_code_expired
                    RemoteInviteStatus.UNAVAILABLE -> R.string.circle_code_join_failed
                    else -> null
                }
                if (message != null) Text(stringResource(message))
            }
        },
        confirmButton = {
            Button(
                enabled = !busy && code.isNotBlank(),
                onClick = {
                    error = null
                    submittedCode = code
                }
            ) {
                Text(stringResource(if (busy) R.string.circle_code_joining else R.string.circle_code_join))
            }
        },
        dismissButton = {
            TextButton(onClick = onClose) { Text(stringResource(R.string.about_cancel)) }
        }
    )
}
