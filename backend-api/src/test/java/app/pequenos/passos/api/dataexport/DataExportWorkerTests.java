package app.pequenos.passos.api.dataexport;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;

import java.time.Duration;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;

class DataExportWorkerTests {
    @Test
    void fullQueueLeavesRequestPendingForRecoveryWithoutFailingTheCaller() {
        DataExportGenerationService generationService = mock(DataExportGenerationService.class);
        TaskExecutor rejecting = task -> { throw new TaskRejectedException("fila cheia"); };
        DataExportWorker worker = new DataExportWorker(generationService, mock(DataExportRequestRepository.class),
                rejecting, Duration.ofMinutes(10), Duration.ofHours(1));

        assertThatCode(() -> worker.onRequested(new DataExportRequestedEvent(UUID.randomUUID(), UUID.randomUUID())))
                .doesNotThrowAnyException();
        verifyNoInteractions(generationService);
    }
}
