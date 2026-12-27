-- What a CV shows about the requirements of an ad.
CREATE TABLE match_report (
    id                 UUID        PRIMARY KEY DEFAULT gen_random_uuid(),
    posting_id         UUID        NOT NULL REFERENCES job_posting ON DELETE CASCADE,
    cv_id              UUID        NOT NULL REFERENCES cv ON DELETE CASCADE,
    input_hash         BYTEA       NOT NULL UNIQUE, -- same ad, same CV, same rules = same report
    fit_score          SMALLINT    CHECK (fit_score BETWEEN 0 AND 100), -- NULL when nothing can be scored
    unverified_quotes  SMALLINT    NOT NULL,        -- claims of the model whose proof wasn't in the CV
    result             JSONB       NOT NULL,        -- PD: quotes the CV
    model              TEXT        NOT NULL,
    prompt_version     TEXT        NOT NULL,
    schema_version     TEXT        NOT NULL,
    created_at         TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX match_report_posting_cv ON match_report (posting_id, cv_id);
CREATE INDEX match_report_cv ON match_report (cv_id);
