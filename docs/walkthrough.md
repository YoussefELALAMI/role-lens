# Walkthrough: one ad and one CV

This page follows one job ad through the whole application, then one CV, then the comparison of the two. Everything shown here is real output: the app
ran with the real model between 26 and 28 December 2026. The ad, the company and the person are invented.

It is the best page to start with. Each step links to the file that does the work.

![The page after reading an ad and a CV: on the left the report, with a score, what is missing and what is covered, each with a line of the CV; on the right the CV, with its skills highlighted](images/result.png)

## The ad

```text
Backend Developer, Java (M/F/X)
Acme Parcels · Nantes · two days a week from home

Acme Parcels helps small shops send their orders. Our platform is written in Java and follows 40,000 parcels a day.

What you will do
- Build the services that follow each parcel
- Look after them in production with the team

What we are looking for
- At least three years of experience in backend development
- Java, Spring Boot and PostgreSQL
- RabbitMQ or an equivalent
- You know how to write automated tests
- Fluent English
- Curious, and a team player
- No degree required

Kafka is a plus. You do not need to know our front end, which is written in Vue.
```

It has traps on purpose: Java appears three times, one line asks for personality, one line asks for nothing, and Vue is there only to say that it isn't
needed.

### 1. The page sends the text

`handleRead` in [App.tsx](../web/src/App.tsx) checks the length and shows the text at once, then sends it:

```http
POST /api/postings
Content-Type: application/json

{"source": "PASTE", "text": "Backend Developer, Java (M/F/X)\nAcme Parcels · Nantes · …"}
```

### 2. The API saves it before reading it

[JobPostingService](../api/src/main/java/com/rolelens/api/job/service/JobPostingService.java) counts 644 characters, which is between 300 and 30,000. It
computes the fingerprint, finds no row with it, and inserts one:

| Column | Value |
|---|---|
| `title` | `Backend Developer, Java (M/F/X)`, the first line of the text |
| `extraction_status` | `PENDING` |
| `extracted` | empty |

If the model fails now, the ad is not lost.

### 3. The model reads it

[MistralClient](../api/src/main/java/com/rolelens/api/job/service/MistralClient.java) sends the instructions and the ad. The log says that a call was made, never
what was in it:

```text
EXTRACT_POSTING attempt=1 outcome=RESPONDED model=mistral-small-2603 inputTokens=1359 outputTokens=306 latencyMs=12347
```

The answer has the facts (company, place, `hybrid`, 3 years) and 11 requirements, each with a label.

### 4. The code decides

[PostingGrounding](../api/src/main/java/com/rolelens/api/job/service/PostingGrounding.java) looks at each one:

| Answer of the model | Type | Importance | Decision |
|---|---|---|---|
| At least three years of experience in backend development | experience | required | Kept: `R1` |
| Java | technology | required | Kept: `R2` |
| Spring Boot | technology | required | Kept: `R3` |
| PostgreSQL | technology | required | Kept: `R4` |
| RabbitMQ or an equivalent | technology | required | Kept: `R5` |
| write automated tests | knowledge | required | Kept: `R6` |
| Fluent English | language | required | Kept: `R7` |
| Curious | attitude | required | Left out: a CV can't show it |
| team player | attitude | required | Left out: a CV can't show it |
| No degree required | degree | required | Left out: it starts with "no" |
| Kafka | technology | optional | Kept: `N1` |

The model made one mistake: "No degree required" is not a required degree. The rule caught it. In the other runs, the model gave it the right label,
`not_needed`, and the result was the same. Vue is not in the list: the model left it out by itself.

```text
GROUND_POSTING mustHaves=7 niceToHaves=1 notRequirements=3 dropped=0
```

`dropped=0` means that the model invented nothing this time.

### 5. The answer goes back

The row becomes `DONE`, and the page receives `201`. Shortened here:

```json
{
  "title": "Backend Developer, Java (M/F/X)",
  "company": "Acme Parcels",
  "text": "Backend Developer, Java (M/F/X)\nAcme Parcels · Nantes · …",
  "posting": {
    "language": "en",
    "location": "Nantes",
    "remote": "hybrid",
    "mustHaves": [
      {"id": "R1", "type": "experience", "text": "At least three years of experience in backend development"},
      {"id": "R2", "type": "technology", "text": "Java"}
    ],
    "niceToHaves": [{"id": "N1", "type": "technology", "text": "Kafka"}],
    "yearsRequired": 3,
    "languagesRequired": ["English"]
  }
}
```

The whole request took 13.1 seconds, almost all of it spent waiting for the model. Three other runs took from 3.7 to 6.1 seconds.

### 6. The page finds the words

The answer says "Java", not where. [marks.ts](../web/src/marks.ts) finds Java on lines 1, 4 and 12, and takes line 12, next to Spring Boot and PostgreSQL. How it
chooses is in [frontend](frontend.md#how-a-finding-gets-its-mark).

The margin then says "Required technology" beside line 12 and "A plus technology" beside Kafka.

![The same page with "Job ad" chosen instead of "Report": on the left the text of the ad, with what it asks for highlighted and explained in the margin](images/reading.png)

### 7. The same ad again

Pasted a second time, the ad has the same fingerprint, and its row is already read with the current prompt. The answer is `200`, in 12 milliseconds, without any call
to the model.

The ad is now in the list of saved ads too. A click on it asks for `GET /api/postings/{id}`, which gives the same answer.

### 8. A text that isn't an ad

A magazine article went through the same steps. The model answered `"documentType": "other"`, the row became `NOT_A_JOB_AD`, and the page received a `422`:

> This text doesn't look like a job ad. Paste one whole ad, from the job title to the profile they are looking for.

## The CV

A PDF of one page, for an invented person. This is its text as PDFBox gives it:

```text
Camille Durand
Backend developer, Lyon
camille.durand@example.com
Experience
Backend developer, Acme Books, March 2022 to present
Built the REST APIs of the order service with Java and Spring Boot
Moved the search from MySQL to PostgreSQL, with Flyway migrations
Wrote integration tests with JUnit and Testcontainers
Junior developer, Example Studio, September 2019 to February 2022
Maintained a booking site in PHP and JavaScript
Set up GitHub Actions to run the tests on every push
Education
Master's degree in computer science, 2019
Skills
Java, Spring Boot, PostgreSQL, Docker, Git
Languages
French (native), English (C1)
```

### 1. The text is saved, not the PDF

`upload` in [useCv.ts](../web/src/useCv.ts) checks the size, then sends the file to `POST /api/cv`.
[CvService](../api/src/main/java/com/rolelens/api/job/service/CvService.java) checks that it is a real PDF, extracts the text above and saves it.

### 2. The model names the skills

It answers with 2 jobs, 1 degree, 2 languages, and the names of the skills, one part of the CV at a time:

```json
{
  "jobs": ["Java", "Spring Boot", "PostgreSQL", "Docker", "Git", "PHP", "JavaScript", "JUnit", "Testcontainers", "Flyway", "GitHub Actions"],
  "projects": [],
  "education": ["Java", "Spring Boot", "PostgreSQL", "Docker", "Git"],
  "skillsSection": ["Java", "Spring Boot", "PostgreSQL", "Docker", "Git"]
}
```

It isn't perfect. The education names no skill, and two names are missing: REST and MySQL.

### 3. The code checks and completes the list

[ProfileGrounding](../api/src/main/java/com/rolelens/api/job/service/ProfileGrounding.java) puts the four parts together, which makes 11 names, and finds each one in the
text. It then adds the two technologies that the model missed, and gives each skill the line that shows it best:

| Skills | The line |
|---|---|
| Java, Spring Boot, **REST** | Built the REST APIs of the order service with Java and Spring Boot |
| PostgreSQL, Flyway, **MySQL** | Moved the search from MySQL to PostgreSQL, with Flyway migrations |
| JUnit, Testcontainers | Wrote integration tests with JUnit and Testcontainers |
| PHP, JavaScript | Maintained a booking site in PHP and JavaScript |
| GitHub Actions | Set up GitHub Actions to run the tests on every push |
| Docker, Git | Java, Spring Boot, PostgreSQL, Docker, Git |

Java is in the list at the bottom too. The sentence comes first, because it shows Java in use.

```text
STRUCTURE_CV attempt=1 outcome=RESPONDED model=mistral-small-2603 inputTokens=650 outputTokens=265 latencyMs=2560
GROUND_CV skillsRead=11 skillsDropped=0 skillsKept=13
```

### 4. The months are counted

[ExperienceMonths](../api/src/main/java/com/rolelens/api/job/utilities/ExperienceMonths.java) counts 30 months for the first job and 58 for the current one: 88 in total.

### 5. The page marks the skills

Each skill is marked everywhere the CV names it. Its name is in the margin once, beside the line of the table above.

The whole request took 3.6 seconds. Six more uploads of the same file took from 2.9 to 11.1 seconds. The names given by the model changed a little, and the
list had the same 13 skills each time: see [how steady it is](reading-with-a-model.md#how-steady-and-how-long).

The next time the page opens, it asks for `GET /api/cv/current`. The CV is there again, without any call to the model.

## Comparing the two

There is an ad and a CV, so [useMatch](../web/src/useMatch.ts) asks for the comparison without waiting for a click:

```http
POST /api/postings/90dd1b42-dd60-44bc-9fc9-924924314668/match
```

[MatchService](../api/src/main/java/com/rolelens/api/job/service/MatchService.java) finds the ad and the last CV. It has no report about these two yet, so it makes one.

### 1. The code goes first

[MatchGrounding](../api/src/main/java/com/rolelens/api/job/service/MatchGrounding.java) settles four of the eight requirements by itself. The CV names Java, Spring Boot and
PostgreSQL. For "Fluent English", it compares two levels: the CV says C1, and "fluent" counts as C1.

### 2. The model answers the rest

It receives the four other requirements, and the CV with a number in front of each line:

| Requirement | Line | Words it copied | Its sentence | Label |
|---|---|---|---|---|
| `R1` At least N years of experience in backend development | 5 | Backend developer, Acme Books | The CV shows a job as a backend developer. | `shown` |
| `R5` RabbitMQ or an equivalent | none | none | The CV does not mention RabbitMQ or an equivalent tool. | `absent` |
| `R6` write automated tests | 8 | Wrote integration tests with JUnit | The CV shows writing automated tests (integration tests) at work. | `shown` |
| `N1` Kafka | none | none | The CV does not mention Kafka. | `absent` |

"Three years" became "N years" on purpose. In the trials the model counted the years itself, and wrong. Java does it.

### 3. The jobs, one by one

`R1` asks for a number of years, so what matters is which jobs were spent in backend development. It names no language that the code could look for. The model gets a second list, with
one question for each job:

| Job | Line | Words it copied | Its sentence | Label |
|---|---|---|---|---|
| Backend developer, Acme Books (lines 5 to 8) | 5 | Backend developer, Acme Books | Backend developer with Java and Spring Boot; a backend developer is asked for. | `shown` |
| Junior developer, Example Studio (lines 9 to 11) | 9 | Junior developer, Example Studio | Junior developer in PHP and JavaScript; a backend developer is asked for. | `absent` |

The second label is open to discussion, because PHP runs on servers too: in two runs out of nine, this job was `close`. Here it changes nothing, since the first job is enough. And the report
names the job that it didn't count.

From now on, these two answers replace the first one about `R1`.

### 4. The code decides

The words copied by the model are in the CV, in the lines of the right job, so they count. The first job makes 4 years and 10 months, and the ad asks for 3 years.

| Requirement | Status | Points | Line of the CV |
|---|---|---|---|
| `R1` Three years in backend development | `covered` | 2 of 2 | Backend developer, Acme Books, March 2022 to present |
| `R2` Java | `covered` | 1.5 of 1.5 | Built the REST APIs of the order service with Java and Spring Boot |
| `R3` Spring Boot | `covered` | 1.5 of 1.5 | Built the REST APIs of the order service with Java and Spring Boot |
| `R4` PostgreSQL | `covered` | 1.5 of 1.5 | Moved the search from MySQL to PostgreSQL, with Flyway migrations |
| `R5` RabbitMQ or an equivalent | `missing` | 0 of 1.5 | None |
| `R6` write automated tests | `covered` | 1.5 of 1.5 | Wrote integration tests with JUnit and Testcontainers |
| `R7` Fluent English | `covered` | 2 of 2 | French (native), English (C1) |
| `N1` Kafka | `missing` | 0 of 1 | None |

10 points of 12.5 make a score of **80**. It says how much of the ad this CV shows, not how likely an interview is.

The report ends with the hard conditions. The years and the language are met. The place is left to the person: "The job is in Nantes, partly remote."

```text
MATCH attempt=1 outcome=RESPONDED model=mistral-small-2603 inputTokens=1289 outputTokens=172 latencyMs=1660
MATCH_JOBS attempt=1 outcome=RESPONDED model=mistral-small-2603 inputTokens=1125 outputTokens=108 latencyMs=1704
GROUND_MATCH covered=6 partial=0 missing=2 knockOuts=0 toCheck=0 unverified=0
```

The whole request took 3.4 seconds. Eight more runs took from 3.0 to 8.2 seconds and gave the same statuses and the same score.

### 5. The page shows the report

[MatchPanel](../web/src/components/MatchPanel.tsx) starts with the problems: RabbitMQ is missing. The six covered requirements come next, each with its line of the CV, then
Kafka, which is only a plus, and the place to check. A click on a line brings it on screen in the CV, in a frame.

### 6. The same comparison again

Nothing has changed, so the answer is the saved report: `200`, in 22 milliseconds, without any call to the model. A new CV, a new prompt or a new month would
give a new report.

How the code and the model share the work, and how often they are right: [comparing an ad with a CV](reading-with-a-model.md#comparing-an-ad-with-a-cv).

## What doesn't happen

RoleLens says what the CV shows and what it doesn't, and stops there. It gives no advice on the CV, and it doesn't say whether to apply. What exists and what
doesn't is in [status](status.md).

## Try it

Start the app ([how](../README.md)), paste the ad above, and upload a CV of your own. Your results can differ a little: the model doesn't always give the same answer.
