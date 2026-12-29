# RoleLens web

The page of RoleLens, in React and TypeScript. It takes a job ad and a CV, sends them to the API, highlights in each text what the API found, and shows how
well the CV matches the ad, with the line of the CV behind each answer.

It only talks to the API, through addresses that start with `/api`. In development, Vite passes them on to `http://localhost:8081`
([vite.config.ts](vite.config.ts)); in Docker, nginx does ([nginx.conf](nginx.conf)).

## Run it

You need Node 24, or 22.13 and later in the 22 line. From this folder:

```bash
npm install
npm run dev
```

Vite prints the address of the page. Start [the API](../api/README.md) too: without it, the page opens but can't read anything.

| Command | What it does |
|---|---|
| `npm run dev` | The page, updated at each change |
| `npm test` | All the tests, once |
| `npm run test:watch` | The tests, again at each change |
| `npm run lint` | The style and common mistakes |
| `npm run build` | Checks the types, then builds `dist/` |
| `npm run preview` | Serves `dist/`, to look at the built page |

`VITE_ONLINE=true npm run build` builds the page of [the version for the internet](../docs/frontend.md#the-page-online), with its legal notice. The
Dockerfile at the root of the repository does it.

## Where things are

```
legal.html        the legal notice, only built for the internet
src/
  main.tsx        starts React
  App.tsx         the page: the ad, the saved ads, what each side shows
  useCv.ts        the CV: loads the last one, uploads a new one
  useMatch.ts     the report: asked for as soon as there is an ad and a CV
  components/     the pieces of the page: they show what App gives them
  marks.ts        finds the words of each finding in a text
  messages.ts     what to say when something fails, and what to do next
  labels.ts       counts in words, such as "13 skills found"
  focus.ts        moves the keyboard to a new result
  online.ts       is this the page for the internet, or for your own computer?
  api/            the only code that calls the API, and the types of its answers
  index.css       colours, sizes and spaces, named once
  App.css         the layout, which uses those names
  legal.css       the layout of the legal notice
  fonts/          the two typefaces, and their licence
  test/setup.ts   what the tests need before they start
```

Tests are next to the file they test: `marks.ts` and `marks.test.ts`.

The files to read first are `App.tsx`, then `marks.ts` and `components/MarkedText.tsx`: together they are the path from a click to a highlighted text. The report is in
`useMatch.ts` and `components/MatchPanel.tsx`.

## Three rules

- **Components don't call the API.** `App` and its two hooks do, through `api/`.
- **Yellow means one thing:** words found in the ad or the CV.
- **`App.css` has no colour, size or space of its own.** A new one gets a name in `index.css` first.

## Learn more

[Frontend guide](../docs/frontend.md) · [How the page is tested](../docs/testing.md#the-page) · [Decisions](../docs/decisions.md#the-page)
