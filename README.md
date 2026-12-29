# ATLAS

A lightweight, offline-first prototype that helps a grassroots education NGO diagnose its digital bottlenecks, score five operational areas, pick three focused starting actions, track progress, and download a plain-text summary.

> **Disclaimer:** All scores and action guidance in ATLAS are **illustrative, not validated**. Do not enter real personal or beneficiary data; use mock or organisation-level details only.

---

## Tech Stack

- **Java:** 17+ (tested/targeted for Java 21 LTS)
- **Framework:** Spring Boot `3.5.16` (Maven Wrapper, single monolith)
- **Modules:** Spring Web, Thymeleaf, Spring Data JPA, Spring Security, Jakarta Validation, H2 Database (persistent file mode at `./data/atlas`)
- **Frontend:** Pure semantic HTML5 + Thymeleaf + one local stylesheet (`src/main/resources/static/css/style.css`). **Zero JavaScript** on all ATLAS pages, zero Node.js/npm, zero CDNs.
- **Added on request:** Springdoc OpenAPI (`2.8.5`) at `/swagger-ui.html` (offline bundled UI, protected behind login) and a zero-JS cookie-backed Light/Dark theme toggle (`POST /theme/toggle`).

---

## How to Run

1. **Prerequisites:** Java 17 or later (`java -version`, `javac -version`).
2. **Generate Maven Wrapper scripts** (if `mvnw.cmd` is not yet present in `D:\ATLAS`):
   ```powershell
   mvn -N wrapper:wrapper -Dmaven=3.9.9 -Dtype=only-script
   ```
3. **Run unit & integration tests:**
   ```powershell
   .\mvnw.cmd test
   ```
4. **Start the application:**
   ```powershell
   .\mvnw.cmd spring-boot:run
   ```
5. **Open in browser:** `http://localhost:8081` (configured via `server.port=8081` in `application.properties`)
   - The entry screen shows both **Log in** and **Sign up**.
   - Each account gets its own isolated NGO profile, diagnosis, action plan, and tracker data.
   - Data persists locally in `./data/atlas.mv.db` across restarts; existing single-user data is migrated automatically to the earliest existing account.
   - Reopening `/`, opening `/login` or `/signup`, or reloading the page requires signing in again.

---

## Key Routes

| Route | Purpose | Access |
|---|---|---|
| `/` | Redirects to `/login` (with both Log in and Sign up) | Public |
| `/signup` | Account registration (unique email, BCrypt password) | Public |
| `/login` | Form login (`email` + `password`) | Public |
| `/logout` | CSRF-protected sign out (`POST`) | Authenticated |
| `/theme/toggle` | Zero-JS dark/light cookie toggle (`POST`) | Public |
| `/profile` | NGO profile form (Education active; other sectors marked Planned) | Authenticated |
| `/assessment/problem` | Root problem statement & branch selection (A–D or *I am not sure*) | Authenticated |
| `/assessment/problem/not-sure` | 3 diagnostic prompts + branch re-selection or `needsDiscussion` | Authenticated |
| `/assessment/problem/followup` | Branch Q1/Q2 options, matching follow-ups, tried before, 3-month goal | Authenticated |
| `/assessment/step/{1..5}` | 5 rating pages × 3 required statements (`1–5` scale, Back saves partial) | Authenticated |
| `/results` | 5 illustrative area scores (`0–100`), gated until assessment complete | Authenticated |
| `/actions` | 3 prioritized action cards (High/Medium/Low) with 4 context blocks | Authenticated |
| `/tracker` | Status dropdown (`NOT_STARTED`, `IN_PROGRESS`, `COMPLETED`) + Save | Authenticated |
| `/summary/download` | Downloads `atlas-summary.txt` (`text/plain`) | Authenticated |
| `/swagger-ui.html` | Interactive route docs (Springdoc bundled UI) | Authenticated |

---

## Project Structure

```text
src/main/java/org/atlas/
├── AtlasApplication.java
├── HomeController.java
├── OpenApiConfig.java
├── auth/         # User, UserRepository, AuthService, SecurityConfig, AuthController
├── profile/      # NgoProfile, ProfileForm, ProfileService, ProfileController
├── assessment/   # Answer, education.json loader, StepperModel, AssessmentService, AssessmentController
├── result/       # ActionItem, ResultService (scoring, ties, 3-action rebuild), ResultController
├── tracker/      # TrackerService, TrackerController (/tracker, /summary/download)
└── theme/        # ThemeController, ThemeAdvice (zero-JS dark/light toggle)

src/main/resources/
├── application.properties
├── content/education.json
├── static/css/style.css
└── templates/
```

---

## Assumptions

1. **Multi-user isolation:** Each `User` owns its own `NgoProfile`, `Answer` rows, and `ActionItem` rows via `user_id`. All reads, writes, updates, and summary downloads resolve the owner strictly from the authenticated session, never from request parameters.
2. **Legacy data upgrade:** Existing databases created before multi-user support are backed up and migrated automatically on startup (`LegacyOwnershipMigrator`), assigning pre-existing rows to the earliest existing account without deleting data.
3. **Branch C Question 1 second option:** Added `"Digital tool or fixed timetable"` alongside `"Manual"` in `education.json` so users are not forced into a single option.
4. **Zero-JS follow-up branching:** Choosing branch Q1/Q2 options and answering their matching follow-up prompts uses a 2-stage Post/Redirect/GET flow on `/assessment/problem/followup`.
5. **Completion gating:** `/results`, `/actions`, `/tracker`, and `/summary/download` require both the problem tree (branch A–D or `needsDiscussion`) and all 15 rating answers for the signed-in user.
6. **H2 console disabled:** `spring.h2.console.enabled=false` because the H2 web console relies on frames and JavaScript.
7. **Swagger UI scope:** Added on user request via `springdoc-openapi-starter-webmvc-ui` behind login; all ATLAS application pages remain 100% JavaScript-free.

---

## Built vs. Planned

### Built
- Multi-user BCrypt authentication, CSRF protection, per-user data isolation, login-on-reopen/reload, and persistent H2 file storage
- NGO profile capture with Education sector active and non-education sectors marked `Planned`
- Problem tree with separate `"I am not sure"` (`needsDiscussion`) and branch follow-up screens
- 8-step pure-CSS visual stepper and 5 rating pages (15 required statements on a CSS-only 5-point scale)
- Deterministic scoring (`round((avg − 1) × 25)`), tie-breaking (`data → workflows → tools → skills → challenges`), 3-action limit, and status preservation on rebuild
- Action tracker (`NOT_STARTED`, `IN_PROGRESS`, `COMPLETED`) and plain-text summary download
- Dark (`#080808` / `#101010` / `#ebc013`) and Light theme toggle, responsive down to `360px`, custom `error.html`, and Swagger UI

### Planned (Out of Prototype Scope)
- Multi-sector problem trees and action rules (Health, Livelihoods, Environment, Civic & Governance)
- Multi-NGO / multi-user tenancy and role-based access
- Live AI assistance, paid tool directories, or external advisory/funding discovery

---

## Next Steps

1. **Test questions with real NGOs:** Validate wording, 3-month goal prompts, and scoring thresholds with grassroots education coordinators.
2. **PostgreSQL migration:** Swap the H2 file datasource for PostgreSQL in `application.properties` and add Flyway/Liquibase migrations before any hosted deployment.
3. **More sectors:** Add sector-specific JSON content files alongside `education.json` and enable those options in `ProfileForm` / `ProfileService`.
