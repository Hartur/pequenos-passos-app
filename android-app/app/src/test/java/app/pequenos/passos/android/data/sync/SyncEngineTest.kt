package app.pequenos.passos.android.data.sync

import app.pequenos.passos.android.data.db.AccountPlanLimits
import app.pequenos.passos.android.data.remote.PushItem
import app.pequenos.passos.android.domain.model.LogOrigin
import app.pequenos.passos.android.domain.model.PlanLimits
import app.pequenos.passos.android.domain.model.SyncState
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** Envio e recebimento contra o servidor falso, com Room de verdade (Robolectric). */
@RunWith(RobolectricTestRunner::class)
class SyncEngineTest {
    @get:Rule val folder = TemporaryFolder()
    private lateinit var h: SyncHarness

    private val habits get() = h.db.habitDao()
    private val logs get() = h.db.habitLogDao()
    private val meta get() = h.db.syncMetaDao()

    @Before fun setUp() { h = SyncHarness(folder.root) }

    @After fun tearDown() = h.close()

    private fun completed(outcome: SyncOutcome) = outcome as SyncOutcome.Completed

    // ---- Envio ----

    @Test fun `push sends habits before their logs and keeps the notification origin`() = runBlocking {
        val habitId = UUID.randomUUID()
        val logId = UUID.randomUUID()
        habits.insert(habitRow(habitId))
        logs.insert(logRow(habitId, logId, origin = LogOrigin.NOTIFICATION))
        h.fake.override(habitId, """"outcome":"APPLIED","version":1,"changeSeq":1""")
        h.fake.override(logId, """"outcome":"APPLIED","version":1,"changeSeq":2""")

        assertEquals(2, completed(h.run()).sent)

        val items = h.fake.pushes.flatten()
        assertEquals(listOf("HABIT", "HABIT_LOG"), items.map { it["type"]!!.jsonPrimitive.content })
        assertNull(items[0]["baseVersion"])
        val log = items[1]["log"]!!.jsonObject
        assertEquals("NOTIFICATION", log["source"]!!.jsonPrimitive.content)
        assertEquals("America/Sao_Paulo", log["timezone"]!!.jsonPrimitive.content)
        assertEquals("2026-12-17T12:00:00Z", log["declaredAt"]!!.jsonPrimitive.content)
        assertEquals(SyncState.SYNCED, habits.getById(habitId)!!.syncState)
        assertEquals(1L, habits.getById(habitId)!!.serverVersion)
        assertEquals(SyncState.SYNCED, logs.getById(logId)!!.syncState)
    }

    @Test fun `push sends deleted logs, then deleted habits, then habits, then logs`() = runBlocking {
        val kept = UUID.randomUUID()
        val goneHabit = UUID.randomUUID()
        val goneLog = UUID.randomUUID()
        val newLog = UUID.randomUUID()
        habits.insert(habitRow(kept, SyncState.PENDING, serverVersion = 2, version = 3))
        habits.insert(habitRow(goneHabit, SyncState.PENDING, serverVersion = 1, version = 2, deletedAt = NOW))
        logs.insert(logRow(kept, goneLog, state = SyncState.PENDING, serverVersion = 1, version = 2, deletedAt = NOW))
        logs.insert(logRow(kept, newLog, date = LocalDate.parse("2026-12-15")))

        h.run()

        val sent = h.fake.pushes.flatten().map { it["type"]!!.jsonPrimitive.content + "/" + it["op"]!!.jsonPrimitive.content }
        assertEquals(listOf("HABIT_LOG/DELETE", "HABIT/DELETE", "HABIT/UPSERT", "HABIT_LOG/UPSERT"), sent)
        assertEquals(2, h.fake.pushes.flatten()[2]["baseVersion"]!!.jsonPrimitive.content.toInt())
        assertNull(logs.getByIdIncludingDeleted(goneLog))
        assertNull(habits.getByIdIncludingDeleted(goneHabit))
    }

    @Test fun `push sends archivings before other habit changes so an older new habit is not refused by the limit`() = runBlocking {
        // Migração com a escolha do hábito do aparelho: ele é mais antigo que o da conta, que foi arquivado.
        val local = UUID.randomUUID()
        val account = UUID.randomUUID()
        habits.insert(habitRow(local).copy(createdAt = NOW.minusSeconds(86_400 * 30)))
        habits.insert(habitRow(account, serverVersion = 1, version = 2).copy(archivedAt = NOW))

        h.run()

        val sent = h.fake.pushes.flatten().map { it["id"]!!.jsonPrimitive.content }
        assertEquals(listOf(account.toString(), local.toString()), sent)
    }

    @Test fun `push sends a habit deletion before a new habit so the freed slot is used`() = runBlocking {
        // Gratuito offline: excluiu o hábito sincronizado e criou outro.
        val deleted = UUID.randomUUID()
        val created = UUID.randomUUID()
        habits.insert(habitRow(deleted, serverVersion = 1, version = 2, deletedAt = NOW).copy(createdAt = NOW.plusSeconds(60)))
        habits.insert(habitRow(created).copy(createdAt = NOW.minusSeconds(60)))

        h.run()

        val sent = h.fake.pushes.flatten().map { it["id"]!!.jsonPrimitive.content + "/" + it["op"]!!.jsonPrimitive.content }
        assertEquals(listOf("$deleted/DELETE", "$created/UPSERT"), sent)
    }

    @Test fun `push splits more than 200 items into several batches`() = runBlocking {
        val habitId = UUID.randomUUID()
        habits.insert(habitRow(habitId, serverVersion = 1, state = SyncState.SYNCED))
        repeat(450) { logs.insert(logRow(habitId, date = LocalDate.parse("2025-01-01").plusDays(it.toLong()))) }

        assertEquals(450, completed(h.run()).sent)

        assertEquals(listOf(200, 200, 50), h.fake.pushes.map { it.size })
        assertEquals(0, logs.getPending().size)
    }

    @Test fun `push also splits a batch that would be too large for the body limit`() = runBlocking {
        val habitId = UUID.randomUUID()
        habits.insert(habitRow(habitId, serverVersion = 1, state = SyncState.SYNCED))
        val note = "x".repeat(1000)
        repeat(100) { logs.insert(logRow(habitId, date = LocalDate.parse("2025-01-01").plusDays(it.toLong())).copy(observation = note)) }

        h.run()

        assertTrue(h.fake.pushes.size > 1)
        assertTrue(h.fake.pushes.all { it.size <= 200 })
        assertEquals(100, h.fake.pushes.sumOf { it.size })
    }

    @Test fun `applied keeps pending when the row was edited during the send`() = runBlocking {
        val habitId = UUID.randomUUID()
        habits.insert(habitRow(habitId, serverVersion = 1, version = 2))
        h.fake.onPush = { runBlocking { habits.update(habits.getById(habitId)!!.copy(name = "Ler mais", version = 3)) } }
        h.fake.override(habitId, """"outcome":"APPLIED","version":2,"changeSeq":5""")

        h.engine().run()

        val row = habits.getById(habitId)!!
        assertEquals("Ler mais", row.name)
        assertEquals(2L, row.serverVersion)
        // Resta pendente e a nova versão foi reenviada na passada seguinte (base 2).
        assertEquals(2, h.fake.pushes.size)
        assertEquals(2, h.fake.pushes[1][0]["baseVersion"]!!.jsonPrimitive.content.toInt())
    }

    @Test fun `conflict adopts the server copy and keeps the local version as an issue`() = runBlocking {
        val habitId = UUID.randomUUID()
        habits.insert(habitRow(habitId, serverVersion = 1, version = 2, name = "Minha versão"))
        val current = FakeSyncServer.habitChange(habitId, 9, 5, name = "Versão do servidor")
        h.fake.override(habitId, """"outcome":"CONFLICT","code":"VERSION_CONFLICT","current":$current""")

        h.run()

        val row = habits.getById(habitId)!!
        assertEquals("Versão do servidor", row.name)
        assertEquals(5L, row.serverVersion)
        assertEquals(SyncState.SYNCED, row.syncState)
        assertTrue(row.reminderEnabled)
        val issue = meta.getIssues().single()
        assertEquals("VERSION_CONFLICT", issue.code)
        assertEquals(habitId, issue.entityId)
        val local = Json.decodeFromString(PushItem.serializer(), issue.localJson)
        assertEquals("Minha versão", local.habit!!.name)
        assertTrue(h.changedHabits.contains(habitId))
    }

    @Test fun `a log conflict is adopted and the local log is kept in the issue`() = runBlocking {
        val habitId = UUID.randomUUID()
        val logId = UUID.randomUUID()
        habits.insert(habitRow(habitId, SyncState.SYNCED, serverVersion = 1))
        logs.insert(logRow(habitId, logId, serverVersion = 1, version = 2))
        val current = FakeSyncServer.logChange(logId, habitId, 7, 4)
        h.fake.override(logId, """"outcome":"CONFLICT","code":"VERSION_CONFLICT","current":$current""")

        h.run()

        val row = logs.getById(logId)!!
        assertEquals(4L, row.serverVersion)
        assertEquals(SyncState.SYNCED, row.syncState)
        assertEquals(1, meta.getIssues().size)
    }

    @Test fun `refused by a limit blocks the item, keeps local data and records an issue`() = runBlocking {
        val habitId = UUID.randomUUID()
        val logId = UUID.randomUUID()
        habits.insert(habitRow(habitId, SyncState.SYNCED, serverVersion = 1))
        logs.insert(logRow(habitId, logId))
        h.fake.override(logId, """"outcome":"REFUSED","code":"PLAN_LIMIT_DAILY_LOGS","limit":1""")

        val outcome = completed(h.run())

        assertEquals(1, outcome.sent)
        val row = logs.getById(logId)!!
        assertEquals(SyncState.BLOCKED, row.syncState)
        assertEquals("PLAN_LIMIT_DAILY_LOGS", meta.getIssues().single().code)
        // Bloqueado não é reenviado a cada ciclo.
        h.run()
        assertEquals(1, h.fake.pushes.size)
    }

    @Test fun `a refused habit holds back its logs instead of sending them to be dropped`() = runBlocking {
        val habitId = UUID.randomUUID()
        val logId = UUID.randomUUID()
        habits.insert(habitRow(habitId))
        logs.insert(logRow(habitId, logId))
        h.fake.override(habitId, """"outcome":"REFUSED","code":"PLAN_LIMIT_ACTIVE_HABITS","limit":1""")

        h.run()

        assertEquals(SyncState.BLOCKED, habits.getById(habitId)!!.syncState)
        assertEquals(SyncState.PENDING, logs.getById(logId)!!.syncState)
        assertEquals(1, h.fake.pushes.flatten().size)
    }

    @Test fun `refused while the active habit choice is pending stays pending without an issue`() = runBlocking {
        val habitId = UUID.randomUUID()
        val logId = UUID.randomUUID()
        habits.insert(habitRow(habitId, SyncState.SYNCED, serverVersion = 1))
        logs.insert(logRow(habitId, logId))
        h.fake.override(logId, """"outcome":"REFUSED","code":"ACTIVE_HABIT_CHOICE_REQUIRED"""")

        assertTrue(h.run() is SyncOutcome.Completed)

        assertEquals(SyncState.PENDING, logs.getById(logId)!!.syncState)
        assertTrue(meta.getIssues().isEmpty())
        assertEquals(1, h.fake.pushes.size)
    }

    @Test fun `gone for a habit removes it with its pending logs and records what was discarded`() = runBlocking {
        val habitId = UUID.randomUUID()
        val logId = UUID.randomUUID()
        val otherLog = UUID.randomUUID()
        habits.insert(habitRow(habitId, serverVersion = 3, version = 4))
        logs.insert(logRow(habitId, logId, serverVersion = 1))
        logs.insert(logRow(habitId, otherLog, date = LocalDate.parse("2026-12-15"), serverVersion = 1))
        h.fake.override(habitId, """"outcome":"GONE","code":"HABIT_REMOVED","reason":"HIDDEN"""")

        h.run()

        assertNull(habits.getByIdIncludingDeleted(habitId))
        assertNull(logs.getByIdIncludingDeleted(logId))
        val issues = meta.getIssues()
        assertEquals(setOf(habitId, logId, otherLog), issues.map { it.entityId }.toSet())
        assertTrue(issues.all { it.code == "HABIT_REMOVED" })
    }

    @Test fun `gone for a log drops only that log`() = runBlocking {
        val habitId = UUID.randomUUID()
        val logId = UUID.randomUUID()
        habits.insert(habitRow(habitId, SyncState.SYNCED, serverVersion = 1))
        logs.insert(logRow(habitId, logId))
        h.fake.override(logId, """"outcome":"GONE","code":"HABIT_REMOVED","reason":"DELETED"""")

        h.run()

        assertNull(logs.getByIdIncludingDeleted(logId))
        assertNotNull(habits.getById(habitId))
        assertEquals(logId, meta.getIssues().single().entityId)
    }

    @Test fun `a lost response is harmless because the retry is applied again`() = runBlocking {
        val habitId = UUID.randomUUID()
        habits.insert(habitRow(habitId))
        h.fake.failPushWith(503)

        assertTrue(h.run() is SyncOutcome.Unavailable)
        assertEquals(SyncState.PENDING, habits.getById(habitId)!!.syncState)

        h.fake.failPushWith(null)
        assertTrue(h.run() is SyncOutcome.Completed)
        assertEquals(SyncState.SYNCED, habits.getById(habitId)!!.syncState)
        // O mesmo item (mesmo id, sem base) foi enviado nas duas rodadas que chegaram ao servidor.
        assertEquals(habitId.toString(), h.fake.pushes.flatten().first()["id"]!!.jsonPrimitive.content)
    }

    @Test fun `an expired session keeps everything local and reports it`() = runBlocking {
        val habitId = UUID.randomUUID()
        habits.insert(habitRow(habitId))
        h.fake.failPushWith(401)

        assertEquals(SyncOutcome.SessionExpired, h.run())

        assertEquals(SyncState.PENDING, habits.getById(habitId)!!.syncState)
        assertEquals(app.pequenos.passos.android.data.session.SessionState.Expired, h.store.state.value)
    }

    // ---- Recebimento ----

    @Test fun `pull reads every page, stores the cursor and sends it next time`() = runBlocking {
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        val log = UUID.randomUUID()
        h.fake.enqueuePage(FakeSyncServer.page(listOf(FakeSyncServer.habitChange(a, 1, 1)), "1", hasMore = true))
        h.fake.enqueuePage(FakeSyncServer.page(listOf(FakeSyncServer.habitChange(b, 2, 3), FakeSyncServer.logChange(log, a, 3, 2)), "3"))

        assertEquals(3, completed(h.run()).received)

        assertEquals(listOf(null, "1"), h.fake.pullQueries.toList())
        assertEquals("3", meta.get()!!.cursor)
        assertEquals(SyncState.SYNCED, habits.getById(b)!!.syncState)
        assertEquals(3L, habits.getById(b)!!.serverVersion)
        val received = logs.getById(log)!!
        assertEquals(LogOrigin.WEB, received.origin)
        assertEquals(h.clock.zone, received.timezone)
        assertNotNull(meta.get()!!.lastSyncAt)

        h.run()
        assertEquals("3", h.fake.pullQueries.last())
    }

    @Test fun `pull stores the account block and feeds the plan limits`() = runBlocking {
        h.fake.enqueuePage(FakeSyncServer.page(emptyList(), "4", account = FakeSyncServer.ACCOUNT_PREMIUM))

        h.run()

        val stored = meta.get()!!
        assertEquals("PREMIUM", stored.plan)
        assertTrue(stored.activeHabitChoicePending)
        assertEquals(2, stored.hiddenHabitCount)
        assertEquals("2027-03-17T12:00:00Z", stored.removalAt.toString())
        assertEquals(PlanLimits.PREMIUM, AccountPlanLimits(meta).current())
    }

    @Test fun `pull does not overwrite a pending local edit and keeps reminders on updates`() = runBlocking {
        val pending = UUID.randomUUID()
        val synced = UUID.randomUUID()
        habits.insert(habitRow(pending, SyncState.PENDING, serverVersion = 1, name = "Minha edição", version = 2))
        habits.insert(habitRow(synced, SyncState.SYNCED, serverVersion = 1))
        // A edição fica pendente (escolha do hábito exigida), mas a leitura acontece.
        h.fake.override(pending, """"outcome":"REFUSED","code":"ACTIVE_HABIT_CHOICE_REQUIRED"""")
        h.fake.enqueuePage(
            FakeSyncServer.page(
                listOf(FakeSyncServer.habitChange(pending, 5, 4, "Do servidor"), FakeSyncServer.habitChange(synced, 6, 2, "Do servidor")),
                "6",
            ),
        )

        h.run()

        assertEquals("Minha edição", habits.getById(pending)!!.name)
        assertEquals(SyncState.PENDING, habits.getById(pending)!!.syncState)
        val updated = habits.getById(synced)!!
        assertEquals("Do servidor", updated.name)
        assertTrue(updated.reminderEnabled)
        assertEquals(java.time.LocalTime.of(8, 0), updated.reminderTime)
    }

    @Test fun `pull ignores a version the device already has`() = runBlocking {
        val id = UUID.randomUUID()
        habits.insert(habitRow(id, SyncState.SYNCED, serverVersion = 5, name = "Atual"))
        h.fake.enqueuePage(FakeSyncServer.page(listOf(FakeSyncServer.habitChange(id, 2, 5, "Velha")), "2"))

        h.run()

        assertEquals("Atual", habits.getById(id)!!.name)
        assertFalse(h.changedHabits.contains(id))
    }

    @Test fun `a habit removal deletes it locally and tells reminders, sending pending logs to issues`() = runBlocking {
        val habitId = UUID.randomUUID()
        val synced = UUID.randomUUID()
        val pendingLog = UUID.randomUUID()
        habits.insert(habitRow(habitId, SyncState.SYNCED, serverVersion = 1))
        logs.insert(logRow(habitId, synced, state = SyncState.SYNCED, serverVersion = 1))
        // Edição pendente de registro, bloqueada (para não ser enviada antes da leitura).
        logs.insert(logRow(habitId, pendingLog, date = LocalDate.parse("2026-12-15"), state = SyncState.BLOCKED))
        h.fake.enqueuePage(FakeSyncServer.page(listOf(FakeSyncServer.removal("HABIT", habitId, 8, "HIDDEN")), "8"))

        h.run()

        assertNull(habits.getByIdIncludingDeleted(habitId))
        assertNull(logs.getByIdIncludingDeleted(synced))
        assertNull(logs.getByIdIncludingDeleted(pendingLog))
        assertEquals(listOf(pendingLog), meta.getIssues().map { it.entityId })
        assertTrue(h.changedHabits.contains(habitId))
    }

    @Test fun `a log removal deletes the synced copy and agrees with a pending deletion`() = runBlocking {
        val habitId = UUID.randomUUID()
        val a = UUID.randomUUID()
        val b = UUID.randomUUID()
        habits.insert(habitRow(habitId, SyncState.SYNCED, serverVersion = 1))
        logs.insert(logRow(habitId, a, state = SyncState.SYNCED, serverVersion = 1))
        // Exclusão pendente que o servidor já fez: o envio da exclusão devolve APPLIED e a linha some.
        logs.insert(logRow(habitId, b, date = LocalDate.parse("2026-12-15"), state = SyncState.BLOCKED, serverVersion = 1, deletedAt = NOW))
        h.fake.enqueuePage(
            FakeSyncServer.page(listOf(FakeSyncServer.removal("HABIT_LOG", a, 3), FakeSyncServer.removal("HABIT_LOG", b, 4)), "4"),
        )

        h.run()

        assertNull(logs.getByIdIncludingDeleted(a))
        assertNull(logs.getByIdIncludingDeleted(b))
        assertTrue(meta.getIssues().isEmpty())
    }

    @Test fun `resetRequired rereads everything without a cursor and keeps pending rows`() = runBlocking {
        val stale = UUID.randomUUID()
        val kept = UUID.randomUUID()
        val local = UUID.randomUUID()
        val staleLog = UUID.randomUUID()
        habits.insert(habitRow(stale, SyncState.SYNCED, serverVersion = 1))
        logs.insert(logRow(stale, staleLog, state = SyncState.SYNCED, serverVersion = 1))
        habits.insert(habitRow(kept, SyncState.SYNCED, serverVersion = 1, name = "Velho"))
        habits.insert(habitRow(local, SyncState.BLOCKED))
        meta.put(app.pequenos.passos.android.data.db.SyncMetaEntity(cursor = "2"))
        h.fake.enqueuePage(FakeSyncServer.resetPage())
        h.fake.enqueuePage(FakeSyncServer.page(listOf(FakeSyncServer.habitChange(kept, 20, 6, "Novo")), "20"))

        h.run()

        assertEquals(listOf("2", null), h.fake.pullQueries.toList())
        assertEquals("20", meta.get()!!.cursor)
        assertEquals("Novo", habits.getById(kept)!!.name)
        assertNull(habits.getByIdIncludingDeleted(stale))
        assertNull(logs.getByIdIncludingDeleted(staleLog))
        assertNotNull(habits.getById(local))
        assertTrue(h.changedHabits.contains(stale))
    }

    @Test fun `an invalid cursor is handled like a reset`() = runBlocking {
        val id = UUID.randomUUID()
        meta.put(app.pequenos.passos.android.data.db.SyncMetaEntity(cursor = "lixo"))
        h.fake.enqueueError(400, "INVALID_CURSOR")
        h.fake.enqueuePage(FakeSyncServer.page(listOf(FakeSyncServer.habitChange(id, 1, 1)), "1"))

        assertTrue(h.run() is SyncOutcome.Completed)

        assertEquals(listOf("lixo", null), h.fake.pullQueries.toList())
        assertEquals("1", meta.get()!!.cursor)
        assertNotNull(habits.getById(id))
    }
}
