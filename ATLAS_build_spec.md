# ATLAS prototype: build specification

## 0. Instructions to the coding agent
- Build exactly this scope. Ask before you add a feature or dependency.
- The developer must explain the code in an interview. Write simple, readable code with short comments on the logic.
- Work in the milestone order (section 11). After each milestone, run the tests, then report what you built.
- State each new assumption in the README. Do not claim that something works if you did not run it.

## 1. Product
ATLAS helps a grassroots NGO find its digital problems and get a starting plan.
Flow: sign up → NGO profile → problem tree → rating pages → results → 3 actions → tracker → summary download.

## 2. Stack
- Java 17 or later, current stable Spring Boot, Maven wrapper, monolith
- Spring Web, Thymeleaf, Spring Data JPA, Spring Security, Validation, H2 (file mode)
- HTML and one CSS file. **No JavaScript, Node.js, Next.js or React.** No CDN files.
- Must start with `./mvnw spring-boot:run` at `http://localhost:8080`

## 3. Do not build
- Live AI, online hosting, admin role or screens, more than one NGO, drag-and-drop
- Paid tool suggestions, more than 3 actions
- One long assessment page
- Hiring, internships, funding discovery, advisory networks
- Real personal or beneficiary data

## 4. Structure
Packages under `org.atlas`: `auth`, `profile`, `assessment`, `result`, `tracker`.
Each request goes: Controller → Service → Repository. Put no business logic in controllers or templates.
Keep questions, tree and action rules in `src/main/resources/content/education.json`.

## 5. Data
| Entity | Fields |
|---|---|
| User | id, email (unique), passwordHash (BCrypt) |
| NgoProfile | name, size, focusAreas, location, sector, techSupport, internet (weak/good), languages, smartphones (few/most), donorReports |
| Answer | questionId (unique), rating (1–5, nullable), text (nullable) |
| ActionItem | area, title, reason, priority, effort, status (NOT_STARTED, IN_PROGRESS, COMPLETED) |

Only one account can register. After that, `/signup` redirects to `/login`. All other pages need a login. Keep CSRF protection on.

## 6. Routes
`/`, `/signup`, `/login`, `/profile`, `/assessment/problem`, `/assessment/step/{1..5}`, `/results`, `/actions`, `/tracker`, `/summary/download` (plain text)

Save each step on Next. Back shows the saved answers. A user cannot open results before all steps are complete.

## 7. Problem tree (education sector only)
Show other sectors as "Planned".

Root: "What problem do you want to solve first?" (typed answer, then the user selects a branch). The code does not interpret the typed text.

If the user selects "I am not sure": ask "Describe last week. Where did work stop or repeat?", "Where do you keep this information?" and "Who changes it?". Then ask for a branch again. If still not sure, set `needsDiscussion`, use no priority branch and continue.

| Branch | Area | Question 1 → options: follow-up | Question 2 → options: follow-up |
|---|---|---|---|
| A. Enrolment and attendance | workflows | How do you record a new student? → Paper: Who types it later, and what gets lost? / Spreadsheet: How do you find duplicates? | What happens when a student stops attending? → Found late: Who checks, and how frequently? / No follow-up: Who must contact the family? |
| B. Teaching and results | tools | How do you know that a student learns? → Tests: Where do you keep marks? / No tests: What do teachers observe? | What makes lessons difficult? → Devices or internet: What do students have at home? / Language or content: What do they not understand? |
| C. Teachers and volunteers | skills | How do you assign teachers? → Manual: What happens when a teacher is absent? | Which digital work is difficult? → Skills: Which task needs help? / Time: Which report takes longest? |
| D. Data and donor reports | data | How do you prepare a donor report? → Many files: Which numbers disagree? / Missing data: What changed before the loss? | Who can edit student data? → Everyone: How do you trace changes? / One person: What happens when they are away? |

Put the tree page and the follow-up page on separate screens. End the branch with: "What did you try before?" and "What result do you want in 3 months?"

## 8. Rating pages
Five pages, three statements each. Scale: Strongly disagree (1), Disagree (2), Neither (3), Agree (4), Strongly agree (5). All are required. "Agree" is always the good answer.

- **Tools:** Our staff have devices for their work. / Our internet works when we need it. / Our tools suit our daily work.
- **Workflows:** We record each new student the same way. / We follow up quickly when a student is absent. / We rarely enter the same information twice.
- **Data:** We keep student records in one place. / We can recover a record if it is lost. / Only the correct people can change records.
- **Team skills:** Staff can use spreadsheets or forms. / New staff get help to learn our tools. / More than one person can do each important task.
- **Challenges:** We have time to improve how we work. / We can prepare reports on time. / Our team is ready to try a new method.

## 9. Scoring and actions
- Area score = round((average − 1) × 25), from 0 to 100.
- 60 or more: strength. Below 60: area to improve.
- Label all scores "Illustrative, not validated".
- Choose exactly 3 areas: first the selected branch area, then the lowest scores from the other areas. Ties: data, workflows, tools, skills, challenges. With no branch, use the 3 lowest.
- If a chosen area scores 60 or more, say that the action maintains or improves it.

| Area | Action | Effort | If internet is weak |
|---|---|---|---|
| tools | List devices and gaps, then select one free tool that fits | Low | Select a tool that works offline |
| workflows | Write one standard process with a simple form | Medium | Use a paper form with a weekly entry time |
| data | Make one master sheet with access rules and a weekly backup | Medium | Keep an offline copy |
| skills | Train two people on one task and write a one-page guide | Low | Print the guide |
| challenges | Give one person 1 hour each week for improvements | Low | No change |

Priority: High, Medium, Low in the order chosen. Each action card shows:
1. What you told us (the lowest-rated statement and rating)
2. What you possibly do not know (one fixed sentence for each area)
3. What fits your surroundings (include the language and smartphone facts when relevant)
4. How we can help (setup and training)

If answers change, rebuild the actions. Keep the status for an action whose area stays.

The summary contains: profile, problem text, branch, follow-up answers, wanted result, scores, actions, status and `needsDiscussion`.

## 10. Interface
- Dark background (#080808), cards (#101010), yellow accent (#ebc013), rounded corners.
- Each page has a title and a one-line explanation. Rating cards are stacked, with Back and Next at the bottom.
- Make the 5-point scale from styled radio inputs on a horizontal line with a dot and label. CSS only. Keep it keyboard-accessible and highlight the focused card.
- Tracker: one status drop-down and a Save button for each action.
- Usable at 360 px width. No horizontal scroll.

## 11. Milestones
1. Project, login, profile
2. Problem tree and rating pages
3. Scoring, results, actions
4. Tracker, summary download, mobile styles, README

## 12. Acceptance tests
- A new user can complete the full flow with mock NGO data.
- Unit tests cover scoring, ties, branch priority and the 3-action limit.
- Data and status stay after a restart.
- A logged-out user cannot open protected pages.
- The README gives run steps, assumptions, Built and Planned lists, and next steps (test questions with real NGOs, PostgreSQL, more sectors).
