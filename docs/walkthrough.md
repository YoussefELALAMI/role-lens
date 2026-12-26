# Walkthrough: one ad and one CV

This page follows one job ad through the whole application, then one CV. Everything shown here is real output: the app ran with the real model on
26 December 2026. The ad, the company and the person are invented.

It is the best page to start with. Each step links to the file that does the work.

![The page after reading an ad and a CV: on the left the ad, with what it asks for highlighted; on the right the CV, with its skills highlighted](images/result.png)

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

`handleRead` in [App.tsx](../web/src/App.tsx) shows the text at once, then sends it:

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

The model made one mistake: "No degree required" is not a required degree. The rule caught it. Vue is not in the list: the model left it out by itself.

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

The whole request took 13.1 seconds, almost all of it spent waiting for the model. Another run took 4.5 seconds.

### 6. The page finds the words

The answer says "Java", not where. [marks.ts](../web/src/marks.ts) finds Java on lines 1, 4 and 12, and takes line 12, next to Spring Boot and PostgreSQL. How it
chooses is in [frontend](frontend.md#how-a-finding-gets-its-mark).

The margin then says "Required technology" beside line 12 and "A plus technology" beside Kafka.

### 7. The same ad again

Pasted a second time, the ad has the same fingerprint, and its row is already read with the current prompt. The answer is `200`, in 12 milliseconds, without any call
to the model.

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

1. **The page** checks the size, then sends the file to `POST /api/cv`.
2. **[CvService](../api/src/main/java/com/rolelens/api/job/service/CvService.java)** checks that it is a real PDF, extracts the text above and saves it. The PDF is not kept.
3. **The model** answers with 2 jobs, 1 degree, 2 languages and 12 skills. Each skill has a quote.
4. **[ProfileGrounding](../api/src/main/java/com/rolelens/api/job/service/ProfileGrounding.java)** keeps 10 of the 12 skills. Docker and Git are dropped: their quotes were "Docker" and "Git", and a name doesn't
   prove itself.
5. **[ExperienceMonths](../api/src/main/java/com/rolelens/api/job/utilities/ExperienceMonths.java)** counts 30 months for the first job and 58 for the current one: 88 in total.
6. **The page** marks "Java" and "Spring Boot" in the line that shows them at work, not in the list at the bottom.

```text
STRUCTURE_CV attempt=1 outcome=RESPONDED model=mistral-small-2603 inputTokens=791 outputTokens=516 latencyMs=5982
GROUND_CV skillsKept=10 skillsDropped=2
```

The whole request took 7.0 seconds. The same CV uploaded again gave 9 skills the next time, then 10: see [how steady it is](reading-with-a-model.md#how-steady-and-how-long).

## What doesn't happen

The page shows the ad and the CV side by side, and stops there. It doesn't say that Camille knows Java but never mentions RabbitMQ. You can see it, because the words are
marked on both sides, but the app doesn't compare them yet. That is the next step of the project: see [status](status.md).

## Try it

Start the app ([how](../README.md)), paste the ad above, and upload a CV of your own. Your results can differ a little: the model doesn't always give the same answer.
