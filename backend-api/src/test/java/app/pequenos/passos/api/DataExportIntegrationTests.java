package app.pequenos.passos.api;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertThrows;

import app.pequenos.passos.api.account.UserAccountRepository;
import app.pequenos.passos.api.auth.AuthService;
import app.pequenos.passos.api.dataexport.DataExportRequest;
import app.pequenos.passos.api.dataexport.DataExportRequestRepository;
import app.pequenos.passos.api.dataexport.DataExportService;
import app.pequenos.passos.api.dataexport.DataExportStatus;
import app.pequenos.passos.api.error.ApiException;
import app.pequenos.passos.api.habit.HabitGoalHistoryRepository;
import app.pequenos.passos.api.habit.HabitGoalHistoryService;
import app.pequenos.passos.api.habit.HabitService;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.zip.ZipInputStream;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.TestPropertySource;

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
            assertThat(new String(bytes, 3, bytes.length - 3, java.nio.charset.StandardCharsets.UTF_8)).contains(';');
        }
        String goals = new String(files.get("metas.csv"), 3, files.get("metas.csv").length - 3,
                java.nio.charset.StandardCharsets.UTF_8);
        assertThat(goals).contains("10.000", "20.000", "minutos");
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
