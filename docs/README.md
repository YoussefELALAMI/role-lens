# Documentation

How RoleLens works, why it was built this way, and where each thing is in the code. To install and run it, see the [main README](../README.md).

## Where to start

Read the first three in this order. Then open the others when you need them.

| Page | The question it answers |
|---|---|
| 1. [Walkthrough](walkthrough.md) | What happens to one ad and one CV, with the real output of each step? |
| 2. [Architecture](architecture.md) | What are the parts, who calls whom, and where does the data go? |
| 3. [Reading a text with a model](reading-with-a-model.md) | How is a model used, and why can its answers be trusted, or not? |
| [Backend](backend.md) | How is the API organised, and what happens to a request? |
| [Frontend](frontend.md) | How does the page work, and how are words highlighted? |
| [Database](database.md) | What is stored, and how does the schema change? |
| [Testing](testing.md) | What do the tests prove? Is it BDD? What isn't tested? |
| [Decisions](decisions.md) | Why this choice, what else was possible, and what does it cost? |
| [Going online](going-online.md) | How is it published on Fly.io, what does it cost, and how is it stopped? |
| [Status](status.md) | What works, what is missing, what is fragile? |

## Words used everywhere

| Word | Meaning here |
|---|---|
| **Ad**, or **posting** | A job ad. The documentation says "ad", the code says `posting` |
| **Requirement** | One thing that an ad asks for: "Java", "three years of experience" |
| **Must-have**, **nice-to-have** | A requirement that is required, or only a plus. `R1`, `R2`… and `N1`, `N2`… in the code |
| **Profile** | What was read in a CV: jobs, education, skills, languages |
| **Quote** | The line of a CV that shows a skill, or that covers a requirement |
| **Current CV** | The last one uploaded. The page shows it, and the ads are compared with it |
| **Visitor** | Whose ads and CV these are. At home there is one; online, each browser is one |
| **Online** | The version for the internet, for people who don't know each other. It is a profile of Spring |
| **Match**, or **report** | The comparison of an ad with the current CV, requirement by requirement |
| **Covered**, **partial**, **missing** | The CV shows the requirement, a part of it, or nothing about it |
| **Knock-out** | A condition of the ad that the CV clearly doesn't meet. Shown apart from the score |
| **Fit score** | How much of the ad the CV shows, from 0 to 100. Not a chance of being hired |
| **Eval** | A run that compares the reports with the verdicts of a person, with the real model |
| **Verdict** | A whole report in one word: strong, partial or weak. Only in the eval, not on the page |
| **Gap** | In the eval: a must-have that the CV doesn't show |
| **Model** | The language model of Mistral that reads the texts |
| **Prompt** | The instructions and the text sent to the model |
| **Schema** | Of an answer: the JSON shape that the model must follow. Of the database: its tables |
| **Reading** | What the model answered, before any check. Online, also what is counted each day: an ad, a CV or a report |
| **Grounding** | The check of an answer against the original text |
| **Finding** | A requirement or a skill that the code kept |
| **Mark**, **note** | The highlighted words, and what the margin says about them |
| **ATS** | Applicant tracking system: the software that many companies use to receive CVs |

## Keeping it true

The code is right when it disagrees with these pages. If you change one of these, change its page in the same commit:

| You change | Page |
|---|---|
| An endpoint, a message, a limit | [Backend](backend.md), and the limits in [Architecture](architecture.md#configuration) |
| A prompt or a rule of grounding | [Reading a text with a model](reading-with-a-model.md) |
| A table | [Database](database.md) |
| What differs online, or what a host must give | [Architecture](architecture.md#online) |
| `fly.toml`, or the job that publishes | [Going online](going-online.md) |
| How long a text is kept, or who receives it | The sentences of `web/src/components/Privacy.tsx` and of `web/legal.html`, with its date, then [Architecture](architecture.md#where-the-data-goes) |
| The host, its region or its plan, or the model | What [the legal notice](architecture.md#the-legal-notice) says |
| A component or a rule of `marks.ts` | [Frontend](frontend.md) |
| The number or the kind of tests | [Testing](testing.md) |
| Something listed as missing | [Status](status.md) |
