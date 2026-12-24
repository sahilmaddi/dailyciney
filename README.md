# DailyCiney — Worldwide Theatrical Movie Releases

Fullstack **Java 21 (Spring Boot 3.5 + JPA + H2)** and **React 19 + TypeScript + Tailwind CSS** app tracking daily theatrical movie releases across the entire world — covering **Releasing Today**, **Already In Theatres**, and **Upcoming Releases**, with no region restrictions.

## Features
- **Your region first:** DailyCiney opens on your country (worked out from your time zone, then your browser language), so Home, the Calendar and Browse start with what opens there. Change it, or pick Worldwide, with the region menu in the header; members keep their choice on their account. Hollywood and British films usually open everywhere, but their lists only give US and UK dates, so in another region they're shown on their US/UK opening day, marked "No India date yet" (or your region). Turn this off with **Include Hollywood and British films** in the Calendar.
- **Home:** this week's releases in your region, what's streaming tonight, Now showing, Coming soon, and a row per film industry (Telugu, Hindi, Tamil, Japanese and more), all as poster rows.
- **Streaming:** three tabs. **For you** ranks films on your subscriptions for you (see "Streaming picks" below). **All on streaming** shows every film and series on the streaming services in your region as posters, filtered by service, language and order. **Leaving soon** lists good films and series about to leave a service, with "Leaving on dd-MM this year" on each. Every poster has the IMDb rating and Rotten Tomatoes score in its top right corner (`7.8 | 92%`), and titles on your subscriptions get a **Watch on** button (see "All on streaming, direct links and Leaving soon" below).
- **Postponed films:** when a release date is dropped, the film leaves the calendar and its page says it was postponed and when it was due (see "Postponed and moved films" below).
- **Alerts (bell in the header):** for films on your watchlist: the day before and the day they open in your region, when they're postponed, moved or back on, and when they arrive on streaming in your country. Tick "Also show new alerts as desktop notifications" in the bell to get them as Windows notifications while DailyCiney is open in the browser.
- **Coming to streaming:** on the Streaming page, the films arriving on streaming in your region over the next two months, by day, and the ones that arrived in the last three weeks (TMDB's digital release dates; needs a TMDB key).
- **Trailers and tickets:** film pages play the trailer (from TMDB; without a key, a YouTube search link instead). While a film is in cinemas, or opens within a week, there are links to showtimes near you, and in India to BookMyShow and District.
- **Your watchlist in Google Calendar:** "Add to Google Calendar" on a film's page adds that one film. On the Watchlist page, **Add to calendar** downloads every watchlisted film as a calendar file, or gives a link a calendar app can subscribe to (see "Calendar link" below).
- **Change history:** every film page lists who changed its details and when: a member adding it or marking it postponed, or the sync moving it. Any member can undo a member's postponed mark; whoever added a film can remove it again while nobody has used it. Adding a film needs an account, so every addition has a name on it.
- **Calendar:** a day-by-day list of every film opening, with the countries it opens in. Starts at today; load earlier or later weeks.
- **Browse & Watchlist:** a filterable poster grid (industry, country, region, exact date, sort) and your saved films.
- **No Movie Left Behind:**
  - **Live World Feed (default, free, no key):** On start the backend pulls this year's and next year's release lists for Indian regional cinema (Telugu, Hindi, Tamil, Malayalam, Kannada, Marathi, Bengali, Punjabi) and 19 other film industries from Wikipedia, then resolves real posters and synopses (`POST /api/sync/wikipedia`).
  - **Zero-Key Wikidata Supplement:** Extra worldwide releases via Wikidata SPARQL (`POST /api/sync/wikidata`).
  - **TMDB Full Global Theatrical Sync:** Connect a free TMDB Read Access Token or API Key in **Global Feeds & Sync** (or via `TMDB_BEARER_TOKEN` / `TMDB_API_KEY` env vars) to pull every page of worldwide theatrical releases (`with_release_type=2|3`, no region lock) with per-country release dates (`POST /api/sync/tmdb`).
  - **Offline fallback:** If no live source can be reached (no internet, firewall), a built-in starter catalog of 33 international releases anchored to today's date is shown instead, so the app is never empty. It is removed automatically once a live sync succeeds.
  - **Community Release Submission:** Submit any missing regional or indie theatrical film, with per-country dates, ratings and an optional poster (`POST /api/movies`).
- **Always current:** Films move between Today / In Theatres / Upcoming just after midnight, and a live sync runs daily at 06:00 (and at start-up if the last one is older than 20 hours). Turn this off with "Auto-sync daily" in Global Feeds & Sync.
- **Global Filtering & Watchlist:** Filter by continent, country, original language, exact release date, or search across titles/directors/genres/countries. Save films to your watchlist (kept in your browser until you sign in, then moved into your account).
- **Community (sign in to take part; anyone can read):**
  - **Ratings from other sites:** every film page shows IMDb, Rotten Tomatoes, Metacritic, TMDB and DailyCiney member scores side by side, with links to the film on each site and Letterboxd (see "Ratings from other sites" below).
  - **Film pages:** mark films Watched, Like them, rate them in half stars, see the average and rating spread, what people you follow thought, popular and recent reviews, and lists that include the film.
  - **Diary & reviews:** log a viewing with a date (rewatches too), a rating, tags, a spoiler warning and an optional review. Reviews can be liked and commented on; you can edit or delete your own.
  - **Lists:** make ranked or unranked lists with notes per film, add films from any film page, and like other people's lists.
  - **Members & activity:** follow people, see a feed of what they watched, rated, reviewed and listed, and browse members.
  - **Profiles:** four favourite films, bio, stats (films, this year, lists, following, followers), rating spread, and tabs for diary, reviews, films, watchlist, likes, lists and network. Change your name, bio, favourites and password in Settings.
  - **Sign in with a mobile number:** type an Indian mobile number, get a 6-digit code by text, paste it in; someone new is asked their name and gets an account. Codes are sent by Message Central's VerifyNow (see "Sign in with a mobile number").
  - **Sign in with Google, Facebook, GitHub or Discord** (once their keys are added, see below), or with a username and password. A member can connect several of these in Settings, and accounts made with them can add a password later. Photos from those accounts are used as profile pictures.
  - **Delete account** (Settings) deletes a member and everything they added. The privacy policy is at `/privacy.html`, linked at the bottom of every page.
  - Accounts are stored in the same local H2 database. Passwords are hashed (PBKDF2) and sessions use an HttpOnly cookie.

## Running Locally

### The easy way: `start.cmd` and `stop.cmd`
Double-click **`start.cmd`**. It builds the website the first time (and again whenever its code changes), starts DailyCiney as a single program in one minimised window, and opens http://localhost:8080. Double-click **`stop.cmd`** to stop it; it asks DailyCiney to close its database cleanly first.

To have DailyCiney start by itself when you sign in to Windows, run **`autostart-on.cmd`** once (it starts without opening the browser). `autostart-off.cmd` undoes it.

Sign-in with Google, Facebook, GitHub or Discord sends people back to the address DailyCiney runs at. `start.cmd` uses http://localhost:8080, so register `http://localhost:8080/api/auth/oauth/<provider>/callback` with each provider too (or set `dailyciney.auth.public-url` in `backend/config/application.yml`).

### Online at https://dailyciney.dpdns.org (in the cloud)
DailyCiney runs in the cloud at **https://dailyciney.dpdns.org**, so it stays up when this PC is off. Everything it uses is free and needs no card:

- **Render** (free web service, Singapore) builds the `Dockerfile` from the GitHub repository and runs it. `render.yaml` describes the service; every push to GitHub deploys again.
- **Neon** (free Postgres, Singapore) holds the database. DailyCiney uses it when `DATABASE_URL` is set to Neon's connection string; without it (as on this PC) it uses the H2 file in `backend/data`.
- **Cloudflare** (free plan) has the DNS for the domain, which points at Render. The domain itself is from DigitalPlat and is free for a year at a time: it can be renewed for free in the 120 days before it expires (Dec 16, 2027).
- Render's free service sleeps after 15 minutes without visitors. A small Cloudflare Worker, `dailyciney-keepawake` (Cloudflare > Workers & Pages), opens `/healthz` every 10 minutes from 5:30 AM to 12:20 AM India time, so the site answers at once all day. Between about 12:35 AM and 5:30 AM it may sleep, and the first visitor then waits about a minute while it wakes. That night pause keeps it inside Render's 750 free hours a month, which are shared with the workspace's other free services; with none of those in use, change the Worker's schedule to every 10 minutes all day. `/healthz` doesn't touch the database, so Neon's free database can still sleep when nobody is using the site.
- The server runs on India time (`TZ` in the `Dockerfile`), like the PC did: "today" on the calendar and the daily jobs (ratings at 5:40, new releases at 6:00, alerts at 7:00) follow it.
- **Moving to another address:** set `DAILYCINEY_PUBLIC_URL` to the new address and `DAILYCINEY_REDIRECT_FROM` to the old host names (commas between them). Visitors at an old address are sent to the same page at the new one, so old links keep working. Sign-in providers need the new callback address registered too.
- Limits of the free plans: 512 MB of memory (DailyCiney uses about 300 MB), 5 GB of traffic a month on Render, and 1 GB of storage and 100 compute hours a month on Neon.

**Copying the PC's data to Neon:** double-click **`move-to-neon.cmd`**. It asks for Neon's connection string (Neon > your project > Connect) and your username (to make you an admin), stops DailyCiney while it copies, and starts it again. It replaces everything in the Neon database; the PC's own database is only read.

Visitors can browse and sign up. Data sources can only be changed by admins (see "Who can change data sources"), and the database console is off. In the cloud nobody is "on this PC", so the owner goes in Render's `DAILYCINEY_ADMINS` setting: a username; a Google email address, which matches whoever signs in with that Google account (Google must have confirmed the address); or a mobile number such as `+919876543210`, which matches whoever signs in with a code texted to it. Admin powers from an email or a number only work in a session started that way (with Google, or with a texted code); signing in to the same account with a password doesn't give them. Changes to Data sources and to the admin list are written to the log as "Admin log: …" with who made them. Every response also carries security headers (HTTPS only, no framing, no type sniffing, strict referrers). Separate several with commas. Those members can always change data sources and choose other admins. For sign-in with Google, Facebook, GitHub or Discord, set the `GOOGLE_CLIENT_ID`/`GOOGLE_CLIENT_SECRET` (and `FACEBOOK_`, `GITHUB_`, `DISCORD_`) environment variables in Render and register `https://dailyciney.dpdns.org/api/auth/oauth/<provider>/callback` with each provider.

#### Running it from this PC instead (Cloudflare Tunnel)
Before the cloud version, the site ran from this PC through a Cloudflare Tunnel called `dailyciney`, which sends visitors to http://localhost:8080 without opening router ports. It's still here if needed; only one of the two should serve the domain at a time.

- **Turn it on:** double-click **`tunnel-setup.cmd`**. The first time it downloads `cloudflared` 2026.12.0 (about 53 MB, checked against Cloudflare's published SHA-256) into the `tunnel` folder and asks for the tunnel token (Cloudflare > **Networking > Tunnels > dailyciney**), unless `tunnel\token.txt` already holds one. In Cloudflare, the domain's DNS record must point at the tunnel again.
- `start.cmd` and `stop.cmd` then start and stop the tunnel with DailyCiney. **Turn it off:** double-click **`tunnel-off.cmd`**.
- The `tunnel` folder holds `cloudflared.exe`, the token and `cloudflared.log`. Git ignores it. Anyone with the token can run the tunnel; if it leaks, use **Rotate token** on the tunnel's page in Cloudflare.

### For development: `start-dev.cmd`
`start-dev.cmd` runs the backend and the Vite dev server (http://localhost:5173, reloads as you edit) in two windows. `stop.cmd` stops both. Or run them by hand:

### 1. Backend (Java + Spring Boot on `:8080`)
```powershell
cd a:\dailyciney\backend
$env:JAVA_HOME = "C:\Program Files\Android\Android Studio\jbr" # if java is not in PATH
.\gradlew.bat bootRun
```

### 2. Frontend (React + Vite + Tailwind on `:5173`)
```powershell
cd a:\dailyciney\frontend
npm install
npm run dev
```

Or launch both together with `.\start-dev.ps1` (it installs frontend dependencies on first run and won't start a second backend if one is already running).

### Tests
```powershell
cd a:\dailyciney\backend
.\gradlew.bat test
```
Tests use an in-memory database and the starter catalog, so they need no internet.

## Configuration (`backend/src/main/resources/application.yml`)
| Setting | Default | Meaning |
| --- | --- | --- |
| `dailyciney.sync.boot-live-sync` | `true` | `true`: real live data (starter catalog only as offline fallback). `false`: starter catalog only, no network calls. |
| `dailyciney.sync.auto-cron` | `0 0 6 * * *` | Daily live sync. `-` disables it. |
| `dailyciney.sync.bucket-refresh-cron` | `0 1 0 * * *` | Midnight re-bucketing of films. `-` disables it. |
| `TMDB_BEARER_TOKEN` / `TMDB_API_KEY` | empty | Optional TMDB credentials (can also be set in the UI). |
| `DAILYCINEY_AI_MODEL` | `claude-haiku-5-5` | Claude model used for streaming picks when an Anthropic key is set. |

## Tickets
The Tickets section lists movies, concerts, comedy, sport and theatre on sale at **Kursi**, the ticket site with a 3D view from every seat. Choosing a time opens Kursi, where people pick seats and pay through Razorpay; a "Back to DailyCiney" link brings them back. Films in cinemas also get a "Pick seats in 3D" button on their page when Kursi sells them (matched by TMDB number, or by title).

1. Put Kursi online first (its own README says how) and set its `PARTNER_URL` to DailyCiney's address followed by `/#tickets`.
2. Set `DAILYCINEY_TICKETS_URL` to Kursi's address in Render's Environment, or in `backend/config/application.yml` (`dailyciney.tickets.url`) on a PC. Until then the section stays hidden.

DailyCiney only reads Kursi's public list of shows. Seats, payments and buyers' details stay in Kursi, so there is one set of seats for both sites. The Tickets page uses a list up to a minute old and film pages one up to six hours old, so that browsing films doesn't use up Render's free hours by keeping Kursi awake.

**Streaming first:** when a film is on a streaming service in your region (subscription, free or with ads), its page shows "Watch on …" instead of ticket links. `/api/streaming/on?region=IN&ids=1,2` gives the same answer to Kursi, which then doesn't sell that film.

## Sign in with a mobile number
The sign-in window starts with a mobile number. DailyCiney asks Message Central's **VerifyNow** to text a 6-digit code; the person types or pastes it, and VerifyNow says whether it's right, so DailyCiney never sees or keeps the code. Someone new then says what to call them and gets an account (their username is made from that name; they can change it in Settings).

1. Sign up at [Message Central](https://console.messagecentral.com/) (no card needed; new accounts get free test credit) and open VerifyNow. Its texts use Message Central's own approved template, so no DLT registration is needed.
2. Set `DAILYCINEY_SMS_CUSTOMER_ID` (the customer ID on the console's home page) and `DAILYCINEY_SMS_PASSWORD` (your Message Central password) in Render's Environment, or in `backend/config/application.yml` on a PC. The phone option appears once both are set.
3. When the free credit runs out, top up the wallet in the console (about ₹0.10 to ₹0.20 a code), or remove the two settings to hide the phone option.

Limits that protect the credit: one code a minute and five an hour per number, ten an hour per internet address, five wrong tries per code, codes valid for 10 minutes, and at most `DAILYCINEY_SMS_DAILY_LIMIT` (default 50) texts a day for the whole site. Only Indian mobile numbers (+91) are accepted. A member's number is shown only to them, in Settings; Delete account removes it with everything else.

## Sign in with Google, Facebook, GitHub or Discord
The buttons stay greyed out (and are hidden in a production build) until you add each provider's keys. Add only the ones you want.

1. Create an OAuth app with the provider and register its callback address:

   | Provider | Where | Callback address to register |
   | --- | --- | --- |
   | Google | [Google Cloud console > Credentials](https://console.cloud.google.com/apis/credentials) > Create OAuth client ID > Web application | `http://localhost:5173/api/auth/oauth/google/callback` |
   | Facebook | [Meta for Developers](https://developers.facebook.com/apps) > Create app > Authenticate and request data from users with Facebook Login > Facebook Login settings > Valid OAuth Redirect URIs. To let everyone use it, add the privacy policy (`/privacy.html`) and data deletion instructions (the same page) in App settings > Basic, then publish the app | `http://localhost:5173/api/auth/oauth/facebook/callback` |
   | GitHub | [GitHub > Settings > Developer settings > OAuth Apps](https://github.com/settings/developers) > New OAuth App | `http://localhost:5173/api/auth/oauth/github/callback` |
   | Discord | [Discord Developer Portal](https://discord.com/developers/applications) > your app > OAuth2 > Redirects | `http://localhost:5173/api/auth/oauth/discord/callback` |

2. Copy `backend/config/application.example.yml` to `backend/config/application.yml` and paste in each client ID and secret. That file is in `.gitignore`, so the secrets stay on your machine. (Environment variables `GOOGLE_CLIENT_ID`, `GOOGLE_CLIENT_SECRET`, `GITHUB_CLIENT_ID`, ... work too.)
3. Restart the backend.

When you host the app somewhere else, set `DAILYCINEY_PUBLIC_URL` (for example `https://dailyciney.example.com`) and register `<that address>/api/auth/oauth/<provider>/callback` instead. With an `https` address the sign-in cookies are marked Secure.

How it works: the backend runs the OAuth 2.0 authorization-code flow itself (no extra libraries). A random `state` tied to your browser by a short-lived cookie stops forged callbacks, Google also uses PKCE, and people are only ever sent back to pages inside DailyCiney. A Google/Facebook/GitHub/Discord account is matched by its account id, never by email, so nobody can take over a member by using the same email address.

## Ratings from other sites
Ratings update by themselves after every sync and poster check (and at start-up), or straight away with **Refresh ratings now** in Data sources.

| Source | What it adds | Needs |
| --- | --- | --- |
| Wikidata | Links films to their IMDb, Rotten Tomatoes, Metacritic, Letterboxd and TMDB pages, plus Rotten Tomatoes and Metacritic scores where Wikidata records them (mostly well-known films) | nothing |
| IMDb's daily ratings file ([datasets.imdbws.com](https://datasets.imdbws.com/)) | IMDb rating and vote count for every film with an IMDb id; downloaded at most once a day (about 8 MB) | nothing (IMDb allows it for personal, non-commercial use) |
| IMDb search | Finds IMDb ids for films Wikidata doesn't know, only when the title is identical and the year matches | nothing |
| [OMDb](https://www.omdbapi.com/apikey.aspx) | Rotten Tomatoes and Metacritic scores for newer films; uses at most 900 of the free 1,000 daily requests and rechecks a film every 2 weeks | free key, entered in Data sources |
| TMDB | TMDB rating (and missing posters) | free TMDB key, entered in Data sources |

Films that haven't been released yet show "After release". When a site has no score, its tile still opens a search for the film on that site.

## Streaming picks
The Streaming page (and the "Stream tonight" row on Home) lists films you can stream right now in your region, on the services you pick.

| Source | What it adds | Needs |
| --- | --- | --- |
| TMDB, with data from [JustWatch](https://www.justwatch.com/) | Which services a film is on in each country, plus links to watch it | free TMDB key, entered in Data sources |
| Your ratings, likes and watchlist | Ranks the films for you: more of the languages and genres you rate highly, films on your watchlist first, nothing you've already watched | nothing (guests see the most popular films instead) |
| [Claude](https://console.anthropic.com/) | Picks from the same films and writes a one-line reason for each | Anthropic API key, entered in Data sources (billed per request by Anthropic) |

When Claude is used, the request holds your region, your services, the titles and star ratings of films you've rated and the list of films to choose from. It never includes your username. Picks are kept for 6 hours (5 minutes if Claude couldn't be reached), and **New picks** asks again, at most once every 2 minutes. Without a key, or if Claude can't be reached, DailyCiney's own ranking is shown.

## All on streaming, direct links and Leaving soon
Pick **Your subscriptions** at the top of the Streaming page (saved to your account, or this browser for guests). Only services that stream in your region are offered; shops that only rent or sell films (Apple TV store, Google Play and the like) are left out.

| Source | What it adds | Needs |
| --- | --- | --- |
| TMDB, with data from JustWatch | Every film and series on each service in your region, a page at a time | free TMDB key, entered in Data sources |
| IMDb's daily ratings file | The IMDb rating on every poster; the file is kept in `data/imdb` and downloaded again once a day (about 8 MB, read into memory in a couple of seconds) | nothing |
| Wikidata, then OMDb | The Rotten Tomatoes score on every poster; saved, and checked again after 2 weeks (5 days when none was found). OMDb is used only with a key, for well-known titles Wikidata lacks, at most 150 a day | nothing (OMDb: free key) |
| [Streaming Availability](https://rapidapi.com/movie-of-the-night-movie-of-the-night-default/api/streaming-availability) (Movie of the Night) | Links that open a title straight on Netflix, Prime Video, JioHotstar, Zee5, SonyLIV and the rest, and the Leaving soon list with each title's last day | key from RapidAPI (free plan) or movieofthenight.com, entered in Data sources |

- **Service links** go through DailyCiney (`/api/streaming/open`). With a Streaming Availability key they open the title itself on the service; each title's links are saved for 3 days. Without the key, Netflix, Prime Video, Apple TV, YouTube and Crunchyroll links open that service's search for the title, and other services open TMDB's where-to-watch page for it, which links to the title on each service.
- **Leaving soon** covers the next 60 days and is fetched at most every 12 hours (a few requests), then saved, so it survives a restart. "Good watches" are titles rated IMDb 7 or more (with at least 1,000 votes) or Rotten Tomatoes 75% or more; **Good watches only** can be switched off to see everything leaving. A channel inside a service (such as MUBI on Prime Video) isn't counted as one of your subscriptions.
- DailyCiney keeps to 100 Streaming Availability requests a day (`dailyciney.streaming-availability.daily-limit`), and stops for the day if the service says the plan's allowance is used up; saved answers are still shown.

## Calendar link
On the Watchlist page, **Add to calendar** offers two things:
- **Download calendar file:** a `.ics` file with every film on your watchlist on the day it opens in your region (a Hollywood film without a date for your region is on its US day, and says so). Import it in Google Calendar under Settings, Import & export. It's a snapshot.
- **Subscribe link:** a secret link that calendar apps check every few hours, so the calendar keeps itself up to date. Google Calendar fetches it from Google's servers, so it only works once DailyCiney is reachable from the internet at its public address (`dailyciney.auth.public-url`); while it runs only on your PC, use the file. Anyone with the link can see your watchlist's dates, and **Make a new link** retires the old one.

## Local dates for Hollywood films
Wikipedia's lists only give a film's home-country date. With a TMDB key, DailyCiney looks up upcoming and recent films on TMDB (up to 150 a day, Hollywood and British films first) and adds their cinema dates in the other countries TMDB lists, so a Hollywood film shows on its India date in India. These dates are marked "Date from TMDB"; dates DailyCiney already has for a country are never changed. A later TMDB sync updates these films instead of adding a second copy.

## Postponed and moved films
- **Moved:** each year's Wikipedia list is taken as the truth for that country's dates. When a film moves, its old date is replaced (it used to show on both days), and its page says "Moved from" the old date.
- **Dropped from the list:** a film still to come that disappears from its list is marked postponed. It keeps its dates but leaves the calendar and the "this week" lists, and its page says it may have been postponed or renamed. If a list suddenly lacks a quarter or more of its upcoming films, the page has probably changed format, so nothing is marked and the backend log says so.
- **News before Wikipedia:** release lists often lag behind the news. Any signed-in member can open the film and choose **Release date dropped? Mark as postponed** (and **Not postponed after all** to undo it). The mark stays while the list still shows the old date, and is cleared as soon as the list shows a new one.

## Who can change data sources
Data sources (API keys, syncs, ratings updates) can be changed by anyone using DailyCiney on the computer it runs on, and by members made admins under **Who can change data sources** at the bottom of Data sources. Everyone else can use DailyCiney, sign up, rate and review, but gets "Only DailyCiney's owner can change data sources" and never sees the keys.

"On this computer" means opened at `localhost` (or `127.0.0.1`) on that computer. Visits through a tunnel or proxy (such as Cloudflare Tunnel) also arrive from that computer, so a visit counts as local only when it's addressed to localhost and carries no forwarding headers (`X-Forwarded-For`, `CF-Connecting-IP` and the like). Make yourself an admin before you use DailyCiney from another device.

The database console (`/h2-console`) is switched off, so the database can't be opened from a browser. To look inside the database while DailyCiney runs only on your PC, set `spring.h2.console.enabled` to `true`.

## Visit counts and the Monday email
DailyCiney counts visits itself, on the server, with nothing added to the pages (no cookies, no outside analytics). Each time a person's browser opens the site it's counted under a visitor code: a SHA-256 of the internet address and browser name mixed with a secret that changes every Monday (India time) and is deleted when the week ends, so codes can't be turned back into addresses or matched across weeks. Bots, link previews, monitors and prefetches are left out. Rows are deleted after 10 weeks. The tabs only change the part after `#`, which never reaches the server, so it counts page openings, not tab switches.

Every Monday at 9 AM (India time) last week's counts are emailed through [Resend](https://resend.com): visitors, page loads, a day-by-day table, new members, phones vs computers, and which sites or apps linked here. If the site was asleep or Resend failed then, it tries again every half hour that week (up to 6 times).

1. Sign up at Resend and create an API key with **Sending access**.
2. Set `RESEND_API_KEY` in Render's Environment. The email goes to `DAILYCINEY_REPORT_EMAIL`, or else to the first email address in `DAILYCINEY_ADMINS`.
3. Until you verify a domain in Resend, mail comes from `onboarding@resend.dev` and can only go to the Resend account's own email address. After verifying one, set `DAILYCINEY_MAIL_FROM` (e.g. `DailyCiney <hello@dailyciney.online>`).

Admins can check the numbers at `/api/admin/visits` (add `?week=2026-12-14` for another week) and send a test email with `POST /api/admin/visits/test-email`. To stop the emails, remove `RESEND_API_KEY`.

## Troubleshooting
- **"The file is locked: …\data\dailyciney.mv.db"** — another DailyCiney backend is still running (a second `bootRun` or `java -jar`). Close it first; only one backend can use the database at a time.
- **Feed says "Could not reach Wikipedia"** — the machine is offline or Wikipedia is blocked. You'll see the starter catalog; run **Sync World + Posters Now** in Global Feeds & Sync once you're back online.
- **Some films show a title card instead of a poster** — they're usually small or upcoming regional releases that don't have a poster on Wikipedia or IMDb yet. Add a free TMDB key in Data sources: it's searched as an extra poster source, and saving it re-checks every film without a poster straight away. Films still without one are checked again every 3 days, since posters often appear close to release.
- **Frontend shows "The Java backend is not responding"** — start the backend (step 1) and press Retry.
