# Going online

How to publish [the online version](architecture.md#online) on [Fly.io](https://fly.io), and what comes after. Fly.io runs one small machine in
Frankfurt, always on, with a small PostgreSQL database next to it. Its settings are in [fly.toml](../fly.toml).

The commands are for PowerShell, from the folder of the project. **Nothing is public before step 5.**

## Before the first time

- **Two settings at Mistral,** in the account that has the key. Set a spending limit, the last protection of the bill. Turn off the use of the texts to train
  models: [the legal notice](architecture.md#the-legal-notice) says that the model doesn't learn from them.
- **Two lines for the legal notice,** in `.env`, next to the key. Everybody will read them on the page. Give an address that you open: visitors write there to
  see their texts, or to have them deleted.

  ```
  NOTICE_NAME=Jane Doe
  NOTICE_EMAIL=jane@example.com
  ```

## 1. An account

```powershell
winget install Fly-io.flyctl
```

Open a new terminal, so that it finds the command, then create the account:

```powershell
flyctl auth signup
```

On the site of Fly.io, open **Billing** and do two things:

- **Add a card.** Without one, Fly.io stops every machine after five minutes, and only RoleLens deletes the texts of its visitors.
- **Set a spend alert,** at 10 dollars for example. It is only an email: Fly.io has no limit that stops the bill.

Then do two more, because strangers will give you their CV:

- **Sign the contract about personal data,** the DPA, in the **Trust Center**. [It is free](https://fly.io/legal/security-questionnaire/), and a person without a
  company signs in their own name. The GDPR asks for one with each company that handles the texts. The one of Mistral is part of its terms.
- **Give your real name, address and phone number.** The legal notice shows the address of the host instead of yours.
  [French law](https://www.assemblee-nationale.fr/dyn/16/textes/l16t0286_texte-adopte-seance.pdf) allows it (article 48) when the host knows who you are. If the
  account has no place for one of them, write to `billing@fly.io`. Never put them on [the forum of Fly.io](https://docs.fly.io/about/support), which is public.

## 2. A name

```powershell
flyctl apps create rolelens
```

The address will be `https://rolelens.fly.dev`. If the name is taken, choose another one, write it in `fly.toml` (`app`), and use it in the commands below.

## 3. A database

```powershell
flyctl mpg create --name rolelens-db --region fra --plan dev-256
```

It costs 4 dollars a month from now on. At the end, the command shows an address with a password. There is no need to keep it: the next command gives it to
RoleLens, in a secret named `DATABASE_URL`, and shows nothing.

```powershell
flyctl mpg attach --app rolelens --username fly-user --database fly-db --hide-connection-string
```

## 4. The key, your name and your address

This sends the three lines of `.env` without showing them:

```powershell
cmd /c "flyctl secrets import --stage --app rolelens < .env"
```

It goes through `cmd` because Windows PowerShell would replace the accents of a name with question marks.

Four names must now be in the list, `DATABASE_URL`, `MISTRAL_API_KEY`, `NOTICE_NAME` and `NOTICE_EMAIL`:

```powershell
flyctl secrets list --app rolelens
```

## 5. The first version

```powershell
flyctl deploy --remote-only --ha=false
```

Fly.io receives the folders `web` and `api`, and [.dockerignore](../.dockerignore) keeps the rest here, such as `.env`. It builds the image, starts the machine
and waits until RoleLens answers: several minutes the first time. `--ha=false` asks for one machine. By default there are two, for the price of two.

Then open `https://rolelens.fly.dev` and check four things:

1. An invented ad is read. There is one in the [walkthrough](walkthrough.md#the-ad).
2. In a private window, the list of saved ads is empty.
3. Under the place for the CV, the page says when the texts are deleted.
4. The link after that sentence opens the legal notice, with the right name and the right address. Write to that address: the message must arrive.

## 6. Every push

```powershell
flyctl tokens create deploy --app rolelens --name github --expiry 8760h | gh secret set FLY_API_TOKEN
```

```powershell
gh variable set FLY_DEPLOY --body true
```

The first command gives GitHub a key that can only deploy this application, for a year, without showing it. The second one turns on the last job of
[ci.yml](../.github/workflows/ci.yml). From then on, a push to `main` goes online by itself, once the tests are green.

```mermaid
flowchart LR
    push["A push to main"]
    tests["The tests<br/>of the API and of the page"]
    build["Fly.io builds the image"]
    new["The new version starts<br/>next to the old one"]
    switch["The visitors go to the new one,<br/>the old one ends its readings"]
    stay["The old one stays"]

    push --> tests -->|"green"| build --> new
    new -->|"it answers"| switch
    new -->|"it never answers"| stay
```

**How to read it.** From left to right, one push. The visitors always have a version that works, and a reading in progress is not lost.

## What to expect

- **Some slow minutes after each deployment.** A new machine works at full speed for five seconds, then at a sixteenth of it until it has rested. In a trial
  with the same limits, a CV took 21 seconds just after the start, instead of 3 to 5.
- **Moments without the database.** Fly.io can restart it for its maintenance. The page still opens, and says that the reading failed.
- **One machine.** If its computer breaks, RoleLens is offline until Fly.io repairs it, or until you deploy again: the new machine starts on another computer.
  The old one may come back later. `flyctl machine list --app rolelens` then shows two, and the older one must go, with `flyctl machine destroy` and its ID.

| When | Do |
|---|---|
| The page doesn't open | `flyctl status --app rolelens`, then `flyctl logs --app rolelens` |
| The logs say "RoleLens can't go online without these environment variables" | Step 3 or 4, for the names in the message |
| A version is bad | `git revert` its commit, and push |
| The key, the name or the address changes | Change it in `.env`, then step 4 again, without `--stage`: RoleLens restarts with it |
| A visitor writes about their texts | Answer [within a month](https://www.cnil.fr/fr/reglement-europeen-protection-donnees/chapitre3) (article 12). Two days after their last reading, none of their texts is left at Fly.io. Say so, with the two longer delays of the notice: 30 days at Mistral, and 60 for some IP addresses at Fly.io. Before that, `flyctl mpg connect` opens the database. It needs `psql` |
| The key of GitHub is a year old | The first command of step 6 again |
| Deployments must wait | `gh variable set FLY_DEPLOY --body false` |

## What it costs

In December 2026, before tax:

| | A month |
|---|---|
| The machine: 512 MB, one shared processor, always on | about 4.30 dollars |
| The database: the plan `dev-256` | 4 dollars |
| The readings: [100 a day at most](architecture.md#what-the-readings-cost) | 3 dollars at most, on the bill of Mistral |

Fly.io gives 5 dollars of use a month to a personal account. It doesn't help here: once they are used, the whole month is on the bill
([their rule](https://docs.fly.io/about/free-plan)). The price of the machine is calculated from [their list](https://docs.fly.io/about/pricing), so the first
bill has the last word.

## Stopping everything

First the deployments, or the next push to `main` would fail:

```powershell
gh variable set FLY_DEPLOY --body false
```

Then the application:

```powershell
flyctl apps destroy rolelens
```

Then the database. The first command shows its ID:

```powershell
flyctl mpg list
```

```powershell
flyctl mpg destroy THE-ID-OF-THE-LIST
```

Don't forget the database. Alone, it stays on the bill, and keeps the texts that RoleLens would have deleted.
