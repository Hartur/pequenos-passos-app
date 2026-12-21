package app.pequenos.passos.android.ui.auth

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.pequenos.passos.android.R
import app.pequenos.passos.android.ui.habits.TextAction
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.theme.PpColors

@Composable
private fun err(show: Boolean, @androidx.annotation.StringRes res: Int): String? = if (show) stringResource(res) else null

@Composable
fun LoginRoute(
    viewModel: LoginViewModel,
    onBack: () -> Unit,
    onSignedIn: (offerMigration: Boolean) -> Unit,
    onForgotPassword: () -> Unit,
    onConfirmEmail: (String) -> Unit,
    onCreateAccount: () -> Unit,
) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    LaunchedEffect(s.signedIn) { if (s.signedIn) onSignedIn(s.offerMigration) }
    AccessScaffold(stringResource(R.string.login_title), onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.auth_tagline), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            AccessField(
                stringResource(R.string.auth_email), s.email, viewModel::onEmail, keyboardType = KeyboardType.Email,
                error = err(s.emailInvalid, R.string.auth_error_email),
            )
            AccessField(
                stringResource(R.string.auth_password), s.password, viewModel::onPassword, password = true,
                imeAction = ImeAction.Done, onDone = viewModel::submit,
                error = err(s.passwordMissing, R.string.auth_error_password_missing),
            )
            TextAction(
                stringResource(R.string.login_forgot), onForgotPassword, PpColors.BrandDark, stringResource(R.string.login_forgot),
            )
            s.error?.let { FormMessage(stringResource(it.messageRes()), error = true) }
            if (s.error == AccessError.EMAIL_NOT_CONFIRMED) {
                TextAction(
                    stringResource(R.string.login_confirm_email), { onConfirmEmail(s.email.trim()) }, PpColors.BrandDark,
                    stringResource(R.string.login_confirm_email),
                )
            }
            SubmitButton(stringResource(R.string.login_submit), stringResource(R.string.login_busy), s.busy, viewModel::submit)
            SwitchRow(stringResource(R.string.login_no_account), stringResource(R.string.login_create), onCreateAccount)
        }
    }
}

@Composable
fun RegisterRoute(viewModel: RegisterViewModel, onBack: () -> Unit, onConfirmEmail: (String) -> Unit, onSignIn: () -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    AccessScaffold(stringResource(R.string.register_title), onBack) {
        if (s.created) {
            FormMessage(stringResource(R.string.register_created), error = false)
            WideButton(stringResource(R.string.register_confirm), { onConfirmEmail(s.email.trim()) })
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                AccessField(
                    stringResource(R.string.auth_name), s.name, viewModel::onName,
                    error = err(s.nameInvalid, R.string.auth_error_name),
                )
                AccessField(
                    stringResource(R.string.auth_email), s.email, viewModel::onEmail, keyboardType = KeyboardType.Email,
                    error = err(s.emailInvalid, R.string.auth_error_email),
                )
                AccessField(
                    stringResource(R.string.register_password_label), s.password, viewModel::onPassword, password = true,
                    imeAction = ImeAction.Done, onDone = viewModel::submit,
                    error = err(s.passwordInvalid, R.string.auth_error_password_rule),
                )
                TermsAcceptance(
                    accepted = s.termsAccepted, onAcceptedChange = viewModel::onTermsAccepted,
                    error = err(s.termsInvalid, R.string.register_terms_error),
                )
                s.error?.let { FormMessage(stringResource(it.messageRes()), error = true) }
                SubmitButton(stringResource(R.string.register_submit), stringResource(R.string.register_busy), s.busy, viewModel::submit)
                SwitchRow(stringResource(R.string.register_has_account), stringResource(R.string.register_sign_in), onSignIn)
            }
        }
    }
}

@Composable
fun ConfirmEmailRoute(viewModel: ConfirmEmailViewModel, onBack: () -> Unit, onSignIn: () -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    AccessScaffold(stringResource(R.string.confirm_title), onBack) {
        if (s.confirmed) {
            FormMessage(stringResource(R.string.confirm_done), error = false)
            WideButton(stringResource(R.string.confirm_go_sign_in), onSignIn)
        } else {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.confirm_intro), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
                AccessField(
                    stringResource(R.string.auth_email), s.email, viewModel::onEmail, keyboardType = KeyboardType.Email,
                    error = err(s.emailInvalid, R.string.auth_error_email),
                )
                AccessField(
                    stringResource(R.string.auth_code), s.code, viewModel::onCode, keyboardType = KeyboardType.NumberPassword,
                    imeAction = ImeAction.Done, onDone = viewModel::confirm,
                    error = err(s.codeInvalid, R.string.auth_error_code),
                )
                s.error?.let { FormMessage(stringResource(it.messageRes()), error = true) }
                if (s.resent) FormMessage(stringResource(R.string.confirm_resent), error = false)
                SubmitButton(stringResource(R.string.confirm_submit), stringResource(R.string.confirm_busy), s.busy, viewModel::confirm)
                WideButton(
                    stringResource(if (s.resending) R.string.confirm_resending else R.string.confirm_resend), viewModel::resend,
                    enabled = !s.resending, outlined = true,
                )
            }
        }
    }
}

@Composable
fun PasswordResetRequestRoute(viewModel: PasswordResetRequestViewModel, onBack: () -> Unit, onHaveCode: (String) -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    AccessScaffold(stringResource(R.string.reset_request_title), onBack) {
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text(stringResource(R.string.reset_request_intro), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
            AccessField(
                stringResource(R.string.auth_email), s.email, viewModel::onEmail, keyboardType = KeyboardType.Email,
                imeAction = ImeAction.Done, onDone = viewModel::submit,
                error = err(s.emailInvalid, R.string.auth_error_email),
            )
            s.error?.let { FormMessage(stringResource(it.messageRes()), error = true) }
            if (s.sent) FormMessage(stringResource(R.string.reset_request_sent), error = false)
            SubmitButton(stringResource(R.string.reset_request_submit), stringResource(R.string.reset_request_busy), s.busy, viewModel::submit)
            WideButton(stringResource(R.string.reset_request_have_code), { onHaveCode(s.email.trim()) }, outlined = true)
        }
    }
}

@Composable
fun PasswordResetRoute(viewModel: PasswordResetViewModel, onBack: () -> Unit, onSignIn: () -> Unit, onRequestAgain: () -> Unit) {
    val s by viewModel.state.collectAsStateWithLifecycle()
    AccessScaffold(stringResource(R.string.reset_title), onBack) {
        if (s.done) {
            FormMessage(stringResource(R.string.reset_done), error = false)
            WideButton(stringResource(R.string.confirm_go_sign_in), onSignIn)
        } else {
            // Um só estado para a nova senha e a confirmação: mostrar ou ocultar vale para os dois campos.
            var passwordsVisible by rememberSaveable { mutableStateOf(false) }
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(R.string.reset_intro), style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
                AccessField(
                    stringResource(R.string.auth_email), s.email, viewModel::onEmail, keyboardType = KeyboardType.Email,
                    error = err(s.emailInvalid, R.string.auth_error_email),
                )
                AccessField(
                    stringResource(R.string.auth_code), s.code, viewModel::onCode, keyboardType = KeyboardType.NumberPassword,
                    error = err(s.codeInvalid, R.string.auth_error_code),
                )
                AccessField(
                    stringResource(R.string.auth_new_password), s.password, viewModel::onPassword, password = true,
                    passwordVisible = passwordsVisible, onPasswordVisibleChange = { passwordsVisible = it },
                    error = err(s.passwordInvalid, R.string.auth_error_password_rule),
                )
                AccessField(
                    stringResource(R.string.auth_new_password_confirmation), s.confirmation, viewModel::onConfirmation, password = true,
                    passwordVisible = passwordsVisible, onPasswordVisibleChange = { passwordsVisible = it },
                    imeAction = ImeAction.Done, onDone = viewModel::submit,
                    error = err(s.confirmationMismatch, R.string.auth_error_confirmation),
                )
                s.error?.let { FormMessage(stringResource(it.messageRes()), error = true) }
                SubmitButton(stringResource(R.string.reset_submit), stringResource(R.string.reset_busy), s.busy, viewModel::submit)
                if (s.error == AccessError.RESET_CODE_INVALID) {
                    TextAction(
                        stringResource(R.string.reset_request_again), onRequestAgain, PpColors.BrandDark,
                        stringResource(R.string.reset_request_again),
                    )
                }
            }
        }
    }
}
