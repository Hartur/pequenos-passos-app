package app.pequenos.passos.android.data.session

/** Cifra os tokens em repouso. Atrás de uma interface porque o Robolectric não tem Keystore. */
interface TokenCipher {
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(encrypted: ByteArray): ByteArray
}
