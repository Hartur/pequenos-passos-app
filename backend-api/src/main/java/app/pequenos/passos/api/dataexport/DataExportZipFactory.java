package app.pequenos.passos.api.dataexport;

import app.pequenos.passos.api.account.UserAccount;
import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.habit.Habit;
import app.pequenos.passos.api.habit.HabitGoalHistory;
import app.pequenos.passos.api.habit.HabitGoalHistoryService;
import app.pequenos.passos.api.habit.HabitRepository;
import app.pequenos.passos.api.habitlog.HabitLog;
import app.pequenos.passos.api.habitlog.HabitLogRepository;
import app.pequenos.passos.api.subscription.Subscription;
import app.pequenos.passos.api.subscription.SubscriptionRepository;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class DataExportZipFactory {
    private static final byte[] UTF8_BOM = {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF};

    private final UserAccountRepository accountRepository;
    private final SubscriptionRepository subscriptionRepository;
    private final HabitRepository habitRepository;
    private final HabitGoalHistoryService goalHistoryService;
    private final HabitLogRepository logRepository;

    public DataExportZipFactory(UserAccountRepository accountRepository,
            SubscriptionRepository subscriptionRepository, HabitRepository habitRepository,
            HabitGoalHistoryService goalHistoryService, HabitLogRepository logRepository) {
        this.accountRepository = accountRepository;
        this.subscriptionRepository = subscriptionRepository;
        this.habitRepository = habitRepository;
        this.goalHistoryService = goalHistoryService;
        this.logRepository = logRepository;
    }

    @Transactional(readOnly = true)
    public byte[] create(UUID accountId) {
        UserAccount account = accountRepository.findById(accountId).orElseThrow();
        List<Subscription> subscriptions = subscriptionRepository.findByAccount_IdOrderByCreatedAtAsc(accountId);
        List<Habit> habits = habitRepository.findByAccount_IdOrderByCreatedAtAsc(accountId);
        List<HabitGoalHistory> goals = goalHistoryService.forExport(accountId);
        List<HabitLog> logs = logRepository.findByAccountIdOrderByRecordDateAscCreatedAtAsc(accountId);

        try (ByteArrayOutputStream output = new ByteArrayOutputStream();
                ZipOutputStream zip = new ZipOutputStream(output, StandardCharsets.UTF_8)) {
            addCsv(zip, "conta.csv", List.of(
                    List.of("id", "email", "nome", "plano", "fuso_horario", "email_confirmado", "criada_em", "atualizada_em"),
                    List.of(value(account.getId()), value(account.getEmail()), value(account.getDisplayName()),
                            value(account.getPlan()), value(account.getTimezone()), value(account.isEmailConfirmed()),
                            value(account.getCreatedAt()), value(account.getUpdatedAt()))));

            List<List<String>> subscriptionRows = new ArrayList<>();
            subscriptionRows.add(List.of("id", "estado", "provedor", "inicio_periodo", "fim_periodo",
                    "cancelamento_ao_fim"));
            for (Subscription subscription : subscriptions) {
                subscriptionRows.add(List.of(value(subscription.getId()), value(subscription.getStatus()),
                        value(subscription.getProvider()), value(subscription.getPeriodStartAt()),
                        value(subscription.getPeriodEndAt()), value(subscription.isCancelAtPeriodEnd())));
            }
            addCsv(zip, "assinaturas.csv", subscriptionRows);

            List<List<String>> habitRows = new ArrayList<>();
            habitRows.add(List.of("id", "nome", "descricao", "categoria", "unidade", "meta_atual",
                    "frequencia", "dias_da_semana", "contexto", "horario_preferido", "data_inicio",
                    "arquivado_em", "ocultado_em", "motivo_ocultacao", "remocao_agendada_em", "criado_em",
                    "atualizado_em"));
            for (Habit habit : habits) {
                habitRows.add(List.of(value(habit.getId()), value(habit.getName()), value(habit.getDescription()),
                        value(habit.getCategory()), value(habit.getUnit()), value(habit.getGoal()),
                        value(habit.getFrequency()), value(habit.getDaysOfWeekMask()), value(habit.getContext()),
                        value(habit.getPreferredTime()), value(habit.getStartDate()), value(habit.getArchivedAt()),
                        value(habit.getHiddenAt()), value(habit.getHiddenReason()), value(habit.getRemovalScheduledAt()),
                        value(habit.getCreatedAt()), value(habit.getUpdatedAt())));
            }
            addCsv(zip, "habitos.csv", habitRows);

            List<List<String>> goalRows = new ArrayList<>();
            goalRows.add(List.of("id", "habito_id", "meta", "unidade", "valida_desde", "valida_ate"));
            for (HabitGoalHistory goal : goals) {
                goalRows.add(List.of(value(goal.getId()), value(goal.getHabit().getId()), value(goal.getGoal()),
                        value(goal.getUnit()), value(goal.getValidFrom()), value(goal.getValidUntil())));
            }
            addCsv(zip, "metas.csv", goalRows);

            List<List<String>> logRows = new ArrayList<>();
            logRows.add(List.of("id", "habito_id", "data", "estado", "quantidade", "duracao_minutos",
                    "observacao", "origem", "declarado_em", "atividade_em", "criado_em", "atualizado_em"));
            for (HabitLog log : logs) {
                logRows.add(List.of(value(log.getId()), value(log.getHabit().getId()), value(log.getRecordDate()),
                        value(log.getStatus()), value(log.getQuantity()), value(log.getDurationMinutes()),
                        value(log.getObservation()), value(log.getSource()), value(log.getDeclaredAt()),
                        value(log.getOccurredAt()), value(log.getCreatedAt()), value(log.getUpdatedAt())));
            }
            addCsv(zip, "registros.csv", logRows);
            zip.finish();
            return output.toByteArray();
        } catch (Exception exception) {
            throw new IllegalStateException("Não foi possível gerar o arquivo de dados.", exception);
        }
    }

    private void addCsv(ZipOutputStream zip, String name, List<List<String>> rows) throws Exception {
        zip.putNextEntry(new ZipEntry(name));
        zip.write(UTF8_BOM);
        StringBuilder content = new StringBuilder();
        for (List<String> row : rows) {
            for (int i = 0; i < row.size(); i++) {
                if (i > 0) content.append(';');
                content.append(quote(row.get(i)));
            }
            content.append("\r\n");
        }
        zip.write(content.toString().getBytes(StandardCharsets.UTF_8));
        zip.closeEntry();
    }

    private String quote(String value) {
        String normalized = value == null ? "" : value;
        if (!normalized.isEmpty() && "=+-@\t\r".indexOf(normalized.charAt(0)) >= 0) {
            normalized = "'" + normalized;
        }
        return "\"" + normalized.replace("\"", "\"\"") + "\"";
    }

    private String value(Object value) { return value == null ? "" : value.toString(); }
}
