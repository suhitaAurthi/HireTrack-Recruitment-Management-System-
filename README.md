# HireTrack — Recruitment Management System (CSE 3220)

HireTrack is a Spring Boot 3 recruitment management platform covering the complete hiring lifecycle: job vacancy management, candidate registration and applications, interview scheduling and evaluation, candidate ranking, in-app notifications, and recruitment analytics.

## Tech Stack
- **Backend:** Java 21, Spring Boot 3.3.5 (Web, Data JPA, Security, Validation), Lombok
- **Database:** H2 (default in-memory for local dev/testing) & PostgreSQL (via environment variables)
- **Frontend:** HTML5, CSS3, Vanilla JS, Thymeleaf-ready templates, Chart.js 4 (via CDN)
- **Testing & CI:** JUnit 5, Mockito, Spring MockMvc, GitHub Actions

## Running Locally
```powershell
# Run all unit and integration tests
.\mvnw.cmd clean test

# Build the executable JAR
.\mvnw.cmd clean package

# Start the application (default port 8080, H2 in-memory DB)
.\mvnw.cmd spring-boot:run
```

> Configure PostgreSQL via environment variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD`, `SPRING_DATASOURCE_DRIVER_CLASS_NAME`). Never commit credentials.

---

## Module 1 — Job & Vacancy Management (Member 1)
*Reserved for Member 1's module documentation (`feature/job-vacancy`).*

---

## Module 2 — Authentication, Candidate Profiles & Applications (Member 2)
*Reserved for Member 2's module documentation (`feature/candidate-application`).*

---

## Module 3 — Interview Management, Evaluation, Ranking, Notifications & Analytics (Member 3)

### 1. Interview Management
- Full interview lifecycle: schedule, view all / filter by application, view detail, edit/reschedule, cancel, and query upcoming scheduled interviews.
- **5 Core Validation Rules (`InterviewServiceImpl`):**
  1. **Future Date:** Rejects scheduling or rescheduling in the past.
  2. **Interviewer Overlap Prevention:** Uses `durationMinutes` (15–480 mins, default 60) to compare `[start, end)` intervals against all active `SCHEDULED` interviews of the same interviewer. Back-to-back slots are permitted.
  3. **Required Mode-Specific Fields:** `ONLINE` interviews require a valid `http://` or `https://` meeting link; `ONSITE` interviews require a physical location. Interviewers must be enabled users with `ROLE_RECRUITER` or `ROLE_ADMIN`.
  4. **Active Status Integrity:** `CANCELLED` and `COMPLETED` interviews never block time slots and cannot be edited or cancelled again. Cancelling an application's last active interview reverts its status to `SHORTLISTED`.
  5. **Application Integrity:** Prevents scheduling interviews for non-existent or closed (`HIRED`, `REJECTED`, `WITHDRAWN`) applications. Scheduling transitions the application to `INTERVIEW_SCHEDULED`.

### 2. Interview Evaluation & Feedback
- One-to-one evaluation (`InterviewFeedback`) per interview with `technicalScore`, `communicationScore`, `overallScore`, `comments`, and hiring `recommendation` (`HIRE`, `HOLD`, `REJECT`).
- **Scoring Model (`0–100` scale):**
  $$\text{Overall Score} = \frac{\text{Technical Score} + \text{Communication Score}}{2}$$
- Validates that scores fall within `[0, 100]`, rejects duplicate feedback per interview (`409 Conflict`), blocks feedback on cancelled interviews, and automatically marks a `SCHEDULED` interview as `COMPLETED` when feedback is submitted.
- Supports updating full feedback (`PUT /api/feedback/{id}`) or updating only the recommendation (`PATCH /api/feedback/{id}/recommendation`).

### 3. Candidate Ranking Logic
- Scopes rankings strictly to applicants of the selected job vacancy (`RankingServiceImpl`).
- Averages `overallScore` (plus technical and communication sub-scores) strictly across **completed** interview evaluations (`InterviewStatus.COMPLETED`).
- Sorts ranked candidates in **descending order** using standard competition ranking for ties (e.g., `1, 2, 2, 4`).
- **Missing Feedback Handling:** Applicants with no completed interview feedback are displayed in a separate **Unscored Applicants** section (`averageScore = null`, `rank = null`) so missing feedback is never treated as a score of `0`.

### 4. In-App Notification System
- Persists user-scoped notifications (`Notification`) keyed by `User.id` (never `CandidateProfile.id`), with unread queries, unread badge counts, ownership-checked mark-as-read, and mark-all-as-read.
- **Automated Event Triggers:**
  | Event | Trigger Location | Notification Type |
  |---|---|---|
  | Interview scheduled | `InterviewServiceImpl.scheduleInterview()` | `INTERVIEW_SCHEDULED` |
  | Interview rescheduled (only when schedule fields change) | `InterviewServiceImpl.updateInterview()` | `INTERVIEW_RESCHEDULED` |
  | Interview cancelled | `InterviewServiceImpl.cancelInterview()` | `INTERVIEW_CANCELLED` |
  | Final decision (`HIRED` / `REJECTED`, only on actual status transition) | `ApplicationServiceImpl.updateApplicationStatus()` | `APPLICATION_STATUS_CHANGED` |
- Notification persistence errors are isolated and logged so they never disrupt or roll back core application or interview workflows.

### 5. Recruitment Analytics Dashboard & Hiring Funnel
- Backed exclusively by JPA repository aggregations in `AnalyticsServiceImpl` (zero database queries or calculations in `AnalyticsController`).
- **Tracked Statistics:**
  - Total Jobs, Total Applications, Total Interviews, Total Hires
  - Applications per Job (bar chart, including zero-application vacancies)
  - Applications by Status (doughnut chart across all `ApplicationStatus` values)
  - **True Sequential Hiring Funnel (`Applied → Shortlisted → Interview → Selected`):** computes monotonic reached-stage counts and stage-to-stage conversion percentages using defined transition rules (retaining post-interview rejections in the `Interview` stage count), with `Rejected` and `Withdrawn` tracked separately as terminal outcomes
  - Interview Performance: Scheduled interviews this week (Mon–Sun), average completed interview score (`/100`), and interview status breakdown (`SCHEDULED`, `COMPLETED`, `CANCELLED`)
- Visualizations powered by **Chart.js** via CDN (no extra Maven dependency).

### 6. Routes & API Endpoints (Member 3)

#### UI Pages
| Page | Route | Access |
|---|---|---|
| Interview List & Filters | `/interview/list.html` | Recruiter, Admin |
| Schedule / Edit Interview Form | `/interview/form.html` | Recruiter, Admin |
| Interview Detail | `/interview/detail.html?id={id}` | Authenticated |
| Evaluation Feedback Form | `/interview/feedback-form.html?interviewId={id}` | Recruiter, Admin |
| Candidate Ranking Leaderboard | `/interview/ranking.html` | Recruiter, Admin |
| Notifications Inbox | `/notifications/list.html` | All Authenticated Users |
| Recruitment Analytics Dashboard | `/analytics/dashboard` | Recruiter, Admin |

#### REST API Endpoints
| Module | Method | Endpoint | Access |
|---|---|---|---|
| **Interviews** | `GET` | `/api/interviews` (`?applicationId=`) | Recruiter, Admin |
| | `GET` | `/api/interviews/form` (`?applicationId=`) | Recruiter, Admin |
| | `GET` | `/api/interviews/{id}` | Authenticated |
| | `POST` | `/api/interviews` | Recruiter, Admin |
| | `PUT` | `/api/interviews/{id}` | Recruiter, Admin |
| | `PUT` | `/api/interviews/{id}/cancel` | Recruiter, Admin |
| **Feedback** | `GET` | `/api/feedback/form?interviewId={id}` | Recruiter, Admin |
| | `GET` | `/api/feedback` (`?applicationId=`) | Recruiter, Admin |
| | `GET` | `/api/feedback/{id}` | Recruiter, Admin |
| | `GET` | `/api/feedback/interview/{interviewId}` | Recruiter, Admin |
| | `POST` | `/api/feedback` | Recruiter, Admin |
| | `PUT` | `/api/feedback/{id}` | Recruiter, Admin |
| | `PATCH` | `/api/feedback/{id}/recommendation?recommendation=...` | Recruiter, Admin |
| **Ranking** | `GET` | `/api/rankings/jobs` | Recruiter, Admin |
| | `GET` | `/api/rankings/job/{jobId}` | Recruiter, Admin |
| **Notifications** | `GET` | `/api/notifications` | Authenticated |
| | `GET` | `/api/notifications/unread` | Authenticated |
| | `GET` | `/api/notifications/unread/count` | Authenticated |
| | `PUT` | `/api/notifications/{id}/read` | Authenticated (owner) |
| | `PUT` | `/api/notifications/read-all` | Authenticated |
| **Analytics** | `GET` | `/analytics/dashboard` | Recruiter, Admin |
| | `GET` | `/api/analytics/dashboard` | Recruiter, Admin |
| | `GET` | `/api/analytics/funnel` | Recruiter, Admin |

### 7. Screenshots (Member 3 Pages)
*Save your captured screenshots into `docs/screenshots/` using the filenames below to render them automatically on GitHub:*

- **Interview Schedule List:** `docs/screenshots/interview-list.png`
- **Schedule / Edit Interview Form:** `docs/screenshots/interview-form.png`
- **Interview Evaluation & Live Score Form:** `docs/screenshots/feedback-form.png`
- **Candidate Ranking Leaderboard:** `docs/screenshots/candidate-ranking.png`
- **Notifications Inbox:** `docs/screenshots/notifications-inbox.png`
- **Recruitment Analytics Dashboard:** `docs/screenshots/analytics-dashboard.png`
