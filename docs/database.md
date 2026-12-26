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
```

**How to read it.** `PK` is the primary key, `UK` a value that can't be there twice, `FK` a link to another table. The line says that
a CV has zero or one profile. `job_posting` stands alone: ads and CVs are not linked yet, because nothing compares them yet.

### `job_posting`: one row per ad

- `raw_text` is the pasted text, and `extracted` what was kept from it.
- `content_hash` is the fingerprint that recognises the same ad.
- `extraction_status` says where the row is in its life (see below).
- `title`, `company`, `language` and `location` are copies of values in `extracted`. Until the ad is read, `title` is its first line.

### `cv`: one row per file

- `file_sha256` recognises the same file.
- `raw_text` is the text as PDFBox gives it. The PDF itself is not kept.
- `links`, `ats_findings` and `language` were made for features that don't exist yet.

### `cv_profile`: what was read in a CV

- `cv_id` is both the key and the link: one profile per CV. Deleting a CV deletes its profile (`ON DELETE CASCADE`).
- `profile` holds jobs, education, skills with their quotes, and languages.
- `experience_months` is computed in Java from the dates of the jobs. It is stored, and nothing reads it yet.
- The profile is in its own table because it can be made again from the text, and replaced when the prompt improves.

## The life of an ad's row

```mermaid
stateDiagram-v2
    [*] --> PENDING: ad saved
    PENDING --> DONE: read as a job ad
    PENDING --> NOT_A_JOB_AD: read as something else
    NOT_A_JOB_AD --> DONE: pasted again, now read as a job ad
    DONE --> DONE: pasted again after a prompt change
    DONE --> NOT_A_JOB_AD: the same, but read as something else
```

**How to read it.** The arrows are what happens when a text is pasted, the first time or again. When the model fails, the row doesn't
move. Only `DONE` rows have `extracted`, so the last arrow removes the findings of an ad.

## Why JSON in some columns

`extracted` and `profile` are `jsonb`: JSON documents that PostgreSQL stores in a form it can search.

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

- **JSON columns** are Jackson `JsonNode` fields with `@JdbcTypeCode(SqlTypes.JSON)`.
- **Ids are made in two ways:** the database makes the id of an ad (`GenerationType.IDENTITY`), Hibernate makes the id of a CV
  (`GenerationType.UUID`), and a profile takes the id of its CV.
- **Fingerprints are stored in two ways:** `file_sha256` holds the 32 bytes of the SHA-256. `content_hash` holds the same kind of value
  written as 64 letters and digits.
- **`cv_profile` has no `@ManyToOne`:** the entity only holds the id of the CV. The link is guaranteed by the database.

## The queries

| Method | Used for | Helped by |
|---|---|---|
| `JobPostingRepository.findByContentHash` | Is this ad already saved? | The unique index on `content_hash` |
| `JobPostingRepository.findByExtractionStatusNotOrderByCreatedAtDesc` | The list, without refused texts | `job_posting_newest` |
| `CvRepository.findByFileSha256` | Is this file already saved? | The unique index on `file_sha256` |
| `findById`, `save` | Everything else | The primary keys |

Spring Data reads the name of a method and writes the SQL: `findBy…Not…OrderByCreatedAtDesc` becomes `WHERE … <> ? ORDER BY created_at
DESC`. There is no SQL in the Java code.

An index is a sorted copy of a column that makes finding fast. `job_posting_newest` keeps the ads sorted by date. The page asks for
every ad, so on a small table PostgreSQL prefers to read it whole and sort it. `cv_newest` does the same for CVs, but no query lists
them yet.

## When a row is written

There is no `@Transactional` around the whole work, because the model can take a minute. Each `save` is a short transaction of its own:

| Request | First write | Second write, after the model |
|---|---|---|
| New ad | `job_posting`, `PENDING` | The same row, `DONE` or `NOT_A_JOB_AD` |
| Same ad, already read | None | None |
| New CV | `cv` | `cv_profile`, and `cv.ats_findings`, which stays `[]` today |
| Same CV | `cv.uploaded_at` | The same, and the old profile is replaced |

If the application stops between the two, the ad stays `PENDING` and the CV has no profile. Doing the same action again repairs it.

**Two requests at the same time.** Both can find nothing, then both insert. The unique constraint refuses the second.
`JobPostingService.insert` catches that and uses the row of the first. `CvService` doesn't: the second upload of the same new file
would get a `500`, and work on the next try. This comes from reading the code; no test covers it.

## Changing the schema

**Flyway** runs the SQL files of `db/migration` in order, once each, when the application starts. It remembers them in a table of its
own, `flyway_schema_history`.

| File | What it does |
|---|---|
| [V1__create_job_posting.sql](../api/src/main/resources/db/migration/V1__create_job_posting.sql) | Creates `job_posting` and its index |
| [V2__create_cv.sql](../api/src/main/resources/db/migration/V2__create_cv.sql) | Creates `cv` and its index |
| [V3__create_cv_profile.sql](../api/src/main/resources/db/migration/V3__create_cv_profile.sql) | Creates `cv_profile` |

**Hibernate** doesn't create anything. With `spring.jpa.hibernate.ddl-auto=validate`, it stops the application when an entity needs a
table or a column that is missing or has another type. A forgotten migration is seen at startup, not later in a request.

To change a table:

1. Add a file `V4__what_it_does.sql`. Never edit a file that has already run: Flyway keeps a checksum of each and refuses to start.
2. Change the entity.
3. Run `./mvnw verify`. The integration tests build the schema from zero with all the files.

## Personal data

The migrations mark with "PD" the columns that can hold personal data. A CV is personal by nature, and an ad can hold the name and the
address of a recruiter.

- Texts are stored as they are, without encryption.
- `cv_profile` holds no contact details: the instructions given to the model forbid them, and there is no field for them.
- Nothing is deleted automatically, and the app has no way to delete. To erase everything on your computer, delete the volume.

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
```

`docker compose down` keeps the data. `docker compose down --volumes` **deletes it for good**.

The development database runs PostgreSQL 17, and the tests use `postgres:latest`, which was version 18 in December 2026. They are not
the same version: see [status](status.md).
