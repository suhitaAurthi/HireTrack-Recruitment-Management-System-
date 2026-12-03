# HireTrack — Recruitment Management System (RMS)

> An end-to-end, role-based Recruitment Management System built with **Spring Boot 3.3.5**, **Java 21**, **Spring Security 6**, **PostgreSQL 16**, and **Docker Compose**, engineered with clean layered architecture, 11 relational tables, and 6 Gang of Four (GoF) design patterns.

---

## 👥 Team Modules & Scope (CSE 3220)

### Member 1 — Job Vacancy Management
* **Vacancy Lifecycle:** Create, update, and delete job postings with salary ranges, categories, open headcount, education/experience requirements, and required technical skills.
* **Publishing & Status Controls:** Publish/unpublish drafts, close/reopen vacancies, and enforce application deadlines automatically (`isVisibleToCandidates`).

### Member 2 — Authentication, Candidate Profiles, Applications & Admin Governance
* **Authentication, RBAC & Recruiter Approval Gate:** Registration, session login/logout, BCrypt password hashing (10 rounds), and role-based access control (`ROLE_ADMIN`, `ROLE_RECRUITER`, `ROLE_CANDIDATE`). Self-registered recruiter accounts start disabled (`Pending Approval`) until verified and enabled by an Admin, and public `ROLE_ADMIN` self-registration is blocked.
* **Candidate Profile & CV Storage:** Candidate credentials, technical skills catalog, and secure PDF/DOCX resume upload & download.
* **Application Pipeline:** Job application submission with database-level duplicate prevention (`uk_candidate_job`), status transitions (`SUBMITTED`, `UNDER_REVIEW`, `SHORTLISTED`, `INTERVIEW_SCHEDULED`, `HIRED`, `REJECTED`, `WITHDRAWN`), and candidate self-withdrawal.
* **Admin Oversight & Recruiter Audit:** Dedicated `/admin.html` governance portal tracking which recruiter performed each approval/rejection/interview action, inline evaluation summaries, and user account Enable/Disable controls (`/api/admin/users`).
* **Unified Multi-Page UI & DevOps:** Consistent role-aware navigation bar across all pages, multi-stage `Dockerfile`, and `docker-compose.yml` with PostgreSQL.

### Member 3 — Interviews, Evaluations, Rankings, Notifications & Analytics
* **Interview Scheduling:** Online and onsite interview scheduling with conflict/double-booking prevention, rescheduling, and automatic status synchronization.
* **Evaluation & Scoring:** Structured `0–100` technical & communication scoring, equal-weighted overall calculation, and hiring recommendations (`HIRE`, `HOLD`, `REJECT`).
* **Candidate Ranking Leaderboard:** Job-wise descending score rankings with tie handling and unscored applicant separation.
* **In-App Notifications & Analytics:** Real-time notification inbox (unread badges, mark-as-read) and Chart.js Recruitment Analytics & Sequential Hiring Funnel dashboard.

---

## 🛠️ Tech Stack

* **Backend:** Spring Boot 3.3.5, Java 21, Spring Security 6, Spring Data JPA, Hibernate ORM 6.5, Bean Validation
* **Frontend:** Multi-page HTML5, CSS3 (Linear/Notion editorial design system, Plus Jakarta Sans), Vanilla JS, Chart.js
* **Databases:** PostgreSQL 16 (Docker / Production) · H2 In-Memory Database (Local Dev & Automated Tests)
* **DevOps & CI:** Multi-stage Docker build, Docker Compose, GitHub Actions CI (`mvn test`), Maven Wrapper (`mvnw`)
* **Testing:** JUnit 5, Mockito, AssertJ, Spring Security Test, MockMvc (150+ automated unit & integration tests)

---

## 📐 Design Patterns Implemented (6 GoF Patterns)

| # | Pattern | Component / Classes | Domain Problem & Justification |
|---|---|---|---|
| 1 | **Singleton** | Spring Beans, `BCryptPasswordEncoder`, `SecurityConfig` | Guarantees single, thread-safe instances of cryptographic encoders, services, and security filter chains across the application lifecycle. |
| 2 | **Flyweight** | `Skill.java`, `SkillFlyweightFactory.java` | Pools canonical skill objects in memory across candidate profiles to avoid redundant allocations for shared skill tokens. |
| 3 | **Adapter** | `ResumeStorageAdapter.java`, `LocalDiskStorageAdapter.java` | Decouples candidate CV file I/O from the underlying storage target so local disk storage can be swapped for cloud object storage (e.g., S3) without changing business services. |
| 4 | **Proxy** | `CandidateProfileAccessProxy.java` | Protection proxy enforcing privacy and RBAC on profile views and resume downloads—candidates can only access their own CV while recruiters and admins have directory access. |
| 5 | **Factory** | `ApplicationFactory.java` | Centralizes creation of `Application` entities, sanitizing cover letters and enforcing initial `SUBMITTED` lifecycle invariants. |
| 6 | **Bridge** | `ApplicationNotification.java`, `NotificationSender.java` | Decouples high-level notification abstractions (`CandidateStatusNotification`) from delivery channels (`EmailNotificationSender`, `InAppNotificationSender`). |

---

## 🗄️ Database Schema (11 Relational Tables)

1. `users` — User credentials, full name, enabled status, timestamps.
2. `roles` — System security roles (`ROLE_ADMIN`, `ROLE_RECRUITER`, `ROLE_CANDIDATE`).
3. `user_roles` — Many-to-many join table linking users and roles.
4. `candidate_profiles` — One-to-one candidate record (headline, summary, education, experience, CV metadata).
5. `candidate_skills` — Collection table storing candidate technical skills.
6. `jobs` — Job vacancies (department, category, salary min/max, open positions, deadline, published/active flags).
7. `job_skills` — Collection table storing required skills per job vacancy.
8. `applications` — Candidate job applications with unique constraint `(candidate_id, job_id)` and recruiter audit fields (`reviewed_by_user_id`, `last_action_summary`).
9. `interviews` — Scheduled interviews (interviewer, scheduled time, duration, mode, status, meeting link/location).
10. `interview_feedback` — One-to-one interview evaluation scores (`0–100`) and hiring recommendations (`HIRE`, `HOLD`, `REJECT`).
11. `notifications` — Persisted in-app user notifications with indexed `(recipient_id, is_read)` lookups.

---

## 🔑 Pre-Seeded Demo Accounts

On startup, `DataInitializer.java` seeds ready-to-use accounts, active vacancies, and sample applications:

| Role | Username | Password | Default Landing Page & Capabilities |
|---|---|---|---|
| **Admin** | `admin` | `admin123` | `/admin.html` — Platform KPIs, recruiter action audit log, user Enable/Disable, analytics & rankings. |
| **Recruiter** | `recruiter` | `recruiter123` | `/dashboard.html` — Hiring pipeline, talent directory, interview scheduling, evaluations, rankings & analytics. |
| **Candidate** | `candidate` | `candidate123` | `/dashboard.html` — Pre-populated profile (Sarah Connor), open vacancies, application tracking, CV upload & notifications. |
| **Candidate** | `dev_marcus` | `marcus123` | `/dashboard.html` — Pre-populated profile (Marcus Chen, Cloud & DevOps Architect). |

---

## 🚀 How to Run

### Option 1: Docker Compose (Recommended — Spring Boot + PostgreSQL 16)
Ensure Docker Desktop is running, then execute:

```bash
docker-compose up --build
```
* **Application UI & API:** `http://localhost:8080`
* **PostgreSQL:** `localhost:5432` (`db: hiretrack`, `user: hiretrack_user`, `password: hiretrack_pass`)

Stop containers:
```bash
docker-compose down
```

### Option 2: Maven Wrapper (Local Development with H2)
```powershell
# Windows PowerShell
.\mvnw.cmd spring-boot:run
```
```bash
# macOS / Linux
./mvnw spring-boot:run
```
* **Application UI & API:** `http://localhost:8080`

---

## 🧪 Running Automated Tests

```powershell
# Windows PowerShell
.\mvnw.cmd clean test
```
```bash
# macOS / Linux
./mvnw clean test
```

---

## 📡 Key API Endpoints

* **Auth (`/api/auth`):** `POST /register`, `POST /login`, `POST /logout`, `GET /me`
* **Admin (`/api/admin/users`):** `GET /`, `PUT /{id}/toggle-status`
* **Jobs (`/api/jobs`):** `GET /`, `GET /active`, `POST /`, `PUT /{id}`, `DELETE /{id}`, `PATCH /{id}/publish`, `PATCH /{id}/close`, `PATCH /{id}/reopen`
* **Candidates (`/api/candidate/profile`):** `POST /`, `GET /me`, `GET /`, `POST /resume`, `GET /{id}/resume`
* **Applications (`/api/applications`):** `POST /apply`, `GET /my-applications`, `GET /`, `GET /job/{jobId}`, `PUT /{id}/status`, `PUT /{id}/withdraw`
* **Interviews & Feedback (`/api/interviews`, `/api/feedback`):** Schedule, reschedule, cancel interviews; submit & update `0–100` evaluations and recommendations
* **Rankings, Notifications & Analytics:** `/api/rankings/job/{jobId}`, `/api/notifications`, `/api/analytics/dashboard`, `/api/analytics/funnel`
