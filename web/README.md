# RoleLens web

React + Vite frontend for RoleLens.

## Running

```bash
npm install
npm run dev
```

The dev server runs on Vite's default port and proxies `/api/*` requests to
the backend at `http://localhost:8081` (see `vite.config.ts`), so make sure
the API (`../api`) is running too.

## Structure

- `src/api/` — HTTP client and typed calls to the backend. No UI code here;
  pages import from this layer instead of calling `fetch` directly.
- `src/App.tsx` — the single page: the job ad on one side, the CV on the other. It holds the state
  and makes the calls; `src/components/` only shows what it is given.
- `src/marks.ts` — finds in the text the words that the API returned, line by line, and what the
  margin says beside them. `src/components/MarkedText.tsx` shows the result.
- `src/messages.ts` — what to say when something fails, and what to do next.
- `src/index.css` — the tokens: colours, typefaces, sizes and spaces. `src/App.css` — everything
  else, using only those.
