# RoleLens

[![CI](https://github.com/YoussefELALAMI/role-lens/actions/workflows/ci.yml/badge.svg)](https://github.com/YoussefELALAMI/role-lens/actions/workflows/ci.yml)

**See exactly where you stand.** Paste a job ad and upload your CV. RoleLens tells you what the job
requires, what your CV covers and what is missing, with the line of your CV behind each answer. In both
texts, it highlights the words that it relies on.

![On the left, the match report: a score, what is missing, and what is covered with the line of the CV that proves it. On the right, the text of the CV with its skills highlighted](docs/images/result.png)

<sub>The running app, with an invented ad and an invented CV.</sub>

> **Status: work in progress.** RoleLens reads job ads and CVs, compares them and shows the result. It runs
> on your own computer. The version for the internet is ready, but not published yet. See
> [what works today](#what-works-today).

## Why

A job ad mixes what is required, what would be nice and a lot of text that asks for nothing. RoleLens is
for people who apply for jobs and want to see the difference before they answer.

A language model does the reading, and it can invent things. So one rule shapes the code:
**the model reads, the code decides.** What the model answers is checked against the original text:

- a requirement is dropped when one of its words is not in the ad (small words such as "of" don't count);
- a skill is dropped when the CV doesn't name it, and a usual technology that the model missed is added;
- a company or a place that is not in the ad is shown as "Not stated";
- when the two are compared, nothing is covered without a line of the CV that proves it.

The check has limits, for example the degrees of a CV. They are listed in
[what it can't see](docs/reading-with-a-model.md#what-the-check-cant-see).

## What works today

| Area | Status | What it does |
|---|---|---|
| Reading a job ad | Done | Company, place, remote work, years, languages, what is required and what is only a plus, from an ad pasted in English or French |
| Reading a CV | Done | The text of a PDF, the skills that it names, and the line that shows each one. Jobs, education and languages are read for the match, but not shown |
| Match report | Done | What the CV covers, in part or not at all, with the line that proves it, and a score |
| Highlighted page | Done | Marks in the text and notes in the margin, on a phone or a wide screen |
| Saved job ads | Done | Opened again with their report, or deleted. The last CV is kept too |
| Online version | Ready, not published | No account: each browser has a space of its own, everything is deleted after a day, and the model reads a limited number of texts each day |
| CV readiness checks (ATS), mock interview, accounts, browser extension | Not started | Later |

The full picture, with known problems and technical debt, is in [status](docs/status.md).

## How it fits together

```mermaid
flowchart LR
    browser["Browser<br/>React page"]
    web["web<br/>nginx, port 3000"]
    api["api<br/>Spring Boot, port 8081"]
    db[("postgres<br/>PostgreSQL 17, port 5433")]
    mistral["Mistral API<br/>language model"]

    browser -->|"page and /api calls"| web
    web -->|"/api"| api
    api -->|"SQL"| db
    api -->|"text of an ad or a CV"| mistral
```

The browser only talks to nginx, which serves the page and passes `/api` calls to the API. The API is the
only part that reaches the database and the model. `web`, `api` and `postgres` are the containers of
[docker-compose.yml](docker-compose.yml).

| Part | Technology | Role |
|---|---|---|
| [web/](web/) | React 19, TypeScript 6, Vite 8, plain CSS | The page: input, highlights, messages |
| [api/](api/) | Java 21, Spring Boot 4, PDFBox 3 | Checks the input, extracts the text, calls the model, checks its answer, stores the result |
| Database | PostgreSQL 17, Flyway | Ads, texts of CVs, what was read in them, and match reports |
| Model | Mistral, `mistral-small-2603` | Reads the texts and answers in a fixed JSON shape |
| Tests | JUnit, Testcontainers, Vitest, Testing Library | 939 tests for the API, 246 for the page |
| CI | [GitHub Actions](.github/workflows/ci.yml) | The tests and the build of the page at every push, then the deployment of `main`, once it is turned on |

## Run it

You need Docker with Compose, and a [Mistral API key](https://console.mistral.ai/) to have the texts read.

1. Copy the repository:

   ```bash
   git clone https://github.com/YoussefELALAMI/role-lens.git
   cd role-lens
   ```

2. Create a file named `.env` in this folder. Git ignores it.

   ```
   MISTRAL_API_KEY=your-key
   ```

3. Start everything:

   ```bash
   docker compose up --build
   ```

4. Open <http://localhost:3000>. To try it without looking for an ad, paste the one of the
   [walkthrough](docs/walkthrough.md#the-ad).

Without a key the app still runs: ads and CVs are saved, but nothing is highlighted. `docker compose down`
stops everything and keeps your data.

> **Keep this version on your own computer.** There are no accounts: anyone who can reach the app sees the
> same saved ads and the last CV. The text of each CV is stored unencrypted in the database (the PDF is not
> kept), and texts are sent to Mistral to be read.

### The version for the internet

It is the same code with one switch, in one image that has the page and the API. To try it beside the other one:

```bash
docker compose -f docker-compose.online.yml up --build
```

Then open <http://localhost:8090>. Its database is empty, and gone when it stops. How it keeps strangers apart, what a
host must give it and what the readings cost are in [architecture](docs/architecture.md#online). How to publish it on Fly.io is
in [going online](docs/going-online.md).

## Develop

You need Java 21, Node 24 (or 22.13 and later in the 22 line), and Docker for the database and the API tests.

In a first terminal, the database and the API, on ports 5433 and 8081:

```bash
docker compose up -d postgres
cd api
./mvnw spring-boot:run
```

In a second one, the page. Vite prints its address:

```bash
cd web
npm install
npm run dev
```

- On Windows, use `.\mvnw.cmd` instead of `./mvnw`. On Linux and macOS, run `chmod +x api/mvnw` once.
- The API in Docker uses port 8081 too. If it is running, stop it first: `docker compose stop api`.
- Only Docker Compose and [the eval](docs/testing.md#the-eval) read `.env`. To have texts read here, set `MISTRAL_API_KEY` in the first terminal.
- The other settings are in [architecture](docs/architecture.md#configuration).

Before a push, run the same checks as CI, plus the lint, which CI doesn't run:

| Folder | Command | What it checks |
|---|---|---|
| `api` | `./mvnw verify` | All the tests. Needs Docker, and `MISTRAL_API_KEY` must not be set in that terminal |
| `web` | `npm test` | All the tests |
| `web` | `npm run build` | The types, then the build |
| `web` | `npm run lint` | The style and common mistakes |

Work happens on `main`. The message of a commit starts with `feat:`, `fix:`, `test:`, `docs:`, `ci:` or `chore:`.

## Project structure

```
api/                 the Spring Boot API
  src/main/java/       com.rolelens.api.job: controller, service, repository, entity, dto...
  src/main/resources/  settings, database migrations, and the prompts sent to the model
web/                 the React page
  src/                 App.tsx (state and calls), useCv.ts, useMatch.ts, components/, api/, marks.ts (the highlights)
  legal.html           the legal notice of the version for the internet
docs/                the guides
extension/           reserved for a browser extension, empty for now
docker-compose.yml   the database, the API and the page together, on your own computer
Dockerfile           the version for the internet: the page and the API in one image
docker-compose.online.yml   the same version, to try it at home
fly.toml             the machine that runs it, at Fly.io
```

## Documentation

| Page | What it explains |
|---|---|
| [Walkthrough](docs/walkthrough.md) | One ad and one CV, step by step, with real output. **Start here** |
| [Architecture](docs/architecture.md) | The parts, the data, the configuration, the security |
| [Reading a text with a model](docs/reading-with-a-model.md) | Prompts, schemas, retries, and the check of the answers |
| [Backend](docs/backend.md), [Frontend](docs/frontend.md), [Database](docs/database.md) | Each part from the inside |
| [Testing](docs/testing.md) | What the tests prove, and whether this is BDD |
| [Decisions](docs/decisions.md) | Why each choice was made, and what it costs |
| [Going online](docs/going-online.md) | The steps to publish it on Fly.io, the price, and how to stop it |
| [Status](docs/status.md) | What works, what is missing, what is fragile |

The [docs folder](docs/README.md) has a reading order and a glossary. Each part also has its own README:
[api](api/README.md), [web](web/README.md), [extension](extension/README.md).

## Roadmap

1. **First version online.** It works at home and its host is chosen. [Some things are left](docs/status.md#before-it-goes-online), starting with an account there.
2. **Evaluation:** compare the reports with a person's own verdicts on real ads. [The command](docs/testing.md#the-eval) is ready, the
   verdicts are not.

Later: CV readiness checks, a mock interview built from the ad, accounts and a browser extension.

## Licence

No licence has been chosen yet, so the code can be read here but not reused. The two typefaces have their own, the SIL Open Font License, next to
their files in [web/src/fonts/](web/src/fonts/).
