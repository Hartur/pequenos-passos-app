package app.pequenos.passos.android.ui.auth

import app.pequenos.passos.android.data.remote.ApiCodes
import app.pequenos.passos.android.data.remote.ApiError

/** Validação dos campos antes de enviar (a API continua sendo a decisão final). */
object AccessRules {
    const val CODE_LENGTH = 5
    const val EMAIL_MAX = 254
    const val NAME_MAX = 80
    const val PASSWORD_MIN = 12
    const val PASSWORD_MAX_BYTES = 72

    private val emailPattern = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

    fun isEmail(value: String): Boolean = value.length <= EMAIL_MAX && emailPattern.matches(value.trim())

    /** Código de 5 números; zeros à esquerda fazem parte dele. */
    fun isCode(value: String): Boolean = value.length == CODE_LENGTH && value.all { it in '0'..'9' }

    fun isName(value: String): Boolean = value.isNotBlank() && value.trim().length <= NAME_MAX

    fun isPassword(value: String): Boolean = value.length >= PASSWORD_MIN && value.toByteArray(Charsets.UTF_8).size <= PASSWORD_MAX_BYTES

    /** Mantém só dígitos e no máximo 5, para o campo do código. */
    fun codeInput(value: String): String = value.filter { it in '0'..'9' }.take(CODE_LENGTH)
}

/** Mensagens de erro das telas de acesso; os textos (pt-BR) ficam em `strings.xml`. Nenhuma revela se uma conta existe. */
enum class AccessError {
    /** Entrar: e-mail ou senha não conferem (a mesma resposta para conta inexistente). */
    INVALID_CREDENTIALS,
    /** Entrar: a conta ainda não confirmou o e-mail; a tela oferece ir à confirmação. */
    EMAIL_NOT_CONFIRMED,
    /** Criar conta: o e-mail não pôde ser usado (sem dizer se já existe uma conta). */
    EMAIL_UNAVAILABLE,
    /** Confirmar e-mail: código errado, expirado ou já usado. */
    CONFIRMATION_CODE_INVALID,
    /** Redefinir senha: código errado, expirado ou já usado. */
    RESET_CODE_INVALID,
    PASSWORD_INVALID,
    FIELDS_INVALID,
    TOO_MANY_ATTEMPTS,
    /** Entrar com a sessão expirada, mas com o e-mail de outra conta: a conta do aparelho não muda. */
    DIFFERENT_ACCOUNT,
    NETWORK,
    GENERIC;

    companion object {
        fun from(error: ApiError): AccessError = when (error) {
            is ApiError.Network -> NETWORK
            is ApiError.SessionExpired, is ApiError.InvalidResponse -> GENERIC
            is ApiError.Http -> when {
                error.code == ApiCodes.INVALID_CREDENTIALS -> INVALID_CREDENTIALS
                error.code == ApiCodes.EMAIL_NOT_CONFIRMED -> EMAIL_NOT_CONFIRMED
                error.code == ApiCodes.ACCOUNT_EMAIL_ALREADY_REGISTERED -> EMAIL_UNAVAILABLE
                error.code == ApiCodes.INVALID_EMAIL_CONFIRMATION_CODE -> CONFIRMATION_CODE_INVALID
                error.code == ApiCodes.INVALID_PASSWORD_RESET_CODE -> RESET_CODE_INVALID
                error.code == "INVALID_PASSWORD" -> PASSWORD_INVALID
                error.code == ApiCodes.VALIDATION_FAILED || error.status == 400 || error.status == 422 -> FIELDS_INVALID
                error.status == 429 -> TOO_MANY_ATTEMPTS
                else -> GENERIC
            }
        }
    }
}
