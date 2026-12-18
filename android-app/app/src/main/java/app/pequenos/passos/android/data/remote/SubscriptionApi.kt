package app.pequenos.passos.android.data.remote

import kotlinx.serialization.Serializable

/**
 * Assinatura devolvida por `/me/subscription`. Sem assinatura, os campos vêm nulos. [status] fica como texto para um
 * valor novo do servidor não derrubar a leitura.
 */
@Serializable
data class SubscriptionDto(
    val status: String? = null,
    val periodEndAt: String? = null,
    val cancelAtPeriodEnd: Boolean? = null,
    val hiddenHabitCount: Int = 0,
    val removalAt: String? = null,
    val paymentNotice: String? = null,
)

@Serializable
data class ChoiceCandidateDto(val id: String, val name: String, val category: String? = null, val lastLogDate: String? = null)

/** `GET /me/active-habit`: [candidates] só vem preenchida com a escolha pendente. */
@Serializable
data class ActiveHabitChoiceDto(val pending: Boolean, val removalAt: String? = null, val candidates: List<ChoiceCandidateDto> = emptyList())

@Serializable
internal class EmptyBody

@Serializable
internal data class ChooseHabitBody(val habitId: String)

/** Assinatura (pagamento simulado) e escolha do hábito após o fim do premium. Falhas viram [ApiError]. */
class SubscriptionApi(private val client: ApiClient) {
    suspend fun get(): SubscriptionDto = client.get("me/subscription")

    /** O pagamento é simulado e sempre aprovado; nenhuma cobrança é feita. */
    suspend fun subscribe(): SubscriptionDto = client.post("me/subscription", EmptyBody(), authenticated = true)

    /** Cancela ao fim do período já contratado. */
    suspend fun cancel(): SubscriptionDto = client.post("me/subscription/cancel", EmptyBody(), authenticated = true)

    /** Desfaz o cancelamento antes do fim do período. */
    suspend fun resume(): SubscriptionDto = client.post("me/subscription/resume", EmptyBody(), authenticated = true)

    suspend fun activeHabitChoice(): ActiveHabitChoiceDto = client.get("me/active-habit")

    /** Aceita uma única vez por mudança de plano (`ACTIVE_HABIT_ALREADY_CHOSEN` depois disso). */
    suspend fun chooseHabit(habitId: String) = client.postNoContent("me/active-habit", ChooseHabitBody(habitId), authenticated = true)
}
