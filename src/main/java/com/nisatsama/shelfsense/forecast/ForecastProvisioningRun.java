package com.nisatsama.shelfsense.forecast;

import jakarta.persistence.*;

import java.time.LocalDateTime;

@Entity
@Table(name = "forecast_provisioning_runs")
public class ForecastProvisioningRun {

    public enum RunStatus {
        SUCCESS,
        PARTIAL,
        UNAVAILABLE,
        FAILED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 30)
    private RunStatus status;

    @Column(name = "model_version", length = 100)
    private String modelVersion;

    @Column(name = "requested_series", nullable = false)
    private int requestedSeries;

    @Column(name = "succeeded_series", nullable = false)
    private int succeededSeries;

    @Column(name = "failed_series", nullable = false)
    private int failedSeries;

    @Column(name = "error_message", length = 1000)
    private String errorMessage;

    @Column(name = "triggered_by", nullable = false, length = 100)
    private String triggeredBy;

    @Column(name = "started_at", nullable = false, updatable = false)
    private LocalDateTime startedAt;

    @Column(name = "completed_at")
    private LocalDateTime completedAt;

    @PrePersist
    protected void onCreate() {
        if (startedAt == null) {
            startedAt = LocalDateTime.now();
        }
    }

    public Long getId() { return id; }
    public RunStatus getStatus() { return status; }
    public void setStatus(RunStatus status) { this.status = status; }
    public String getModelVersion() { return modelVersion; }
    public void setModelVersion(String modelVersion) { this.modelVersion = modelVersion; }
    public int getRequestedSeries() { return requestedSeries; }
    public void setRequestedSeries(int requestedSeries) { this.requestedSeries = requestedSeries; }
    public int getSucceededSeries() { return succeededSeries; }
    public void setSucceededSeries(int succeededSeries) { this.succeededSeries = succeededSeries; }
    public int getFailedSeries() { return failedSeries; }
    public void setFailedSeries(int failedSeries) { this.failedSeries = failedSeries; }
    public String getErrorMessage() { return errorMessage; }
    public void setErrorMessage(String errorMessage) { this.errorMessage = errorMessage; }
    public String getTriggeredBy() { return triggeredBy; }
    public void setTriggeredBy(String triggeredBy) { this.triggeredBy = triggeredBy; }
    public LocalDateTime getStartedAt() { return startedAt; }
    public void setStartedAt(LocalDateTime startedAt) { this.startedAt = startedAt; }
    public LocalDateTime getCompletedAt() { return completedAt; }
    public void setCompletedAt(LocalDateTime completedAt) { this.completedAt = completedAt; }
}
