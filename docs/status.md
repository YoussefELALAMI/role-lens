# Status

What works, what is half done, what doesn't exist, and what is fragile. Written on 27 December 2026 from the code itself, after running the app and its tests, and updated on 29 December 2026.

**In one sentence:** RoleLens reads a job ad and a CV, shows what it found in their own words, and says what the CV covers, with a score and the line that proves it.

## Overview

**Done** means that it works from the page to the database and has tests. **Partial** means that a part of it is missing or not used. **Not started** means that there is no
code, even if a folder, a column or a constant is waiting for it.

| Area | Current status | Implementation | Remaining work |
|---|---|---|---|
| Reading a job ad | Done | `JobPostingService`, `PostingAnalysisService`, `PostingGrounding` | Check the years and the remote work against the ad |
| Reading a CV | Done | `CvService`, `CvAnalysisService`, `ProfileGrounding`, `useCv.ts` | Check jobs, years, education and languages as soon as they are read |
| Showing a result | Done | `App.tsx`, `marks.ts`, `MarkedText.tsx` | Give a result an address: reloading the page goes back to the start |
| Saved ads | Done | `JobPostingService`, `SavedAds.tsx`: list, open, delete | |
| Match between an ad and a CV, and its score | Done | `MatchService`, `MistralMatcher`, `MatchGrounding`, `YearsOfExperience`, `FitScore`, `useMatch.ts`, `MatchPanel.tsx` | Fewer lines that only come close: see [Known problems](#known-problems). A verdict in one word: its [rule](testing.md#the-verdict-of-a-report) is only in the tests |
| What an ATS sees | Partial | The text of the PDF, in `CvPanel.tsx` | Checks on that text: `atsView` is always `null` and `atsFindings` always empty |
| Advice on the CV | Not started | None | Comes after the match |
| Mock interview | Not started | None | |
| Browser extension | Not started | `extension/` holds a README only | |
| Accounts | Not started | None. Online, a cookie opens the space of each browser | Sign-in, to find a space again from another browser |
| Limits and deletion | Done online, partial at home | `OnlineDailyLimit`, `DailyDeletion`. In both: a saved ad can be deleted, with its reports | A way to delete a CV from the page |
| Quality of the model's readings | Partial | [The eval](testing.md#the-eval) compares whole reports with the verdicts of a person: `MatchEvalTest`, `Verdict`. [The skills](reading-with-a-model.md#how-many-skills-are-found) and [the match](reading-with-a-model.md#how-often-a-match-is-right) were measured once, outside the repository | Verdicts on real ads, and a first result |
| Automated tests | Done, with gaps | 932 for the API, 239 for the page | [What nothing tests](testing.md#nothing-tests-these) |
| Continuous integration | Done | `.github/workflows/ci.yml` | ESLint. The Docker image is only built when it goes online |
| Running on one computer | Done | `docker-compose.yml` | |
| Online version | Ready, not published | [Dockerfile](../Dockerfile), [fly.toml](../fly.toml), the profile `online`: a space for each browser, everything deleted after a day, two limits a day | An account at Fly.io and a legal notice: see [Before it goes online](#before-it-goes-online) |

**Next steps planned:** publish it; judge real ads, run the eval on them, and read each difference.

## Known problems

Each was seen while running the app or by reading the code, as noted.

| Problem | Effect | How it is known |
|---|---|---|
| The model isn't steady, even at temperature 0 | It misses a name in one reading and gives it in the next. The code adds the technologies that it knows, so the list changes less, but it can still change | Tested |
| A certificate can be missing | Three out of the ones tried, when they have a section or a line of their own | [Measured](reading-with-a-model.md#how-many-skills-are-found) |
| A few names in the list are not what everybody calls a skill | A language exam, "runbooks" | [Measured](reading-with-a-model.md#how-many-skills-are-found) |
| `yearsRequired` and `remote` of an ad are not checked against it | A wrong value would be shown as a fact. A match reads the years in the requirement itself, but uses `remote` to say whether the place matters | Read in `PostingGrounding` |
| Jobs, years, education and languages of a CV are not checked when they are read | They are stored as they are. A match uses the jobs and the languages, and checks first that the years are in the CV | Read in `ProfileGrounding` and `ExperienceMonths`, seen in the example |
| In a match, the model accepts lines that only come close | "Microservices" can be covered by services made with Spring Boot. On ads never seen before, about one status in 18 wasn't the expected one | [Measured](reading-with-a-model.md#how-often-a-match-is-right) |
| A match only knows the tools of its table | Another tool that does the same job is missing, instead of partly covered | Read in `TechnologyNames` |
| A match counts the years from the jobs that the model found in the CV | A job that it missed makes the total too low, and can give a false knock-out | Read in `YearsOfExperience` |
| The model finds it hard to tell close trades apart | When the names don't settle it, a job can count as close by mistake, or be left out. On new ads, about one label in six was wrong, and 5 statuses out of 108 | [Measured](reading-with-a-model.md#how-often-a-match-is-right) |
| An ad that asks for the same thing in two ways | It counts twice in the score | Seen in trials |
| Two uploads of the same new CV at the same moment | The second would get a `500`. The next try works | Read in `CvService`, not tested |
| A CV over 5 MB sent straight to the API | "Maximum upload size exceeded" instead of the app's own sentence. The page stops such files before | Tested |

## Limits

- **One shared space at home.** With `docker-compose.yml`, everybody who reaches the app sees the same saved ads, and the last CV uploaded.
- **One CV at a time.** The page and the match use the last CV uploaded. An earlier one is still stored, and comes back only when its file is uploaded again.
- **A CV can't be deleted** from the page. Online, it goes after a day.
- **A CV read by an earlier version must be uploaded again.** The PDF isn't kept, so the app can't do it alone. The page says so.
- **PDF only**, with text in it: a scan is refused, and so is a Word file.
- **English and French.** The rules and their tests are written for these two languages. Others may work, but nobody has checked.
- **The model must answer while the person waits**, for a minute at most, or two for a match that makes two calls.
- **The list of saved ads is sent whole.** With thousands of ads, it would need pages.

## Technical debt

**Code that nothing uses**

- `PostingResponse.LatestReportSummary`, and two lines in comments around it.
- `web/src/components/Postings.tsx`, an empty file.
- Lombok, in `pom.xml`: no class imports it.
- `Source.PAGE`, `GREENHOUSE` and `LEVER`; the columns `cv.links` and `cv.language`.
- Stored and never read: `cv.page_count`, `cv_profile.experience_months`, and in `job_posting` the columns `source`, `source_url`, `language` and `location`. In `match_report`, `fit_score`,
  `unverified_quotes`, `model` and the two versions are kept on purpose, to look at them in the database.

**Comments that are out of date**

- `PostingTitleExtractor` says that the real extraction isn't built. It is, and the title is now provisional.
- `CvControllerIT` calls the analysis a stub. It is real; the test only has no key.

**The same thing written twice**, with nothing to keep both equal

- What a word is: `Words` in Java, `marks.ts` in TypeScript.
- The refusals of a CV: `CvService`, and `messages.ts`, which finds them by their exact words.
- The types of the API: Java records, and TypeScript types written by hand.
- The size limits: see [the table](architecture.md#configuration).

**Small differences**

- PostgreSQL 17 in Docker Compose, `postgres:latest` in the tests.
- Node 22 in CI, Node 24 in the Docker image.
- Two ways to make ids and two ways to store fingerprints: see [database](database.md#from-java-to-the-tables).
- `MistralClient` also pauses after its last try, for nothing.
- `api/mvnw` is not marked as executable in Git, so CI and new copies need `chmod +x`.
- The name, the description and the licence are empty in `pom.xml`.

## Before it goes online

[The online version](architecture.md#online) works, and can be tried at home with one command. Its host is chosen, Fly.io, and the settings and the job that
publishes `main` are written. The image was tried at home with the limits of its machine, but nothing has run at Fly.io yet. What is left before strangers can use it:

- **An account at Fly.io,** with a machine, a database and two secrets. [Going online](going-online.md) has the commands.
- **Two settings of the account at Mistral.** One is a spending limit. The other decides whether the texts may be used to train models: when it is on, the
  page must say so, or it must be turned off first.
- **A legal notice.** In France, a site must say
  [who is responsible for it and who hosts it](https://www.cnil.fr/fr/cnil-direct/question/les-mentions-legales-sur-un-site-web-est-ce-obligatoire). It must also
  [tell people more about their data](https://cnil.fr/fr/node/489) than the two sentences of the page do: whom to write to, why the texts are read, and what their
  rights are.

### What the online version doesn't do

- **It can't tell a crowd from one person who insists.** There is no limit by address. Somebody who deletes the cookie each time can use up the readings
  of everybody, until midnight. The bill stays bounded.
- **It needs its cookie.** A browser that refuses it gets an empty space at each request: the ad is read, then nothing finds it again.
- **It can be kept busy.** A PDF made on purpose to be slow takes seconds of work, before any limit counts it. Three of them hold back the CVs of
  the others, who are asked to try again after 30 seconds.
- **It is slow just after each deployment.** In a trial, a CV took 21 seconds instead of 3 to 5, because
  [a new machine slows down after five seconds of work](architecture.md#a-start-on-a-slow-processor).
- **It has one machine.** When its computer breaks, RoleLens is offline until the host repairs it.
- **It doesn't hide the texts from whoever runs it.** They are not encrypted in the database.
- **It loads its fonts from Google**, which sees the address of each visitor.

## Documentation

This folder, the READMEs and the comments in the code are the documentation. Two things are missing: a description of the API that a tool can read, such as OpenAPI, and the decision
records themselves, which are kept outside the repository and only summed up in [decisions](decisions.md).

## Suggestions

**This part is an opinion.** Everything above can be checked in the code; this can't. None of it is planned.

Small changes that would prevent a real problem:

1. Handle two uploads of the same CV as `JobPostingService.insert` does for ads.
2. Compare how Java and TypeScript cut a text into words, in a test: the marks on the page depend on it.
3. Use the same version of PostgreSQL in the tests and in Docker Compose.
