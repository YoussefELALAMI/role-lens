# Database

RoleLens stores what it was given and what it read in it, in PostgreSQL 17. This guide shows the tables, how Java maps them, how
the schema changes, and what each request writes.

- Tables: [api/src/main/resources/db/migration/](../api/src/main/resources/db/migration/)
- Java side: [entity/](../api/src/main/java/com/rolelens/api/job/entity/) and
  [repository/](../api/src/main/java/com/rolelens/api/job/repository/)

## The tables

```mermaid
erDiagram
    cv ||--o| cv_profile : "is read as"
    job_posting ||--o{ match_report : "is compared in"
    cv ||--o{ match_report : "is compared in"

    job_posting {
        uuid id PK
        text source "PAGE, PASTE, GREENHOUSE or LEVER"
        text source_url "optional"
        text raw_text
        bytea content_hash UK
        text extraction_status "PENDING, DONE or NOT_A_JOB_AD"
        jsonb extracted "optional"
        text title "optional"
        text company "optional"
        text language "optional"
        text location "optional"
        text prompt_version "optional"
        text schema_version "optional"
        timestamptz created_at
    }

    cv {
        uuid id PK
        text file_name
        bytea file_sha256 UK
        smallint page_count
        text raw_text
        jsonb links "always empty today"
        jsonb ats_findings "always empty today"
        text language "never filled today"
        timestamptz uploaded_at
    }

    cv_profile {
        uuid cv_id PK, FK
        jsonb profile
        integer experience_months "optional"
        text prompt_version
        text schema_version
        timestamptz created_at
    }

    match_report {
        uuid id PK
        uuid posting_id FK
        uuid cv_id FK
        bytea input_hash UK
        smallint fit_score "optional"
        smallint unverified_quotes
        jsonb result
        text model
        text prompt_version
        text schema_version
        timestamptz created_at
    }
```

**How to read it.** `PK` is the primary key, `UK` a value that can't be there twice, `FK` a link to another table. The lines say that
a CV has zero or one profile, and that an ad and a CV can each have several reports.

### `job_posting`: one row per ad

- `raw_text` is the pasted text, and `extracted` what was kept from it.
- `content_hash` is the fingerprint that recognises the same ad.
- `extraction_status` says where the row is in its life (see below).
- `title`, `company`, `language` and `location` are copies of values in `extracted`. Until the ad is read, `title` is its first line.

### `cv`: one row per file

- `file_sha256` recognises the same file.
- `raw_text` is the text that came out of the PDF, the last time this file was uploaded. The PDF itself is not kept.
- `file_name` is shown on the page, next to the text.
- `uploaded_at` says which CV is the current one: the last uploaded, or uploaded again.
- `links`, `ats_findings` and `language` were made for features that don't exist yet.

### `cv_profile`: what was read in a CV

- `cv_id` is both the key and the link: one profile per CV. Deleting a CV deletes its profile (`ON DELETE CASCADE`).
- `profile` holds jobs, education, languages, and skills, each with the line of the CV that shows it.
- `prompt_version` tells whether an older prompt read this CV. The page then asks for the file again.
- `experience_months` is computed in Java from the dates of the jobs. It is stored, and nothing reads it yet.
- The profile is in its own table because it can be made again from the text, and replaced when the prompt improves.

### `match_report`: one row per comparison

- `result` holds the requirements with their status and the line of the CV, the knock-outs and the score.
- `fit_score` is a copy of the score, to sort reports by it later. It is empty when the ad asks for nothing that can be scored.
- `input_hash` is the fingerprint of everything that the report depends on. It finds a report that is already made.
- `unverified_quotes` counts the claims of the model whose proof wasn't in the CV. If it grows after a change, the new prompt is worse.
- A row never changes. Another CV, another prompt or another month gives another row.
- Deleting an ad or a CV deletes its reports (`ON DELETE CASCADE`).

## The life of an ad's row

```mermaid
stateDiagram-v2
    [*] --> PENDING: ad saved
    PENDING --> DONE: read as a job ad
    PENDING --> NOT_A_JOB_AD: read as something else
    NOT_A_JOB_AD --> DONE: pasted again, now read as a job ad
    DONE --> DONE: pasted again after a prompt change
    DONE --> NOT_A_JOB_AD: the same, but read as something else
    PENDING --> [*]: deleted by the person
    DONE --> [*]: deleted by the person
```

**How to read it.** The arrows between two states are what happens when a text is pasted, the first time or again. When the model fails,
the row doesn't move. Only `DONE` rows have `extracted`, so `DONE` to `NOT_A_JOB_AD` removes the findings of an ad. Deleting is final. A
refused text can't be deleted from the page, because the list of saved ads doesn't show it.

## Why JSON in some columns

`extracted`, `profile` and `result` are `jsonb`: JSON documents that PostgreSQL stores in a form it can search.

- **Why:** the findings are written and read as a whole. As tables, one ad would need rows in several places, and each new version of
  the shape would need a migration.
- **What it costs:** the database can't check what is inside. The Java records do it before saving, and `schema_version` says which
  shape a row has.
- **The rule followed here:** what is searched, sorted or shown in a list is a column; the rest stays in the document.

## From Java to the tables

An **entity** is a class whose objects are rows. A **repository** is an interface: Spring Data writes the code behind it.

| Table | Entity | Repository |
|---|---|---|
| `job_posting` | `JobPosting` | `JobPostingRepository` |
| `cv` | `Cv` | `CvRepository` |
| `cv_profile` | `CvProfileEntity` | `CvProfileRepository` |
| `match_report` | `MatchReport` | `MatchReportRepository` |

- **JSON columns** are Jackson `JsonNode` fields with `@JdbcTypeCode(SqlTypes.JSON)`.
- **Ids are made in two ways:** the database makes the id of an ad (`GenerationType.IDENTITY`), Hibernate makes the id of a CV
  and of a report (`GenerationType.UUID`), and a profile takes the id of its CV.
- **Fingerprints are stored in two ways:** `file_sha256` holds the 32 bytes of the SHA-256. `content_hash` and `input_hash` hold the same
  kind of value written as 64 letters and digits.
- **`cv_profile` and `match_report` have no `@ManyToOne`:** the entities only hold ids. The links are guaranteed by the database.

## The queries

| Method | Used for | Helped by |
|---|---|---|
| `JobPostingRepository.findByContentHash` | Is this ad already saved? | The unique index on `content_hash` |
| `JobPostingRepository.findByExtractionStatusNotOrderByCreatedAtDesc` | The list, without refused texts | `job_posting_newest` |
| `CvRepository.findByFileSha256` | Is this file already saved? | The unique index on `file_sha256` |
| `CvRepository.findFirstByOrderByUploadedAtDesc` | Which CV is the current one, for a match and when the page opens? | `cv_newest` |
| `MatchReportRepository.findByInputHash` | Is this comparison already made? | The unique index on `input_hash` |
| `JobPostingRepository.deleteById` | Deleting an ad | The primary key. PostgreSQL finds its reports with `match_report_posting_cv` |
| `JobPostingRepository.existsById` | A report was refused: is it because its ad was deleted in the meantime? | The primary key |
| `findById`, `save` | Everything else | The primary keys |

Spring Data reads the name of a method and writes the SQL: `findBy…Not…OrderByCreatedAtDesc` becomes `WHERE … <> ? ORDER BY created_at
DESC`. There is no SQL in the Java code.

An index is a sorted copy of a column that makes finding fast. `job_posting_newest` keeps the ads sorted by date. The page asks for
every ad, so on a small table PostgreSQL prefers to read it whole and sort it. `cv_newest` does the same for CVs,
where only the first one is needed. The two indexes of `match_report` are for deleting: PostgreSQL makes no index for a foreign key by
itself, so without them it would read the whole table to find the reports of an ad or of a CV. `match_report_cv` waits for the day a CV can be
deleted.

## What the database refuses by itself

The code checks everything before it saves, and the tables check again. A mistake in the code then gives an error, not a wrong row:

| Rule | Written as |
|---|---|
| The same ad, file or comparison is stored once | `UNIQUE` on `content_hash`, `file_sha256` and `input_hash` |
| `source` and `extraction_status` have one of the known values | `CHECK (… IN (…))` |
| A score is between 0 and 100, or empty | `CHECK (fit_score BETWEEN 0 AND 100)` |
| A profile has its CV, and a report has its ad and its CV | `REFERENCES … ON DELETE CASCADE` |
| What must be there is there | `NOT NULL` |

## When a row is written

There is no `@Transactional` around the whole work, because the model can take a minute, or two for a match. Each `save` is a short transaction of its own:

| Request | First write | Second write, after the model |
|---|---|---|
| New ad | `job_posting`, `PENDING` | The same row, `DONE` or `NOT_A_JOB_AD` |
| Same ad, already read | None | None |
| New CV | `cv` | `cv_profile`, and `cv.ats_findings`, which stays `[]` today |
| Same CV | `cv`: its text, name and date | The same, and the old profile is replaced |
| New comparison | None | `match_report` |
| Same comparison | None | None |
| Deleting an ad | `job_posting`, and its rows in `match_report` | None: the model isn't asked |

If the application stops between the two, the ad stays `PENDING` and the CV has no profile. Doing the same action again repairs it.

**Two requests at the same time.** Both can find nothing, then both insert. The unique constraint refuses the second.
`JobPostingService.insert` and `MatchService.save` catch that and use the row of the first. `CvService` doesn't: the second upload of the same new file
would get a `500`, and work on the next try. This comes from reading the code; no test covers it.

## Changing the schema

**Flyway** runs the SQL files of `db/migration` in order, once each, when the application starts. It remembers them in a table of its
own, `flyway_schema_history`.

| File | What it does |
|---|---|
| [V1__create_job_posting.sql](../api/src/main/resources/db/migration/V1__create_job_posting.sql) | Creates `job_posting` and its index |
| [V2__create_cv.sql](../api/src/main/resources/db/migration/V2__create_cv.sql) | Creates `cv` and its index |
| [V3__create_cv_profile.sql](../api/src/main/resources/db/migration/V3__create_cv_profile.sql) | Creates `cv_profile` |
| [V4__create_match_report.sql](../api/src/main/resources/db/migration/V4__create_match_report.sql) | Creates `match_report` and its indexes |

**Hibernate** doesn't create anything. With `spring.jpa.hibernate.ddl-auto=validate`, it stops the application when an entity needs a
table or a column that is missing or has another type. A forgotten migration is seen at startup, not later in a request.

To change a table:

1. Add a file `V5__what_it_does.sql`. Never edit a file that has already run: Flyway keeps a checksum of each and refuses to start.
2. Change the entity.
3. Run `./mvnw verify`. The integration tests build the schema from zero with all the files.

## Personal data

The migrations mark with "PD" the columns that can hold personal data. A CV is personal by nature, and an ad can hold the name and the
address of a recruiter.

- Texts are stored as they are, without encryption.
- `cv_profile` holds no contact details: the instructions given to the model forbid them, and there is no field for them.
- `match_report.result` quotes whole lines of the CV.
- Nothing is deleted automatically. The page can delete a saved ad, with its reports. It can't delete a CV, nor a text that was refused
  because it isn't an ad. To erase everything on your computer, delete the volume.

## Looking inside

With Docker Compose running, from the root of the project:

```bash
docker compose exec postgres psql -U role_lens_user -d role_lens_db
```

```sql
-- The last ads and where they are
SELECT title, company, extraction_status, prompt_version, created_at
FROM job_posting ORDER BY created_at DESC LIMIT 10;

-- What an ad requires
SELECT r ->> 'id' AS id, r ->> 'type' AS type, r ->> 'text' AS text
FROM job_posting, jsonb_array_elements(extracted -> 'mustHaves') AS r
WHERE title LIKE 'Backend%';

-- What the last report says
SELECT r ->> 'status' AS status, r ->> 'text' AS requirement, r ->> 'cvQuote' AS quote
FROM (SELECT result FROM match_report ORDER BY created_at DESC LIMIT 1) AS last,
     jsonb_array_elements(last.result -> 'requirements') AS r;
```

`docker compose down` keeps the data. `docker compose down --volumes` **deletes it for good**.

The development database runs PostgreSQL 17, and the tests use `postgres:latest`, which was version 18 in December 2026. They are not
the same version: see [status](status.md).
