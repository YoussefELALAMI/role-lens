# RoleLens API

A Spring Boot application that receives job ads and CVs, has them read by a language model, checks what the model answered, compares an ad with the CV, and stores the results.
It is the only part of RoleLens that talks to the database and to the model.

It talks to:

- **the page** ([web/](../web/)), over HTTP under `/api`;
- **PostgreSQL**, on port 5433 in development;
- **Mistral**, over HTTPS, with a key from `MISTRAL_API_KEY`.

## Run it

You need Java 21 and Docker. From this folder:

```bash
docker compose -f ../docker-compose.yml up -d postgres   # the database
./mvnw spring-boot:run                                   # the API, on port 8081
```

On Windows, use `.\mvnw.cmd` instead of `./mvnw`. On Linux and macOS, run `chmod +x mvnw` once.

To have texts read, set `MISTRAL_API_KEY` in this terminal first. Without it, ads and CVs are saved but not read. All settings are in
[application.properties](src/main/resources/application.properties), and explained in [architecture](../docs/architecture.md#configuration).
What changes on the internet is in [application-online.properties](src/main/resources/application-online.properties), and in
[Online](../docs/architecture.md#online).

To try something without touching your data, start it on a temporary database, deleted when you stop it:

```bash
./mvnw spring-boot:test-run
```

Check that it answers: <http://localhost:8081/actuator/health>.

## Endpoints

| Method and path | What it does |
|---|---|
| `POST /api/postings` | Saves a job ad and returns what it asks for |
| `GET /api/postings` | Lists the saved ads |
| `GET /api/postings/{id}` | Opens one: its text, and what was read in it |
| `DELETE /api/postings/{id}` | Deletes one, with its match reports |
| `POST /api/cv` | Receives a PDF, returns its text and the skills it shows |
| `GET /api/cv/current` | Returns the last CV uploaded, or `204` when there is none |
| `POST /api/postings/{id}/match` | Compares a saved ad with the last CV: what is covered, what is missing, and a score |

Online, all of them are about the ads and the CV of one visitor, found with a cookie.

```bash
curl http://localhost:8081/api/postings

curl -F "file=@cv.pdf;type=application/pdf" http://localhost:8081/api/cv

curl -X POST http://localhost:8081/api/postings/ID-OF-THE-AD/match

curl -X DELETE http://localhost:8081/api/postings/ID-OF-THE-AD
```

Bodies, statuses and error messages: [backend guide](../docs/backend.md#endpoints).

## Where things are

```
src/main/java/com/rolelens/api/job/
  controller/   HTTP in and out
  service/      the workflows, the calls to the model, the checks
  repository/   database access
  entity/       one class per table
  dto/          what travels: requests, answers, readings
  enums/        fixed lists of values
  utilities/    small functions: fingerprint, months of experience, names of technologies, score
  exception/    errors, and how they leave the API
src/main/resources/
  application.properties, application-online.properties
  db/migration/   the tables, one SQL file per change
  prompts/        the instructions and the JSON schemas sent to the model
src/test/java/    the tests, and support/ with the fake models and the PDF maker
src/test/resources/
  eval-example/   two invented ads and a CV, to try the eval
```

The classes to read first are `JobPostingService`, then `PostingAnalysisService`, `MistralClient` and `PostingGrounding`: together they are the whole path of an ad.
For a match, read `MatchService`, then `MatchGrounding`.

## Test it

```bash
./mvnw verify   # unit and integration tests, one to two minutes
```

Docker must be running, because the tests start their own PostgreSQL. Leave `MISTRAL_API_KEY` unset in that terminal. More in [testing](../docs/testing.md).

`./mvnw test -Peval` does something else: it compares the reports of the real model with your own verdicts, and costs money. See [the eval](../docs/testing.md#the-eval).

## Learn more

[Backend](../docs/backend.md) · [Reading a text with a model](../docs/reading-with-a-model.md) · [Database](../docs/database.md) · [Decisions](../docs/decisions.md)
