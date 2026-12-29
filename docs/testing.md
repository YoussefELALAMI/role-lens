# Testing

RoleLens has 1,185 automated tests: 939 for the API and 246 for the page. This guide explains what each kind of test proves, whether the
project uses BDD, how the language model is replaced, and what nothing tests yet. Apart from them, [an eval](#the-eval) compares the match reports
with the verdicts of a person.

## The three kinds of tests

| | Unit tests of the API | Integration tests of the API | Tests of the page |
|---|---|---|---|
| **Question** | Is this class right? | Do the parts work together, from the HTTP request to the row? | Does the page do what the person expects? |
| **Number** | 838 | 101 | 246 |
| **Names** | `…Test`, `…Tests` | `…IT` | `*.test.ts`, `*.test.tsx` |
| **What is real** | One class, or a few | Spring, the controllers, the services, PostgreSQL | The React components |
| **What is replaced** | Repositories, model | The model | The network calls |
| **Tools** | JUnit, AssertJ, Mockito | The same, plus MockMvc and Testcontainers | Vitest, Testing Library, jsdom |
| **Run by** | Maven Surefire | Maven Failsafe | `npm test` |

There is no end-to-end test: nothing opens a browser on the real page with the real API behind it. The [online version](architecture.md#online)
was tried that way by hand on 29 December 2026, with two visitors and the real model. The same day, its image was tried with the limits of the
machine that will run it: a slow processor, 460 MB of memory, a database that sleeps or stops, 80 CVs of 5 MB at once, and a new version that
arrives during a reading. On 30 December 2026, the legal notice and its links were checked on every screen of that
image, in a browser, at five widths.

## Does RoleLens use BDD?

**Not as a tool, only as a way of writing.** There is no Cucumber, no Gherkin, no `.feature` file and no step definition in the project.

**What BDD is.** Behaviour-driven development starts from examples of what the application must do, written in words that everybody on the
team understands: *given* a situation, *when* something happens, *then* this is the result. Gherkin is a language for these sentences.
Cucumber is a tool that connects each sentence to code, the *step definition*, and runs it.

**What RoleLens keeps from it.** Tests describe a behaviour, not a method. The sentence is the name of the test:

- `refusesATextTooShortToBeAnAd`
- `readsARefusedTextAgainBecauseTheModelCanBeWrong`
- `it("keeps the last CV when the next file is refused, and says which file that is")`

Each idea of BDD has a place in the code, without the tool:

| With Cucumber | In RoleLens |
|---|---|
| A `.feature` file | A test class, with comment lines such as `// ----- the same ad again`, or a `describe` block |
| `Scenario` | One `@Test` method, or one `it(…)` |
| `Scenario Outline` and `Examples` | `@ParameterizedTest` with `@CsvSource`, `@ValueSource` or `@MethodSource`; `it.each` |
| `Given` | `model.willReturn(…)`, a PDF made by `TestPdfs` |
| `When` | `paste(…)`, or a click made by `userEvent` |
| `Then` | `andExpect(…)`, `assertThat(…)`, `expect(…)` |
| Step definitions | Small private methods: `paste`, `send`, `acmeReading`, `pasteAndRead` |
| `Background` | `@BeforeEach`, `beforeEach` |
| A report that anybody can read | None: Maven's reports and the CI log, made for developers |

### One test, read as a scenario

This test is in [JobPostingControllerIT](../api/src/test/java/com/rolelens/api/job/controller/JobPostingControllerIT.java):

```java
@Test
void keepsTheAdWhenTheModelFailsAndReadsItOnTheNextTry() throws Exception {
    model.willFail();                                                     // given
    paste(ACME_AD)                                                        // when
            .andExpect(status().isCreated())                              // then
            .andExpect(jsonPath("$.title").value("Senior Backend Engineer"))
            .andExpect(jsonPath("$.posting").value(nullValue()));
    assertThat(repository.findAll()).singleElement()
            .satisfies(row -> assertThat(row.getExtractionStatus()).isEqualTo(ExtractionStatus.PENDING));

    model.willReturn(acmeReading());                                      // given
    paste(ACME_AD)                                                        // when
            .andExpect(status().isOk())                                   // then
            .andExpect(jsonPath("$.posting.mustHaves[0].text").value("Java"));
    assertThat(repository.count()).isEqualTo(1);
}
```

The three words in comments are added here; the file doesn't have them. In Gherkin, the first half could be written like this. **This text is
only for comparison, it is not in the project:**

```gherkin
Scenario: The model is down when I save an ad
  Given the model doesn't answer
  When I paste a job ad
  Then the ad is saved with its title
  But it has no findings yet
```

### From the sentence to the result

```mermaid
flowchart LR
    name["Test<br/>a behaviour as a name"] --> helpers["Helpers and data<br/>paste, acmeReading, TestPdfs"]
    helpers --> fake["Fake model<br/>FakePostingExtractor"]
    helpers --> app["The real application<br/>controllers, services, PostgreSQL"]
    fake --> app
    app --> checks["Checks<br/>on the answer and on the rows"]
    checks --> report["Maven report<br/>then CI"]
```

**How to read it.** In a Cucumber project, the first box would be a `.feature` file, and step definitions would stand between it and the
helpers. Here the test method is both. It is the only step that differs: the rest of the chain would be the same.

**Would Cucumber help?** This is an opinion, not a fact about the code. Gherkin pays off when someone who doesn't read Java writes or checks
the rules. With one developer, it would add a layer to maintain without a new reader. If that changes, `PostingGroundingTest` is the best place to
start: its rules are about job ads, not about code.

## How the model is replaced

None of these tests calls Mistral. A real call is slow, costs money, and can answer differently each time, so a test could fail without any mistake in the
code. The model is replaced at two places:

```mermaid
flowchart LR
    service["Services"] --> extractor["PostingExtractor<br/>ProfileExtractor<br/>Matcher"]
    extractor --> mistral["MistralClient"]
    mistral --> http["HTTP"]
    http --> real["Mistral API"]
    fake1["FakePostingExtractor<br/>FakeProfileExtractor<br/>FakeMatcher"] -. "integration tests<br/>cut here" .-> extractor
    fake2["MockRestServiceServer"] -. "tests of the client<br/>cut here" .-> http
```

**How to read it.** The integration tests replace the whole extractor and give ready answers: they test what the app does with a reading. The tests
of the client replace only the network: they test the request, the retry and the checks on the answer.

| Replaced | By | Where |
|---|---|---|
| The model, for the whole app | `FakePostingExtractor`, `FakeProfileExtractor`, `FakeMatcher`, marked `@Primary` so that Spring prefers them | [support/](../api/src/test/java/com/rolelens/api/support/) |
| The Mistral server | `MockRestServiceServer` | `MistralPostingExtractorTest`, `MistralProfileExtractorTest`, `MistralMatcherTest` |
| The Mistral server on a bad day | A small real server that never answers, stops in the middle or sends nonsense | `MistralClientTest` |
| The database, in unit tests | Mockito mocks of the repositories | `CvServiceTest`, `JobPostingServiceTest`, `CvAnalysisServiceTest`, `MatchServiceTest` |
| Today's date | `Clock.fixed` | `CvAnalysisServiceTest`, `MatchServiceTest`, `OnlineDailyLimitTest` |
| The passing of a day | The dates of the rows are moved back | `OnlineIT` |
| The API, for the page | `vi.mock` on the seven functions of `web/src/api/`, one per endpoint | [App.test.tsx](../web/src/App.test.tsx) |

Our fakes can do more than answer: `willFail()` makes the model fail, `changePromptTo("…")` simulates a new prompt, and `calls()` proves that an ad
already read isn't sent again.

## The test data

- **Ads and CVs are invented**, and written in the tests, next to what is expected from them. The repository is public: a real ad or a real CV must
  never enter it.
- **PDFs are real.** [TestPdfs](../api/src/test/java/com/rolelens/api/support/TestPdfs.java) builds them with PDFBox: with text, blank, with 101
  pages, or with a password. No binary file is needed.
- **The database starts empty** for each test: `@BeforeEach` deletes the rows.

## The life of an integration test

```mermaid
sequenceDiagram
    participant M as Maven Failsafe
    participant T as Test class
    participant D as Docker
    participant S as Spring application

    M->>T: run JobPostingControllerIT
    T->>D: start a PostgreSQL container
    T->>S: start the application on it
    S->>D: Flyway creates the tables
    loop each test
        T->>D: empty the tables
        T->>S: MockMvc sends a request
        S-->>T: status and JSON
        T->>D: look at the rows
    end
    T->>D: the container is deleted
```

**How to read it.** The six integration classes and `ApiApplicationTests` have different settings, so each starts its own application and its own
container: seven in a full run. `MockMvc` gives the request to Spring directly, without a real network. What belongs to the web server itself, such as its
limit on the size of an upload, is therefore not tested.

`OnlineIT` starts the application as it runs [online](architecture.md#online), with smaller limits. The others run it as on your own computer.

## What is tested, feature by feature

### The API

| Feature | Tests | What they prove | Not tested |
|---|---|---|---|
| Saving, opening and deleting an ad | `JobPostingControllerIT` (35), `JobPostingServiceTest` (2) | Both limits, refused texts, the same ad again, a model that fails, a new prompt, two requests at once, an ad that is already gone | |
| Deciding what an ad asks for | `PostingGroundingTest` (36) | Each rule, with examples in English and French | Whether a label is right: that is the model's word |
| Uploading a CV | `CvServiceTest` (40), `CvControllerIT` (14) | Every refusal, the same file again, names of files, many files at once | Two uploads of the same new file at once; Spring's own size limit |
| The text of a PDF | `CvTextStripperTest` (4) | One line of the text per line of the page, also with a font that glued them; the reading stops when there is too much text | CVs in columns |
| Reading a CV, and finding it again | `CvAnalysisServiceTest` (9), `CvProfileIT` (8) | A new upload replaces the profile, a failure keeps the last one, the current CV is the last uploaded, an older reading says so | |
| Deciding which skills a CV has | `ProfileGroundingTest` (14) | Names that the CV doesn't have are dropped, missed ones are added, each is kept once with its best line, invented months are taken away | Whether jobs, years and degrees are true to the CV |
| Counting experience | `ExperienceMonthsTest` (26), `CvDateTest` (13) | Overlaps, current jobs, years without months, dates that the CV doesn't have | |
| Comparing an ad with a CV | `MatchControllerIT` (16), `MatchServiceTest` (4) | The report and its row, the same report again, another CV, a new prompt, a new month, two requests at once, an ad deleted in the meantime, no call when the code settles everything, every refusal | |
| Deciding what a CV covers | `MatchGroundingTest` (67), `RequiredExperienceTest` (56), `LanguageLevelTest` (23), `FitScoreTest` (12) | Each rule: the proof, the name, the years, the languages, what is left to check, the score | Whether a line really shows the requirement: that is the model's word |
| Deciding which jobs count towards the years | `YearsOfExperienceTest` (39), `JobLinesTest` (18), `DeveloperJobsTest` (40) | What the names settle, what is asked about each job, the lines of a job, the titles of developers, when it is a knock-out | Whether two trades are the same: that is the model's word |
| Finding a name, a date or a quote in a CV | `CvTechnologiesTest` (251), `CvTextTest` (49) | Other spellings, other names, kinds of tools, words that only look like a name, quotes over two lines, ways to write a month | A name that the table doesn't have |
| Calling Mistral | `MistralProfileExtractorTest` (10), `MistralPostingExtractorTest` (5), `MistralMatcherTest` (9), `ModelPromptTest` (9) | The request, the second try with the list of problems, no retry on a wrong key, no call without a key | |
| Mistral on a bad day | `MistralClientTest` (9) | No answer in time, an answer that stops in the middle, a cut connection, nobody at that address, too many calls, a web page, nothing inside, never the right shape: always one more try, then a clean failure | |
| [Online](architecture.md#online): each visitor apart | `OnlineIT` (23), `OnlineVisitorFilterTest` (17) | Two visitors with the same ad and the same file, somebody else's ad doesn't exist, the cookie and what the database knows of it | A real browser and real HTTPS |
| Online: the limits of the day | `OnlineIT`, `OnlineDailyLimitTest` (5) | A refusal saves nothing, what is read stays open, two requests can't both take the last reading, when to come back | |
| Online: the deletion | `OnlineIT` | After a day, not before, with everything made from the texts; at the start, then every ten minutes | |
| Going online | `OnlineSettingsTest` (4), `DatabaseUrlTest` (12), `OnlineIT` | The application refuses to start with something missing, and names it; the address that a host gives, with a password that is never repeated; patience with a small database | The image: its build starts it once, and no test does. `fly.toml` |
| [The legal notice](architecture.md#the-legal-notice) | `LegalNoticeTest` (5), `OnlineIT` | The name and the address are in it, as text and never as HTML; without the page, or without a place for them, the application doesn't start; no cookie | Whether [what it says](architecture.md#the-legal-notice) is still true |
| A database from before the visitors | `SavedBeforeVisitorsIT` (5) | The ads, the CV and the report are still there; at home there is no cookie, and nothing is deleted by itself | |
| The shape of answers | One test in each of these three `Mistral…Test` classes, with `SchemaAssertions` | The schema files and the Java records have the same fields | |
| Comparing the reports with the verdicts of a person: [the eval](#the-eval) | `VerdictTest` (12), `EvalResultTest` (13), `EvalRunTest` (5) | The limits of each verdict, a gap found from a few words of the ad, the totals, the files of the example | Whether the reports are right: that is what a run of the eval shows |
| Errors | `ApiExceptionHandlerTest` (4) | An unexpected error says nothing about the inside, a refusal keeps its headers | |
| Small functions | `ContentHasherTest` (5), `ControlCharactersTest` (3), `PostingTitleExtractorTest` (7) | Their edge cases | |
| Starting | `ApiApplicationTests` (1) | The application starts and the entities match the tables | |

### The page

| Feature | Tests | What they prove | Not tested |
|---|---|---|---|
| The whole page | `App.test.tsx` (64) | Reading an ad, uploading a CV, the CV of the last visit, the report, opening and deleting an ad, late answers, errors, small screens, the link to the legal notice on each screen | The real API |
| The report | `MatchPanel.test.tsx` (17) | The order of the groups, the score, what is written when a condition isn't met, the line of the CV | |
| The saved ads | `SavedAds.test.tsx` (13) | Opening, the question before deleting, the keyboard, errors under the right line, for how long they are kept | |
| What is said about the texts | `Privacy.test.tsx` (2) | The two promises, at home and online | That the API keeps them |
| What the browser loads | `legal.test.ts` (4) | Nothing comes from another site; the legal notice has its blanks, and no script | The addresses inside the styles |
| Finding the words | `marks.test.ts` (34) | The right place for each requirement, and every place of each skill | |
| A marked text | `MarkedText.test.tsx` (15) | Selecting, filtering, showing a line, a text that looks like HTML stays text | |
| The two documents | `PostingPanel.test.tsx` (13), `CvPanel.test.tsx` (8) | Facts, "Not stated", messages | |
| Choosing a PDF | `CvUploader.test.tsx` (24) | The button, drag and drop, files dropped beside, an outdated CV | |
| Messages | `messages.test.ts` (30) | Each refusal has a sentence that helps, and only our API's own words are shown | That the API still uses the same words |
| Calls | `httpClient.test.ts` (10), `cvService.test.ts` (6), `postings.test.ts` (4), `matches.test.ts` (2) | Addresses, bodies, errors, answers without a body | |

These tests look for things the way a person does: a button by its name, a title by its text. A few look at a CSS class, when nothing else shows a
state: `is-selected` on a mark, `is-dragging` on the drop zone. One test refuses names that ad blockers hide.

### Nothing tests these

- **How well the model reads.** Every test gives it its answer. A worse prompt would pass all of them. [The eval](#the-eval) looks at whole reports, when
  somebody starts it, and has no result on real ads yet. The details were measured once, by other means:
  [how many skills are found](reading-with-a-model.md#how-many-skills-are-found) and
  [how often a match is right](reading-with-a-model.md#how-often-a-match-is-right).
- **The look.** jsdom has no layout: a broken style passes.
- **The page and the API together**, and the three Docker images, with the nginx rules in one of them.
- **Coverage.** No tool measures it, so this page gives no percentage.

## The eval

The tests say that the code works. The eval asks something else: **does a person agree with the reports?** The person judges some ads first. The
eval then makes a report for each of them, with the real model, and compares the two.

```bash
cd api
./mvnw test -Peval                                                  # your own ads
./mvnw test -Peval "-Deval.data=src/test/resources/eval-example"    # two invented ads, to try it
```

It needs Docker, and takes the key from the `.env` file at the root. It costs money: two or three calls to the model for each ad, and one for the CV. That is
why it never runs with the other tests, nor at a push. For the two invented ads, it prints this:

```text
Ad                         You      RoleLens  Score  Your gaps  Other gaps
acme-parcels               strong   strong       80  1 of 1     0
example-trucks             weak     weak          0  5 of 5     0

Same verdict: 2 of 2
  ads used to write the prompts: 1 of 1
  new ads: 1 of 1
Your gaps, found by RoleLens: 6 of 6
Other gaps, that you didn't list: 0
```

**How to read it.** A gap is a must-have that the CV doesn't show. "Your gaps" counts the ones you listed that the report points at too, and "Other
gaps" the ones that only the report has. When the two verdicts differ, the line ends with `<- another verdict`.

### Your own ads

They go in a folder named `eval-data`, beside `api`. Git ignores it, because real ads and a real CV must never enter this public repository. It has the
same files as [the example](../api/src/test/resources/eval-example/):

| File | What it holds |
|---|---|
| `ads/acme-parcels.txt` | The text of one ad, as you would paste it. One file for each ad |
| `offers.json` | What you think of each ad |
| `cv.txt` | The text of your CV. It is sent to the model, so leave out your name and your contact details |
| `reports/` | Written by the eval: everything the reports say, the differences first |

An ad in `offers.json`:

```json
{"id": "acme-parcels", "name": "Backend Developer, Java, at Acme Parcels", "verdict": "strong", "missing": ["RabbitMQ"], "seen": true}
```

| Field | What to write |
|---|---|
| `verdict` | How well the CV fits what the ad asks for: `strong`, `partial` or `weak`. `null` until you have judged the ad |
| `missing` | The gaps, each in a few words of the ad, but never the place. `[]` when there are none, `null` when you didn't look for them |
| `seen` | `true` when a prompt or a rule was written with this ad in view |

Four rules keep the result honest:

- **You judge first.** An ad without a verdict is left out, so that its report can't change your mind.
- **You answer the same question as RoleLens:** does this CV show what this ad asks for? Leave out the place, the salary and whether you would like
  the job. RoleLens doesn't judge them, and it always leaves the place to you.
- **New ads are counted apart.** A prompt does better on the ads it was written with. As soon as an ad makes you change something, its `seen` becomes
  `true`.
- **Another verdict isn't a failure.** It is what the eval is there to show. The build only fails when an ad could not be compared.

The model isn't steady, so the same run can end with one ad more or less. A difference that small proves nothing.

### The verdict of a report

A report has a score, not a verdict. [Verdict](../api/src/test/java/com/rolelens/api/job/service/Verdict.java) gives it one:

| Verdict | When |
|---|---|
| `weak` | A hard condition isn't met, or the score is under 50 |
| `strong` | The score is 75 or more, and the CV shows all the years that a must-have asks for |
| `partial` | Everything in between |

The limits were chosen before the first run, and no real verdict has confirmed them yet. This is why the rule is with the tests, and the page shows a
score only.

## Running the tests

The API tests need Docker, even `./mvnw test`, because `ApiApplicationTests` starts a database.

```bash
cd api
./mvnw verify                                # everything, one to two minutes
./mvnw test                                  # unit tests only
./mvnw test -Dtest=PostingGroundingTest      # one class

# One integration class
./mvnw verify -Dit.test=CvProfileIT -Dtest=none -Dsurefire.failIfNoSpecifiedTests=false
```

```bash
cd web
npm test                                     # everything
npx vitest run src/marks.test.ts             # one file
npm run test:watch                           # again at each change
```

On Windows, use `.\mvnw.cmd`, and in PowerShell put quotes around each `-D` option that has a dot in its name:
`"-Dit.test=CvProfileIT"`. The reports are in `api/target/surefire-reports` and `api/target/failsafe-reports`.

> **Don't set `MISTRAL_API_KEY` in the terminal where you run the API tests.** `CvControllerIT` uses the real extractor and counts on the missing
> key. With a key, it would call Mistral, and its test on a CV without a profile could fail. The eval doesn't need it there: it reads `.env`.

## Continuous integration

[ci.yml](../.github/workflows/ci.yml) runs at every push, on any branch. The first two jobs go side by side, the third one waits for both:

| Job | Steps |
|---|---|
| `api` | Java 21, `./mvnw verify`, with real PostgreSQL containers |
| `web` | Node 22, `npm ci`, `npm test`, `npm run build` |
| `deploy` | Only on `main`, and only when the variable `FLY_DEPLOY` of the repository says `true`: Fly.io builds the image and [puts it online](going-online.md#6-every-push) |

It doesn't run ESLint. The Docker images, and the legal notice, are only built by the last job.

## Adding a test

1. **A rule about ads or CVs?** A unit test on the class that holds the rule. Name it after the behaviour.
2. **A new answer of the API?** An integration test, with the fake model.
3. **A new behaviour of the page?** A test in `App.test.tsx`, or next to the component if it is only about that component.
4. **A bug?** First a test that fails because of it, then the fix.
