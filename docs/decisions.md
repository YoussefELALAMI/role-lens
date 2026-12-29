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
- **Price.** What the code must know is written by hand: the rules, and a table of names. And the check doesn't cover everything: see
  [what it can't see](reading-with-a-model.md#what-the-check-cant-see).

### An ad is checked word by word, a CV name by name

- **Choice.** Every word of a requirement must be somewhere in the ad. The words of a skill must follow each other in the CV, and the code finds the line that shows it.
- **Why.** The Javadoc of `PostingGrounding` gives it for ads: "Git, Docker and Kubernetes" must give three requirements, and none of them is a sentence of the ad. A skill is a
  name, so it can be looked for as it is.
- **Instead of:** a line copied by the model as the proof of each skill, which was the rule until 27 December 2026. For a skill that stands in a list, the model often gave the bare
  name instead of the line, and the skill was dropped although the CV names it.
- **Price.** Two rules to know. The one for ads can't tell that words come from different places. The one for CVs says that a name is there, not that the person used it: the line shown
  beside it lets the reader judge.

### A table of usual names

- **Choice.** [TechnologyNames](../api/src/main/java/com/rolelens/api/job/utilities/TechnologyNames.java) knows the usual names of technologies: other spellings, the tools of each kind, the
  ones that do the same job. It completes the skills of a CV and compares the names in a match.
- **Why.** The model misses a name now and then: some in one reading out of three, others in all of them. A table gives the same answer every time.
- **Instead of:** asking the model twice and putting the answers together (twice the price, and still no guarantee); only longer instructions (tried: more names found in some CVs, fewer in
  others).
- **Price.** It must be kept up to date by hand, and it only helps for the names it has. A name that means something else too, such as "Go" or "Express", needs a rule of its own.

## The model

### Mistral, model `mistral-small-2603`

- **Choice.** One model, called over HTTPS (ADR-002).
- **Why.** CVs are personal data. In the record, Mistral was the only candidate that processes them in the European Union by default, with enough quality and speed and a low
  price.
- **Instead of:** a larger Mistral model, or the models of Anthropic or OpenAI. They stay possible: only
  [MistralClient](../api/src/main/java/com/rolelens/api/job/service/MistralClient.java) knows the format of the request, and the services only know three interfaces. The record asked
  for such interfaces for that reason.
- **Price.** The app depends on an outside service. The record planned a larger model for the hard cases; the code has one model.

### Spring's own HTTP client, no AI library

- **Choice.** `RestClient` sends the request. One class of about 260 lines handles the schema, the second try and the logs.
- **Why.** Not written. ADR-002 preferred Mistral's own client or Spring AI.
- **What it gives.** No extra dependency, a request that can be read in one place, and tests with a fake server.
- **Price.** What a library would bring must be written by hand.

### A strict schema, then a check in Java

- **Choice.** Mistral gets a JSON schema, and Bean Validation checks the answer again. A wrong answer gets one more try with the list of problems.
- **Why.** ADR-002 asked for an answer in JSON every time, a strict check on our side and a single retry. The schema can't express every rule, such as the order of two dates.
- **Instead of:** asking for "JSON" in the prompt and repairing what comes back.
- **Price.** The shape is written twice, in the schema and in the records. A test keeps them equal, for ads, CVs and matches.

## The workflow

### The answer comes in the same request

- **Choice.** The browser waits while the model reads.
- **Why.** For a CV, the first design gives the reason: one call to the model, from a page that stays open. For an ad, it planned an answer at once (`202`) and a job in the
  background, because the ad would come from the popup of an extension, which closes at any click, and because it expected a match to need more calls. The extension doesn't exist yet, and the
  match needs two calls at most, so everything is answered in the same request.
- **What it gives.** One request, one answer. No queue, no status to ask for again and again, nothing to resume after a restart.
- **Price.** The person waits, usually a few seconds. The worst case is a match whose two calls both need a second try: two minutes. The web server must allow it
  (`proxy_read_timeout 130s`). A report that needs many calls would be too slow for this.

### Saved first, and no transaction around the model

- **Choice.** The ad or the CV is saved before the model is called, and `create` has no `@Transactional`.
- **Why.** The comment says it: the model can take a minute, and a database connection must not be held for that long. Saving first also means that a failure loses nothing.
- **Price.** Two writes instead of one, so a row can stay `PENDING`. Pasting the ad again repairs it.

### The same ad gives the same row

- **Choice.** A SHA-256 fingerprint of the cleaned text finds the ad again, and its findings are reused.
- **Why.** No second call for the same question, and no double in the list.
- **Price.** One changed word makes a new ad. The CV works in the same way on the bytes of the file, but it is read again at each upload.

### Ads are pasted, never fetched

- **Choice.** The person copies the text of the ad.
- **Why.** ADR-001 compared three ways. Large job boards forbid automated reading in their terms. A paste is always allowed, works with every site and doesn't break when a site
  changes, so it got the best score.
- **Instead of:** reading ads from company career sites, with an extension or through the public job APIs of Greenhouse and Lever. The record planned this too, with the paste as the way
  that always works. Only the paste is built. `Source` has values for the others (`PAGE`, `GREENHOUSE`, `LEVER`), and nothing uses them.
- **Price.** A copy and a paste for each ad, often with menus and cookie banners in the text. The prompt has a rule for that.

## The match

### The code compares first, the model answers the rest

- **Choice.** The code settles what it can compare by itself: the names of technologies, the levels of languages, the years. For the rest, the model gives a line of the CV and a few
  words of it, and Java looks for them.
- **Why.** The first prompt asked for the verdict and got wrong ones, such as Node.js covered by Spring Boot. A comparison in Java gives the same result every time, and has a test.
- **Instead of:** the verdict with a quote, which was tried first; a separate list in the answer for the technologies, which the model mixed up with the other one in 31 answers out of 51;
  or Java alone, which can't tell that "Wrote integration tests" shows "write automated tests".
- **Price.** A table to keep up to date: other names, the tools of each kind, and which ones do the same job. Another tool that isn't in it counts for nothing, even when it does the
  same job.

### The text of the CV, not its profile

- **Choice.** The requirements are compared with the whole text. The profile only gives the jobs, and the languages with their levels.
- **Why.** The profile has the names of the skills. The text also says what was done with them, and every quote can be checked in it.
- **Price.** The CV is sent once more, contact details included.

### Weights by kind of requirement

- **Choice.** Experience, a degree or a language counts 2, a technology or something to know 1.5, a plus 1.
- **Why.** An ad rarely says which must-have matters most, and its kind is already known. The same ad always gets the same weights.
- **Instead of:** asking the model how much each one matters, or giving them all the same weight.
- **Price.** It is a rule of thumb. For some jobs, a language matters less than the main technology.

### Only the jobs of the right kind count

- **Choice.** When an ad asks for a number of years, each job of the CV is compared with it on its own. The names settle it when they can, and the model answers the rest, in a second call.
- **Why.** All the jobs used to be added up, so two years of Java covered "2 years of Python". On new ads, the change took the statuses that weren't the expected ones from 25 or more out of 108 to 5
  ([the measure](reading-with-a-model.md#how-often-a-match-is-right)).
- **Instead of:** the jobs in the same list as the other requirements, in one call, which changed the answers about the others; or a table of trades, like the one of technologies: a first draft was
  wrong about 28 jobs out of 162, and there are too many ways to name a trade.
- **Price.** About two seconds more when the second call is needed. And the model still finds it hard to tell close trades apart.

### Under half of the years is a knock-out

- **Choice.** All the years asked for: covered. Half or more: partly covered. Under half: a knock-out, shown apart from the score, but only when all the jobs of the CV together are under half. When
  there would be enough years with the other jobs, the requirement is missing.
- **Why.** With 3 years, an ad that asks for 4 is still worth a try: that gap should cost points, not rule the ad out. A knock-out tells people not to apply, so it needs certainty: dates that the CV
  has, in their most generous reading. Which jobs are of the right kind is less certain: a job can leave out a language that it used, and the model can be wrong about a trade.
- **Instead of:** a knock-out as soon as one month is missing, or never; or as soon as the jobs of the right kind are under half: of the 49 knock-outs that this would have added in the trials,
  12 were open to discussion.
- **Price.** Half is a line drawn by hand: 2 years for 4 is partly covered, and 1 year 11 months is a knock-out. And three years as a cook don't rule anybody out of a job that asks for three years in
  accounting: they are only missing.

### An eval that a person starts

- **Choice.** A person judges real ads, in files that git ignores. Then one command makes the reports with the real model, and compares. It is a JUnit test with the tag `eval`, left out of
  the normal build ([testing](testing.md#the-eval)).
- **Why.** The other tests replace the model, so they can't say whether its reports are right. As a test of the API, the eval goes through the same services as the app.
- **Instead of:** a run at each push, which would cost money every time, and could change its result without any change in the code; or an expected status for each requirement, which shows
  more precisely what is wrong, but takes much longer to write.
- **Price.** It runs only when somebody thinks of it. And a report has a score, not a verdict, so a rule must turn one into the other, with limits drawn by hand.

## The data

### PDFBox extracts the text of the CV

- **Choice.** The API extracts the text with PDFBox, and the model reads that text (ADR-003).
- **Why.** Applicant tracking systems (ATS) also start from the text of a PDF, so the page can show what they get. A model that sees the PDF could understand a CV that they can't.
- **Instead of:** Apache Tika, which also reads Word files but is bigger and has the same problem with the order of the text; or sending the PDF to the model, which would give no text to
  show and nothing to check the quotes against.
- **Price.** A CV in columns can come out in a strange order, and a scan has no text at all. PDFBox's own order is kept on purpose: the record warns that sorting the text by position can
  mix two columns line by line. With some fonts, it also glued two lines into one. `CvTextStripper`, a small class on top of PDFBox, corrects that.

### The PDF is not kept

- **Choice.** Only the text, the name and the fingerprint of the file are stored.
- **Why.** ADR-003 planned to keep the file, and the first design changed that: everything the page shows comes from the text, the person still has the file, and without it
  there is no photo to protect.
- **Price.** When the extraction improves, the person must upload the CV again. The page says so when an older prompt read the CV.

### Findings as JSON documents, in PostgreSQL

- **Choice.** `extracted`, `profile` and `result` are `jsonb` columns.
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
- **Price.** The definition of a word exists twice, in `Words.WORD` and in `splitWords`. If one changes, the other must follow, and no test compares them.

### The report beside the CV

- **Choice.** On a wide screen, the report takes the place of the ad, on the left, and the CV stays on the right. A switch brings the ad back.
- **Why.** The report is about the CV: a click on a requirement shows the line that proves it, without losing the report.
- **Instead of:** a report over the whole page, easier to scan, but with the CV on another screen; or notes in the margin of the ad, where the missing points would be spread along
  the text.
- **Price.** The ad and its report are never on screen together. On a phone, the three views show one at a time.

### The comparison starts by itself

- **Choice.** No button: as soon as there are an ad and a CV, the page asks for the report.
- **Why.** It is what the person came for. The same comparison costs nothing the second time, because the report is saved.
- **Instead of:** a button "Compare", which was missing at first: the API could compare, and nothing on the page said so.
- **Price.** One or two calls to the model for each new pair of an ad and a CV, even if nobody reads the report.

### One page, React alone, plain CSS

- **Choice.** No router, no state library, no component library.
- **Why.** Not written. With one screen, there is no address to manage and no state to share between distant components.
- **Price.** A result has no address: reloading the page goes back to the start, and a report can't be shared with a link. A saved ad can still be opened from the list.

### One address for the page and the API

- **Choice.** nginx, or Vite in development, passes `/api` on. Online, the API serves the page by itself.
- **Why.** Written in `nginx.conf`: the browser only talks to one origin, so there is no CORS to configure.
- **Price.** The same rule is in two files, one for each server.

### The typefaces are files of the page

- **Choice.** The repository has the files of the two typefaces, as Google Fonts serves them.
- **Why.** Loaded from Google, they gave it the address of each visitor. The legal notice says that nothing follows them.
- **Instead of:** the fonts of each computer, which would change the look from one to the next.
- **Price.** 508 KB in the repository, and a newer version is copied by hand. A browser takes about 170 KB of them for English or French.

## Online

The reasons of this part are in the comments of the classes named here. How it works is in [architecture](architecture.md#online).

### A space for each browser, without an account

- **Choice.** The page gives each browser a cookie with a random secret. Every ad and every CV belongs to the fingerprint of a secret.
- **Why.** Anyone with the link must be able to try RoleLens at once, and nobody may open the CV of somebody else.
- **Instead of:** accounts, which need passwords, emails and a way to get them back, for texts that stay one day; or a secret in the address of the
  page, which ends up in histories and in shared links.
- **Price.** The space can't follow a person to another browser. Whoever uses the same browser sees the same space. A browser that refuses cookies gets an
  empty space at each request.

### Everything goes after a day

- **Choice.** An ad or a CV is deleted a day after it was given. The day is written in the code, not in a setting.
- **Why.** The best protection of a CV is not to have it any more. The page promises a day, and a setting could make it lie.
- **Instead of:** a longer time, or a button to delete everything. Without an account, few people would come back to press it.
- **Price.** A visitor who comes back two days later starts again.

### Two limits a day, counted in the database

- **Choice.** 25 readings for each visitor, and 100 for everybody together. The count is taken before the model is asked, whatever happens next.
- **Why.** Each reading costs money, and a visitor who deletes the cookie becomes a new one. So the first limit shares fairly, and only the second one
  bounds the bill.
- **Instead of:** a limit by address, which would block everybody behind the same office or school; or a count in memory, which would start again at
  each restart.
- **Price.** One person who insists can use up the day of everybody. The numbers were chosen for the price of a demo, not measured on real visitors.

### One image, with its profile inside

- **Choice.** One image has the page and the API, and always starts with the profile `online`.
- **Why.** If the profile were a setting of the host and somebody forgot it, all the visitors would share the same CV. For the same reason, the
  application refuses to start when a setting is missing, instead of using the values made for a computer.
- **Instead of:** two containers like on your own computer, which cost twice as much memory and need nginx between them.
- **Price.** Two Dockerfiles for the page, and the page can't be published without the API.

### The legal notice is a page without scripts, filled by the server

- **Choice.** The notice is plain HTML with two blanks. The API writes a name and an address in them when it starts, and doesn't start without them.
- **Why.** A notice must open even when the rest fails. And the code is public: it doesn't have to say who runs one copy of it.
- **Instead of:** a view of the React page, which would ask the API for the name, and need a message for when that fails; or the name written in the code.
- **Price.** A second page to keep in the style of the first one. Only the build of the image makes it, so the tests at each push don't see it finished.

### Fly.io, with one small machine in Frankfurt

- **Choice.** Fly.io runs one machine of 512 MB, always on, and a small PostgreSQL next to it. Chosen on 29 December 2026. The steps are in
  [going online](going-online.md).
- **Why.** The application deletes the texts itself, so its machine can never sleep, which excludes the offers that stop it when nobody comes. Of the three hosts
  compared for that, Fly.io was the cheapest, about 8 dollars a month. It has a region in the European Union, and keeps a backup of this database for one day only, which
  suits texts that live one day.
- **Instead of:** Render, about 13 dollars, or Clever Cloud, about 11 euros. Their backups stay three and seven days.
- **Price.** The processor is shared, so the minutes after a deployment are slow. With one machine, a breakdown is an outage. The bill has no limit, only an
  alert by email.

### The classes of Java are prepared while the image is built

- **Choice.** The build starts the application once and [keeps its classes in a file](architecture.md#a-start-on-a-slow-processor). Java also uses its light
  compiler only.
- **Why.** A start took 20 seconds of processor and the machine gives 5 at full speed. With the file, it takes 8.
- **Instead of:** a faster machine, paid every month for a few minutes after each deployment; or a native program, which starts at once but takes much longer to
  build and needs settings for the libraries that look at classes while they run, such as Hibernate.
- **Price.** The image is 130 MB larger, and its build needs a PostgreSQL of its own. In exchange, an image whose application can't start, or whose
  migrations fail, is never built.

### Three CVs at a time

- **Choice.** Three files at most are in the memory at the same moment. The others wait on the disk, for 30 seconds at most, then the visitor is asked to try again.
- **Why.** In a trial with 512 MB, 44 of 80 files of 5 MB sent at the same moment failed. With three at a time, all of them pass, in half the time.
- **Instead of:** a machine with more memory, which only moves the limit; or a limit on all the requests, which would also stop the people who are reading a report.
- **Price.** In a crowd, a CV can be refused although nothing is wrong with it.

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
| `415` or `422` for a file that can't be read, with a code | `400`, with a sentence |
| Reading ads from career sites too | Paste only |
| Tables for interviews and calls to the model | Five tables: ads, CVs, profiles, match reports, and a count of the readings of the day |
