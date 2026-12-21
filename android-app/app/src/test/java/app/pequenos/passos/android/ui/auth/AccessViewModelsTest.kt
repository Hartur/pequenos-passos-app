package app.pequenos.passos.android.ui.auth

import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError
import java.io.IOException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

private class FakeGateway : AccessGateway {
    val calls = mutableListOf<String>()
    var failure: Throwable? = null
    var outcome = SignInOutcome.DONE

    private fun run(call: String) {
        calls += call
        failure?.let { throw it }
    }

    override suspend fun signIn(email: String, password: String): SignInOutcome { run("signIn:$email"); return outcome }
    override suspend fun register(email: String, password: String, displayName: String, timezone: String) =
        run("register:$email:$displayName:$timezone")
    override suspend fun confirmEmail(email: String, code: String) = run("confirm:$email:$code")
    override suspend fun resendConfirmation(email: String) = run("resend:$email")
    override suspend fun requestPasswordReset(email: String) = run("request:$email")
    override suspend fun resetPassword(email: String, code: String, newPassword: String) = run("reset:$email:$code")
}

private fun http(status: Int, code: String?) = ApiError.Http(status, code, "detalhe do servidor")

@OptIn(ExperimentalCoroutinesApi::class)
class AccessViewModelsTest {
    private val gateway = FakeGateway()

    @Before fun setUp() = Dispatchers.setMain(UnconfinedTestDispatcher())

    @After fun tearDown() = Dispatchers.resetMain()

    // Entrar

    @Test fun loginValidatesBeforeSending() {
        val vm = LoginViewModel(gateway)
        vm.submit()
        assertTrue(gateway.calls.isEmpty())
        assertTrue(vm.state.value.emailInvalid)
        assertTrue(vm.state.value.passwordMissing)
        vm.onEmail("sem-arroba")
        vm.onPassword("x")
        vm.submit()
        assertTrue(gateway.calls.isEmpty())
    }

    @Test fun loginSuccessSignsIn() {
        val vm = LoginViewModel(gateway)
        vm.onEmail(" ana@exemplo.com ")
        vm.onPassword("senha-segura-123")
        vm.submit()
        assertEquals(listOf("signIn:ana@exemplo.com"), gateway.calls)
        assertTrue(vm.state.value.signedIn)
        assertFalse(vm.state.value.busy)
        assertNull(vm.state.value.error)
    }

    @Test fun loginWrongCredentialsIsNeutral() {
        gateway.failure = http(401, ApiCodes.INVALID_CREDENTIALS)
        val vm = LoginViewModel(gateway)
        vm.onEmail("ana@exemplo.com"); vm.onPassword("errada")
        vm.submit()
        assertEquals(AccessError.INVALID_CREDENTIALS, vm.state.value.error)
        assertFalse(vm.state.value.signedIn)
        assertFalse(vm.state.value.busy)
    }

    @Test fun loginWithAnotherAccountAfterExpiryIsExplained() {
        gateway.failure = DifferentAccountException()
        val vm = LoginViewModel(gateway)
        vm.onEmail("bruno@exemplo.com"); vm.onPassword("senha-segura-123")
        vm.submit()
        assertEquals(AccessError.DIFFERENT_ACCOUNT, vm.state.value.error)
        assertFalse(vm.state.value.signedIn)
        assertFalse(vm.state.value.busy)
    }

    @Test fun loginUnconfirmedEmailOffersConfirmation() {
        gateway.failure = http(403, ApiCodes.EMAIL_NOT_CONFIRMED)
        val vm = LoginViewModel(gateway)
        vm.onEmail("ana@exemplo.com"); vm.onPassword("senha-segura-123")
        vm.submit()
        assertEquals(AccessError.EMAIL_NOT_CONFIRMED, vm.state.value.error)
    }

    @Test fun loginNetworkErrorKeepsFieldsAndAllowsRetry() {
        gateway.failure = ApiError.Network(IOException("sem rede"))
        val vm = LoginViewModel(gateway)
        vm.onEmail("ana@exemplo.com"); vm.onPassword("senha-segura-123")
        vm.submit()
        assertEquals(AccessError.NETWORK, vm.state.value.error)
        assertEquals("senha-segura-123", vm.state.value.password)
        gateway.failure = null
        vm.submit()
        assertTrue(vm.state.value.signedIn)
        assertNull(vm.state.value.error)
    }

    @Test fun loginUnexpectedFailureBecomesGeneric() {
        gateway.failure = IllegalStateException("bug")
        val vm = LoginViewModel(gateway)
        vm.onEmail("ana@exemplo.com"); vm.onPassword("x")
        vm.submit()
        assertEquals(AccessError.GENERIC, vm.state.value.error)
    }

    // Criar conta

    @Test fun registerValidatesFields() {
        val vm = RegisterViewModel(gateway, "America/Sao_Paulo")
        vm.onName(""); vm.onEmail("ana@exemplo.com"); vm.onPassword("curta")
        vm.submit()
        assertTrue(gateway.calls.isEmpty())
        assertTrue(vm.state.value.nameInvalid)
        assertFalse(vm.state.value.emailInvalid)
        assertTrue(vm.state.value.passwordInvalid)
    }

    @Test fun registerRequiresAcceptingTheTerms() {
        val vm = RegisterViewModel(gateway, "UTC")
        vm.onName("Ana"); vm.onEmail("ana@exemplo.com"); vm.onPassword("senha-segura-123")
        vm.submit()
        assertTrue(gateway.calls.isEmpty())
        assertTrue(vm.state.value.termsInvalid)
        vm.onTermsAccepted(true)
        assertFalse(vm.state.value.termsInvalid)
        vm.submit()
        assertEquals(listOf("register:ana@exemplo.com:Ana:UTC"), gateway.calls)
    }

    @Test fun registerSuccessSendsTimezoneAndAsksForConfirmation() {
        val vm = RegisterViewModel(gateway, "America/Sao_Paulo")
        vm.onName("Ana"); vm.onEmail("ana@exemplo.com"); vm.onPassword("senha-segura-123"); vm.onTermsAccepted(true)
        vm.submit()
        assertEquals(listOf("register:ana@exemplo.com:Ana:America/Sao_Paulo"), gateway.calls)
        assertTrue(vm.state.value.created)
    }

    @Test fun registerExistingEmailDoesNotRevealTheAccount() {
        gateway.failure = http(409, ApiCodes.ACCOUNT_EMAIL_ALREADY_REGISTERED)
        val vm = RegisterViewModel(gateway, "UTC")
        vm.onName("Ana"); vm.onEmail("ana@exemplo.com"); vm.onPassword("senha-segura-123"); vm.onTermsAccepted(true)
        vm.submit()
        assertEquals(AccessError.EMAIL_UNAVAILABLE, vm.state.value.error)
        assertFalse(vm.state.value.created)
    }

    @Test fun registerNetworkError() {
        gateway.failure = ApiError.Network(IOException("x"))
        val vm = RegisterViewModel(gateway, "UTC")
        vm.onName("Ana"); vm.onEmail("ana@exemplo.com"); vm.onPassword("senha-segura-123"); vm.onTermsAccepted(true)
        vm.submit()
        assertEquals(AccessError.NETWORK, vm.state.value.error)
    }

    // Confirmar e-mail

    @Test fun confirmEmailAcceptsOnlyFiveDigits() {
        val vm = ConfirmEmailViewModel(gateway, "ana@exemplo.com")
        vm.onCode("12a3-4567")
        assertEquals("12345", vm.state.value.code)
        vm.onCode("12")
        vm.confirm()
        assertTrue(gateway.calls.isEmpty())
        assertTrue(vm.state.value.codeInvalid)
    }

    @Test fun confirmEmailKeepsLeadingZeros() {
        val vm = ConfirmEmailViewModel(gateway, "ana@exemplo.com")
        vm.onCode("00042")
        vm.confirm()
        assertEquals(listOf("confirm:ana@exemplo.com:00042"), gateway.calls)
        assertTrue(vm.state.value.confirmed)
    }

    @Test fun confirmEmailWrongOrExpiredCodeAllowsAnotherTry() {
        gateway.failure = http(400, ApiCodes.INVALID_EMAIL_CONFIRMATION_CODE)
        val vm = ConfirmEmailViewModel(gateway, "ana@exemplo.com")
        vm.onCode("11111")
        vm.confirm()
        assertEquals(AccessError.CONFIRMATION_CODE_INVALID, vm.state.value.error)
        assertFalse(vm.state.value.confirmed)
        gateway.failure = null
        vm.onCode("22222")
        vm.confirm()
        assertTrue(vm.state.value.confirmed)
    }

    @Test fun confirmEmailNetworkError() {
        gateway.failure = ApiError.Network(IOException("x"))
        val vm = ConfirmEmailViewModel(gateway, "ana@exemplo.com")
        vm.onCode("11111")
        vm.confirm()
        assertEquals(AccessError.NETWORK, vm.state.value.error)
    }

    @Test fun resendShowsTheSameNeutralMessageAndNeedsOnlyTheEmail() {
        val vm = ConfirmEmailViewModel(gateway, "")
        vm.resend()
        assertTrue(gateway.calls.isEmpty())
        assertTrue(vm.state.value.emailInvalid)
        vm.onEmail("ana@exemplo.com")
        vm.resend()
        assertEquals(listOf("resend:ana@exemplo.com"), gateway.calls)
        assertTrue(vm.state.value.resent)
        assertFalse(vm.state.value.resending)
    }

    @Test fun resendBeyondTheLimitIsStillNeutral() {
        // O servidor responde 204 igual quando o limite de envios foi atingido: a tela não muda.
        val vm = ConfirmEmailViewModel(gateway, "ana@exemplo.com")
        repeat(7) { vm.resend() }
        assertTrue(vm.state.value.resent)
        assertNull(vm.state.value.error)
    }

    @Test fun resendNetworkError() {
        gateway.failure = ApiError.Network(IOException("x"))
        val vm = ConfirmEmailViewModel(gateway, "ana@exemplo.com")
        vm.resend()
        assertEquals(AccessError.NETWORK, vm.state.value.error)
        assertFalse(vm.state.value.resent)
    }

    // Recuperar senha

    @Test fun resetRequestIsNeutral() {
        val vm = PasswordResetRequestViewModel(gateway)
        vm.submit()
        assertTrue(gateway.calls.isEmpty())
        vm.onEmail("desconhecido@exemplo.com")
        vm.submit()
        assertEquals(listOf("request:desconhecido@exemplo.com"), gateway.calls)
        assertTrue(vm.state.value.sent)
        assertNull(vm.state.value.error)
    }

    @Test fun resetRequestNetworkError() {
        gateway.failure = ApiError.Network(IOException("x"))
        val vm = PasswordResetRequestViewModel(gateway, "ana@exemplo.com")
        vm.submit()
        assertEquals(AccessError.NETWORK, vm.state.value.error)
        assertFalse(vm.state.value.sent)
    }

    @Test fun resetRequestTooManyRequests() {
        gateway.failure = http(429, null)
        val vm = PasswordResetRequestViewModel(gateway, "ana@exemplo.com")
        vm.submit()
        assertEquals(AccessError.TOO_MANY_ATTEMPTS, vm.state.value.error)
    }

    // Código e nova senha

    @Test fun resetValidatesCodePasswordAndConfirmation() {
        val vm = PasswordResetViewModel(gateway, "ana@exemplo.com")
        vm.onCode("123"); vm.onPassword("senha-segura-123"); vm.onConfirmation("outra-senha-123")
        vm.submit()
        assertTrue(gateway.calls.isEmpty())
        assertTrue(vm.state.value.codeInvalid)
        assertTrue(vm.state.value.confirmationMismatch)
        assertFalse(vm.state.value.passwordInvalid)
    }

    @Test fun resetSuccess() {
        val vm = PasswordResetViewModel(gateway, "ana@exemplo.com")
        vm.onCode("12345"); vm.onPassword("senha-segura-123"); vm.onConfirmation("senha-segura-123")
        vm.submit()
        assertEquals(listOf("reset:ana@exemplo.com:12345"), gateway.calls)
        assertTrue(vm.state.value.done)
    }

    @Test fun resetWrongOrExpiredCode() {
        gateway.failure = http(400, ApiCodes.INVALID_PASSWORD_RESET_CODE)
        val vm = PasswordResetViewModel(gateway, "ana@exemplo.com")
        vm.onCode("12345"); vm.onPassword("senha-segura-123"); vm.onConfirmation("senha-segura-123")
        vm.submit()
        assertEquals(AccessError.RESET_CODE_INVALID, vm.state.value.error)
        assertFalse(vm.state.value.done)
    }

    @Test fun resetNetworkError() {
        gateway.failure = ApiError.Network(IOException("x"))
        val vm = PasswordResetViewModel(gateway, "ana@exemplo.com")
        vm.onCode("12345"); vm.onPassword("senha-segura-123"); vm.onConfirmation("senha-segura-123")
        vm.submit()
        assertEquals(AccessError.NETWORK, vm.state.value.error)
    }
}
