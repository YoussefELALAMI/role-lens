# Backend

The API is one Spring Boot 4 application in Java 21. It has three endpoints and two workflows. This guide shows
how the code is organised, what happens to a request, and what each class is responsible for. The part that talks
to the model has its own guide: [reading a text with a model](reading-with-a-model.md).

Paths below start from [api/src/main/java/com/rolelens/api/job/](../api/src/main/java/com/rolelens/api/job/).

## Packages

```mermaid
flowchart TD
    controller["controller<br/>HTTP in and out"]
    service["service<br/>workflows, checks, model"]
    repository["repository<br/>database access"]
    entity["entity<br/>one class per table"]
    dto["dto<br/>data that travels"]
    utilities["utilities<br/>small pure functions"]
    exception["exception<br/>errors"]
    enums["enums<br/>fixed lists of values"]

    controller --> service
    controller --> dto
    service --> repository
    service --> entity
    service --> dto
    service --> utilities
    service --> exception
    service --> enums
    repository --> entity
    repository --> enums
    entity --> enums
    dto --> entity
    dto --> enums
    utilities --> dto
```

**How to read it.** An arrow means "imports". Everything points down: a service never knows a controller, and an
entity never knows a service. `dto` points to `entity` because `PostingResponse` and `PostingDetails` build
themselves from a row.

The code is cut by technical role, not by feature: the classes for ads and for CVs sit side by side in each package.

| Package | Classes | Role |
|---|---|---|
| `controller` | `JobPostingController`, `CvController` | Turn a request into a call, and a result into a status and a body |
| `service` | `JobPostingService`, `PostingAnalysisService`, `CvService`, `CvAnalysisService` | Run the workflows |
| `service` | `PostingGrounding`, `ProfileGrounding` | Check what the model answered |
| `service` | `PostingExtractor`, `ProfileExtractor`, their Mistral versions, `MistralClient`, `ModelPrompt` | Ask the model |
| `repository` | `JobPostingRepository`, `CvRepository`, `CvProfileRepository` | Read and write rows |
| `entity` | `JobPosting`, `Cv`, `CvProfileEntity` | The Java side of the three tables |
| `dto` | `CreatePostingRequest`, `PostingResponse`, `PostingDetails`, `CvUploadResponse` | What the page sends and gets |
| `dto` | `PostingReading`, `ExtractedPosting`, `CvProfile`, `CvDate`, `CvAnalysisResult` | What was read in a text |
| `enums` | `Source`, `ExtractionStatus`, `RequirementType`, `RemotePolicy` | Values that can only be one of a list |
| `utilities` | `ContentHasher`, `ControlCharacters`, `ExperienceMonths`, `PostingTitleExtractor` | Functions that need no other object |
| `exception` | `ApiExceptionHandler`, `ModelProcessingException` | Errors, and how they leave the API |

## How the objects find each other

**What it is.** Spring creates one object of each class marked `@RestController`, `@Service` or `@Component`, and
gives each constructor the objects it asks for. This is dependency injection.

**Why it helps here.** `PostingAnalysisService` asks for a `PostingExtractor`, not for Mistral. In the app, Spring
gives it the Mistral version. In the tests, it gives it a fake one, and not a line of the service changes.

```mermaid
classDiagram
    direction TB
    class JobPostingController {
        +create(request)
        +findAll()
    }
    class JobPostingService {
        +create(request) SavedPosting
        +findAll() List~PostingResponse~
    }
    class PostingAnalysisService {
        needsReading(posting) boolean
        analyze(posting) JobPosting
    }
    class PostingExtractor {
        <<interface>>
        +promptVersion() String
        +extract(adText) PostingReading
    }
    class MistralPostingExtractor
    class FakePostingExtractor {
        tests only
    }
    class MistralClient {
        read(prompt, text, answerType)
    }

    JobPostingController --> JobPostingService
    JobPostingService --> PostingAnalysisService
    JobPostingService --> JobPostingRepository
    PostingAnalysisService --> PostingExtractor
    PostingAnalysisService --> JobPostingRepository
    PostingExtractor <|.. MistralPostingExtractor
    PostingExtractor <|.. FakePostingExtractor
    MistralPostingExtractor --> MistralClient
```

**How to read it.** A plain arrow means "holds and calls". A dashed arrow with a triangle means "implements". The CV
side has the same shape: `CvController`, `CvService`, `CvAnalysisService`, `ProfileExtractor`,
`MistralProfileExtractor`, and the same `MistralClient`.

Three classes have a second constructor for tests: `CvAnalysisService` takes a `Clock`, so that "today" can be fixed;
`MistralClient` and `MistralProfileExtractor` take a `RestClient`, so that no real call is made. `@Autowired` marks the
one Spring must use.

The checks and the utilities are not Spring objects. They are `final` classes with static methods: same input, same
output, nothing to inject.

## Endpoints

| Method and path | Body | Success |
|---|---|---|
| `POST /api/postings` | JSON `{source, text, url?}` | `201` for a new ad, `200` for an ad already saved. Body: `PostingDetails` |
| `GET /api/postings` | | `200`, list of `PostingResponse`, newest first, without refused texts |
| `POST /api/cv` | `multipart/form-data`, part `file` | `201`, with a `Location` header. Body: `CvUploadResponse` |

Things to know about these answers:

- `PostingDetails` is `{id, title, company, createdAt, posting}`. `posting` holds the findings (`ExtractedPosting`), or
  `null` when the model could not read the ad.
- `CvUploadResponse` is `{id, rawText, atsView, atsFindings, profile}`. `profile` is `null` when the model could not
  read the CV. `atsView` is always `null` and `atsFindings` always `[]`: the features behind them don't exist yet.
- The `Location` of a CV is `/api/cv/{id}`, but there is no `GET` behind it yet.
- `source` can be `PAGE`, `PASTE`, `GREENHOUSE` or `LEVER`. The page only sends `PASTE`, and the API treats them all
  the same way.
- The list has no pages: it returns every saved ad.

Every error has the same body, `{"message": "..."}`. These are answers of the running API:

| Request | Status | Message |
|---|---|---|
| Ad under 300 characters | `422` | This text is too short to be a job ad. Paste the whole ad, from the job title to the profile they are looking for. |
| Ad over 30,000 characters | `413` | This text is too long: 30,000 characters at most. Paste the job ad only, without the rest of the page. |
| A text that isn't one job ad | `422` | This text doesn't look like a job ad. Paste one whole ad, from the job title to the profile they are looking for. |
| Blank text | `400` | Paste the text of the job ad. |
| No `source` | `400` | Source cannot be null |
| Unknown `source`, or broken JSON | `400` | Failed to read request |
| CV without a file, or empty | `400` | Required part 'file' is not present. / A PDF file is required |
| File not declared as a PDF | `400` | Only PDF files are accepted |
| File that is not really a PDF | `400` | Invalid PDF file / Could not parse PDF |
| PDF with a password | `400` | Password-protected PDFs are not supported |
| PDF with no text, such as a scan | `400` | PDF contains no extractable text |
| PDF with more than 100 pages | `400` | PDF must contain between 1 and 100 pages |
| File over 5 MB | `413` | Maximum upload size exceeded |
| Wrong method, or wrong content type | `405`, `415` | Method 'PUT' is not supported. |
| Anything unexpected | `500` | An unexpected error occurred |

`GET /actuator/health` and `GET /actuator/info` are open too. The other Actuator pages answer `404`.

## The life of a request

What happens between the click on "Read this ad" and the answer, for an ad that is new:

```mermaid
sequenceDiagram
    autonumber
    participant B as Browser
    participant W as Spring MVC
    participant C as JobPostingController
    participant S as JobPostingService
    participant A as PostingAnalysisService
    participant M as MistralClient
    participant G as PostingGrounding
    participant R as JobPostingRepository

    B->>W: POST /api/postings
    W->>W: JSON to CreatePostingRequest, then @Valid
    W->>C: create(request)
    C->>S: create(request)
    S->>S: clean, measure, fingerprint
    S->>R: findByContentHash
    R-->>S: nothing
    S->>R: save, status PENDING
    S->>A: needsReading, then analyze
    A->>M: extract, through PostingExtractor
    M-->>A: PostingReading
    A->>G: ground(reading, ad text)
    G-->>A: ExtractedPosting
    A->>R: save, status DONE
    S-->>C: SavedPosting, isNew = true
    C-->>W: 201 and PostingDetails
    W-->>B: JSON
```

**How to read it**, step by step:

- **1 to 3.** Spring MVC turns JSON into a `CreatePostingRequest` record. `@Valid` checks its rules (`@NotNull`,
  `@NotBlank`). If one fails, the controller is never called.
- **4.** The controller only chooses the status. It holds no rule about ads.
- **5.** `ControlCharacters.remove` drops characters that PostgreSQL refuses, such as `NUL`. The length is checked after
  that. `ContentHasher.sha256` gives the fingerprint; spaces, line breaks and capitals don't change it.
- **6 to 8.** The ad is saved **before** the model is asked, so that a failure of the model can't lose it.
- **9 to 13.** The model reads, then `PostingGrounding` decides. Only the result of the check is given to the row.
- **14.** `save` returns the row that `create` turns into the answer.

**The database is free while the model reads.** `create` has no `@Transactional`, on purpose: an answer can take a
minute, and a database connection must not be held for that long. Each `save` is its own short transaction, and
`spring.jpa.open-in-view=false` stops Spring from holding a connection for the whole request.

## The services

### `JobPostingService`: saving an ad

- **Responsible for:** the limits, "is it the same ad?", saving, and choosing the answer.
- **How it decides:**

| The ad | The model | Status of the row | Answer |
|---|---|---|---|
| New | Reads it | `DONE` | `201` with findings |
| New | Fails | `PENDING` | `201`, `posting` is `null` |
| New | Says it isn't an ad | `NOT_A_JOB_AD` | `422` |
| Saved, read with the current prompt | Not asked | `DONE` | `200` with the same findings |
| Saved, never read | Reads it now | `DONE` | `200` with findings |
| Saved, read with an older prompt | Fails | `DONE` | `200` with the earlier findings |
| Refused before | Asked again: it can be wrong | Follows the new answer | `200` or `422` |

- **Two requests with the same new ad** can both find nothing, then both insert. The unique constraint on
  `content_hash` stops the second one, and `insert` then uses the row of the first.
- **`findAll`** returns the saved ads without the refused texts.

### `PostingAnalysisService`: having it read

- **`needsReading`** compares three things with the row: its status, the version of the prompt, and the version of the
  stored shape (`ExtractedPosting.SCHEMA_VERSION`). A better prompt is a new version, so old ads are read again the next
  time someone pastes them.
- **`analyze`** asks the extractor, passes the answer to the check, and copies the result into the row. When the model
  gives a title, it replaces the provisional one, which is the first line of the text (`PostingTitleExtractor`).

### `CvService`: receiving a CV

```mermaid
sequenceDiagram
    autonumber
    participant C as CvController
    participant S as CvService
    participant P as PDFBox
    participant R as CvRepository
    participant A as CvAnalysisService

    C->>S: uploadCV(file)
    S->>S: type, size and first bytes
    S->>R: findByFileSha256
    alt new file
        S->>P: read the pages and the text
        P-->>S: text
        S->>R: save the text, not the PDF
    else file already saved
        S->>R: save, with a new uploaded_at
    end
    S->>A: analyze(id, text)
    alt the model answers
        A-->>S: profile
    else the model fails
        A--xS: ModelProcessingException
        S->>S: profile = null
    end
    S-->>C: CvUploadResponse
```

**How to read it.** The two `alt` boxes are the two choices: is the file new, and did the model answer? In both cases
the request ends with a CV that is saved and a text that can be shown.

- The fingerprint is made from the bytes of the file. The same CV exported twice gives two files, so two rows.
- `PDFTextStripper` gives the text in the order it is stored in the PDF. That order is kept on purpose: it is what the
  page presents as "what an ATS sees".
- `safeFileName` keeps the name only: `C:\folder\cv.pdf` becomes `cv.pdf`.

### `CvAnalysisService`: having it read

Asks the model for a `CvProfile`, keeps the skills that `ProfileGrounding` accepts, computes the months of experience
with `ExperienceMonths`, and replaces the `cv_profile` row.

- **How months are counted:** from the first month to the last, both included. Two jobs at the same time count once. A year
  without a month is read in the way that claims the least: "2019 to 2021" gives 14 months.
- **If the model fails**, the exception goes up before anything is saved, so an earlier profile stays in the database. The
  answer to the page has `profile: null` all the same.

## Checks on the input

Bad input is stopped as early as possible, by three layers:

| Layer | Where | Example |
|---|---|---|
| The shape of the request | Annotations on `CreatePostingRequest`; Spring's own checks | No text, unknown source, file over 5 MB |
| The rules of the app | `JobPostingService.create`, `CvService.validateFile`, `validatePdfSignature`, `extractText` | Too short to be an ad, PDF without text |
| The answer of the model | Annotations on `PostingReading` and `CvProfile`, checked by `MistralClient` | An end date before the start date |

The third layer is unusual: Bean Validation is used on data that comes from the model, not from a person. When a rule is
broken, the model gets one more try with the list of problems.

## Errors

```mermaid
flowchart LR
    rse["ResponseStatusException<br/>thrown by a service"] --> h1["handleResponseStatus<br/>same status, same reason"]
    spring["Spring's own errors<br/>bad JSON, wrong method, too big"] --> h2["createResponseEntity<br/>same status, our shape"]
    fields["@Valid failed"] --> h3["handleMethodArgumentNotValid<br/>400, the messages of the fields"]
    other["Any other exception"] --> h4["handleUnexpected<br/>500, one fixed sentence"]
    h1 --> body["{message}"]
    h2 --> body
    h3 --> body
    h4 --> body
```

**How to read it.** On the left, what can go wrong; on the right, the method of
[ApiExceptionHandler](../api/src/main/java/com/rolelens/api/job/exception/ApiExceptionHandler.java) that handles it.
`@RestControllerAdvice` makes this class listen to every controller, so no controller has a `try`.

`ModelProcessingException` never gets there. The services catch it, because a model that fails is a normal situation
and not an error of the request.

For an unexpected error, the log gets the type of the exception and at most five lines of our own code. The message is
left out, because it could quote a CV or an ad.

## Data between the layers

Two kinds of objects, never mixed up:

- **Entities** are classes with a life in the database. They stay inside the services.
- **DTOs** are records: they can't change once created. They travel to the page, or come from the model.

There is no mapping library. A DTO builds itself with a static `from(entity)`, and `ObjectMapper.valueToTree` turns
findings into JSON for the database.

`PostingReading` and `ExtractedPosting` look alike, and the difference is the heart of the app: the first is what the
model said, the second is what the code kept.

## What the backend doesn't have

- **No background work.** A request waits for the model, up to 62 seconds in the worst case.
- **No security layer.** Spring Security is not in the project.
- **No cache**, except the database: an ad already read is not read again.
- **No endpoint** to open or delete one ad or one CV.
- **No API description file** such as OpenAPI. The TypeScript types in [web/src/api/](../web/src/api/) are written by
  hand from the Java records.

The full list, with what each costs, is in [status](status.md).

## Where to look

| To change… | Open |
|---|---|
| A limit or a message for an ad | `service/JobPostingService.java` |
| What makes a file acceptable | `service/CvService.java` |
| What counts as a requirement | `service/PostingGrounding.java`, then its test |
| What the model is told | [prompts/](../api/src/main/resources/prompts/), and the version in the extractor |
| The shape of an error | `exception/ApiExceptionHandler.java` |
| A column | A new file in [db/migration/](../api/src/main/resources/db/migration/), then the entity |
