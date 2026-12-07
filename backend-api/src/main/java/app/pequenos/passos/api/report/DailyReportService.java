package app.pequenos.passos.api.report;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.domain.habit.HabitFrequency;
import app.pequenos.passos.api.error.ApiException;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DailyReportService {
    private static final long MAX_REPORT_DAYS = 366;

    private final DailyReportRepository reportRepository;
    private final UserAccountRepository accountRepository;

    public DailyReportService(DailyReportRepository reportRepository, UserAccountRepository accountRepository) {
        this.reportRepository = reportRepository;
        this.accountRepository = accountRepository;
    }

    @Transactional(readOnly = true)
    public DailyReport getReport(UUID accountId, LocalDate fromDate, LocalDate toDate) {
        validateRange(fromDate, toDate);
        UserAccount account = accountRepository.findById(accountId).orElseThrow(() ->
                new ApiException(HttpStatus.UNAUTHORIZED, "INVALID_CREDENTIALS", "As credenciais informadas são inválidas."));
        if (account.isActiveHabitChoicePending()) {
            throw new ApiException(HttpStatus.CONFLICT, "ACTIVE_HABIT_CHOICE_REQUIRED",
                    "Escolha um hábito para continuar usando o plano gratuito.");
        }

        Map<UUID, Map<LocalDate, List<DailyStatus>>> statusesByHabitAndDate = new HashMap<>();
        for (DailyReportRepository.ReportLogRow row : reportRepository.findVisibleLogs(accountId, fromDate, toDate)) {
            statusesByHabitAndDate
                    .computeIfAbsent(row.getHabitId(), ignored -> new HashMap<>())
                    .computeIfAbsent(row.getRecordDate(), ignored -> new ArrayList<>())
                    .add(DailyStatus.valueOf(row.getStatus().name()));
        }

        List<HabitReport> habitReports = new ArrayList<>();
        for (DailyReportRepository.ReportHabitRow habit : reportRepository.findVisibleHabits(accountId)) {
            List<DayReport> days = new ArrayList<>((int) ChronoUnit.DAYS.between(fromDate, toDate) + 1);
            Map<LocalDate, List<DailyStatus>> habitStatuses = statusesByHabitAndDate.getOrDefault(habit.getHabitId(), Map.of());
            for (LocalDate date = fromDate; !date.isAfter(toDate); date = date.plusDays(1)) {
                List<DailyStatus> dayStatuses = habitStatuses.get(date);
                days.add(new DayReport(date, dayStatuses == null ? List.of(DailyStatus.NO_RECORD) : List.copyOf(dayStatuses)));
            }
            habitReports.add(new HabitReport(habit.getHabitId(), habit.getName(), habit.getFrequency(),
                    daysOfWeek(habit.getDaysOfWeekMask()), habit.getArchivedAt() != null, days));
        }
        return new DailyReport(fromDate, toDate, habitReports);
    }

    private void validateRange(LocalDate fromDate, LocalDate toDate) {
        if (fromDate == null || toDate == null || fromDate.isAfter(toDate)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INVALID_DATE_RANGE",
                    "Informe um período válido, com a data inicial anterior ou igual à data final.");
        }
        if (ChronoUnit.DAYS.between(fromDate, toDate) + 1 > MAX_REPORT_DAYS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "REPORT_PERIOD_TOO_LARGE",
                    "O relatório pode abranger no máximo 366 dias.");
        }
    }

    private List<Integer> daysOfWeek(short mask) {
        List<Integer> selectedDays = new ArrayList<>();
        for (int day = 1; day <= 7; day++) {
            if ((mask & (1 << (day - 1))) != 0) selectedDays.add(day);
        }
        return List.copyOf(selectedDays);
    }

    public record DailyReport(LocalDate from, LocalDate to, List<HabitReport> habits) { }

    public record HabitReport(UUID id, String name, HabitFrequency frequency, List<Integer> daysOfWeek,
            boolean archived, List<DayReport> days) { }

    /** Premium permits multiple records per habit/day; statuses are retained in declaration order. */
    public record DayReport(LocalDate date,
            @Schema(description = "Statuses dos registros do dia em ordem cronológica; Premium pode conter vários. Sem registros, contém apenas NO_RECORD.")
            List<DailyStatus> statuses) { }

    public enum DailyStatus {
        DONE,
        PARTIALLY_DONE,
        NOT_DONE,
        NO_RECORD
    }
}
