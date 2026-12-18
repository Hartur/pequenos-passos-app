package app.pequenos.passos.android.data.sync

import app.pequenos.passos.android.data.MutableClock
import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.HabitEntity
import app.pequenos.passos.android.data.db.HabitLogEntity
import app.pequenos.passos.android.data.inMemoryDatabase
import app.pequenos.passos.android.data.remote.ApiClient
import app.pequenos.passos.android.data.remote.SyncApi
import app.pequenos.passos.android.data.session.FakeTokenCipher
import app.pequenos.passos.android.data.session.SessionStore
import app.pequenos.passos.android.data.session.Tokens
import app.pequenos.passos.android.domain.model.HabitFrequency
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.LogStatus
import app.pequenos.passos.android.domain.model.SyncState
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.util.UUID
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest

val NOW: Instant = Instant.parse("2026-12-17T12:00:00Z")

/** Servidor de sincronização falso: o envio responde item a item (por padrão `APPLIED`); a leitura segue uma fila. */
class FakeSyncServer {
    val server = MockWebServer()
    val pushes = CopyOnWriteArrayList<List<JsonObject>>()
    val pullQueries = CopyOnWriteArrayList<String?>()
    private val pages = ConcurrentLinkedQueue<MockResponse>()
    private val pushOverrides = HashMap<String, String>()
    private var pushFailure: Int? = null

    /** Chamado a cada lote recebido, antes da resposta (para simular edição durante o envio). */
    var onPush: (List<JsonObject>) -> Unit = {}

    init {
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                return when {
                    request.method == "POST" && path.startsWith("/api/v1/sync/changes") -> push(request.body.readUtf8())
                    request.method == "GET" && path.startsWith("/api/v1/sync/changes") -> {
                        pullQueries += request.requestUrl?.queryParameter("cursor")
                        pages.poll() ?: json(emptyPage())
                    }
                    path.startsWith("/api/v1/auth/refresh") -> MockResponse().setResponseCode(401)
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
    }

    fun url() = server.url("/api/v1/")

    fun shutdown() = server.shutdown()

    fun enqueuePage(body: String) = pages.add(json(body))

    fun enqueueError(status: Int, code: String) {
        pages.add(
            MockResponse().setResponseCode(status).setHeader("Content-Type", "application/problem+json")
                .setBody("""{"title":"x","status":$status,"detail":"d","code":"$code"}"""),
        )
    }

    fun failPushWith(status: Int?) { pushFailure = status }

    /** Resultado de um item do envio, no formato do contrato (`id` e `type` são preenchidos). */
    fun override(id: UUID, result: String) { pushOverrides[id.toString()] = result }

    private fun json(body: String, code: Int = 200) =
        MockResponse().setResponseCode(code).setHeader("Content-Type", "application/json").setBody(body)

    private fun push(body: String): MockResponse {
        pushFailure?.let { return MockResponse().setResponseCode(it) }
        val items = Json.parseToJsonElement(body).jsonObject["items"]!!.jsonArray.map { it.jsonObject }
        pushes += items
        onPush(items)
        val results = items.joinToString(",") { item ->
            val id = item["id"]!!.jsonPrimitive.content
            val type = item["type"]!!.jsonPrimitive.content
            val base = item["baseVersion"]?.jsonPrimitive?.content?.toLong() ?: 0
            val custom = pushOverrides[id]
            if (custom != null) {
                """{"id":"$id","type":"$type",$custom}"""
            } else {
                """{"id":"$id","type":"$type","outcome":"APPLIED","version":${base + 1},"changeSeq":1}"""
            }
        }
        return json("""{"results":[$results]}""")
    }

    companion object {
        const val ACCOUNT_FREE = """"account":{"plan":"FREE","limits":{"activeHabits":1,"dailyLogsPerHabit":1},"activeHabitChoicePending":false,"hiddenHabitCount":0,"removalAt":null}"""
        const val ACCOUNT_PREMIUM = """"account":{"plan":"PREMIUM","limits":{"activeHabits":30,"dailyLogsPerHabit":5},"activeHabitChoicePending":true,"hiddenHabitCount":2,"removalAt":"2027-03-17T12:00:00Z"}"""

        fun emptyPage(cursor: String = "0") = """{"changes":[],"nextCursor":"$cursor","hasMore":false,"resetRequired":false,$ACCOUNT_FREE}"""

        fun page(changes: List<String>, next: String, hasMore: Boolean = false, account: String = ACCOUNT_FREE) =
            """{"changes":[${changes.joinToString(",")}],"nextCursor":"$next","hasMore":$hasMore,"resetRequired":false,$account}"""

        fun resetPage() = """{"changes":[],"nextCursor":null,"hasMore":false,"resetRequired":true,$ACCOUNT_FREE}"""

        fun habitJson(id: UUID, version: Long, name: String = "Ler", archivedAt: String? = null) =
            """{"id":"$id","name":"$name","description":null,"category":"Leitura","unit":null,"goal":null,"frequency":"DAILY","daysOfWeek":[],"context":null,"preferredTime":null,"startDate":"2026-12-01","archivedAt":${archivedAt?.let { "\"$it\"" }},"createdAt":"2026-12-01T10:00:00Z","updatedAt":"2026-12-02T10:00:00Z","version":$version}"""

        fun logJson(id: UUID, habitId: UUID, version: Long, date: String = "2026-12-16", status: String = "DONE", source: String = "WEB") =
            """{"id":"$id","habitId":"$habitId","date":"$date","status":"$status","quantity":null,"durationMinutes":null,"observation":null,"source":"$source","declaredAt":"2026-12-16T20:00:00Z","occurredAt":null,"createdAt":"2026-12-16T20:00:00Z","updatedAt":"2026-12-16T20:00:00Z","version":$version}"""

        fun habitChange(id: UUID, seq: Long, version: Long, name: String = "Ler") =
            """{"type":"HABIT","id":"$id","changeSeq":$seq,"removed":false,"version":$version,"habit":${habitJson(id, version, name)}}"""

        fun logChange(id: UUID, habitId: UUID, seq: Long, version: Long, date: String = "2026-12-16") =
            """{"type":"HABIT_LOG","id":"$id","changeSeq":$seq,"removed":false,"version":$version,"log":${logJson(id, habitId, version, date)}}"""

        fun removal(type: String, id: UUID, seq: Long, reason: String = "DELETED") =
            """{"type":"$type","id":"$id","changeSeq":$seq,"removed":true,"reason":"$reason","version":9}"""
    }
}

fun habitRow(
    id: UUID = UUID.randomUUID(),
    state: SyncState = SyncState.PENDING,
    serverVersion: Long? = null,
    version: Long = 1,
    name: String = "Ler",
    deletedAt: Instant? = null,
) = HabitEntity(
    id = id, name = name, description = null, category = "Leitura", unit = null, goal = null,
    frequency = HabitFrequency.DAILY, daysOfWeek = "", context = null, preferredTime = null,
    startDate = LocalDate.parse("2026-12-01"), reminderEnabled = true, reminderTime = java.time.LocalTime.of(8, 0),
    archivedAt = null, createdAt = NOW, updatedAt = NOW, version = version, serverVersion = serverVersion,
    syncState = state, deletedAt = deletedAt,
)

fun logRow(
    habitId: UUID,
    id: UUID = UUID.randomUUID(),
    date: LocalDate = LocalDate.parse("2026-12-16"),
    state: SyncState = SyncState.PENDING,
    serverVersion: Long? = null,
    version: Long = 1,
    origin: LogOrigin = LogOrigin.ANDROID,
    deletedAt: Instant? = null,
) = HabitLogEntity(
    id = id, habitId = habitId, recordDate = date, timezone = ZoneId.of("America/Sao_Paulo"),
    status = LogStatus.DONE, quantity = null, durationMinutes = null, observation = null, origin = origin,
    declaredAt = NOW, occurredAt = null, updatedAt = NOW, version = version, serverVersion = serverVersion,
    syncState = state, deletedAt = deletedAt,
)

/** Banco da conta, servidor falso e motor prontos para um teste. */
class SyncHarness(folder: File) {
    val fake = FakeSyncServer()
    val db: AppDatabase = inMemoryDatabase()
    val clock = MutableClock(NOW)
    val store = SessionStore(File(folder, "session.bin"), FakeTokenCipher()).also { it.signIn(Tokens("access", "refresh")) }
    val api = SyncApi(ApiClient(fake.url(), store))
    val changedHabits = CopyOnWriteArrayList<UUID>()

    fun engine() = SyncEngine(db, api, clock) { changedHabits += it }

    suspend fun run(): SyncOutcome = engine().run()

    fun close() {
        fake.shutdown()
        db.close()
    }
}

