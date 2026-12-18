package app.pequenos.passos.android.data.repository

import app.pequenos.passos.android.data.db.AppDatabase
import app.pequenos.passos.android.data.db.toDomain
import app.pequenos.passos.android.domain.report.Period
import app.pequenos.passos.android.domain.report.SimpleReport
import app.pequenos.passos.android.domain.report.SimpleReportCalculator
import java.time.LocalDate
import java.util.UUID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/** Relatório simples sobre os dados locais, atualizado quando hábitos ou registros mudam. */
class RecordsRepository(database: AppDatabase) {
    private val habits = database.habitDao()
    private val logs = database.habitLogDao()

    /** [selected] nulo soma todos os hábitos. */
    fun observeReport(period: Period, today: LocalDate, selected: UUID? = null): Flow<SimpleReport> {
        val (_, end) = SimpleReportCalculator.periodBounds(period, today)
        val from = SimpleReportCalculator.queryStart(period, today)
        return combine(habits.observeAll(), logs.observeBetween(from, end)) { habitList, logList ->
            SimpleReportCalculator.build(
                habitList.map { it.toDomain() }, logList.map { it.toDomain() }, period, today, selected,
            )
        }
    }
}
