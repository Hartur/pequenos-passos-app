package app.pequenos.passos.android.data.remote

import java.math.BigDecimal
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonEncoder
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.JsonUnquotedLiteral

/** Número JSON como [BigDecimal], sem passar por `Double` (metas e quantidades podem ter casas decimais). */
@OptIn(ExperimentalSerializationApi::class)
object BigDecimalSerializer : KSerializer<BigDecimal> {
    override val descriptor: SerialDescriptor = PrimitiveSerialDescriptor("BigDecimal", PrimitiveKind.STRING)

    override fun serialize(encoder: Encoder, value: BigDecimal) {
        (encoder as JsonEncoder).encodeJsonElement(JsonUnquotedLiteral(value.toPlainString()))
    }

    override fun deserialize(decoder: Decoder): BigDecimal =
        BigDecimal((decoder as JsonDecoder).decodeJsonElement().let { (it as JsonPrimitive).content })
}

/** Hábito do contrato de `/sync/changes` (resposta `HabitResponse`; datas e horas em texto ISO). */
@Serializable
data class RemoteHabit(
    val id: String,
    val name: String,
    val description: String? = null,
    val category: String? = null,
    val unit: String? = null,
    @Serializable(with = BigDecimalSerializer::class) val goal: BigDecimal? = null,
    val frequency: String,
    val daysOfWeek: List<Int> = emptyList(),
    val context: String? = null,
    val preferredTime: String? = null,
    val startDate: String,
    val archivedAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val version: Long = 0,
)

/** Registro do contrato de `/sync/changes` (resposta `LogResponse`; o servidor não devolve o fuso). */
@Serializable
data class RemoteLog(
    val id: String,
    val habitId: String,
    val date: String,
    val status: String,
    @Serializable(with = BigDecimalSerializer::class) val quantity: BigDecimal? = null,
    val durationMinutes: Int? = null,
    val observation: String? = null,
    val source: String,
    val declaredAt: String,
    val occurredAt: String? = null,
    val createdAt: String? = null,
    val updatedAt: String? = null,
    val version: Long = 0,
)

/** Uma alteração do recebimento: estado atual completo ([habit] ou [log]) ou marca de remoção. */
@Serializable
data class SyncChange(
    val type: String,
    val id: String,
    val changeSeq: Long,
    val removed: Boolean = false,
    val version: Long = 0,
    val reason: String? = null,
    val habit: RemoteHabit? = null,
    val log: RemoteLog? = null,
)

@Serializable
data class RemoteLimits(val activeHabits: Int, val dailyLogsPerHabit: Int)

/** Estado da conta que vem em toda página de `GET /sync/changes`. */
@Serializable
data class RemoteAccountState(
    val plan: String,
    val limits: RemoteLimits,
    val activeHabitChoicePending: Boolean = false,
    val hiddenHabitCount: Int = 0,
    val removalAt: String? = null,
)

@Serializable
data class SyncPage(
    val changes: List<SyncChange> = emptyList(),
    val nextCursor: String? = null,
    val hasMore: Boolean = false,
    val resetRequired: Boolean = false,
    val account: RemoteAccountState,
)

/** Campos do hábito no envio (o `HabitFields` do servidor). */
@Serializable
data class PushHabit(
    val name: String,
    val description: String? = null,
    val category: String? = null,
    val unit: String? = null,
    @Serializable(with = BigDecimalSerializer::class) val goal: BigDecimal? = null,
    val frequency: String,
    val daysOfWeek: List<Int> = emptyList(),
    val context: String? = null,
    val preferredTime: String? = null,
    val startDate: String,
    val archivedAt: String? = null,
)

/** Campos do registro no envio (o `LogFields` do servidor). */
@Serializable
data class PushLog(
    val habitId: String,
    val date: String,
    val timezone: String,
    val status: String,
    @Serializable(with = BigDecimalSerializer::class) val quantity: BigDecimal? = null,
    val durationMinutes: Int? = null,
    val observation: String? = null,
    val source: String,
    val declaredAt: String,
    val occurredAt: String? = null,
)

/** Item do lote: `type` `HABIT`/`HABIT_LOG`, `op` `UPSERT`/`DELETE`; `baseVersion` ausente = criação. */
@Serializable
data class PushItem(
    val type: String,
    val op: String,
    val id: String,
    val baseVersion: Long? = null,
    val habit: PushHabit? = null,
    val log: PushLog? = null,
)

@Serializable
internal data class PushRequest(val items: List<PushItem>)

@Serializable
data class PushResult(
    val id: String,
    val type: String,
    val outcome: String,
    val version: Long? = null,
    val changeSeq: Long? = null,
    val code: String? = null,
    val limit: JsonElement? = null,
    val reason: String? = null,
    val current: SyncChange? = null,
)

@Serializable
internal data class PushResponse(val results: List<PushResult>)

/** Valores de `outcome` e `type` do contrato. */
object SyncContract {
    const val HABIT = "HABIT"
    const val HABIT_LOG = "HABIT_LOG"
    const val UPSERT = "UPSERT"
    const val DELETE = "DELETE"
    const val APPLIED = "APPLIED"
    const val CONFLICT = "CONFLICT"
    const val REFUSED = "REFUSED"
    const val GONE = "GONE"
    const val ACTIVE_HABIT_CHOICE_REQUIRED = "ACTIVE_HABIT_CHOICE_REQUIRED"
    const val INVALID_CURSOR = "INVALID_CURSOR"
    const val MAX_BATCH = 200
}
