package app.pequenos.passos.android.ui.mydata

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.ui.auth.AccessScaffold
import app.pequenos.passos.android.ui.auth.FormMessage
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.subscription.formatLongDate
import app.pequenos.passos.android.ui.theme.PpColors

internal const val EXPORT_FILE_NAME = "meus-dados-pequenos-passos.zip"

/**
 * Meus dados (LGPD): pedir, acompanhar e salvar o arquivo. O destino é escolhido pelo seletor de arquivos do sistema
 * (`CreateDocument`), que não exige permissão de armazenamento.
 */
@Composable
fun DataRequestRoute(viewModel: DataRequestViewModel, onBack: () -> Unit, onSignIn: () -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    val resolver = LocalContext.current.contentResolver
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri ->
        // Sem destino escolhido (a pessoa desistiu): nada acontece.
        if (uri != null) viewModel.save(open = { resolver.openOutputStream(uri, "wt") }, discard = { discard(resolver, uri) })
    }
    DataRequestScreen(s, onBack, onSignIn, onAsk = viewModel::ask, onCheck = viewModel::check, onSave = { picker.launch(EXPORT_FILE_NAME) })
}

/** Apaga o arquivo criado pelo seletor quando o download falha (melhor esforço: nem todo provedor permite). */
private fun discard(resolver: ContentResolver, uri: Uri) {
    runCatching { DocumentsContract.deleteDocument(resolver, uri) }
}

@Composable
fun DataRequestScreen(
    state: DataRequestUiState,
    onBack: () -> Unit,
    onSignIn: () -> Unit,
    onAsk: () -> Unit,
    onCheck: () -> Unit,
    onSave: () -> Unit,
) {
    AccessScaffold(stringResource(R.string.mydata_title), onBack) {
        Text(stringResource(R.string.mydata_intro), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextLabel)
        Text(stringResource(R.string.mydata_rules), style = MaterialTheme.typography.bodySmall, color = PpColors.TextSecondary)
        val request = state.request
        when {
            state.loading -> Text(stringResource(R.string.mydata_loading), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            request == null -> WideButton(stringResource(R.string.mydata_ask), onAsk, enabled = !state.busy)
            request.status == DataRequestStatus.READY -> {
                FormMessage(
                    request.expiresAt?.let { stringResource(R.string.mydata_ready_until, formatLongDate(it)) } ?: stringResource(R.string.mydata_ready),
                    error = false,
                )
                WideButton(stringResource(if (state.busy) R.string.mydata_saving else R.string.mydata_save), onSave, enabled = !state.busy)
            }
            request.status == DataRequestStatus.FAILED -> {
                FormMessage(stringResource(R.string.mydata_failed), error = true)
                WideButton(stringResource(R.string.mydata_ask_again), onAsk, enabled = !state.busy, outlined = true)
            }
            else -> {
                FormMessage(stringResource(R.string.mydata_pending), error = false)
                WideButton(stringResource(if (state.busy) R.string.mydata_checking else R.string.mydata_check), onCheck, enabled = !state.busy, outlined = true)
            }
        }
        state.notice?.let { FormMessage(stringResource(noticeRes(it)), error = false) }
        state.error?.let { FormMessage(stringResource(errorRes(it)), error = true) }
        if (state.error == DataRequestError.SESSION_EXPIRED) WideButton(stringResource(R.string.account_sign_in_again), onSignIn)
    }
}

@androidx.annotation.StringRes
private fun noticeRes(notice: DataRequestNotice): Int = when (notice) {
    DataRequestNotice.REQUESTED -> R.string.mydata_notice_requested
    DataRequestNotice.STILL_PENDING -> R.string.mydata_notice_pending
    DataRequestNotice.SAVED -> R.string.mydata_notice_saved
}

@androidx.annotation.StringRes
private fun errorRes(error: DataRequestError): Int = when (error) {
    DataRequestError.RATE_LIMITED -> R.string.mydata_error_rate_limited
    DataRequestError.EXPIRED -> R.string.mydata_error_expired
    DataRequestError.NETWORK -> R.string.mydata_error_network
    DataRequestError.SESSION_EXPIRED -> R.string.mydata_error_session
    DataRequestError.SAVE_FAILED -> R.string.mydata_error_save
    DataRequestError.GENERIC -> R.string.mydata_error_generic
}
