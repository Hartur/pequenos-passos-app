package app.pequenos.passos.android.ui.auth

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import app.pequenos.passos.android.data.remote.ApiError
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** Executa uma chamada de acesso e devolve o erro já convertido em mensagem (ou nulo se deu certo). */
private suspend fun attempt(block: suspend () -> Unit): AccessError? = try {
    block()
    null
} catch (e: CancellationException) {
    throw e
} catch (e: ApiError) {
    AccessError.from(e)
} catch (_: DifferentAccountException) {
    AccessError.DIFFERENT_ACCOUNT
} catch (_: Exception) {
    AccessError.GENERIC
}

data class LoginState(
    val email: String = "",
    val password: String = "",
    val attempted: Boolean = false,
    val busy: Boolean = false,
    val error: AccessError? = null,
    /** Entrou e o aplicativo já está no banco da conta; a tela volta a Hoje. */
    val signedIn: Boolean = false,
    /** Há dados do aparelho sem conta: a tela de migração vem antes de Hoje. */
    val offerMigration: Boolean = false,
) {
    val emailInvalid get() = attempted && !AccessRules.isEmail(email)
    val passwordMissing get() = attempted && password.isEmpty()
}

class LoginViewModel(private val gateway: AccessGateway, initialEmail: String = "") : ViewModel() {
    private val _state = MutableStateFlow(LoginState(email = initialEmail))
    val state: StateFlow<LoginState> = _state

    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPassword(value: String) = _state.update { it.copy(password = value, error = null) }

    fun submit() {
        val s = _state.value
        if (s.busy) return
        _state.update { it.copy(attempted = true) }
        if (!AccessRules.isEmail(s.email) || s.password.isEmpty()) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            var outcome = SignInOutcome.DONE
            val error = attempt { outcome = gateway.signIn(s.email.trim(), s.password) }
            _state.update {
                it.copy(busy = false, error = error, signedIn = error == null, offerMigration = error == null && outcome == SignInOutcome.OFFER_MIGRATION)
            }
        }
    }
}

data class RegisterState(
    val name: String = "",
    val email: String = "",
    val password: String = "",
    /** A pessoa marcou o aceite dos Termos de Uso e da Política de Privacidade. */
    val termsAccepted: Boolean = false,
    val attempted: Boolean = false,
    val busy: Boolean = false,
    val error: AccessError? = null,
    /** Conta criada: a tela pede a confirmação do e-mail. */
    val created: Boolean = false,
) {
    val nameInvalid get() = attempted && !AccessRules.isName(name)
    val emailInvalid get() = attempted && !AccessRules.isEmail(email)
    val passwordInvalid get() = attempted && !AccessRules.isPassword(password)
    val termsInvalid get() = attempted && !termsAccepted
}

class RegisterViewModel(private val gateway: AccessGateway, private val timezone: String) : ViewModel() {
    private val _state = MutableStateFlow(RegisterState())
    val state: StateFlow<RegisterState> = _state

    fun onName(value: String) = _state.update { it.copy(name = value, error = null) }
    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onPassword(value: String) = _state.update { it.copy(password = value, error = null) }
    fun onTermsAccepted(value: Boolean) = _state.update { it.copy(termsAccepted = value, error = null) }

    fun submit() {
        val s = _state.value
        if (s.busy || s.created) return
        _state.update { it.copy(attempted = true) }
        if (!AccessRules.isName(s.name) || !AccessRules.isEmail(s.email) || !AccessRules.isPassword(s.password)) return
        if (!s.termsAccepted) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = attempt { gateway.register(s.email.trim(), s.password, s.name.trim(), timezone) }
            _state.update { it.copy(busy = false, error = error, created = error == null) }
        }
    }
}

data class ConfirmEmailState(
    val email: String = "",
    val code: String = "",
    val attempted: Boolean = false,
    val busy: Boolean = false,
    val resending: Boolean = false,
    val error: AccessError? = null,
    /** Reenvio pedido: mensagem neutra, igual exista ou não conta pendente. */
    val resent: Boolean = false,
    val confirmed: Boolean = false,
    val resendAttempted: Boolean = false,
) {
    val emailInvalid get() = (attempted || resendAttempted) && !AccessRules.isEmail(email)
    val codeInvalid get() = attempted && !AccessRules.isCode(code)
}

class ConfirmEmailViewModel(private val gateway: AccessGateway, initialEmail: String = "") : ViewModel() {
    private val _state = MutableStateFlow(ConfirmEmailState(email = initialEmail))
    val state: StateFlow<ConfirmEmailState> = _state

    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null, resent = false) }
    fun onCode(value: String) = _state.update { it.copy(code = AccessRules.codeInput(value), error = null) }

    fun confirm() {
        val s = _state.value
        if (s.busy || s.confirmed) return
        _state.update { it.copy(attempted = true, resent = false) }
        if (!AccessRules.isEmail(s.email) || !AccessRules.isCode(s.code)) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = attempt { gateway.confirmEmail(s.email.trim(), s.code) }
            _state.update { it.copy(busy = false, error = error, confirmed = error == null) }
        }
    }

    fun resend() {
        val s = _state.value
        if (s.resending) return
        _state.update { it.copy(resendAttempted = true, error = null, resent = false) }
        if (!AccessRules.isEmail(s.email)) return
        _state.update { it.copy(resending = true) }
        viewModelScope.launch {
            val error = attempt { gateway.resendConfirmation(s.email.trim()) }
            _state.update { it.copy(resending = false, error = error, resent = error == null) }
        }
    }
}

data class PasswordResetRequestState(
    val email: String = "",
    val attempted: Boolean = false,
    val busy: Boolean = false,
    val error: AccessError? = null,
    /** Pedido feito: confirmação neutra, sem dizer se existe conta para o e-mail. */
    val sent: Boolean = false,
) {
    val emailInvalid get() = attempted && !AccessRules.isEmail(email)
}

class PasswordResetRequestViewModel(private val gateway: AccessGateway, initialEmail: String = "") : ViewModel() {
    private val _state = MutableStateFlow(PasswordResetRequestState(email = initialEmail))
    val state: StateFlow<PasswordResetRequestState> = _state

    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null, sent = false) }

    fun submit() {
        val s = _state.value
        if (s.busy) return
        _state.update { it.copy(attempted = true) }
        if (!AccessRules.isEmail(s.email)) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = attempt { gateway.requestPasswordReset(s.email.trim()) }
            _state.update { it.copy(busy = false, error = error, sent = error == null) }
        }
    }
}

data class PasswordResetState(
    val email: String = "",
    val code: String = "",
    val password: String = "",
    val confirmation: String = "",
    val attempted: Boolean = false,
    val busy: Boolean = false,
    val error: AccessError? = null,
    val done: Boolean = false,
) {
    val emailInvalid get() = attempted && !AccessRules.isEmail(email)
    val codeInvalid get() = attempted && !AccessRules.isCode(code)
    val passwordInvalid get() = attempted && !AccessRules.isPassword(password)
    val confirmationMismatch get() = attempted && password != confirmation
}

class PasswordResetViewModel(private val gateway: AccessGateway, initialEmail: String = "") : ViewModel() {
    private val _state = MutableStateFlow(PasswordResetState(email = initialEmail))
    val state: StateFlow<PasswordResetState> = _state

    fun onEmail(value: String) = _state.update { it.copy(email = value, error = null) }
    fun onCode(value: String) = _state.update { it.copy(code = AccessRules.codeInput(value), error = null) }
    fun onPassword(value: String) = _state.update { it.copy(password = value, error = null) }
    fun onConfirmation(value: String) = _state.update { it.copy(confirmation = value, error = null) }

    fun submit() {
        val s = _state.value
        if (s.busy || s.done) return
        _state.update { it.copy(attempted = true) }
        val valid = AccessRules.isEmail(s.email) && AccessRules.isCode(s.code) &&
            AccessRules.isPassword(s.password) && s.password == s.confirmation
        if (!valid) return
        _state.update { it.copy(busy = true, error = null) }
        viewModelScope.launch {
            val error = attempt { gateway.resetPassword(s.email.trim(), s.code, s.password) }
            _state.update { it.copy(busy = false, error = error, done = error == null) }
        }
    }
}
