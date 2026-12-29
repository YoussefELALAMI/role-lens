# Architecture

This page gives the whole picture: the parts, who calls whom, where the data goes, and how it is configured
and protected. The other guides go inside each part:
[backend](backend.md), [reading a text with a model](reading-with-a-model.md), [frontend](frontend.md),
[database](database.md), [testing](testing.md).

To see one example cross every part, start with the [walkthrough](walkthrough.md).

## The system

```mermaid
flowchart TB
    page["The page<br/>React, in the browser"]
    web["The web server<br/>nginx, or Vite in development"]
    subgraph api["The API, one Spring Boot process"]
        controllers["Controllers<br/>HTTP in and out"]
        services["Services<br/>workflows and checks"]
        client["MistralClient<br/>calls the model"]
        repositories["Repositories<br/>read and write rows"]
    end
    db[("PostgreSQL")]
    mistral["Mistral API<br/>the language model"]

    page -->|"loads the page, calls /api"| web
    web -->|"passes /api on"| controllers
    controllers --> services
    services --> client
    services --> repositories
    client -->|"HTTPS, JSON"| mistral
    repositories -->|"SQL"| db
```

**How to read it.** An arrow goes from the part that calls to the part that answers. Three things matter:

- The page sends everything to one address. It never talks to the API, the database or Mistral directly.
- Only the API holds the Mistral key and the database password.
- There is no arrow between Mistral and the database. What the model answers goes back to the services, which
  check it before anything is stored.

## The parts

### The page

- **What it is:** a single page in React and TypeScript, with two sides: the job ad or its match report, and the CV.
- **Why it exists:** a list of requirements is hard to trust alone. The page keeps the original text on screen
  and marks the words in it, so you can see where each finding comes from.
- **Responsible for:** taking the input, calling the API, finding the place of each finding in the text, showing the
  report, and explaining errors.
- **How it works:** one component, `App`, holds the state and makes the calls, with the help of two hooks: `useCv` looks
  after the CV, `useMatch` after the report. The other components show what they are given.
- **Talks to:** the API, through `/api`.
- **Where:** [web/src/](../web/src/), starting at [main.tsx](../web/src/main.tsx). Guide: [frontend](frontend.md).

### The web server

- **What it is:** nginx in Docker, or the Vite dev server while you develop. [Online](#online) there is none: the API
  serves the page by itself.
- **Why it exists:** it serves the files of the page and passes `/api` calls on. The browser sees one address, so
  the API needs no CORS rules (the permissions a browser asks for when a page calls another address).
- **How it works:** two rules. `/api/` goes to the API. Everything else is a file, or `index.html` when there is
  no such file. nginx also refuses bodies over 6 MB and waits at most 130 seconds for an answer.
- **Talks to:** the API.
- **Where:** [web/nginx.conf](../web/nginx.conf), and `server.proxy` in [web/vite.config.ts](../web/vite.config.ts).

### The API

- **What it is:** one Spring Boot application, in one process. Almost all its code is under `com.rolelens.api.job`.
- **Why it exists:** the rules that decide what is kept must be in one place that can be tested, and the Mistral
  key must never reach a browser.
- **Responsible for:** refusing bad input, extracting the text of a PDF, asking the model, checking its answer,
  and storing the result.
- **How it works:** a controller receives the request, a service runs the steps, repositories read and write rows.
  Every request is handled from start to end while the browser waits. Only one thing runs by itself, and only
  [online](#online): the deletion after a day.
- **Talks to:** PostgreSQL and Mistral.
- **Where:** [api/src/main/java/com/rolelens/api/](../api/src/main/java/com/rolelens/api/). Guide: [backend](backend.md).

### The database

- **What it is:** PostgreSQL, with five tables: `job_posting`, `cv`, `cv_profile`, `match_report`, and `model_usage`, which
  counts the readings of the day online.
- **Why it exists:** the same ad must not be read twice, a match needs an ad and a CV that are already read, and the page
  finds them again at the next visit.
- **How it works:** Flyway creates the tables from SQL files. Hibernate only checks that they match the Java classes.
  Findings are stored as JSON, in `jsonb` columns.
- **Talks to:** nobody. The API calls it.
- **Where:** [api/src/main/resources/db/migration/](../api/src/main/resources/db/migration/). Guide: [database](database.md).

### The language model

- **What it is:** `mistral-small-2603`, hosted by Mistral and called over HTTPS.
- **Why it exists:** ads and CVs have no fixed form. No list of rules can find "at least three years in backend
  development" in every way people write it.
- **Responsible for:** reading only. It labels and quotes. It never decides what is kept.
- **How it works:** the API sends the instructions, the text and the exact JSON shape it wants back.
- **Where:** [MistralClient.java](../api/src/main/java/com/rolelens/api/job/service/MistralClient.java) and
  [prompts/](../api/src/main/resources/prompts/). Guide: [reading a text with a model](reading-with-a-model.md).

## The three workflows

"The same ad", "the last CV" and "saved" always mean those of the same visitor. On your own computer there is only one.
[Online](#online), one more check comes before anything new is saved or read: once the readings of the day are used, the
answer is `429` or `503`.

### Reading a job ad

```mermaid
flowchart TD
    size{{"Text pasted:<br/>300 to 30,000 characters?"}}
    size -->|no| refused["422 or 413<br/>nothing saved"]
    size -->|yes| known{{"Same ad<br/>already saved?"}}
    known -->|no| insert["Save a row<br/>status PENDING"]
    known -->|yes| fresh{{"Already read with<br/>the current prompt?"}}
    fresh -->|yes| fromRow["200, from the row<br/>no call to the model"]
    fresh -->|no| read["The model reads it"]
    insert --> read
    read --> valid{{"Valid answer?"}}
    valid -->|no| unread["The row doesn't change<br/>no findings, or the earlier ones"]
    valid -->|yes| isAd{{"Is it one<br/>job ad?"}}
    isAd -->|no| notAd["422<br/>status NOT_A_JOB_AD"]
    isAd -->|yes| done["PostingGrounding keeps<br/>what the ad really says<br/>201 or 200, status DONE"]
```

**How to read it.** The boxes with a question mark are choices made by the code. The model is called at one place
only, and what it says an ad asks for is checked in Java before it is saved.

### Reading a CV

```mermaid
flowchart TD
    pdf{{"File uploaded:<br/>a PDF of 5 MB at most?"}}
    pdf -->|no| refused["400 or 413<br/>nothing saved"]
    pdf -->|yes| extract{{"1 to 100 pages, with<br/>some text, but not too much?"}}
    extract -->|no| refused
    extract -->|yes| known{{"Same file<br/>already saved?"}}
    known -->|no| save["New row with the text<br/>the PDF is not kept"]
    known -->|yes| again["Same row, with the new<br/>text, name and date"]
    save --> read["The model names the skills"]
    again --> read
    read --> valid{{"Valid answer?"}}
    valid -->|no| textOnly["201 with the text, and the<br/>last valid profile of this file, if any"]
    valid -->|yes| ground["ProfileGrounding drops the skills that the CV<br/>doesn't have and adds the ones that were missed,<br/>ExperienceMonths adds up the months"]
    ground --> done["201 with the profile<br/>cv_profile row replaced"]
```

**What differs from an ad.** A saved ad is read again only when its last reading failed, was refused, or used an
older prompt. A CV is read again at every upload, even when the file is the same.

When the page opens, it asks for the last CV with `GET /api/cv/current`. This gives the saved text and the saved profile: the
model isn't asked.

### Comparing an ad with the CV

```mermaid
flowchart TD
    ad{{"Is the ad saved<br/>and read?"}}
    ad -->|no| refused["404 or 409"]
    ad -->|yes| cv{{"Is there a CV?"}}
    cv -->|no| refused
    cv -->|yes| known{{"Compared before, and<br/>nothing changed since?"}}
    known -->|yes| fromRow["200, the saved report<br/>no call to the model"]
    known -->|no| read["The code compares what it can,<br/>the model answers the rest,<br/>in two calls at most"]
    read --> valid{{"Valid answer?"}}
    valid -->|no| failed["503<br/>nothing saved"]
    valid -->|yes| ground["MatchGrounding checks the proofs,<br/>counts the years, FitScore gives the score"]
    ground --> done["201 with the report<br/>new match_report row"]
```

**How to read it.** The CV is the last one uploaded. "Nothing changed" means the same ad, CV, prompt, model, rules and month:
the month counts because a job that goes on gets longer. The page asks for this workflow by itself, as soon as there are an ad
and a CV. What the model and the code each do is in
[reading a text with a model](reading-with-a-model.md#comparing-an-ad-with-a-cv).

## Where the data goes

| Data | In the browser | In the database | Sent to Mistral | In the API logs |
|---|---|---|---|---|
| Text of a job ad | Until the page is closed | `job_posting.raw_text` | Yes | Never |
| PDF of a CV | Sent once | Not kept: only its name and a SHA-256 fingerprint | Never | Never |
| Text of a CV | Until the page is closed | `cv.raw_text` | Yes, contact details included | Never |
| What was read in them | Until the page is closed | `job_posting.extracted`, `cv_profile.profile` | It comes from there | Counts only |
| Match report | Until the page is closed | `match_report.result`, with lines of the CV | It comes from there | Counts only |
| Mistral key | Never | Never | In the request header | Never |
| Secret of a visitor, only [online](#online) | In a cookie that scripts can't read | Its fingerprint only | Never | Never |

**How long it stays.** On your own computer, until you delete it. Online, RoleLens deletes an ad or a CV a day after it
was given, with everything made from it. The backup of the database, made each day and kept for a day, forgets it about a day
later. Mistral keeps what it receives for up to 30 days, says
[its privacy policy](https://legal.mistral.ai/terms/privacy-policy). The page tells its visitors all three.

The page loads nothing from another site. Its two typefaces are files of the repository, in
[web/src/fonts/](../web/src/fonts/): loaded from Google Fonts, they would give Google the address of each visitor.

## Ways to run it

```mermaid
flowchart LR
    browser["Browser"]
    subgraph compose["docker compose up --build"]
        web["web<br/>3000 to 80"]
        api["api<br/>8081 to 8081"]
        postgres[("postgres<br/>5433 to 5432<br/>and a volume")]
    end
    mistral["Mistral API"]

    browser --> web
    web -->|"api:8081"| api
    api -->|"postgres:5432"| postgres
    api --> mistral
```

**How to read it.** Each box gives the port on your computer, then the port inside the container. Containers
call each other by name (`api`, `postgres`) and use the inside port. The volume, named `postgres_data`, keeps the
data when the containers are removed. `api` starts once `postgres` says it is healthy.

| Way | Page | API | Database | Model |
|---|---|---|---|---|
| `docker compose up --build` | nginx, port 3000 | Container, port 8081 | Container, port 5433 | Real, if a key is set |
| Development | Vite | `./mvnw spring-boot:run`, port 8081 | The same container | Real, if a key is set |
| Throwaway database | Vite | `./mvnw spring-boot:test-run`, port 8081 | A temporary container, deleted at the end | Real, if a key is set |
| [The online version](#online), tried at home | The API itself, port 8090 | Container, port 8090 | A container of its own, in memory only | Real: without a key it doesn't start |
| Tests, and CI | jsdom, no browser | Inside the test process | Temporary containers | Fake |

Nothing is online yet. The host is chosen, Fly.io, and the steps are in [going online](going-online.md). CI runs the tests and
builds the page; its last job puts `main` online, once somebody turns it on ([ci.yml](../.github/workflows/ci.yml)).

## Configuration

Settings live in [application.properties](../api/src/main/resources/application.properties). Spring lets an
environment variable replace any of them: `mistral.base-url` becomes `MISTRAL_BASE_URL`.

| Setting | Default | What it does |
|---|---|---|
| `MISTRAL_API_KEY` | empty | The key. Without it, texts are saved but not read |
| `mistral.model` | `mistral-small-2603` | The model to ask |
| `mistral.timeout` | `30s` | How long to wait for one answer |
| `mistral.retry-backoff` | `1s` (in `MistralClient`) | The pause before a second try |
| `mistral.base-url` | `https://api.mistral.ai` (in `MistralClient`) | Where the model is |
| `server.port` | `8081` | Change the proxy target in `web/vite.config.ts` too |
| `spring.datasource.*` | `localhost:5433`, development login | Compose replaces them with `SPRING_DATASOURCE_*`. Online, `DATABASE_URL` does |
| `spring.servlet.multipart.*` | 5 MB per file, 6 MB per request | The size limits of an upload |
| `spring.jackson.factory.constraints.read.max-document-length` | 1,000,000 characters | The size limit of a JSON body |

Docker Compose reads `MISTRAL_API_KEY` from your terminal or from a `.env` file at the root. When you start the API
yourself, `.env` is not read: set the variable in that terminal. What a host must give is in [Online](#what-a-host-must-give).

**Limits that must change together.** The same number is written in several places, because each layer checks it
by itself:

| Limit | API | Page | Web server |
|---|---|---|---|
| 5 MB for a CV | `spring.servlet.multipart.max-file-size`, `CvService.MAX_FILE_SIZE` | `MAX_CV_SIZE_BYTES` in `cvService.ts` | `client_max_body_size 6m` |
| 30,000 characters for an ad | `JobPostingService.MAX_TEXT_LENGTH` | `MAX_AD_LENGTH` in `postings.ts` | |
| 50,000 characters for the text of a CV | `CvService.MAX_TEXT_LENGTH` | Only in its sentence, in `messages.ts` | |
| Time to answer | Two tries of `mistral.timeout`, each followed by a pause: 62 s for one call. A match can make two: 124 s | none | `proxy_read_timeout 130s` |

## Security

What protects the app today:

- **The key stays on the server.** It comes from the environment, git ignores `.env`, and the page never sees it.
- **A pasted text is data.** It is sent between tags, the same tags inside it are blanked, and the instructions say
  to ignore orders found in it. If the model were fooled anyway, a word it invented would still be dropped by the
  check that follows.
- **Texts are shown as text.** React escapes them, and a test covers a text that looks like HTML.
- **Errors and logs give nothing away.** An unexpected error answers one fixed sentence. Logs hold counts, durations
  and error types, never a text or an answer.
- **Files are checked:** declared type, first bytes, size, number of pages. Folders are cut from the file name. The reading
  stops at the first letter over 50,000: a small PDF can hold hundreds of millions of them, to fill the memory.
- **SQL is never built from text.** Every query passes its values as parameters.
- **The API container doesn't run as the administrator** (`USER appuser` in its Dockerfile), and Actuator only opens
  `health` and `info`.

What the version of `docker-compose.yml` doesn't have:

- **No sign-in.** Everyone who can reach the app shares the same data: the saved ads, and the last CV uploaded.
- **No limit on the calls.** Everyone who can reach the app can spend the Mistral quota.
- **No way to delete a CV** from the page. A saved ad can be deleted, and its match reports go with it.
- **No HTTPS** in the nginx configuration, and texts are not encrypted in the database.
- The database password in the repository is for development, and Compose opens port 5433 on your computer.

So keep that version on your own computer. The one for other people is described next.

## Online

The same code can serve people who don't know each other. One switch changes it: the Spring profile `online`. The
[Dockerfile](../Dockerfile) of the root puts the page and the API in one image, with the switch inside, so that a host
can't forget it.

| | On your own computer | Online |
|---|---|---|
| Who sees what | One space, for everybody who can reach the app | One space for each browser |
| How long it stays | Until you delete it | One day |
| What the model reads | As much as you ask for | 25 texts a day for each visitor, 100 for everybody together |
| A setting is missing | Default values, and nothing is read without a key | The application doesn't start, and says which one |
| Who runs it | Not said: it is your computer | On every screen, a link to [the legal notice](#the-legal-notice) |
| Classes | `LocalVisitorFilter`, `NoDailyLimit` | `OnlineVisitorFilter`, `OnlineDailyLimit`, `DailyDeletion`, `OnlineSettings`, `DatabaseUrl`, `LegalNotice` |

```mermaid
flowchart LR
    browser["Browser<br/>its cookie holds a secret"]
    host["The host<br/>HTTPS"]
    subgraph image["One container"]
        filter["OnlineVisitorFilter<br/>whose request is it?"]
        app["The page and the API"]
        limit["OnlineDailyLimit<br/>one more reading today?"]
        deletion["DailyDeletion<br/>every 10 minutes"]
    end
    db[("PostgreSQL")]
    mistral["Mistral API"]

    browser --> host --> filter --> app --> limit --> mistral
    app --> db
    limit -->|"counts"| db
    deletion --> db
```

**How to read it.** From left to right, a request that needs the model. Opening what is already read stops at the database,
and counts for nothing.

- **A space without an account.** The page arrives with a cookie that holds a random secret of 256 bits. The database only
  knows its fingerprint, so a stolen copy of the database opens nobody's space. Another browser, or the same one without
  its cookie, gets an empty space. The id of somebody else's ad answers `404`, as if it didn't exist.
- **One day.** An ad goes a day after it was saved, a CV a day after it was last uploaded, with the reports made from them.
  `DailyDeletion` looks every ten minutes, and as soon as the application starts.
- **Two limits a day.** An ad, a CV and a report each count as one reading, even when the model fails. The limit of a
  visitor shares fairly, the one of everybody bounds the bill. The day ends at midnight, UTC.

### The legal notice

One page says [who runs RoleLens and who hosts it](https://www.cnil.fr/fr/cnil-direct/question/les-mentions-legales-sur-un-site-web-est-ce-obligatoire),
as French law asks. It also says [what happens to the texts](https://cnil.fr/fr/node/489), as the GDPR asks: who can read them, how
long each one keeps them, and what a visitor can ask for.

It is plain HTML, [web/legal.html](../web/legal.html), with blanks for a name and an address. `LegalNotice` fills them once,
when the application starts, so the public code names nobody. The page needs no script and no database, and gives no
cookie: it opens even when the rest fails.

Its sentences are promises, and some of them don't depend on the code. No test can tell when those stop being true:

| What it says | What makes it true |
|---|---|
| RoleLens deletes the texts after a day, and the count of the readings the next day | `DailyDeletion` |
| The cookie goes two days after the last visit | `COOKIE_LIFE`, in `OnlineVisitorFilter` |
| Nothing follows the visitor | The page loads nothing from another site |
| The backup forgets a text a day after RoleLens | The plan of the database at Fly.io, `dev-256` |
| Fly.io hosts the texts in the European Union | The region `fra`, for the machine and for the database. No volume, and no text in the logs: [the copies of a volume and the logs are kept in the United States](https://fly.io/legal/security-questionnaire/) |
| Mistral keeps the texts for up to 30 days, and its model doesn't learn from them | Its terms, and a setting of the account there |
| Whoever runs RoleLens opens the database only to repair it, or to answer a visitor | That person |

When one of these changes, the notice must follow, and so must the date at its end.

### What a host must give

The host is Fly.io, set in [fly.toml](../fly.toml). [Going online](going-online.md) has the steps and the price. Another host would have to give the same:

| Variable | What it is |
|---|---|
| `DATABASE_URL` | The database and its login in one line, `postgresql://user:password@host/name`, as hosts write it. `DatabaseUrl` cuts it for Java |
| `MISTRAL_API_KEY` | The key of the model |
| `NOTICE_NAME`, `NOTICE_EMAIL` | Who runs RoleLens, and where to write to them. The legal notice shows both |
| `PORT` | Only if the host chooses the port. 8080 otherwise |
| `ROLELENS_DAILY_LIMIT_VISITOR`, `ROLELENS_DAILY_LIMIT_EVERYONE` | Only for other limits than 25 and 100 |

It must also give:

- **HTTPS.** Browsers refuse the cookie without it.
- **A machine that never sleeps.** The application deletes the texts itself. If the host stops it when nobody comes, they stay past the day that
  the page promises.
- **512 MB of memory.** The application takes about 200 MB once started, and about 300 MB while 80 PDFs of 5 MB arrive at the
  same moment. It [reads three at a time](decisions.md#three-cvs-at-a-time).
- **130 seconds for an answer**, the longest that a match can take.

`/actuator/health/readiness` says when the application is ready. `/actuator/health` asks the database too: with that one, a
short stop of the database would hide the page and its messages.

### A start on a slow processor

A shared processor is cheap because it is slow most of the time: at Fly.io, a new machine works at full speed for 5 seconds,
then at a sixteenth of it. A normal start of the application takes 20 seconds of work, so it would take minutes there.

So the [Dockerfile](../Dockerfile) starts the application once while it builds the image, with an empty PostgreSQL beside it, and Java
keeps the classes that it loaded in a file, `app.jsa`. With this file and the light compiler of Java, a start takes 8 seconds
of work. In a trial with the limits of Fly.io, the application was ready after 52 seconds. Before, it still wasn't after 100.

If the file doesn't fit the application any more, Java starts without it, slowly, and says in the first lines of the logs: "Unable
to use shared archive".

### What the readings cost

With `mistral-small-2603`, a reading costs about 0.1 cent. In December 2026 its price was $0.15 for a million tokens sent,
and $0.60 for a million received ([prices](https://mistral.ai/pricing/api/)). So 100 readings cost about 10 cents, and a month
of full days about 3 dollars.

Somebody who sends the longest texts on purpose can make a reading cost a few cents, and a full day a few dollars. A
spending limit in the account at Mistral is the last protection, and the only one that covers a mistake in this code.

### Try it at home

```bash
docker compose -f docker-compose.online.yml up --build
```

Then open <http://localhost:8090>. It takes the key from `.env` and needs no other setting: its legal notice names Jane Doe,
unless `.env` has another name. It never touches your own ads and CV: its database is in memory, and everything in it is
gone when it stops.

What this version doesn't protect against is in [status](status.md#what-the-online-version-doesnt-do).

## Five rules that shape the code

1. **The model reads, the code decides.** The model labels and quotes; Java keeps or drops
   ([PostingGrounding](../api/src/main/java/com/rolelens/api/job/service/PostingGrounding.java),
   [ProfileGrounding](../api/src/main/java/com/rolelens/api/job/service/ProfileGrounding.java),
   [MatchGrounding](../api/src/main/java/com/rolelens/api/job/service/MatchGrounding.java)).
2. **A failure of the model loses nothing.** The ad or the CV is saved first. Without an answer, the page says
   that it could not be read, and the same action tries again.
3. **The same input gives the same row.** A fingerprint of the text or of the file finds it.
4. **What is not known is said to be unknown.** A missing fact is `null` in the API and "Not stated" on the page.
5. **Private texts stay out of the logs.** Classes that could log one say in a comment what they log instead.

The reasons and the price of each choice are in [decisions](decisions.md). What is missing or fragile is in
[status](status.md).
