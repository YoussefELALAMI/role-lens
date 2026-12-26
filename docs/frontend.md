# Frontend

The page is a small React application in TypeScript. It has one screen with two sides: the job ad on the left, the CV on
the right. On a small screen, one side shows at a time. This guide explains how it is built, what happens on a click, and
how the words of a text get their highlighter.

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
| Ref | A box for a value that changes without drawing again, or for an element of the page | The scroll position of each side |
| Memo | A result kept until its inputs change | The marks of a text, in `PostingPanel` |

## The files

```mermaid
flowchart TD
    main["main.tsx<br/>starts React"] --> App["App.tsx<br/>state and calls"]
    App --> JobBox
    App --> PostingPanel
    App --> CvUploader
    App --> SavedAds
    CvUploader -.-> CvPanel
    CvUploader -.-> Example
    PostingPanel --> MarkedText
    CvPanel --> MarkedText
    Example --> MarkedText
    PostingPanel --> NotStated
    Example --> NotStated
```

**How to read it.** A full arrow means "draws". The dotted arrows are components that `App` hands to `CvUploader` as
`children`: `CvUploader` surrounds them, so that a PDF can be dropped anywhere on that side. On the home page,
`SavedAds` goes there too.

| File | Responsibility |
|---|---|
| [App.tsx](../web/src/App.tsx) | Holds the state, makes the calls, decides what each side shows |
| [components/JobBox.tsx](../web/src/components/JobBox.tsx) | The box where the ad is pasted, its hint or its error |
| [components/PostingPanel.tsx](../web/src/components/PostingPanel.tsx) | An ad: title, facts, what is not stated, marked text |
| [components/CvUploader.tsx](../web/src/components/CvUploader.tsx) | Choosing or dropping a PDF |
| [components/CvPanel.tsx](../web/src/components/CvPanel.tsx) | A CV: its text and its skills |
| [components/MarkedText.tsx](../web/src/components/MarkedText.tsx) | A text with marks, and the notes in the margin |
| [components/NotStated.tsx](../web/src/components/NotStated.tsx) | The facts that the ad doesn't give |
| [components/SavedAds.tsx](../web/src/components/SavedAds.tsx) | The list of saved ads: loading, empty, failed, filled |
| [components/Example.tsx](../web/src/components/Example.tsx) | A sample result, before there is a real one |
| [marks.ts](../web/src/marks.ts) | Finds the place of each finding in a text |
| [messages.ts](../web/src/messages.ts) | What to say when something fails |
| [focus.ts](../web/src/focus.ts) | Moves the keyboard to a result that has just appeared |
| [api/httpClient.ts](../web/src/api/httpClient.ts) | Every HTTP call goes through it |
| [api/postings.ts](../web/src/api/postings.ts), [api/cvService.ts](../web/src/api/cvService.ts) | One function per endpoint, and the types of the answers |
| [index.css](../web/src/index.css), [App.css](../web/src/App.css) | Colours, sizes and spaces; then the layout |

`components/Postings.tsx` is an empty file left from an earlier version. Nothing uses it.

## The state

All the state that matters is in `App`. The children show it and report what the person does. Two of them also keep a detail
of their own: `MarkedText` the note that is picked out and the filter, `CvUploader` whether a file is over it. There is no
router and no state library: with one screen and one parent, `useState` is enough.

| State | What it holds |
|---|---|
| `text` | What is in the box |
| `readingText` | The text that is being read right now, or `null` |
| `ad` | The last ad that was read: its text and the answer of the API |
| `isBoxOpen` | True after "Read another ad" |
| `adError`, `cvError` | The sentence to show, or `null` |
| `postings`, `hasListFailed` | The saved ads |
| `cv`, `cvFileName`, `isUploadingCv` | The CV |
| `chosenSide` | The side picked on a small screen |

The rest is computed. `shownAd`, for example, is the ad on screen: the one being read, or else the last one, or nothing when
the box is open. A computed value can't disagree with the state it comes from.

The side of the ad has three states:

```mermaid
stateDiagram-v2
    direction LR
    [*] --> Box
    Box --> Reading: Read this ad
    Reading --> Result: findings received
    Reading --> Box: refused, or not read
    Result --> Box: Read another ad
    Box --> Result: Back to the last ad
```

**How to read it.** From `Reading`, a failure goes back to `Box` with the text still in it, so trying again is one click. The
last result is not lost either: `ad` only changes when a new one was read.

## From the click to the marks

```mermaid
sequenceDiagram
    autonumber
    actor You
    participant JobBox
    participant App
    participant Http as httpClient
    participant API
    participant Panel as PostingPanel
    participant Marks as marks.ts

    You->>JobBox: paste, then "Read this ad"
    JobBox->>App: onRead()
    App->>App: trim, check the length, set readingText
    App->>Panel: the text, without findings
    Note over Panel: the ad is readable at once
    App->>Http: createPosting, in api/postings.ts
    Http->>API: POST /api/postings
    API-->>Http: 201 and JSON
    Http-->>App: PostingDetails
    App->>Panel: the text and the findings
    Panel->>Marks: markAd(text, posting)
    Marks-->>Panel: lines, parts and notes
    Note over Panel: the marks are drawn
    App->>Http: listPostings, to refresh the list
```

**How to read it.** Reading takes seconds, so the text is shown before the answer comes (steps 3 and 4). When the answer
arrives, the same panel receives the findings and draws the marks.

A CV follows the same path with `handleCvSelected`, `uploadCv`, `CvPanel` and `markCv`. One thing differs: when a CV is
refused, the previous one leaves the screen. The page must never show an old CV beside an error about a new one.

## How a finding gets its mark

The API answers with words, not with positions: "R2 is Java", not "R2 is at character 412". The page must find the place, and
that is the job of `marks.ts`. It has no React in it: text and findings go in, lines come out.

1. **Cut the text into words**, with the same rules as the API: capitals and accents don't count, `C++` is one word.
2. **Find every place** where the words of a finding follow one another.
3. **Choose one place.** See below.
4. **Cut the text into lines and parts.** A part with a note gets the highlighter. Each line has at most one note per kind, so
   "Java, Spring Boot and PostgreSQL" on one line gives one note.

**Which place, when there are several?** In the [example ad](walkthrough.md), "Java" is there three times:

| Place | Line | Words to the nearest sure requirement |
|---|---|---|
| In the title | 1 | 58 |
| "Our platform is written in Java" | 4 | 32 |
| "Java, Spring Boot and PostgreSQL" | 12 | 1 |

A requirement is "sure" when its words are at one place only, like "Spring Boot". What an ad asks for usually stands together,
so `markAd` takes the place nearest to a sure one: line 12. When nothing is sure, it takes the last place.

For a CV, `markCv` looks for the quote first, then for the name of the skill inside it. When the name isn't there, the whole
quote is marked.

**When the words are not in one piece**, the finding is not lost and no line is guessed. It is shown after the text, under "Also
found, but not in one piece in the text".

## Talking to the API

[httpClient.ts](../web/src/api/httpClient.ts) is the only file that calls `fetch`. It adds `/api`, turns JSON into objects, and
throws an `ApiError` with the status and the message when the answer is not a success.

The types in `api/postings.ts` and `api/cvService.ts` are copies of the Java records, written by hand. The top of each file names
the Java classes. TypeScript checks that the page uses these types well, but nothing checks that they still match the API.

### When something fails

| What happens | What the person sees |
|---|---|
| Ad refused by the API (`4xx`) | The API's own sentence, which already says what to do |
| CV refused by the API (`4xx`) | A sentence from `CV_REFUSALS` that adds what to do: "This PDF needs a password. Save a copy without one, then upload it." |
| Ad saved but not read (`posting` is `null`) | The text comes back in the box, with an invitation to try again |
| CV saved but not read (`profile` is `null`) | The text of the CV, and "The skills could not be read this time" |
| API broken or unreachable (`5xx`, no network) | A plain sentence. "Bad Gateway" helps nobody |
| Ad over 30,000 characters, CV over 5 MB | Refused by the page, nothing is sent |
| The list of saved ads fails | "Could not load saved ads" with a "Try again" button |

`CV_REFUSALS` finds its sentence by the exact words of the API. If a message changes in `CvService`, change it here too, or the
person sees the API's words.

## Look and layout

The page is meant to look like a document that somebody has marked. Three rules hold it together, and they are written at the top
of [index.css](../web/src/index.css):

- **Yellow means one thing:** words found in the ad or the CV. Nothing else is yellow.
- **Two typefaces, two voices:** a serif for the words of the ad and the CV, a sans serif for the words of RoleLens.
- **All values are named once.** `index.css` defines colours, sizes and spaces as variables, and `App.css` uses them.

| Width of the window | Layout |
|---|---|
| Under 600 px | One side at a time, notes under their line |
| From 600 px | One side at a time, notes in the margin |
| From 1,200 px | Both sides, and each scrolls alone if the window is tall enough |

**For keyboards and screen readers:** each note is a real button, `Escape` lets go of it, results take the focus when nobody is
typing, errors are announced, and the text carries the language of the ad. Animations stop when the system asks for less motion,
and the marks use the system's colours in high contrast mode.

## What the page doesn't have

- **No address for a result.** Reloading the page goes back to the start. The ad is saved, but it can't be opened again: the list
  of saved ads is plain text.
- **No sign-in**, because the API has none.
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

In development, the browser asks for the saved ads twice when the page opens. This is normal: `StrictMode` in `main.tsx` makes
React run effects twice, to reveal the ones that don't clean up after themselves. It doesn't happen in the built page.

How the page is tested is in [testing](testing.md).
