package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.dataexport.DataExportGenerationService;
import app.pequenos.passos.api.dataexport.DataExportRequest;
import app.pequenos.passos.api.dataexport.DataExportRequestRepository;
import app.pequenos.passos.api.dataexport.DataExportService;
import app.pequenos.passos.api.dataexport.DataExportStatus;
import app.pequenos.passos.api.dataexport.DataExportWorker;
import app.pequenos.passos.api.domain.habit.HabitFrequency;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.HabitGoalHistoryRepository;
import app.pequenos.passos.api.habit.HabitGoalHistoryService;
import app.pequenos.passos.api.habit.HabitService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;
import org.springframework.transaction.support.TransactionTemplate;

@Import(TestcontainersConfiguration.class)
@SpringBootTest
@TestPropertySource(properties = "security.jwt.secret=AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA=")
class DataExportIntegrationTests {
    @Autowired AuthService authService;
    @Autowired UserAccountRepository accountRepository;
    @Autowired DataExportService dataExportService;
    @Autowired DataExportRequestRepository requestRepository;
    @Autowired HabitService habitService;
    @Autowired HabitGoalHistoryRepository goalHistoryRepository;
    @Autowired HabitGoalHistoryService goalHistoryService;
    @Autowired DataExportWorker dataExportWorker;
    @Autowired DataExportGenerationService generationService;
    @Autowired TransactionTemplate transactionTemplate;

    @Test
    void generatesZipWithBomSeparatedCsvAndHistoricalGoals() throws Exception {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(accountId, new HabitService.HabitData(habitId, "Leitura", null, "Estudo", "páginas",
                new java.math.BigDecimal("10"), null, List.of(), null, null, LocalDate.now()));
        habitService.update(accountId, habitId, new HabitService.HabitData(habitId, "Leitura", null, "Estudo",
                "minutos", new java.math.BigDecimal("20"), null, List.of(), null, null, LocalDate.now()));
        assertThat(goalHistoryService.forExport(accountId)).hasSize(2);

        DataExportService.ExportResponse requested = dataExportService.request(accountId);
        DataExportService.ExportResponse ready = awaitReady(accountId, requested.id());
        assertThat(ready.status()).isEqualTo(DataExportStatus.READY);
        assertThat(ready.downloadPath()).contains("/download");

        Map<String, byte[]> files = unzip(dataExportService.download(accountId, requested.id()).bytes());
        assertThat(files.keySet()).containsExactlyInAnyOrder("conta.csv", "assinaturas.csv", "habitos.csv",
                "metas.csv", "registros.csv");
        for (byte[] bytes : files.values()) {
            assertThat(bytes).startsWith(new byte[] {(byte) 0xEF, (byte) 0xBB, (byte) 0xBF});
            assertThat(new String(bytes, 3, bytes.length - 3, java.nio.charset.StandardCharsets.UTF_8)).contains(";");
        }
        String goals = new String(files.get("metas.csv"), 3, files.get("metas.csv").length - 3,
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(goals).contains("10.000", "20.000", "minutos");
        var account = accountRepository.findById(accountId).orElseThrow();
        String[] accountLines = csv(files, "conta.csv").split("\r\n");
        assertThat(accountLines[0]).contains("\"versao_termos_aceitos\";\"termos_aceitos_em\"");
        assertThat(accountLines[1]).contains("\"2026-12-21\";\"" + account.getTermsAcceptedAt() + "\"");
    }

    @Test
    void limitsRequestsToOnePerTwentyFourHoursAndPreventsCrossAccountAccess() {
        UUID accountId = createAccount();
        UUID otherAccountId = createAccount();
        DataExportService.ExportResponse requested = dataExportService.request(accountId);

        ApiException rateLimited = assertThrows(ApiException.class, () -> dataExportService.request(accountId));
        assertThat(rateLimited.getCode()).isEqualTo("DATA_EXPORT_RATE_LIMITED");
        ApiException notOwned = assertThrows(ApiException.class,
                () -> dataExportService.get(otherAccountId, requested.id()));
        assertThat(notOwned.getCode()).isEqualTo("DATA_EXPORT_NOT_FOUND");
    }

    @Test
    void expirationAndAccountDeletionRemoveStoredZipBytes() {
        UUID accountId = createAccount();
        var account = accountRepository.findById(accountId).orElseThrow();
        Instant now = Instant.now();
        DataExportRequest expired = new DataExportRequest(UUID.randomUUID(), account, now.minusSeconds(8 * 86_400L),
                now.minusSeconds(86_400));
        expired.markReady(new byte[] {1, 2, 3});
        requestRepository.saveAndFlush(expired);

        assertThat(dataExportService.removeExpired(now)).isEqualTo(1);
        assertThat(requestRepository.existsById(expired.getId())).isFalse();

        DataExportRequest retained = new DataExportRequest(UUID.randomUUID(), account, now, now.plusSeconds(86_400));
        retained.markReady(new byte[] {4, 5, 6});
        requestRepository.saveAndFlush(retained);
        accountRepository.delete(account);

        assertThat(requestRepository.existsById(retained.getId())).isFalse();
    }

    @Test
    void recoveryGeneratesPendingRequestWhoseEventWasLost() {
        UUID accountId = createAccount();
        DataExportRequest stuck = savePending(accountId, Duration.ofMinutes(15));

        dataExportWorker.recoverStale(Instant.now());

        DataExportRequest recovered = requestRepository.findById(stuck.getId()).orElseThrow();
        assertThat(recovered.getStatus()).isEqualTo(DataExportStatus.READY);
        assertThat(dataExportService.download(accountId, stuck.getId()).bytes()).isNotEmpty();
    }

    @Test
    void recoveryLeavesRecentPendingRequestsToTheAsyncWorker() {
        UUID accountId = createAccount();
        DataExportRequest recent = savePending(accountId, Duration.ofMinutes(1));

        dataExportWorker.recoverStale(Instant.now());

        assertThat(requestRepository.findById(recent.getId()).orElseThrow().getStatus())
                .isEqualTo(DataExportStatus.PENDING);
    }

    @Test
    void recoveryMarksLongPendingRequestAsFailedAndFailedRequestDoesNotBlockNewRequest() {
        UUID accountId = createAccount();
        DataExportRequest abandoned = savePending(accountId, Duration.ofHours(2));

        ApiException rateLimited = assertThrows(ApiException.class, () -> dataExportService.request(accountId));
        assertThat(rateLimited.getCode()).isEqualTo("DATA_EXPORT_RATE_LIMITED");

        dataExportWorker.recoverStale(Instant.now());
        assertThat(requestRepository.findById(abandoned.getId()).orElseThrow().getStatus())
                .isEqualTo(DataExportStatus.FAILED);

        DataExportService.ExportResponse retried = dataExportService.request(accountId);
        assertThat(retried.status()).isEqualTo(DataExportStatus.PENDING);
    }

    @Test
    void requestClaimedByAnotherExecutionIsNotGeneratedTwice() throws Exception {
        UUID accountId = createAccount();
        DataExportRequest pending = savePending(accountId, Duration.ofMinutes(15));
        CountDownLatch locked = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        CompletableFuture<Void> holder = CompletableFuture.runAsync(() -> transactionTemplate.executeWithoutResult(status -> {
            assertThat(requestRepository.lockPending(pending.getId(), accountId)).isPresent();
            locked.countDown();
            try {
                release.await(10, TimeUnit.SECONDS);
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            }
        }));
        try {
            assertThat(locked.await(10, TimeUnit.SECONDS)).isTrue();
            assertThat(generationService.generate(pending.getId(), accountId)).isFalse();
            assertThat(generationService.markFailed(pending.getId(), accountId)).isFalse();
        } finally {
            release.countDown();
            holder.get(10, TimeUnit.SECONDS);
        }
        assertThat(requestRepository.findById(pending.getId()).orElseThrow().getStatus())
                .isEqualTo(DataExportStatus.PENDING);

        assertThat(generationService.generate(pending.getId(), accountId)).isTrue();
        assertThat(generationService.generate(pending.getId(), accountId)).isFalse();
        assertThat(requestRepository.findById(pending.getId()).orElseThrow().getStatus())
                .isEqualTo(DataExportStatus.READY);
    }

    @Test
    void exportsReadableDaysOfWeekAndEscapesOnlyUserTypedText() throws Exception {
        UUID accountId = createAccount();
        UUID habitId = UUID.randomUUID();
        habitService.create(accountId, new HabitService.HabitData(habitId, "=SOMA(1)", "-nota", "@Estudo", "páginas",
                new java.math.BigDecimal("10"), HabitFrequency.SELECTED_DAYS, List.of(5, 1, 3), null, null,
                LocalDate.now()));

        DataExportService.ExportResponse requested = dataExportService.request(accountId);
        assertThat(awaitReady(accountId, requested.id()).status()).isEqualTo(DataExportStatus.READY);
        Map<String, byte[]> files = unzip(dataExportService.download(accountId, requested.id()).bytes());
        String habits = csv(files, "habitos.csv");
        List<String> header = List.of(habits.split("\r\n")[0].split(";"));
        List<String> row = List.of(habits.split("\r\n")[1].split(";"));

        assertThat(row.get(header.indexOf("\"dias_da_semana\""))).isEqualTo("\"1,3,5\"");
        assertThat(row.get(header.indexOf("\"nome\""))).isEqualTo("\"'=SOMA(1)\"");
        assertThat(row.get(header.indexOf("\"descricao\""))).isEqualTo("\"'-nota\"");
        assertThat(row.get(header.indexOf("\"categoria\""))).isEqualTo("\"'@Estudo\"");
        assertThat(row.get(header.indexOf("\"id\""))).isEqualTo("\"" + habitId + "\"");
        assertThat(row.get(header.indexOf("\"meta_atual\""))).isEqualTo("\"10.000\"");
        assertThat(row.get(header.indexOf("\"frequencia\""))).isEqualTo("\"SELECTED_DAYS\"");
        assertThat(row.get(header.indexOf("\"data_inicio\""))).isEqualTo("\"" + LocalDate.now() + "\"");
    }

    private DataExportRequest savePending(UUID accountId, Duration age) {
        var account = accountRepository.findById(accountId).orElseThrow();
        Instant createdAt = Instant.now().minus(age);
        return requestRepository.saveAndFlush(new DataExportRequest(UUID.randomUUID(), account, createdAt,
                createdAt.plus(Duration.ofDays(7))));
    }

    private String csv(Map<String, byte[]> files, String name) {
        byte[] bytes = files.get(name);
        return new String(bytes, 3, bytes.length - 3, java.nio.charset.StandardCharsets.UTF_8);
    }

    private UUID createAccount() {
        String email = UUID.randomUUID() + "@example.com";
        authService.register(email, "SufficientPass123", "Pessoa", "America/Fortaleza");
        return accountRepository.findByEmail(email).orElseThrow().getId();
    }

    private DataExportService.ExportResponse awaitReady(UUID accountId, UUID requestId) throws InterruptedException {
        Instant deadline = Instant.now().plusSeconds(10);
        DataExportService.ExportResponse response;
        do {
            response = dataExportService.get(accountId, requestId);
            if (response.status() == DataExportStatus.READY || response.status() == DataExportStatus.FAILED) return response;
            Thread.sleep(50);
        } while (Instant.now().isBefore(deadline));
        return response;
    }

    private Map<String, byte[]> unzip(byte[] zipBytes) throws Exception {
        Map<String, byte[]> files = new HashMap<>();
        try (ZipInputStream zip = new ZipInputStream(new ByteArrayInputStream(zipBytes),
                java.nio.charset.StandardCharsets.UTF_8)) {
            var entry = zip.getNextEntry();
            while (entry != null) {
                ByteArrayOutputStream content = new ByteArrayOutputStream();
                zip.transferTo(content);
                files.put(entry.getName(), content.toByteArray());
                zip.closeEntry();
                entry = zip.getNextEntry();
            }
        }
        return files;
    }
}
