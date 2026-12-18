package app.pequenos.passos.android.data.session

import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/** Tokens da sessão. Não implementa `toString` com valores para nunca vazar em log. */
class Tokens(val accessToken: String, val refreshToken: String) {
    override fun toString() = "Tokens(***)"
}

sealed interface SessionState {
    /** Sem sessão (nunca entrou ou saiu). */
    data object SignedOut : SessionState

    data object SignedIn : SessionState

    /** A renovação foi recusada: o aparelho continua registrando, mas não sincroniza até entrar de novo. */
    data object Expired : SessionState
}

/**
 * Guarda a sessão em um arquivo cifrado (use `noBackupFilesDir`), fora do banco, que é por modo.
 * Falha de leitura ou de decifragem equivale a "sem sessão".
 */
class SessionStore(private val file: File, private val cipher: TokenCipher) {
    private val lock = Any()
    private var tokens: Tokens?
    private val _state = MutableStateFlow<SessionState>(SessionState.SignedOut)

    val state: StateFlow<SessionState> = _state

    init {
        val stored = read()
        tokens = stored?.let { s -> if (s.accessToken != null && s.refreshToken != null) Tokens(s.accessToken, s.refreshToken) else null }
        _state.value = when {
            tokens != null -> SessionState.SignedIn
            stored?.expired == true -> SessionState.Expired
            else -> SessionState.SignedOut
        }
    }

    fun current(): Tokens? = synchronized(lock) { tokens }

    fun signIn(newTokens: Tokens): Unit = synchronized(lock) {
        tokens = newTokens
        write(Stored(newTokens.accessToken, newTokens.refreshToken, expired = false))
        _state.value = SessionState.SignedIn
    }

    /** Renovação recusada: apaga os tokens e sinaliza sessão expirada. */
    fun markExpired(): Unit = synchronized(lock) {
        tokens = null
        write(Stored(null, null, expired = true))
        _state.value = SessionState.Expired
    }

    /** Saída da conta: apaga tudo. */
    fun clear(): Unit = synchronized(lock) {
        tokens = null
        file.delete()
        _state.value = SessionState.SignedOut
    }

    private fun read(): Stored? = runCatching {
        if (!file.exists()) return null
        JSON.decodeFromString(Stored.serializer(), String(cipher.decrypt(file.readBytes()), Charsets.UTF_8))
    }.getOrElse {
        file.delete()
        null
    }

    private fun write(stored: Stored) {
        val temp = File(file.parentFile, file.name + ".tmp")
        temp.writeBytes(cipher.encrypt(JSON.encodeToString(Stored.serializer(), stored).toByteArray(Charsets.UTF_8)))
        if (!temp.renameTo(file)) {
            file.delete()
            check(temp.renameTo(file)) { "Não foi possível gravar a sessão" }
        }
    }

    @Serializable
    private class Stored(val accessToken: String?, val refreshToken: String?, val expired: Boolean)

    private companion object {
        val JSON = Json
    }
}
