package app.pequenos.passos.android.ui.auth

import app.pequenos.passos.android.data.remote.ApiError
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AccessRulesTest {
    @Test fun emailRules() {
        assertTrue(AccessRules.isEmail("ana@exemplo.com"))
        assertTrue(AccessRules.isEmail(" ana@exemplo.com "))
        assertFalse(AccessRules.isEmail("ana@exemplo"))
        assertFalse(AccessRules.isEmail("ana exemplo@x.com"))
        assertFalse(AccessRules.isEmail(""))
        assertFalse(AccessRules.isEmail("a".repeat(250) + "@x.com"))
    }

    @Test fun codeRules() {
        assertTrue(AccessRules.isCode("00123"))
        assertFalse(AccessRules.isCode("1234"))
        assertFalse(AccessRules.isCode("123456"))
        assertFalse(AccessRules.isCode("12a45"))
        assertEquals("12345", AccessRules.codeInput("1 2-3 4 5 6"))
    }

    @Test fun passwordRulesCountBytes() {
        assertTrue(AccessRules.isPassword("a".repeat(12)))
        assertFalse(AccessRules.isPassword("a".repeat(11)))
        assertTrue(AccessRules.isPassword("a".repeat(72)))
        assertFalse(AccessRules.isPassword("a".repeat(73)))
        assertFalse(AccessRules.isPassword("ç".repeat(37)))
    }

    @Test fun nameRules() {
        assertTrue(AccessRules.isName("Ana"))
        assertFalse(AccessRules.isName("  "))
        assertFalse(AccessRules.isName("a".repeat(81)))
    }

    @Test fun errorsMapToNeutralMessages() {
        fun map(status: Int, code: String?) = AccessError.from(ApiError.Http(status, code, null))
        assertEquals(AccessError.NETWORK, AccessError.from(ApiError.Network(IOException())))
        assertEquals(AccessError.INVALID_CREDENTIALS, map(401, "INVALID_CREDENTIALS"))
        assertEquals(AccessError.EMAIL_NOT_CONFIRMED, map(403, "EMAIL_NOT_CONFIRMED"))
        assertEquals(AccessError.PASSWORD_INVALID, map(400, "INVALID_PASSWORD"))
        assertEquals(AccessError.FIELDS_INVALID, map(400, "VALIDATION_FAILED"))
        assertEquals(AccessError.TOO_MANY_ATTEMPTS, map(429, null))
        assertEquals(AccessError.GENERIC, map(500, null))
        assertEquals(AccessError.GENERIC, AccessError.from(ApiError.SessionExpired()))
    }

    @Test fun everyErrorHasAMessage() {
        AccessError.entries.forEach { assertTrue(it.messageRes() != 0) }
    }
}
