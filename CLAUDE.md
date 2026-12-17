# CLAUDE.md

This file provides guidance to Claude Code (claude.ai/code) when working with code in this repository.

Shobdo is a Bangla dictionary web app (~42k words). Three parts: a Play Java REST API, a Vite + React frontend, and offline Python data-enrichment scripts. See `Readme.md` for setup, the admin bootstrap, and the contribution-request API tables. `BACKLOG.md` is a summary of planned work (GitHub issues are the source of truth).

## Commands

Run from the repo root unless noted.

```bash
cp deploy/local.env.template deploy/local.env   # once; set SHOBDO_GOOGLE_CLIENT_ID and SHOBDO_SESSION_SECRET
make install-hooks                              # pre-commit hook: runs `sbt test` when backend files are staged
(cd application/shobdo-app && make build-docker-image-from-source)  # rebuild backend image after backend changes
make start-docker-compose      # generates client/react/.env.local, sitemap, vite build, then mongo + backend + nginx at http://localhost:32779
make stop-docker-compose
make restore-seed               # reload the seed into the running compose mongo (replaces local data) and create the indexes
make start-docker-compose-combined   # single-image variant (deploy/Dockerfile, supervisord + nginx_combined.conf)
```

Backend (`application/shobdo-app`, Java 8, sbt):
```bash
make test                       # starts a mongo container (recreates it!) then `sbt test`
sbt test                        # needs mongo reachable; test config in test/resources/application.conf
sbt "testOnly unit.WordLogicTest"
sbt "testOnly integration.WordControllerTests -- -t <name>"   # adjust to the JUnit runner in use
make run                        # mongo container + `sbt clean run` (port 9000)
```

Frontend (`client/react`): `npm run dev` (Vite dev server), `npm run build`, `npm test` (`node --test`, no dependencies; covers `src/lib/phonetic`). No lint setup.

Python scripts (`scripts/python_enrichment`): `poetry install`, then `poetry run python src/<module>/<script>.py`. Tests: `poetry run pytest` (offline; covers `src/discovery`). Format/lint with black, isort, ruff (pre-commit config included). See `scripts/README.md` for the data access policy.

## Architecture

**Backend layering** (`application/shobdo-app/app/`): feature packages (`word`, `phrase`, `user`, `like`, `request`, `analytics`) each follow `controllers/*Controller` → `*Logic` → `stores/*Store` interface → `*StoreMongoImpl`, with domain objects under `objects/`. Routes are all in `conf/routes`. Order matters there: e.g. `/words/random` and `/requests/mine` must precede the `/:id` routes.

**Notable behaviors:**
- Auth: Google ID token is verified by the backend, then identity and role are stored in Play's signed-cookie session (`userId`, `userRole`, etc.). There is no server-side session store, so logout can't revoke sessions. Role checks read `userRole` from the session (`ControllerUtils`). Roles: USER < REVIEWER < ADMIN < OWNER. The cookie is signed with `SHOBDO_SESSION_SECRET` (env only, never in the repo); in production mode Play refuses to start without it. Mobile app (`app/filters`): sign-in with `X-Shobdo-Client: app` also returns `sessionToken` (the signed cookie value), which the app sends back as `X-Shobdo-Session`; CORS is answered only for `shobdo.app.origins` on `/api/`; app client IDs come from `SHOBDO_GOOGLE_IOS_CLIENT_ID`/`SHOBDO_GOOGLE_ANDROID_CLIENT_ID`.
- Contribution flow: a signed-in user can suggest only a new word (`POST /api/v1/requests/words`). It is stored as a `UserRequest` document (WORD / CREATE) whose body is just the trimmed NFC spelling, and a REVIEWER's approval creates the word through `WordLogic`. Refusals answer JSON with a `code` (`INVALID_SPELLING`, `WORD_EXISTS`, `ALREADY_SUGGESTED`). On approval the status is set to `DELETED` (it means "merged/closed"). Stored requests of other kinds (old data) cannot be approved. There is no reject endpoint.
- Creating, changing and deleting words, meanings, synonyms and antonyms need ADMIN (role from the session); reads are public. Scripts write to a local backend with a self-signed ADMIN session (`word_client/session.py`).
- Words are looked up by spelling via `POST` bodies because Bengali characters break route paths (`/words/postget`, `/words/search`).
- `WordLogic` uses Guava `Striped` locks for per-word writes and `RandomWordPool` for random picks. `WordCache` is an in-memory cache (per instance, lost on restart); the Redis variant `WordCacheRedis` is disabled (the Makefile and compose redis blocks are commented out).
- Search (`word/search`): `WordSearch` reads all prefix matches from the store, `SearchRanker` orders them (exact, single words before phrases, shorter, dictionary order) and returns the top 40; answers are cached and dropped when a word with that prefix is created, updated or deleted. At startup one low-priority thread (`SchedulerModule`) fills the random pool, then pre-computes the answers for every letter and the two-character prefixes with 200+ words.
- `SchedulerModule` runs periodic Akka tasks. Analytics events are written fire-and-forget to a MongoDB `Analytics` collection (90-day TTL index).
- `GET /api/v1/health` also reports the running build (`utilities/BuildInfo`): commit, commit date and branch from the `SHOBDO_GIT_*` variables the Makefile passes to `docker build` (on Render: `RENDER_GIT_COMMIT`/`RENDER_GIT_BRANCH`), plus the start time. The settings page shows every field.
- `/bn/word/:spelling` for crawlers: nginx's `$is_bot` map (link-preview bots and search engines) sends them to `WordController.wordOgPage`, which returns the full entry as HTML built by the pure `word/page/WordPage` (title, description, canonical, PNG preview image, schema.org `DefinedTerm`, synonyms linked). Visitors get the app, which sets its own canonical (none in `index.html`). The sitemap is an index (`public/sitemap.xml`) plus parts of up to 45,000 links, generated from the seed by `make generate-sitemap`; commit them after a seed update.
- Phrases (idioms and proverbs, backend only): package `phrase`, collection `Phrases`, one document per text with `kind` IDIOM or PROVERB. Reads are public (`/api/v1/phrases/search`, `/with-word`, `/count`, `/daily` (phrase of the day, shown in the word-of-the-day strip), `/random` (the random button in those sections), `/:id`); create, update and delete need ADMIN. The server sets `words` (the phrase's words) for "phrases with this word".
- Word test (timed game, backend only): package `wordtest` is the bank of stored tests with their answers (ADMIN; topped up to 50 at startup; question rules in the pure `TestBuilder`), package `testattempt` is a player taking one.
- Attempts: the server's clock decides time (120 s + 2 s grace), an answer is final, and the right option is sent only for an answered question.

**Frontend:** `client/react/src` is the primary UI (state in `context/AuthContext` and `LikeContext`, every API call via `apiFetch` in `api.js`: relative on the website; in the native app (`lib/platform`) it goes to `https://www.shobdo.info` with `X-Shobdo-Client: app` and the stored session token (`lib/appSession`), Bengali phonetic input via `lib/ridmik.js`). Under the word-of-the-day strip, `SectionsBar` switches অভিধান · বাগধারা · প্রবাদ · পছন্দের শব্দ (`viewMode` in `App.jsx`); in বাগধারা and প্রবাদ the same search box searches phrases of that kind (`PhraseList`, `PhraseDetail`; API calls in `api.js`). Sound-alike suggestions run in the browser (`lib/phonetic`): Ridmik's output → sound key (ই/ঈ, শ/ষ/স, ঋ/রি …) → likely spellings from a letter model → only dictionary words, checked by a compact word filter. Its data file `lib/phonetic/data/phoneticData.json` (~230 KB gzip, loaded when the page is idle) is built from the seed by `make generate-phonetic-data` and committed; regenerate it after a seed update. nginx (`client/nginx*.conf`) proxies `/api` to the backend and serves `client/react/dist`. The same build is the Capacitor app (`capacitor.config.json`, `ios/`, `android/`; `isNativeApp()` in `lib/platform.js`): sign-in there uses `lib/nativeGoogleSignIn.js` instead of GIS, and no service worker; see `mobile/README.md`. The Google client ID reaches the frontend only through `deploy/local.env` → `make generate-react-env` → `client/react/.env.local`.

**Data/scripts:** `data/mongodump` is restored automatically on first Mongo startup; `create-indexes.js` there is the one place for collection schemas and indexes: the Words indexes (one ACTIVE entry per spelling, unique word `id`) and the Phrases `$jsonSchema` validator and indexes; run it after every load. `scripts/generate-sitemap.mjs` builds the sitemap from the BSON dump during `build-react`. The Python pipeline (`word_client/` writes only via the REST API; `store/` offers snapshot and rollback) uses Gemini to find missing words, generate entries, and classify words. `src/phrases/` turns the curated idiom list into Phrases API payloads and loads them into a local backend (signs a local ADMIN session with its `SHOBDO_SESSION_SECRET`; refuses other hosts).
