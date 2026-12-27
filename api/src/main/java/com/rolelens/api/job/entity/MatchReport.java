package com.rolelens.api.job.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * What a CV shows about the requirements of an ad (table match_report). A row never changes: another
 * CV, another prompt or another month gives another row.
 */
@Entity
@Table(name = "match_report")
public class MatchReport {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(name = "posting_id", nullable = false)
    private UUID postingId;

    @Column(name = "cv_id", nullable = false)
    private UUID cvId;

    @Column(name = "input_hash", nullable = false, unique = true, columnDefinition = "bytea")
    private byte[] inputHash;

    @Column(name = "fit_score")
    private Short fitScore;

    @Column(name = "unverified_quotes", nullable = false)
    private short unverifiedQuotes;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "result", nullable = false, columnDefinition = "jsonb")
    private JsonNode result; // a MatchResult

    @Column(name = "model", nullable = false)
    private String model;

    @Column(name = "prompt_version", nullable = false)
    private String promptVersion;

    @Column(name = "schema_version", nullable = false)
    private String schemaVersion;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected MatchReport() {}

    /** @param fitScore null when no requirement can be scored */
    public MatchReport(UUID postingId, UUID cvId, byte[] inputHash, Integer fitScore, int unverifiedQuotes,
                       JsonNode result, String model, String promptVersion, String schemaVersion,
                       OffsetDateTime createdAt) {
        this.postingId = postingId;
        this.cvId = cvId;
        this.inputHash = inputHash;
        this.fitScore = fitScore == null ? null : fitScore.shortValue();
        this.unverifiedQuotes = (short) unverifiedQuotes;
        this.result = result;
        this.model = model;
        this.promptVersion = promptVersion;
        this.schemaVersion = schemaVersion;
        this.createdAt = createdAt;
    }

    public UUID getId() { return id; }
    public UUID getPostingId() { return postingId; }
    public UUID getCvId() { return cvId; }
    public byte[] getInputHash() { return inputHash; }
    public Short getFitScore() { return fitScore; }
    public short getUnverifiedQuotes() { return unverifiedQuotes; }
    public JsonNode getResult() { return result; }
    public String getModel() { return model; }
    public String getPromptVersion() { return promptVersion; }
    public String getSchemaVersion() { return schemaVersion; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
