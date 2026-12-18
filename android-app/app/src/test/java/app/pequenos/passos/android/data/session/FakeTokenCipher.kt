package app.pequenos.passos.android.data.session

/** Cifra falsa e reversível (inverte e soma 1 a cada byte): o arquivo nunca fica em texto puro. */
class FakeTokenCipher : TokenCipher {
    override fun encrypt(plain: ByteArray) = ByteArray(plain.size) { (plain[plain.size - 1 - it] + 1).toByte() }
    override fun decrypt(encrypted: ByteArray) = ByteArray(encrypted.size) { (encrypted[encrypted.size - 1 - it] - 1).toByte() }
}
