# Shobdo

A Bangla Dictionary Webservice

Shobdo ("শব্দ", meaning "word" in Bangla) is a modern dictionary application that provides Bangla word definitions, pronunciations, and related information through a web interface.

## Project Structure

- `/application/shobdo-app`: Play Java backend API service
- `/client/react`: Vite + React frontend (primary UI)
- `/client`: Nginx configuration
- `/data`: Dictionary data files (MongoDB dump, 42k+ words)
- `/deploy`: Docker Compose and environment configuration
- `/scripts`: Utility scripts

## Getting Started (Local)

### Prerequisites

- [Docker](https://www.docker.com/) and Docker Compose
- [sbt](https://www.scala-sbt.org/) (to build the backend)
- [Node.js](https://nodejs.org/) 18+ and npm (to build the frontend)
- `make`

### 0. Install Git LFS

The MongoDB seed (`data/mongodump/Dictionary.gz`) is stored with Git LFS: `brew install git-lfs && git lfs install` **before** cloning (or run `git lfs pull` afterwards).

### 1. Copy the environment template

```bash
cp deploy/local.env.template deploy/local.env
```

`deploy/local.env` is gitignored and never committed.

Set `SHOBDO_SESSION_SECRET` in it (`openssl rand -base64 48`). It signs the session cookie; the backend refuses to start in Docker or production without it.

### 2. Set up Google OAuth

Sign-in uses Google Identity Services. You need a Google OAuth client ID:

1. Go to [Google Cloud Console](https://console.cloud.google.com) → **APIs & Services** → **Credentials**
2. Click **Create Credentials** → **OAuth client ID** → Application type: **Web application**
3. Under **Authorised JavaScript origins**, add:
   - `http://localhost:32779` (local Docker)
   - Your production URL (e.g. `https://www.shobdo.info`)
4. No redirect URIs needed — this uses the GSI popup flow, not redirects
5. Copy the **Client ID** (format: `xxxx.apps.googleusercontent.com`)

Open `deploy/local.env` and set:

```
SHOBDO_GOOGLE_CLIENT_ID=your-client-id.apps.googleusercontent.com
```

This single value is used by both the backend (to verify ID tokens) and the frontend (to render the Google sign-in button). `make start-docker-compose` propagates it automatically.

### 3. Install git hooks

```bash
make install-hooks
```

This installs a pre-commit hook that runs `sbt test` automatically when backend files (`application/shobdo-app/app/`, `conf/`, `test/`) are staged. Frontend-only commits skip it.

### 4. Build the backend Docker image

This only needs to be re-run when backend source changes.

```bash
cd application/shobdo-app
make build-docker-image-from-source
cd ../..
```

### 5. Start the stack

```bash
make start-docker-compose
```

This will:
- Generate `client/react/.env.local` from `deploy/local.env`
- Install frontend dependencies and run `vite build`
- Start MongoDB, the Play backend, and the Nginx frontend via Docker Compose

The app will be available at **http://localhost:32779**

MongoDB data (150,524 words) is restored automatically on first startup.

### 6. Stop the stack

```bash
make stop-docker-compose
```

---

## Setting Up an Admin User

There is no sign-up flow for elevated roles — the first OWNER must be assigned directly in MongoDB. All subsequent role assignments can be done through the Admin panel in the UI.

**1. Start the stack and sign in at least once** so your user document exists in MongoDB.

**2. Assign the OWNER role directly in MongoDB:**

```bash
docker exec deploy-mongo-1 mongosh Dictionary --eval \
  'db.Users.updateOne({ email: "your@email.com" }, { $set: { role: "OWNER" } })'
```

**3. Sign out and sign back in.** The session will pick up the new role.

An "অ্যাডমিন" link will appear in the site footer. From there you can assign roles to other users via the Admin panel.

**Role hierarchy:**

| Role | Can assign |
|---|---|
| USER | — |
| REVIEWER | — |
| ADMIN | USER, REVIEWER |
| OWNER | USER, REVIEWER, ADMIN, OWNER |

---

## User Request (Contribution) System

Signed-in users can suggest one thing: a **new word** that is missing from the dictionary. A suggestion is queued as a **pending request** and the word is created only after a REVIEWER approves it. Meanings and edits cannot be suggested.

### How it works

```
User suggests a word → stored as PENDING → REVIEWER approves → word created in the dictionary
```

Only the spelling is stored, trimmed and in Unicode NFC form. Approval creates the word through `WordLogic`; the new word starts without meanings.

### Enabling crowdsourcing

1. **Bootstrap an OWNER** (see above)
2. Sign in to the app and open **অ্যাডমিন** in the footer
3. Assign the **REVIEWER** role to trusted users from the Admin panel
4. Signed-in users can now suggest words; REVIEWERs approve them

### Submission flows

| What | Who | How |
|---|---|---|
| Suggest a new word | Any signed-in user | "অবদান" panel in footer → "নতুন শব্দ" tab |
| View my submissions | Any signed-in user | "অবদান" panel → "আমার জমা" tab |
| Approve | REVIEWER+ | "পর্যালোচনা" panel in footer |

### API reference

| Method | Path | Auth | Description |
|---|---|---|---|
| `POST` | `/api/v1/requests/words` | signed in | Suggest a new word. Body: `{ "spelling": "শব্দ" }`. `201` with the stored request |
| `GET` | `/api/v1/requests/mine` | signed in | List the caller's own pending requests |
| `GET` | `/api/v1/requests` | REVIEWER+ | List all pending requests |
| `GET` | `/api/v1/requests/:requestId` | any | Get a specific request by id |
| `POST` | `/api/v1/requests/:requestId/approve` | REVIEWER+ | Approve a pending request and create the word. `200` on success |

A refused suggestion answers `{ "error": "...", "code": "..." }`:

| Status | `code` | When |
|---|---|---|
| `400` | `INVALID_SPELLING` | The spelling is empty or has letters of a foreign script |
| `409` | `WORD_EXISTS` | The word is already an active entry |
| `409` | `ALREADY_SUGGESTED` | The same spelling is already pending |
| `401` | — | Not signed in |

### Request lifecycle

A request is **ACTIVE** (pending) until it is approved. On approval:
- The word is created
- The request status is flipped to **DELETED** (used as "merged/closed") and the approver's id is recorded

Requests of the kinds that could be made earlier (word updates, meaning changes) are refused on approval with `400` and stay pending.

There is currently no reject/dismiss endpoint — requests stay pending until explicitly approved or manually removed from MongoDB.

---

## Built With

* [Play Java Framework](https://www.playframework.com/) — Backend API (Java)
* [React 18](https://react.dev/) + [Vite](https://vitejs.dev/) — Frontend UI
* [Nginx](https://nginx.org/) — Static file serving and reverse proxy
* [MongoDB](https://www.mongodb.com/) — Primary datastore for words
* [Redis](https://redis.io/) — Caching (infrastructure wired, currently disabled)
* [Docker](https://www.docker.com/) — Container platform for development and deployment
* [Google Identity Services](https://developers.google.com/identity) — User authentication
