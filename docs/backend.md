# Backend

The API is one Spring Boot 4 application in Java 21. It has seven endpoints and three workflows. This guide shows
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
    utilities["utilities<br/>texts, names, dates, points"]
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
    utilities --> enums
```

**How to read it.** An arrow means "imports". Everything points down: a service never knows a controller, and an
entity never knows a service. `dto` points to `entity` because `PostingResponse`, `PostingDetails` and `MatchDetails`
build themselves from a row.

The code is cut by technical role, not by feature: the classes for ads, CVs and matches sit side by side in each package.

| Package | Classes | Role |
|---|---|---|
| `controller` | `JobPostingController`, `CvController`, `MatchController` | Turn a request into a call, and a result into a status and a body |
| `controller` | `LocalVisitorFilter`, `OnlineVisitorFilter` | Say whose request it is, before a controller sees it |
| `service` | `JobPostingService`, `PostingAnalysisService`, `CvService`, `CvAnalysisService`, `MatchService` | Run the workflows |
| `service` | `PostingGrounding`, `ProfileGrounding`, `MatchGrounding`, `YearsOfExperience` | Check what the model answered |
| `service` | `PostingExtractor`, `ProfileExtractor`, `Matcher`, their Mistral versions, `MistralClient`, `ModelPrompt` | Ask the model |
| `service` | `DailyLimit`, `NoDailyLimit`, `OnlineDailyLimit`, `DailyDeletion` | How much the model reads in a day, and how long a text stays |
| `repository` | `JobPostingRepository`, `CvRepository`, `CvProfileRepository`, `MatchReportRepository`, `ModelUsageRepository` | Read and write rows |
| `entity` | `JobPosting`, `Cv`, `CvProfileEntity`, `MatchReport` | The Java side of the tables |
| `dto` | `CreatePostingRequest`, `PostingResponse`, `PostingDetails`, `CvDetails`, `MatchDetails` | What travels between the API and its caller |
| `dto` | `Visitor` | Whose ads and CV these are |
| `dto` | `PostingReading`, `ExtractedPosting`, `CvReading`, `CvProfile`, `CvDate`, `CvAnalysisResult`, `MatchReading`, `MatchResult` | What was read in a text, and what was decided |
| `enums` | `Source`, `ExtractionStatus`, `RequirementType`, `RemotePolicy`, `MatchStatus`, `KnockoutRule` | Values that can only be one of a list |
| `utilities` | `CvTextStripper`, `ControlCharacters`, `ContentHasher`, `PostingTitleExtractor` | Prepare a text: take it out of a PDF, clean it, give it a fingerprint and a first title |
| `utilities` | `Words`, `CvText`, `JobLines`, `DeveloperJobs`, `CvTechnologies`, `TechnologyNames`, `SpokenLanguages` | Find words, jobs, technologies and languages in a text |
| `utilities` | `ExperienceMonths`, `RequiredExperience`, `LanguageLevel`, `FitScore` | Count the months, the years, the levels and the points |
| `exception` | `ApiExceptionHandler`, `ModelProcessingException`, `DailyLimitException` | Errors, and how they leave the API |

Three classes are above these packages, for the online version. `OnlineSettings` stops the application when the host didn't give everything.
`DatabaseUrl` cuts the address that hosts give, `postgresql://user:password@host/name`, into what Java wants, and never repeats it in an error:
it has a password. `LegalNotice` writes a name and an address in [the legal notice](architecture.md#the-legal-notice), and gives that page.

## How the objects find each other

**What it is.** Spring creates one object of each class marked `@RestController`, `@Service` or `@Component`, and
gives each constructor the objects it asks for. This is dependency injection.

**Why it helps here.** `PostingAnalysisService` asks for a `PostingExtractor`, not for Mistral. In the app, Spring
gives it the Mistral version. In the tests, it gives it a fake one, and not a line of the service changes.

```mermaid
classDiagram
    direction TB
    class JobPostingController {
        +create(visitor, request)
        +findAll(visitor)
        +find(visitor, id)
        +delete(visitor, id)
    }
    class JobPostingService {
        +create(visitor, request) SavedPosting
        +findAll(visitor) List~PostingResponse~
        +find(visitor, id) PostingDetails
        +delete(visitor, id)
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
`MistralProfileExtractor`, and the same `MistralClient`. The match is shorter: `MatchController`, `MatchService`,
`Matcher`, `MistralMatcher`, and that same client.

Five classes have a second constructor for tests: `CvAnalysisService`, `MatchService` and `OnlineDailyLimit` take a `Clock`, so that
"today" can be fixed; `MistralClient` and `MistralProfileExtractor` take a `RestClient`, so that no real call is made. `@Autowired`
marks the one Spring must use.

The checks and the utilities are not Spring objects: there is nothing to inject in them, and the same input always gives
the same output. Most are `final` classes with static methods. `CvText` and `CvTechnologies` are the main exceptions: one
holds the lines of a CV, the other the names found in them.

## One switch: your own computer, or online

The same application serves one person at home, or [people who don't know each other](architecture.md#online). The Spring profile `online`
chooses, and nothing else in the code asks which one it is:

| Question | Without the profile | With `online` |
|---|---|---|
| Whose request is it? | `LocalVisitorFilter`: always the same visitor, `local` | `OnlineVisitorFilter`: the one whose secret is in the cookie |
| May the model read one more text today? | `NoDailyLimit`: always | `OnlineDailyLimit`: counts in the database |
| When does a text go away? | When the person deletes it | `DailyDeletion`: a day later, too |
| Is everything set? | Default values | `OnlineSettings`: the application stops, and names what is missing |
| Who runs it? | Not said: it is your computer | `LegalNotice`: the name and the address that the host gave |

**The visitor is a parameter.** The filter puts it in the request, a controller receives it with `@RequestAttribute`, and passes it on:
`service.find(visitor, id)`. It is never kept in a static or in a thread, so a method that needs it can't be called without it.

**Where the limit is checked.** `takeOne` is called just before something new is saved or read, in `JobPostingService.create`,
`CvService.uploadCV` and `MatchService.match`. So a refusal leaves nothing half done, and what is already read stays open to a visitor who has
no reading left.

## Endpoints

| Method and path | Body | Success |
|---|---|---|
| `POST /api/postings` | JSON `{source, text, url?}` | `201` for a new ad, `200` for an ad already saved. Body: `PostingDetails` |
| `GET /api/postings` | | `200`, list of `PostingResponse`, newest first, without refused texts |
| `GET /api/postings/{id}` | | `200`. Body: `PostingDetails` |
| `DELETE /api/postings/{id}` | | `204`, even when the ad is already gone. Its match reports go with it |
| `POST /api/cv` | `multipart/form-data`, part `file` | `201`, with a `Location` header. Body: `CvDetails` |
| `GET /api/cv/current` | | `200`, the last CV uploaded. Body: `CvDetails`. `204` when there is none |
| `POST /api/postings/{id}/match` | | `201` for a new report, `200` when nothing changed since the last one. Body: `MatchDetails` |

Things to know about these answers:

- `PostingDetails` is `{id, title, company, createdAt, text, posting}`. `posting` holds the findings (`ExtractedPosting`),
  or `null` when the ad has to be pasted again to be read: the model failed, or the stored findings have an older shape.
- `CvDetails` is `{id, fileName, rawText, atsView, atsFindings, profile, outdated}`. `profile` is `null` when the model never
  could read the CV. `outdated` is `true` when it was read with an older prompt. `atsView` is always `null` and `atsFindings`
  always `[]`: the features behind them don't exist yet.
- `MatchDetails` is `{id, postingId, cvId, createdAt, match}`. `match` is the report (`MatchResult`): the `requirements`,
  each with its `status`, `weight`, `cvQuote` and `reason`, then the `knockouts` and the `fitScore`.
- A first visit has no CV yet, and nothing is wrong. So `GET /api/cv/current` answers `204`, not `404`.
- The `Location` of a CV is `/api/cv/{id}`, but there is no `GET` behind it yet.
- `source` can be `PAGE`, `PASTE`, `GREENHOUSE` or `LEVER`. The page only sends `PASTE`, and the API treats them all
  the same way.
- The list has no pages: it returns every saved ad.
- "Every saved ad" and "the last CV" are those of the visitor. Online, each answer renews the cookie, and carries `Cache-Control: no-store`,
  so that no cache on the way gives the same space to two people.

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
| PDF with more than 50,000 characters of text | `400` | PDF contains too much text |
| JSON over 1,000,000 characters | `400` | Failed to read request |
| File over 5 MB | `413` | Maximum upload size exceeded |
| An ad that isn't saved, to open or to compare | `404` | This job ad isn't saved here. Paste it again. |
| An id of another shape, such as `abc` | `400` | Failed to convert 'postingId' with value: 'abc' |
| Match of an ad that wasn't read | `409` | This job ad hasn't been read yet. Save it again, then compare it with your CV. |
| Match before any CV | `409` | Upload your CV first: the job ad is compared with it. |
| Match when the model fails | `503` | Your CV and this job ad could not be compared this time. Try again in a minute. |
| Online, a visitor without any reading left | `429` | You have used your 25 readings of the day: an ad, a CV and a report each count as one. Come back tomorrow. |
| Online, nobody has any reading left | `503` | RoleLens has read all that it can read in one day. Come back tomorrow. |
| A CV waited 30 seconds for its turn | `503` | RoleLens is reading many CVs right now. Try again in a minute. |
| Wrong method, or wrong content type | `405`, `415` | Method 'PUT' is not supported. |
| Anything unexpected | `500` | An unexpected error occurred |

The last two carry a `Retry-After` header: the seconds until midnight, UTC.

`GET /actuator/health` and `GET /actuator/info` are open too. The other Actuator pages answer `404`. Online, `GET /legal.html` gives
[the legal notice](architecture.md#the-legal-notice), without a cookie.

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
    W->>C: create(visitor, request)
    C->>S: create(visitor, request)
    S->>S: clean, measure, fingerprint
    S->>R: findByVisitorAndContentHash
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
- **Two steps are not drawn.** Before 1, a filter says who the visitor is. Between 7 and 8, `DailyLimit` takes one reading of the day: at
  home there is always one more, online it can refuse.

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
- **`findAll`** returns the saved ads without the refused texts, and **`find`** one of them, with its text and its findings.
  Neither asks the model.
- **`delete`** removes the row, and the database removes its match reports with it. An ad that is already gone isn't an
  error: that is what was asked.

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
    S->>P: read the pages and the text
    P-->>S: text
    S->>R: findByVisitorAndFileSha256
    alt new file
        S->>R: save the text, not the PDF
    else file already saved
        S->>R: replace its text, name and date
    end
    S->>A: analyze(id, text)
    alt the model answers
        A-->>S: a new profile, saved
    else the model fails
        A--xS: ModelProcessingException
    end
    S->>A: lastReadingOf(id)
    A-->>S: the last valid profile, if there is one
    S-->>C: CvDetails
```

**How to read it.** The two `alt` boxes are the two choices: is the file new, and did the model answer? In both cases
the request ends with a CV that is saved and a text that can be shown. When the model fails on a file that it read
before, the earlier profile is given back.

- **Three files at a time.** Only `extract` has the file in the memory, and three requests at most are inside it. The next ones wait, with
  their file on the disk. The memory has forgotten it before the model is asked, which takes longer than all the rest.
- **In small pieces.** `extract` doesn't call `file.getBytes()`: to read a whole file at once, Java makes a second copy outside its own
  limit, and keeps one for each thread. In a trial, these copies stopped a server of 512 MB when 40 files of 5 MB arrived at once.
- The fingerprint is made from the bytes of the file. The same CV exported twice gives two files, so two rows.
- The text is extracted each time, even from a file already saved: a later version of RoleLens can read a PDF better than
  the one that saved it.
- `CvTextStripper` gives the text in the order it is stored in the PDF. That order is kept on purpose: it is what the
  page presents as "what an ATS sees". It is PDFBox's own class with one correction. Some fonts announce letters so tall
  that two lines came out as one, with their words stuck together: "Django,Docker".
- It stops at the first letter over 50,000. A page of a CV has about 3,000, but a PDF made on purpose can hold hundreds of millions in a few
  hundred kilobytes: read to the end, it filled the memory of the application.
- `safeFileName` keeps the name only: `C:\folder\cv.pdf` becomes `cv.pdf`.
- **`current`** gives the last CV uploaded, with its last reading. It doesn't ask the model.

### `CvAnalysisService`: having it read

Asks the model for a `CvReading`, makes a `CvProfile` of it with `ProfileGrounding`, computes the months of experience
with `ExperienceMonths`, and replaces the `cv_profile` row.

- **How months are counted:** from the first month to the last, both included. Two jobs at the same time count once. A year
  without a month is read in the way that claims the least: "2019 to 2021" gives 14 months.
- **If the model fails**, the exception goes up before anything is saved, so an earlier profile stays in the database.
- **Is the last reading still good?** `lastReadingOf` leaves out a profile whose stored shape has changed since, and
  `isOutdated` compares the version of the prompt.

### `MatchService`: comparing the two

```mermaid
sequenceDiagram
    autonumber
    participant C as MatchController
    participant S as MatchService
    participant R as Repositories
    participant G as MatchGrounding
    participant M as MistralMatcher

    C->>S: match(postingId)
    S->>R: the ad, the last CV and its profile
    R-->>S: three rows
    S->>R: findByInputHash
    alt report already made
        R-->>S: the report
        S-->>C: SavedMatch, isNew = false
    else nothing found
        S->>G: toAsk and jobsToAsk(ad, CV text, profile)
        G-->>S: what the code can't settle
        opt at least one requirement
            S->>M: match(title, requirements, CV text)
            M-->>S: MatchReading
        end
        opt at least one job
            S->>M: compareJobs(title, questions, CV text)
            M-->>S: MatchReading
        end
        S->>G: ground(ad, all the answers, CV text, profile, month)
        G-->>S: MatchResult
        S->>R: save the report
        S-->>C: SavedMatch, isNew = true
    end
```

**How to read it.** `MatchGrounding` is called before the model, to choose what to ask, and after it, to decide. An `opt` box is
skipped when there is nothing to ask. The second one is about the years: which jobs of the CV are of the kind that the ad asks for.

- **What is compared:** the requirements kept from the ad, with the **text** of the CV. The profile of the CV only gives the
  jobs, for the years, and the languages with their levels.
- **When a report is reused:** `input_hash` is the fingerprint of everything the report depends on: the ad and its findings,
  the text of the CV, its jobs and its languages, the prompt, the model, the shape of the report and the month. The skills of
  the profile aren't there, because the match looks for them in the text.
- **An ad that asks for nothing** has an empty report, without a score.
- **If the model fails**, in either call, nothing is saved and the answer is `503`. Two requests at the same moment share one report, in the same
  way as for an ad.
- **If the ad is deleted in the meantime**, the database refuses the report, and the answer is `404`.

What the code settles, and what it does with the answer, has its own chapter:
[comparing an ad with a CV](reading-with-a-model.md#comparing-an-ad-with-a-cv).

## Checks on the input

Bad input is stopped as early as possible, by three layers:

| Layer | Where | Example |
|---|---|---|
| The shape of the request | Annotations on `CreatePostingRequest`; Spring's own checks | No text, unknown source, file over 5 MB, JSON that is far too long |
| The rules of the app | `JobPostingService.create`, `CvService.validateFile`, `validatePdfSignature`, `extractText` | Too short to be an ad, PDF without text |
| The answer of the model | Annotations on `PostingReading`, `CvReading` and `MatchReading`, checked by `MistralClient` | An end date before the start date |

The third layer is unusual: Bean Validation is used on data that comes from the model, not from a person. When a rule is
broken, the model gets one more try with the list of problems.

## Errors

```mermaid
flowchart LR
    rse["ResponseStatusException<br/>thrown by a service"] --> h1["handleResponseStatus<br/>same status, reason and headers"]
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
and not an error of the request. `MatchService` turns it into a `503`: without the model, a match has nothing to answer.

`DailyLimitException` is a `ResponseStatusException` that also says when to come back, in its `Retry-After` header.

For an unexpected error, the log gets the type of the exception and at most five lines of our own code. The message is
left out, because it could quote a CV or an ad.

## Data between the layers

Two kinds of objects, never mixed up:

- **Entities** are classes with a life in the database. They stay inside the services.
- **DTOs** are records: they can't change once created. They travel to the page, or come from the model.

There is no mapping library. A DTO builds itself with a static `from(entity)`, and `ObjectMapper.valueToTree` turns
findings into JSON for the database.

`PostingReading` and `ExtractedPosting` look alike, and the difference is the heart of the app: the first is what the
model said, the second is what the code kept. `CvReading` and `CvProfile` are the same pair for a CV, and `MatchReading` and
`MatchResult` for a match.

## Configuration

The settings are in [application.properties](../api/src/main/resources/application.properties). Most of them are for Spring
itself: the database, the size of an upload, Flyway, Hibernate, Actuator. The others start with `mistral.`, and one class
reads them, `MistralClient`, with `@Value` in its constructor. What changes online is in
[application-online.properties](../api/src/main/resources/application-online.properties), with the two limits of the day, which only
`OnlineDailyLimit` reads. The project has no `@Configuration` class and declares no `@Bean`: what Spring Boot sets up by itself is enough.

Each setting and its default value are in [architecture](architecture.md#configuration).

## What the backend doesn't have

- **No background work**, except the deletion online. A request waits for the model, up to 62 seconds in the worst case, and twice that for a match
  that makes two calls.
- **No security layer.** Spring Security is not in the project: nobody has an account, and online the visitor comes from a cookie.
- **No cache**, except the database: an ad already read is not read again, and a match already made is not made again.
- **No way to delete a CV**, to open an older one, or to list the reports.
- **No API description file** such as OpenAPI. The TypeScript types in [web/src/api/](../web/src/api/) are written by
  hand from the Java records.

The full list, with what each costs, is in [status](status.md).

## Where to look

| To change… | Open |
|---|---|
| A limit or a message for an ad | `service/JobPostingService.java` |
| What makes a file acceptable | `service/CvService.java` |
| What comes out of a PDF | `utilities/CvTextStripper.java` |
| What counts as a requirement | `service/PostingGrounding.java`, then its test |
| Which skills are kept, and with which line | `service/ProfileGrounding.java`, then its test |
| The technologies that the code knows | `utilities/TechnologyNames.java`, then `CvTechnologiesTest` |
| What counts as covered, or as a knock-out | `service/MatchGrounding.java`, then its test |
| Which jobs count towards the years | `service/YearsOfExperience.java`, then its test |
| The weights of the score | `utilities/FitScore.java` |
| What the model is told | [prompts/](../api/src/main/resources/prompts/), and the version in the extractor |
| The shape of an error | `exception/ApiExceptionHandler.java` |
| How much the model may read in a day | `rolelens.daily-limit.*`, in `application-online.properties` |
| How long a text stays online | `KEPT_FOR` in `service/DailyDeletion.java`, and the sentences in `web/src/components/Privacy.tsx` and `web/legal.html` |
| How long a visitor's cookie stays | `COOKIE_LIFE` in `controller/OnlineVisitorFilter.java`, and the sentence in `web/legal.html` |
| A column | A new file in [db/migration/](../api/src/main/resources/db/migration/), then the entity |
