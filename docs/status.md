# Status

What works, what is half done, what doesn't exist, and what is fragile. Written on 26 December 2026 from the code itself, after running the app and its tests.

**In one sentence:** RoleLens reads a job ad and a CV and shows what it found in their own words, but it doesn't compare them yet.

## Overview

**Done** means that it works from the page to the database and has tests. **Partial** means that a part of it is missing or not used. **Not started** means that there is no
code, even if a folder, a column or a constant is waiting for it.

| Area | Current status | Implementation | Remaining work |
|---|---|---|---|
| Reading a job ad | Done | `JobPostingService`, `PostingAnalysisService`, `PostingGrounding` | Check the years and the remote work against the ad |
| Reading a CV | Partial | `CvService`, `CvAnalysisService`, `ProfileGrounding` | Check jobs, dates, education and languages; use them |
| Showing a result | Done | `App.tsx`, `marks.ts`, `MarkedText.tsx` | Give a result an address: it is lost when the page reloads |
| Saved ads | Partial | `GET /api/postings`, `SavedAds.tsx` | Open an ad, delete an ad |
| What an ATS sees | Partial | The text of the PDF, in `CvPanel.tsx` | Checks on that text: `atsView` is always `null` and `atsFindings` always empty |
| Match between an ad and a CV | Not started | None. It needs the two readings above, which exist | The comparison, its storage, its screen |
| Score and advice | Not started | None | Comes after the match |
| Mock interview | Not started | None | |
| Browser extension | Not started | `extension/` holds a README only | |
| Accounts | Not started | None | Sign-in, one space per person |
| Limits and deletion | Not started | None | A limit on calls, a way to delete an ad or a CV |
| Quality of the model's readings | Not started | None | A set of examples with expected results, and a score |
| Automated tests | Done, with gaps | 197 for the API, 135 for the page | [What nothing tests](testing.md#nothing-tests-these) |
| Continuous integration | Done | `.github/workflows/ci.yml` | ESLint and the Docker images |
| Running on one computer | Done | `docker-compose.yml` | |
| Online version | Not started | None | Hosting, HTTPS, secrets, backups, and the points under [Before it goes online](#before-it-goes-online) |

**In development now:** nothing. Reading ads and the new look of the page were finished on 26 December 2026. The next
planned step is the match.

## Known problems

Each was seen while running the app or by reading the code, as noted.

| Problem | Effect | How it is known |
|---|---|---|
| The line endings of the prompt files are not fixed. Git can turn them into Windows ones on a new copy of the project | The model gets other instructions under the same version, and answers differently: one ad gave another list of requirements in 4 readings out of 4 | Tested |
| The model isn't steady, even at temperature 0 | The same CV gave 10, 9 and 10 skills in three uploads | Tested |
| A skill that only stands in a list can be dropped | Docker and Git were missing for a CV that names them | Tested |
| `yearsRequired` and `remote` of an ad are not checked against it | A wrong number would be shown as a fact | Read in `PostingGrounding` |
| Jobs, dates, education and languages of a CV are not checked | They are stored, and the months of experience come from them. Not shown yet | Read in `ProfileGrounding`, seen in the example |
| Two uploads of the same new CV at the same moment | The second would get a `500`. The next try works | Read in `CvService`, not tested |
| A CV over 5 MB sent straight to the API | "Maximum upload size exceeded" instead of the app's own sentence. The page stops such files before | Tested |

## Limits

- **One shared space.** Everybody who reaches the app sees the same saved ads.
- **Nothing can be opened again or deleted** from the page.
- **PDF only**, with text in it: a scan is refused, and so is a Word file.
- **English and French.** The rules and their tests are written for these two languages. Others may work, but nobody has checked.
- **The model must answer while the person waits**, for a minute at most.
- **The list of saved ads is sent whole.** With thousands of ads, it would need pages.

## Technical debt

**Code that nothing uses**

- `PostingResponse.LatestReportSummary`, and two lines in comments around it.
- `web/src/components/Postings.tsx`, an empty file.
- The `ObjectMapper` of `CvService`.
- Lombok, in `pom.xml`: no class imports it.
- `Source.PAGE`, `GREENHOUSE` and `LEVER`; the columns `cv.links` and `cv.language`; the index `cv_newest`.
- `cv_profile.experience_months` and `cv.file_name`, stored and never read.

**Comments that are out of date**

- `PostingTitleExtractor` says that the real extraction isn't built. It is, and the title is now provisional.
- `CvControllerIT` calls the analysis a stub. It is real; the test only has no key.
- `JobPostingControllerIT` says that all integration tests share one database. Each class has its own.

**The same thing written twice**, with nothing to keep both equal

- What a word is: `PostingGrounding` in Java, `marks.ts` in TypeScript.
- The refusals of a CV: `CvService`, and `messages.ts`, which finds them by their exact words.
- The types of the API: Java records, and TypeScript types written by hand.
- The size limits: see [the table](architecture.md#configuration).
- The answer expected for a CV: `cv-profile.schema.json`, and the record `CvProfile`. For ads, a test compares them.

**Small differences**

- PostgreSQL 17 in Docker Compose, `postgres:latest` in the tests.
- Node 22 in CI, Node 24 in the Docker image.
- Two ways to make ids and two ways to store fingerprints: see [database](database.md#from-java-to-the-tables).
- `MistralClient` also pauses after its last try, for nothing.
- `api/mvnw` is not marked as executable in Git, so CI and new copies need `chmod +x`.
- The name, the description and the licence are empty in `pom.xml`.

## Before it goes online

These are facts about the application as it is. Each would matter as soon as someone else can reach it:

- no sign-in, and one space for everybody;
- no limit on the number of calls, which cost money;
- no way to delete a CV, which is personal data, and no automatic deletion;
- no HTTPS in the nginx configuration;
- a database password written in the repository, and a database port open on the computer.

## Documentation

This folder, the READMEs and the comments in the code are the documentation. Two things are missing: a description of the API that a tool can read, such as OpenAPI, and the decision
records themselves, which are kept outside the repository and only summed up in [decisions](decisions.md).

## Suggestions

**This part is an opinion.** Everything above can be checked in the code; this can't. None of it is planned.

Small changes that would prevent a real problem:

1. Fix the line endings of the prompt files with one line in `api/.gitattributes`: `src/main/resources/prompts/* text eol=lf`.
2. Check the dates of a CV and the years of an ad before the match relies on them.
3. Handle two uploads of the same CV as `JobPostingService.insert` does for ads.
4. Compare the CV's schema with its record in a test, as for ads.
5. Use the same version of PostgreSQL in the tests and in Docker Compose.
