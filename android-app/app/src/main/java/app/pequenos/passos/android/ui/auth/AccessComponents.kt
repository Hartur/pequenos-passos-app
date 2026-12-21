package app.pequenos.passos.android.ui.auth

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import app.pequenos.passos.android.R
import app.pequenos.passos.android.ui.habits.TextAction
import app.pequenos.passos.android.ui.habits.WideButton
import app.pequenos.passos.android.ui.habits.fieldColors
import app.pequenos.passos.android.ui.theme.PpColors
import app.pequenos.passos.android.ui.theme.PpShapes

/** Texto (pt-BR) de cada [AccessError]. */
@androidx.annotation.StringRes
fun AccessError.messageRes(): Int = when (this) {
    AccessError.INVALID_CREDENTIALS -> R.string.auth_error_invalid_credentials
    AccessError.EMAIL_NOT_CONFIRMED -> R.string.auth_error_email_not_confirmed
    AccessError.EMAIL_UNAVAILABLE -> R.string.auth_error_email_unavailable
    AccessError.CONFIRMATION_CODE_INVALID -> R.string.auth_error_confirmation_code
    AccessError.RESET_CODE_INVALID -> R.string.auth_error_reset_code
    AccessError.PASSWORD_INVALID -> R.string.auth_error_password_invalid
    AccessError.FIELDS_INVALID -> R.string.auth_error_fields
    AccessError.TOO_MANY_ATTEMPTS -> R.string.auth_error_too_many
    AccessError.DIFFERENT_ACCOUNT -> R.string.auth_error_different_account
    AccessError.NETWORK -> R.string.auth_error_network
    AccessError.GENERIC -> R.string.auth_error_generic
}

/** Tela de acesso: sem barra inferior, link de voltar no topo, título e conteúdo em uma coluna. */
@Composable
fun AccessScaffold(title: String, onBack: () -> Unit, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).imePadding()
            .verticalScroll(rememberScrollState()).padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        TextAction(
            "‹ " + stringResource(R.string.auth_back), onBack, PpColors.BrandDark, stringResource(R.string.auth_back_description),
        )
        Text(
            title, style = MaterialTheme.typography.headlineMedium, color = PpColors.BrandDark,
            modifier = Modifier.semantics { heading() },
        )
        content()
    }
}

/**
 * Campo com rótulo acima e mensagem de erro logo abaixo. Um campo de senha tem o botão "Mostrar"/"Ocultar"; para que
 * senha e confirmação mudem juntas, passe o mesmo [passwordVisible] e [onPasswordVisibleChange] aos dois campos.
 */
@Composable
fun AccessField(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    error: String? = null,
    keyboardType: KeyboardType = KeyboardType.Text,
    imeAction: ImeAction = ImeAction.Next,
    password: Boolean = false,
    onDone: () -> Unit = {},
    passwordVisible: Boolean? = null,
    onPasswordVisibleChange: (Boolean) -> Unit = {},
) {
    var ownVisible by rememberSaveable { mutableStateOf(false) }
    val shared = passwordVisible != null
    val visible = passwordVisible ?: ownVisible
    fun toggle() {
        if (shared) onPasswordVisibleChange(!visible) else ownVisible = !visible
    }
    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelLarge, color = PpColors.BrandDark)
        OutlinedTextField(
            value = value, onValueChange = onValueChange, singleLine = true, shape = PpShapes.Field,
            isError = error != null, colors = fieldColors(),
            keyboardOptions = KeyboardOptions(
                keyboardType = if (password) KeyboardType.Password else keyboardType, imeAction = imeAction,
                autoCorrectEnabled = false,
            ),
            keyboardActions = androidx.compose.foundation.text.KeyboardActions(onDone = { onDone() }, onGo = { onDone() }),
            visualTransformation = if (password && !visible) PasswordVisualTransformation() else VisualTransformation.None,
            trailingIcon = if (password) {
                {
                    TextAction(
                        stringResource(if (visible) R.string.auth_hide else R.string.auth_show),
                        ::toggle, PpColors.BrandDark,
                        stringResource(
                            when {
                                shared && visible -> R.string.auth_hide_passwords
                                shared -> R.string.auth_show_passwords
                                visible -> R.string.auth_hide_password
                                else -> R.string.auth_show_password
                            },
                        ),
                    )
                }
            } else null,
            modifier = Modifier.fillMaxWidth().defaultMinSize(minHeight = 52.dp),
        )
        if (error != null) FieldError(error)
    }
}

@Composable
fun FieldError(text: String, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.bodySmall, color = PpColors.Destructive,
        modifier = modifier.semantics { liveRegion = LiveRegionMode.Polite },
    )
}

/** Mensagem do formulário (erro ou confirmação) como região viva, para leitores de tela. */
@Composable
fun FormMessage(text: String, error: Boolean, modifier: Modifier = Modifier) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium,
        color = if (error) PpColors.Destructive else PpColors.TextLabel,
        modifier = modifier.fillMaxWidth().clip(PpShapes.Field)
            .background(if (error) PpColors.NoticeBackground else PpColors.SurfaceSecondary)
            .padding(horizontal = 14.dp, vertical = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite },
    )
}

@Composable
fun SubmitButton(text: String, busyText: String, busy: Boolean, onClick: () -> Unit) {
    WideButton(if (busy) busyText else text, onClick, enabled = !busy)
}

/** Linha "pergunta + link" no fim das telas ("Ainda não tem conta? Criar conta"). */
@Composable
fun SwitchRow(question: String, action: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Text(question, style = MaterialTheme.typography.bodyMedium, color = PpColors.TextSecondary)
        TextAction(action, onClick, PpColors.BrandDark, action)
    }
}

/** Convite do modo sem conta (Hoje e Mais), com os dois caminhos de acesso. */
@Composable
fun AccountInviteCard(title: String, body: String, onCreateAccount: () -> Unit, onSignIn: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.fillMaxWidth().clip(PpShapes.Card).background(PpColors.SageLight, PpShapes.Card).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(title, style = MaterialTheme.typography.titleSmall, color = PpColors.BrandDark)
        Text(body, style = MaterialTheme.typography.bodySmall, color = PpColors.TextLabel)
        WideButton(stringResource(R.string.auth_invite_create), onCreateAccount)
        WideButton(stringResource(R.string.auth_invite_sign_in), onSignIn, outlined = true)
    }
}
