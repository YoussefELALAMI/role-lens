package com.rolelens.api.job.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;
import tools.jackson.databind.JsonNode;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * The model's structured reading of a CV (table cv_profile), one row per CV.
 * Regenerated on every upload, so the row is replaced rather than versioned.
 */
@Entity
@Table(name = "cv_profile")
public class CvProfileEntity {

    @Id
    @Column(name = "cv_id")
    private UUID cvId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "profile", nullable = false, columnDefinition = "jsonb")
    private JsonNode profile;

    @Column(name = "experience_months")
    private Integer experienceMonths;

    @Column(name = "prompt_version", nullable = false)
    private String promptVersion;

    @Column(name = "schema_version", nullable = false)
    private String schemaVersion;

    @Column(name = "created_at", nullable = false)
    private OffsetDateTime createdAt;

    protected CvProfileEntity() {}

    public CvProfileEntity(UUID cvId) {
        this.cvId = cvId;
    }

    /** Puts a freshly generated profile in this row; created_at is when that profile was made. */
    public void replace(JsonNode profile, Integer experienceMonths, String promptVersion,
                        String schemaVersion, OffsetDateTime createdAt) {
        this.profile = profile;
        this.experienceMonths = experienceMonths;
        this.promptVersion = promptVersion;
        this.schemaVersion = schemaVersion;
        this.createdAt = createdAt;
    }

    public UUID getCvId() { return cvId; }
    public JsonNode getProfile() { return profile; }
    public Integer getExperienceMonths() { return experienceMonths; }
    public String getPromptVersion() { return promptVersion; }
    public String getSchemaVersion() { return schemaVersion; }
    public OffsetDateTime getCreatedAt() { return createdAt; }
}
