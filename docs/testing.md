# Testing

RoleLens has 332 automated tests: 197 for the API and 135 for the page. This guide explains what each kind of test proves, whether the
project uses BDD, how the language model is replaced, and what nothing tests yet.

## The three kinds of tests

| | Unit tests of the API | Integration tests of the API | Tests of the page |
|---|---|---|---|
| **Question** | Is this class right? | Do the parts work together, from the HTTP request to the row? | Does the page do what the person expects? |
| **Number** | 153 | 44 | 135 |
| **Names** | `…Test`, `…Tests` | `…IT` | `*.test.ts`, `*.test.tsx` |
| **What is real** | One class, or a few | Spring, the controllers, the services, PostgreSQL | The React components |
| **What is replaced** | Repositories, model | The model | The network calls |
| **Tools** | JUnit, AssertJ, Mockito | The same, plus MockMvc and Testcontainers | Vitest, Testing Library, jsdom |
| **Run by** | Maven Surefire | Maven Failsafe | `npm test` |

There is no end-to-end test: nothing opens a browser on the real page with the real API behind it.

## Does RoleLens use BDD?

**Not as a tool, only as a way of writing.** There is no Cucumber, no Gherkin, no `.feature` file and no step definition in the project.

**What BDD is.** Behaviour-driven development starts from examples of what the application must do, written in words that everybody on the
team understands: *given* a situation, *when* something happens, *then* this is the result. Gherkin is a language for these sentences.
Cucumber is a tool that connects each sentence to code, the *step definition*, and runs it.

**What RoleLens keeps from it.** Tests describe a behaviour, not a method. The sentence is the name of the test:

- `refusesATextTooShortToBeAnAd`
- `readsARefusedTextAgainBecauseTheModelCanBeWrong`
- `it("removes the previous CV when the next upload fails, so a stale result is never shown")`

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

No test calls Mistral. A real call is slow, costs money, and can answer differently each time, so a test could fail without any mistake in the
code. The model is replaced at two places:

```mermaid
flowchart LR
    service["Services"] --> extractor["PostingExtractor<br/>ProfileExtractor"]
    extractor --> mistral["MistralClient"]
    mistral --> http["HTTP"]
    http --> real["Mistral API"]
    fake1["FakePostingExtractor<br/>FakeProfileExtractor"] -. "integration tests<br/>cut here" .-> extractor
    fake2["MockRestServiceServer"] -. "tests of the client<br/>cut here" .-> http
```

**How to read it.** The integration tests replace the whole extractor and give ready answers: they test what the app does with a reading. The tests
of the client replace only the network: they test the request, the retry and the checks on the answer.

| Replaced | By | Where |
|---|---|---|
| The model, for the whole app | `FakePostingExtractor`, `FakeProfileExtractor`, marked `@Primary` so that Spring prefers them | [support/](../api/src/test/java/com/rolelens/api/support/) |
| The Mistral server | `MockRestServiceServer` | `MistralPostingExtractorTest`, `MistralProfileExtractorTest` |
| The database, in unit tests | Mockito mocks of the repositories | `CvServiceTest`, `JobPostingServiceTest`, `CvAnalysisServiceTest` |
| Today's date | `Clock.fixed` | `CvAnalysisServiceTest` |
| The API, for the page | `vi.mock` on `uploadCv`, `createPosting` and `listPostings` | [App.test.tsx](../web/src/App.test.tsx) |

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

**How to read it.** The three integration classes and `ApiApplicationTests` have different settings, so each starts its own application and its own
container: four in a full run. `MockMvc` gives the request to Spring directly, without a real network. What belongs to the web server itself, such as its
limit on the size of an upload, is therefore not tested.

## What is tested, feature by feature

### The API

| Feature | Tests | What they prove | Not tested |
|---|---|---|---|
| Saving an ad | `JobPostingControllerIT` (27), `JobPostingServiceTest` (2) | Both limits, refused texts, the same ad again, a model that fails, a new prompt, two requests at once | |
| Deciding what an ad asks for | `PostingGroundingTest` (35) | Each rule, with examples in English and French | Whether a label is right: that is the model's word |
| Uploading a CV | `CvServiceTest` (31), `CvControllerIT` (14) | Every refusal, the same file again, names of files | Two uploads of the same new file at once; Spring's own size limit |
| Reading a CV | `CvAnalysisServiceTest` (7), `CvProfileIT` (3), `ProfileGroundingTest` (10) | Skills without proof are dropped, a new upload replaces the profile | Whether jobs and dates are true to the CV |
| Counting experience | `ExperienceMonthsTest` (16), `CvDateTest` (13) | Overlaps, current jobs, years without months | |
| Calling Mistral | `MistralProfileExtractorTest` (8), `MistralPostingExtractorTest` (5), `ModelPromptTest` (7) | The request, the second try with the list of problems, no retry on a wrong key, no call without a key | Status `429`, no answer in time, an answer that isn't JSON |
| The shape of answers | `MistralPostingExtractorTest.theSchemaMatchesTheRecords` | The schema file for ads and the Java records say the same thing | The same check for CVs |
| Errors | `ApiExceptionHandlerTest` (3) | An unexpected error says nothing about the inside | |
| Small functions | `ContentHasherTest` (5), `ControlCharactersTest` (3), `PostingTitleExtractorTest` (7) | Their edge cases | |
| Starting | `ApiApplicationTests` (1) | The application starts and the entities match the tables | |

### The page

| Feature | Tests | What they prove | Not tested |
|---|---|---|---|
| The whole page | `App.test.tsx` (38) | Reading an ad, uploading a CV, errors, saved ads, small screens | The real API |
| Finding the words | `marks.test.ts` (16) | The right place for each finding | |
| A marked text | `MarkedText.test.tsx` (9) | Selecting, filtering, a text that looks like HTML stays text | |
| The two documents | `PostingPanel.test.tsx` (12), `CvPanel.test.tsx` (7) | Facts, "Not stated", messages | |
| Choosing a PDF | `CvUploader.test.tsx` (20) | The button, drag and drop, files dropped beside | |
| Messages | `messages.test.ts` (17) | Each refusal has a sentence that helps | That the API still uses the same words |
| Calls | `httpClient.test.ts`, `postings.test.ts`, `cvService.test.ts` (16) | Addresses, bodies, errors | |

These tests look for things the way a person does: a button by its name, a title by its text. A few look at a CSS class, when nothing else shows a
state: `is-selected` on a mark, `is-dragging` on the drop zone. One test refuses names that ad blockers hide.

### Nothing tests these

- **How well the model reads.** Every test gives it its answer. A worse prompt would pass all of them.
- **The look.** jsdom has no layout: a broken style passes.
- **The page and the API together**, and the Docker images with the nginx rules.
- **Coverage.** No tool measures it, so this page gives no percentage.

## Running the tests

The API tests need Docker, even `./mvnw test`, because `ApiApplicationTests` starts a database.

```bash
cd api
./mvnw verify                                # everything, about a minute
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
> key. With a key, it would call Mistral, and its test on a CV without a profile could fail.

## Continuous integration

[ci.yml](../.github/workflows/ci.yml) runs at every push, on any branch, in two jobs side by side:

| Job | Steps |
|---|---|
| `api` | Java 21, `./mvnw verify`, with real PostgreSQL containers |
| `web` | Node 22, `npm ci`, `npm test`, `npm run build` |

It doesn't run ESLint, doesn't build the Docker images and doesn't deploy anything.

## Adding a test

1. **A rule about ads or CVs?** A unit test on the class that holds the rule. Name it after the behaviour.
2. **A new answer of the API?** An integration test, with the fake model.
3. **A new behaviour of the page?** A test in `App.test.tsx`, or next to the component if it is only about that component.
4. **A bug?** First a test that fails because of it, then the fix.
