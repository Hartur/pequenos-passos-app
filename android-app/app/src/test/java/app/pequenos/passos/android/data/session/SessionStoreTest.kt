package app.pequenos.passos.android.data.session

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class SessionStoreTest {
    @get:Rule val folder = TemporaryFolder()

    private fun store(file: File = File(folder.root, "session.bin")) = SessionStore(file, FakeTokenCipher())

    @Test fun startsSignedOut() {
        assertEquals(SessionState.SignedOut, store().state.value)
    }

    @Test fun signInPersistsEncryptedAndSurvivesRestart() {
        val file = File(folder.root, "session.bin")
        store(file).signIn(Tokens("access-secret-123", "refresh-secret-456"))

        val raw = String(file.readBytes(), Charsets.ISO_8859_1)
        assertFalse(raw.contains("access-secret-123"))
        assertFalse(raw.contains("refresh-secret-456"))

        val reopened = store(file)
        assertEquals(SessionState.SignedIn, reopened.state.value)
        assertEquals("refresh-secret-456", reopened.current()?.refreshToken)
    }

    @Test fun markExpiredDropsTokensAndSurvivesRestart() {
        val file = File(folder.root, "session.bin")
        val first = store(file)
        first.signIn(Tokens("a", "r"))
        first.markExpired()
        assertNull(first.current())
        assertEquals(SessionState.Expired, first.state.value)
        assertEquals(SessionState.Expired, store(file).state.value)
    }

    @Test fun clearRemovesFileAndState() {
        val file = File(folder.root, "session.bin")
        val s = store(file)
        s.signIn(Tokens("a", "r"))
        s.clear()
        assertEquals(SessionState.SignedOut, s.state.value)
        assertFalse(file.exists())
    }

    @Test fun corruptFileMeansSignedOut() {
        val file = File(folder.root, "session.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        assertEquals(SessionState.SignedOut, store(file).state.value)
        assertFalse(file.exists())
    }

    @Test fun tokensToStringHidesValues() {
        assertFalse(Tokens("secret-a", "secret-r").toString().contains("secret"))
        assertTrue(true)
    }

    @Test fun boundAccountSurvivesRefreshExpiryAndRestartButNotClear() {
        val file = File(folder.root, "session.bin")
        val first = store(file)
        assertNull(first.accountId.value)
        first.signIn(Tokens("a", "r"))
        first.bindAccount("acc-1")
        first.signIn(Tokens("a2", "r2")) // renovação do token
        assertEquals("acc-1", first.accountId.value)
        first.markExpired()
        assertEquals("acc-1", store(file).accountId.value)
        first.clear()
        assertNull(first.accountId.value)
        assertNull(store(file).accountId.value)
    }
}
