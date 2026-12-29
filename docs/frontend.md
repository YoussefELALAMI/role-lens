# Frontend

The page is a small React application in TypeScript. It has one screen with two sides: on the left the match report or the
job ad, on the right the CV. On a small screen, one of the three shows at a time. This guide explains how it is built, what
happens on a click, and how the words of a text get their highlighter.

Paths below start from [web/src/](../web/src/).

## The React words used here

If React is new to you, these words are enough to read the code:

| Word | What it is | Example in RoleLens |
|---|---|---|
| Component | A function that returns a piece of the page | `JobBox` returns the box where an ad is pasted |
| Props | What a component receives from its parent | `JobBox` receives `text`, `error` and `onRead` |
| State | A value that React remembers. Changing it draws the component again | `text` in `App`: what is in the box |
| Derived value | A value computed from the state at each drawing, never stored | `isHome` in `App` |
| Effect | Code that runs after the page is drawn, to reach something outside React | Loading the saved ads once |
| Hook | A function named `use…` that gives state or effects to a component | `useCv` looks after the CV |
| Ref | A box for a value that changes without drawing again, or for an element of the page | The scroll position of each view |
| Memo | A result kept until its inputs change | The marks of a text, in `PostingPanel` |

## The files

```mermaid
flowchart TD
    main["main.tsx<br/>starts React"] --> App["App.tsx<br/>the ad, and what is on screen"]
    App --> useCv["useCv.ts<br/>the CV"]
    App --> useMatch["useMatch.ts<br/>the report"]
    App --> Switch
    App --> JobBox
    App --> PostingPanel
    App --> CvUploader
    App --> SavedAds
    PostingPanel -.-> MatchPanel
    CvUploader -.-> CvPanel
    CvUploader -.-> Example
    PostingPanel --> MarkedText
    CvPanel --> MarkedText
    Example --> MarkedText
    PostingPanel --> NotStated
    Example --> NotStated
```

**How to read it.** A full arrow means "draws", or "uses" for the two hooks. The dotted arrows are components that `App`
makes and hands to another one. `PostingPanel` gets the report, to show it in the place of the text of the ad. `CvUploader`
surrounds what it gets, so that a PDF can be dropped anywhere on that side. On the home page, `SavedAds` goes there too.

| File | Responsibility |
|---|---|
| [App.tsx](../web/src/App.tsx) | Reads, opens and deletes ads, and decides what each side shows |
| [useCv.ts](../web/src/useCv.ts) | Loads the last CV when the page opens, and uploads a new one |
| [useMatch.ts](../web/src/useMatch.ts) | Asks for the report as soon as there is an ad and a CV |
| [components/Switch.tsx](../web/src/components/Switch.tsx) | The buttons that choose the view: Report, Job ad, Your CV |
| [components/JobBox.tsx](../web/src/components/JobBox.tsx) | The box where the ad is pasted, its hint or its error |
| [components/PostingPanel.tsx](../web/src/components/PostingPanel.tsx) | An ad: title, facts, what is not stated, then its marked text or its report |
| [components/MatchPanel.tsx](../web/src/components/MatchPanel.tsx) | The report: the score, then each requirement with its line of the CV |
| [components/CvUploader.tsx](../web/src/components/CvUploader.tsx) | Choosing or dropping a PDF, and what to know about the current one |
| [components/CvPanel.tsx](../web/src/components/CvPanel.tsx) | A CV: its text and its skills |
| [components/MarkedText.tsx](../web/src/components/MarkedText.tsx) | A text with marks, and the notes in the margin |
| [components/NotStated.tsx](../web/src/components/NotStated.tsx) | The facts that the ad doesn't give |
| [components/SavedAds.tsx](../web/src/components/SavedAds.tsx) | The saved ads, each with a button to open it and one to delete it |
| [components/Privacy.tsx](../web/src/components/Privacy.tsx) | What happens to the texts, in two sentences under the place where a CV is chosen |
| [components/LegalLink.tsx](../web/src/components/LegalLink.tsx) | The link to the legal notice, online only |
| [components/Example.tsx](../web/src/components/Example.tsx) | A sample result, before there is a real one |
| [marks.ts](../web/src/marks.ts) | Finds the place of each finding in a text |
| [messages.ts](../web/src/messages.ts) | What to say when something fails |
| [labels.ts](../web/src/labels.ts) | Counts in words, such as "13 skills found" |
| [online.ts](../web/src/online.ts) | Is this page the one for the internet, or the one for your own computer? |
| [focus.ts](../web/src/focus.ts) | Moves the keyboard to a result that has just appeared |
| [api/httpClient.ts](../web/src/api/httpClient.ts) | Every HTTP call goes through it |
| [api/postings.ts](../web/src/api/postings.ts), [api/cvService.ts](../web/src/api/cvService.ts), [api/matches.ts](../web/src/api/matches.ts) | One function per endpoint, and the types of the answers |
| [index.css](../web/src/index.css), [App.css](../web/src/App.css) | Colours, sizes and spaces; then the layout |
| [fonts/](../web/src/fonts/) | The two typefaces, and their licence |
| [legal.html](../web/legal.html), [legal.css](../web/src/legal.css) | [The legal notice](#the-legal-notice), a page without React |

`components/Postings.tsx` is an empty file left from an earlier version. Nothing uses it.

## The state

Everything that matters is in one component, `App`: its own state, and the state of the two hooks that it uses. The other
components show what they are given and report what the person does. Some keep a detail of their own: `MarkedText` the note
that is picked out, `CvUploader` whether a file is over it, `SavedAds` the ad that is about to be deleted. There is no router
and no state library: with one screen and one parent, `useState` is enough.

| State | Kept by | What it holds |
|---|---|---|
| `text` | `App` | What is in the box |
| `readingText` | `App` | The text that is being read right now, or `null` |
| `ad` | `App` | The last ad that was read or opened, as the API gave it |
| `adError` | `App` | The sentence to show under the box, or `null` |
| `isBoxOpen` | `App` | True after "Read another ad" |
| `postings`, `hasListFailed` | `App` | The saved ads |
| `isCvOpen` | `App` | False while the home page only names the CV, without its text |
| `chosenView` | `App` | The view that the person chose, or `null` |
| `proof` | `App` | The line of the CV that was clicked in the report |
| `adNumber` | `App` | Which ad this is since the page opened: each one keeps its own scroll position |
| `cv`, `readingName`, `error` | `useCv` | The CV, the name of the file being read, and why the last one was refused |
| `match`, `error` | `useMatch` | The report, or why there is none |

The rest is computed. `view`, for example, is what is on screen: the view that the person chose, or else the one with the most
to say, which is the report when there can be one. A computed value can't disagree with the state it comes from.

### The left side

```mermaid
stateDiagram-v2
    direction LR
    [*] --> Box
    Box --> Reading: Read this ad
    Reading --> Ad: findings received
    Reading --> Box: refused, or not read
    Box --> Ad: open a saved ad, or go back to the last one
    Ad --> Box: read another ad, or delete this one
    state Ad {
        direction LR
        Report --> Text: Job ad
        Text --> Report: Report
    }
```

**How to read it.** From `Reading`, a failure goes back to `Box` with the text still in it, so trying again is one click. The
last result is not lost either: `ad` only changes when a new one was read or opened. Inside `Ad`, there is a report only when
there is a CV to compare with. Without one, the text of the ad shows alone.

### The CV

`useCv` asks the API for the last CV when the page opens. The home page only names it, with the number of its skills. Its text
opens with the first ad, or with the button "See it".

When this CV was read by an earlier version of RoleLens (`outdated`), the page says so, asks for the file again, and shows no report
until then: a skill that the old version missed would be called missing.

### The report

`useMatch` compares by itself, as soon as there is an ad and a CV, and again when one of them changes. It remembers which two an
answer is about, so a late answer about another ad is never shown. If the CV was replaced in another window, the ids don't match, and
the page asks to be reloaded.

`MatchPanel` puts the problems first: "Not met", "Missing", "Partly covered", "Covered", "A plus", then "Check yourself". Three choices
keep it honest:

- **A condition that isn't met comes before the score.** The title is then "1 condition is not met", and the score follows in a sentence.
- **The reason is in the margin,** except when the line of the CV has the very words of the ad. There is nothing to explain then.
- **It says what the score is, and what it isn't:** how much of the ad the CV shows, and nothing about the chances of being hired.

## From the click to the report

```mermaid
sequenceDiagram
    autonumber
    actor You
    participant App
    participant Panel as PostingPanel
    participant Match as useMatch
    participant API
    participant Report as MatchPanel
    participant CV as CvPanel

    You->>App: paste, then "Read this ad"
    App->>App: trim, check the length, set readingText
    App->>Panel: the text, without findings
    Note over Panel: the ad is readable at once
    App->>API: POST /api/postings
    API-->>App: PostingDetails
    App->>Panel: the text and the findings
    Note over Panel: markAd places the marks
    App->>Match: this ad and the CV
    Match->>API: POST /api/postings/{id}/match
    API-->>Match: MatchDetails
    Match-->>Report: the requirements and the score
    You->>Report: click on a line of the CV
    Report->>App: onShowQuote
    App->>CV: the quote
    Note over CV: linesWith finds the line,<br/>MarkedText brings it on screen
```

**How to read it.** Reading takes seconds, so the text is shown before the answer comes (steps 3 to 5). The comparison starts without a
click (step 8). A line of the CV in the report is a button: it brings that line on screen, in a frame (steps 12 to 14). `httpClient`
stands between the page and the API each time; it is left out here.

- **A saved ad** starts at step 4, with `GET /api/postings/{id}`. If the model could not read it when it was saved, its text goes through the
  whole path again.
- **A CV** goes through `upload` in `useCv`, then `CvPanel` and `markCv`. When a file is refused, the CV that was there stays, and
  the error names the refused file.
- **Two ads asked for in a row:** `App` counts the requests, and only the answer to the last one changes the screen.

## How a finding gets its mark

The API answers with words, not with positions: "R2 is Java", not "R2 is at character 412". The page must find the place, and
that is the job of `marks.ts`. It has no React in it: text and findings go in, lines come out.

1. **Cut the text into words**, with the same rules as the API: capitals and accents don't count, `C++` is one word.
2. **Find every place** where the words of a finding follow one another.
3. **Choose.** An ad gets one mark per requirement, a CV every place that names the skill. See below.
4. **Cut the text into lines and parts.** A part with a note gets the highlighter. In an ad, each line has at most one note per kind, so
   "Java, Spring Boot and PostgreSQL" on one line gives one note.

### In an ad: one place

In the [example ad](walkthrough.md), "Java" is there three times:

| Place | Line | Words to the nearest sure requirement |
|---|---|---|
| In the title | 1 | 58 |
| "Our platform is written in Java" | 4 | 32 |
| "Java, Spring Boot and PostgreSQL" | 12 | 1 |

A requirement is "sure" when its words are at one place only, like "Spring Boot". What an ad asks for usually stands together,
so `markAd` takes the place nearest to a sure one: line 12. When nothing is sure, it takes the last place.

### In a CV: every place

`markCv` marks a skill wherever the CV names it. Its name is in the margin once, beside the line that the API chose. Three rules avoid
wrong marks:

- The "Spring" of "Spring Boot" is another skill, unless the CV names Spring nowhere else.
- The "react" of "react quickly" isn't React, unless the CV never writes it with a capital letter.
- A name of one letter, such as C, is only marked on its own line: "C'est" has a C too.

### When the words are not in one piece

The finding is not lost and no line is guessed. It is shown after the text, under "Also found, but not in one piece in the text".

## Talking to the API

[httpClient.ts](../web/src/api/httpClient.ts) is the only file that calls `fetch`. It adds `/api`, turns JSON into objects, gives
`undefined` for an answer without a body (`204`), and throws an `ApiError` with the status and the message when the answer is not a
success.

The types in `api/postings.ts`, `api/cvService.ts` and `api/matches.ts` are copies of the Java records, written by hand. The top of each
file names the Java classes. TypeScript checks that the page uses these types well, but nothing checks that they still match the API.

### When something fails

| What happens | What the person sees |
|---|---|
| Ad refused by the API (`4xx`) | The API's own sentence, which already says what to do |
| Ad saved but not read (`posting` is `null`) | The text comes back in the box, with an invitation to try again |
| CV refused by the API (`4xx`) | A sentence from `CV_REFUSALS` that adds what to do: "This PDF needs a password. Save a copy without one, then upload it." |
| CV saved but not read (`profile` is `null`) | The text of the CV, and "The skills could not be read this time. Upload the CV again to retry." |
| CV read by an earlier version (`outdated`) | Why some skills are missing, and the button "Upload it again" |
| The last CV can't be loaded | A sentence that says so, with the two ways out: reload, or upload it again |
| The comparison fails | In the place of the report, the reason and a "Try again" button |
| A saved ad can't be opened or deleted | A sentence under its line of the list |
| The list of saved ads fails | "Could not load saved ads." with a "Try again" button |
| Ad over 30,000 characters, CV over 5 MB | Refused by the page, nothing is sent |
| The model is down, too many CVs arrive at once, or the readings of the day are used (`503`, `429`) | The API's own sentence. The text stays in the box |
| API broken or unreachable (other `5xx`, no network) | A plain sentence. "Bad Gateway" helps nobody |
| Something in front of the API answers in its place | The same plain sentence: only a message of our API is ever shown |

`CV_REFUSALS` finds its sentence by the exact words of the API. If a message changes in `CvService`, change it here too, or the
person sees the API's words.

**On a small screen, a refused ad comes back in front,** even when the CV was showing: its reason would be hidden otherwise.

**Deleting asks first.** The bin of a saved ad opens a question in its line, "Delete this ad and its report for good?", with "Keep it" ready
under the keyboard. There is no way back after "Delete".

## Look and layout

The page is meant to look like a document that somebody has marked. Four rules hold it together, and they are written at the top
of [index.css](../web/src/index.css):

- **Yellow means one thing:** words found in the ad or the CV. Nothing else is yellow, except the lens of the logo.
- **White and grey:** white is what the ad and the CV say, grey is the margin, where RoleLens writes.
- **Two typefaces, two voices:** a serif for the words of the ad and the CV, a sans serif for the words of RoleLens. Their
  files are in `src/fonts/`, so the browser asks no other site for them.
- **All values are named once.** `index.css` defines colours, sizes and spaces as variables, and `App.css` uses them.

| Width of the window | Layout |
|---|---|
| Under 600 px | One view at a time, notes under their line |
| From 600 px | One view at a time, notes in the margin |
| From 1,200 px | The report or the ad on the left, the CV on the right. Each side scrolls alone if the window is tall enough |
| From 1,800 px, and again from 2,400 px | The same, with everything a little larger |

Each view comes back where it was left, so that going from the report to the ad and back doesn't lose the place.

**For keyboards and screen readers:** each note and each line of the report is a real button, `Escape` lets go of what is picked out,
results take the focus when nobody is typing, errors are announced, and the text carries the language of the ad. Animations stop when
the system asks for less motion, and the marks use the system's colours in high contrast mode.

## The page online

The same page is built twice, with two differences: what it says about the texts, and the legal notice. The [Dockerfile](../Dockerfile) of the root sets
`VITE_ONLINE=true` while it builds, and `isOnline()` reads it.

| | On your own computer | Online |
|---|---|---|
| Under the place for the CV | RoleLens keeps your CV and your ads on this computer. | No other visitor can open your CV or your ads. RoleLens deletes them after a day, and from its backup about a day later. |
| An empty list of ads | Every ad you read is kept here. | Every ad you read is kept here for a day. |
| The legal notice | None | A link on every screen |

Both then say that the text goes to Mistral AI, contact details included, and for how long it is kept there. These sentences are promises: when the
code behind them changes, they must follow.

The page doesn't know its visitor. The cookie is out of reach of scripts, and the browser sends it by itself with each call.

### The legal notice

[legal.html](../web/legal.html) is a second page, in plain HTML with the styles of the first one. It has no script, so it can be read whatever happens
to the rest. [vite.config.ts](../web/vite.config.ts) only builds it when `VITE_ONLINE` is `true`. It leaves two blanks, `{{name}}` and `{{email}}`:
[the server fills them](architecture.md#the-legal-notice), so `npm run dev` shows the page with its blanks.

Its link follows the sentence about the texts, and is at the end of each side once there is an ad or a CV. It opens a new tab, because an ad that was
pasted but not read yet would be lost in this one. Its styles have neutral names, `sheet` and not `legal`: some blockers hide what has such a name.

## What the page doesn't have

- **No address for a result.** Reloading the page goes back to the start. The CV and the saved ads are still there, and opening an ad
  shows its report again.
- **No list of CVs.** The last one uploaded is the current one, and it can't be deleted from the page.
- **No sign-in**, because the API has none. Online, the browser itself opens the space.
- **No time limit on a call.** The page waits as long as the browser and the web server do.
- **The profile is mostly unused.** Of the CV's profile, only the skills are shown.

## Working on it

```bash
cd web
npm install
npm run dev          # the page, with the API expected on port 8081
npm run test:watch   # the tests, again at each change
npm run lint         # not part of CI: run it yourself
npm run build        # checks the types, then builds dist/
```

In development, the browser asks for the saved ads and for the last CV twice when the page opens. This is normal: `StrictMode` in
`main.tsx` makes React run effects twice, to reveal the ones that don't clean up after themselves. It doesn't happen in the built page.

How the page is tested is in [testing](testing.md).
