package app.pequenos.passos.api.dataexport;

import app.pequenos.passos.api.account.UserAccount;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "data_export_request", schema = "app")
public class DataExportRequest {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "account_id", nullable = false)
    private UserAccount account;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 16)
    private DataExportStatus status;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "file_bytes", columnDefinition = "bytea")
    private byte[] fileBytes;

    protected DataExportRequest() { }

    public DataExportRequest(UUID id, UserAccount account, Instant createdAt, Instant expiresAt) {
        this.id = id;
        this.account = account;
        this.status = DataExportStatus.PENDING;
        this.createdAt = createdAt;
        this.expiresAt = expiresAt;
    }

    public void markReady(byte[] fileBytes) {
        this.fileBytes = fileBytes;
        this.status = DataExportStatus.READY;
    }

    public void markFailed() {
        this.fileBytes = null;
        this.status = DataExportStatus.FAILED;
    }

    public UUID getId() { return id; }
    public UserAccount getAccount() { return account; }
    public DataExportStatus getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getExpiresAt() { return expiresAt; }
    public byte[] getFileBytes() { return fileBytes; }
}
