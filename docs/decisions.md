# Decisions

Each choice below shaped the code. For each one: what was chosen, why, what else was possible, and what it costs.

**Where the reasons come from.** Some are written in a comment or a commit. Others are in two sources of October 2026 that are kept outside the repository: three decision
records (ADR-001 to ADR-003) and the first design. When a reason is written nowhere, this page says so and gives only the effects that can be seen in the code.

## The core idea

### The model reads, the code decides

- **Choice.** The model labels and quotes. Java keeps or drops ([PostingGrounding](../api/src/main/java/com/rolelens/api/job/service/PostingGrounding.java),
  [ProfileGrounding](../api/src/main/java/com/rolelens/api/job/service/ProfileGrounding.java)).
- **Why.** A model can add something that isn't in the text. A rule in Java gives the same result every time, and has a test.
- **Instead of:** trusting the answer (simplest, but nobody would know what is invented); asking a second model to check the first (costs twice, and can be wrong too);
  finding everything with rules (steady, but there are too many ways to write a requirement).
- **Price.** True things are lost when the proof is weak: a skill that only stands in a list can be dropped. And the check doesn't cover everything: see
  [what it can't see](reading-with-a-model.md#what-the-check-cant-see).

### An ad is checked word by word, a CV by exact quote

- **Choice.** Every word of a requirement must be in the ad. A skill needs a whole line of the CV.
- **Why.** The Javadoc of `PostingGrounding` gives it: "Git, Docker and Kubernetes" must give three requirements, and none of them is a sentence of the ad. A CV is a proof,
  so the bar is higher.
- **Instead of:** the same rule for both. An exact quote would lose real requirements; a word check would accept a skill named once in a list.
- **Price.** Two rules to know, and the one for ads can't tell that words come from different places.

## The model

### Mistral, model `mistral-small-2603`

- **Choice.** One model, called over HTTPS (ADR-002).
- **Why.** CVs are personal data. In the record, Mistral was the only candidate that processes them in the European Union by default, with enough quality and speed and a low
  price.
- **Instead of:** a larger Mistral model, or the models of Anthropic or OpenAI. They stay possible: only
  [MistralClient](../api/src/main/java/com/rolelens/api/job/service/MistralClient.java) knows the format of the request, and the services only know two interfaces. The record asked
  for these interfaces for that reason.
- **Price.** The app depends on an outside service. The record planned a larger model for the hard cases; the code has one model.

### Spring's own HTTP client, no AI library

- **Choice.** `RestClient` sends the request. One class of about 240 lines handles the schema, the second try and the logs.
- **Why.** Not written. ADR-002 preferred Mistral's own client or Spring AI.
- **What it gives.** No extra dependency, a request that can be read in one place, and tests with a fake server.
- **Price.** What a library would bring must be written by hand.

### A strict schema, then a check in Java

- **Choice.** Mistral gets a JSON schema, and Bean Validation checks the answer again. A wrong answer gets one more try with the list of problems.
- **Why.** ADR-002 asked for an answer in JSON every time, a strict check on our side and a single retry. The schema can't express every rule, such as the order of two dates.
- **Instead of:** asking for "JSON" in the prompt and repairing what comes back.
- **Price.** The shape is written twice, in the schema and in the records. For ads a test keeps them equal; for CVs nothing does.

## The workflow

### The answer comes in the same request

- **Choice.** The browser waits while the model reads.
- **Why.** For a CV, the first design gives the reason: one call to the model, from a page that stays open. For an ad, it planned an answer at once (`202`) and a job in the
  background, because the ad would come from the popup of an extension, which closes at any click, and because a match needs more calls. Neither the extension nor the match exists
  yet, and an ad is read like a CV.
- **What it gives.** One request, one answer. No queue, no status to ask for again and again, nothing to resume after a restart.
- **Price.** The person waits, usually a few seconds and at most a minute. The web server must allow it (`proxy_read_timeout 75s`). A report that needs several calls would be too
  slow for this.

### Saved first, and no transaction around the model

- **Choice.** The ad or the CV is saved before the model is called, and `create` has no `@Transactional`.
- **Why.** The comment says it: the model can take a minute, and a database connection must not be held for that long. Saving first also means that a failure loses nothing.
- **Price.** Two writes instead of one, so a row can stay `PENDING`. Pasting the ad again repairs it.

### The same ad gives the same row

- **Choice.** A SHA-256 fingerprint of the cleaned text finds the ad again, and its findings are reused.
- **Why.** No second call for the same question, and no double in the list.
- **Price.** One changed word makes a new ad. The CV works in the same way on the bytes of the file, but it is read again each time.

### Ads are pasted, never fetched

- **Choice.** The person copies the text of the ad.
- **Why.** ADR-001 compared three ways. Large job boards forbid automated reading in their terms. A paste is always allowed, works with every site and doesn't break when a site
  changes, so it got the best score.
- **Instead of:** reading ads from company career sites, with an extension or through the public job APIs of Greenhouse and Lever. The record planned this too, with the paste as the way
  that always works. Only the paste is built. `Source` has values for the others (`PAGE`, `GREENHOUSE`, `LEVER`), and nothing uses them.
- **Price.** A copy and a paste for each ad, often with menus and cookie banners in the text. The prompt has a rule for that.

## The data

### PDFBox extracts the text of the CV

- **Choice.** The API extracts the text with PDFBox, and the model reads that text (ADR-003).
- **Why.** Applicant tracking systems (ATS) also start from the text of a PDF, so the page can show what they get. A model that sees the PDF could understand a CV that they can't.
- **Instead of:** Apache Tika, which also reads Word files but is bigger and has the same problem with the order of the text; or sending the PDF to the model, which would give no text to
  show and nothing to check the quotes against.
- **Price.** A CV in columns can come out in a strange order, and a scan has no text at all. PDFBox's own order is kept on purpose: the record warns that sorting the text by position can
  mix two columns line by line.

### The PDF is not kept

- **Choice.** Only the text, the name and the fingerprint of the file are stored.
- **Why.** ADR-003 planned to keep the file, and the first design changed that: everything the page shows comes from the text, the person still has the file, and without it
  there is no photo to protect.
- **Price.** If the extraction improves, the person must upload the CV again.

### Findings as JSON documents, in PostgreSQL

- **Choice.** `extracted` and `profile` are `jsonb` columns.
- **Why.** Not written in the repository. The effects are in [database](database.md#why-json-in-some-columns).
- **Instead of:** one table per kind of finding, which the database could check, but which would need a migration at each change of shape.

### Flyway changes the schema, Hibernate only checks it

- **Choice.** SQL files create the tables; `ddl-auto=validate` compares.
- **Why.** Written in `application.properties`: Flyway owns the schema, and Hibernate must not change it.
- **Instead of:** letting Hibernate create the tables, which is faster to start with, but hides changes and can't move existing data.
- **Price.** Each change is made twice, in SQL and in the entity.

## The page

### The browser finds the words

- **Choice.** The API returns the words of a finding, and `marks.ts` finds their place.
- **Why.** Written in the commit that added it: the API returns the words but not their place.
- **Instead of:** computing the positions in Java, where the text also is.
- **Price.** The definition of a word exists twice, in `PostingGrounding.WORD` and in `splitWords`. If one changes, the other must follow, and no test compares them.

### One page, React alone, plain CSS

- **Choice.** No router, no state library, no component library.
- **Why.** Not written. With one screen, there is no address to manage and no state to share between distant components.
- **Price.** A result has no address: it can't be reopened or shared. A router is needed as soon as a saved ad can be opened.

### One address for the page and the API

- **Choice.** nginx, or Vite in development, passes `/api` on.
- **Why.** Written in `nginx.conf`: the browser only talks to one origin, so there is no CORS to configure.
- **Price.** The same rule is in two files, one for each server.

## The tests

### A real PostgreSQL in the tests

- **Choice.** Testcontainers starts PostgreSQL for the integration tests.
- **Why.** Not written. The migrations use `jsonb` and `gen_random_uuid()`, so another database would need another schema, and the tests would prove less.
- **Instead of:** a database in memory such as H2, which starts faster.
- **Price.** Docker is needed, and starting a container and the application takes several seconds per class.

### Behaviours as test names, without Cucumber

Explained in [testing](testing.md#does-rolelens-use-bdd).

## Where the code left the records

The records and the first design describe a larger application. This is what differs today:

| The plan | The code |
|---|---|
| Reports made in the background, asked for again until ready | One request that waits |
| Errors with a code (`problem+json`) | `{"message": "…"}` |
| A larger model for the hard cases | One model, two tries |
| Reading the links of the PDF | Not read. `cv.links` stays empty |
| Cleaning the text of a CV before checking it: Unicode, words cut at the end of a line | Only capitals and spaces are ignored |
| `415` or `422` for a file that can't be read, with a code | `400`, with a sentence |
| Reading ads from career sites too | Paste only |
| Tables for reports, interviews and calls to the model | Three tables: ads, CVs, profiles |
