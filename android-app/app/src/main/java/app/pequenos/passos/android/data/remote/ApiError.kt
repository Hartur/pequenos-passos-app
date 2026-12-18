package app.pequenos.passos.android.data.remote

import kotlinx.serialization.Serializable

/** Erros tipados das chamadas à API. Nunca carregam tokens, senhas ou corpos de requisição. */
sealed class ApiError(message: String, cause: Throwable? = null) : Exception(message, cause) {

    /** Sem rede, tempo esgotado ou conexão interrompida. */
    class Network(cause: Throwable) : ApiError("Falha de rede", cause)

    /** A renovação foi recusada: é preciso entrar de novo para sincronizar. */
    class SessionExpired : ApiError("Sessão expirada")

    /** Resposta de erro do servidor no formato Problem Details; [code] é o campo estável da API. */
    class Http(val status: Int, val code: String?, val detail: String?) : ApiError("HTTP $status ${code.orEmpty()}".trim())

    /** Resposta de sucesso que não pôde ser interpretada. */
    class InvalidResponse(cause: Throwable) : ApiError("Resposta inválida", cause)
}

/** O destino de um download (arquivo escolhido pela pessoa) não pôde ser aberto ou gravado; não é falha da API. */
class SinkException(cause: Throwable) : Exception("Falha ao gravar o arquivo", cause)

/** Códigos estáveis de `code` usados pelas telas. */
object ApiCodes {
    const val INVALID_CREDENTIALS = "INVALID_CREDENTIALS"
    const val EMAIL_NOT_CONFIRMED = "EMAIL_NOT_CONFIRMED"
    const val ACCOUNT_EMAIL_ALREADY_REGISTERED = "ACCOUNT_EMAIL_ALREADY_REGISTERED"
    const val INVALID_EMAIL_CONFIRMATION_CODE = "INVALID_EMAIL_CONFIRMATION_CODE"
    const val INVALID_PASSWORD_RESET_CODE = "INVALID_PASSWORD_RESET_CODE"
    const val VALIDATION_FAILED = "VALIDATION_FAILED"
    const val SUBSCRIPTION_NOT_ACTIVE = "SUBSCRIPTION_NOT_ACTIVE"
    const val SUBSCRIPTION_NOT_FOUND = "SUBSCRIPTION_NOT_FOUND"
    const val SUBSCRIPTION_NOT_RESUMABLE = "SUBSCRIPTION_NOT_RESUMABLE"
    const val SUBSCRIPTION_PERIOD_ENDED = "SUBSCRIPTION_PERIOD_ENDED"
    const val PREMIUM_PAYMENT_NOT_APPROVED = "PREMIUM_PAYMENT_NOT_APPROVED"
    const val ACTIVE_HABIT_ALREADY_CHOSEN = "ACTIVE_HABIT_ALREADY_CHOSEN"
    const val DATA_EXPORT_RATE_LIMITED = "DATA_EXPORT_RATE_LIMITED"
    const val DATA_EXPORT_EXPIRED = "DATA_EXPORT_EXPIRED"
    const val DATA_EXPORT_NOT_FOUND = "DATA_EXPORT_NOT_FOUND"
    const val DATA_EXPORT_NOT_READY = "DATA_EXPORT_NOT_READY"
    const val DATA_EXPORT_FAILED = "DATA_EXPORT_FAILED"
}

val ApiError.code: String? get() = (this as? ApiError.Http)?.code

@Serializable
internal data class ProblemDetails(
    val title: String? = null,
    val detail: String? = null,
    val status: Int? = null,
    val code: String? = null,
)
