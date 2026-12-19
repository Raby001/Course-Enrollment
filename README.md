# Course Enrollment Management System

A full-stack, role-based web application for managing university course enrollments, class schedules, classrooms, and user accounts. Built with **Java 21**, **Spring Boot 4**, **Spring Security**, **MySQL 8**, **Thymeleaf**, **Tailwind CSS**, and **Docker**.

> Built as a Year 4 Software Engineering course project at the Institute of Technology of Cambodia (ITC).

---

## Highlights for Reviewers

- **Role-Based Access Control (RBAC):** Separate workflows and route protection for `ADMIN` (`/admin/**`) and `STUDENT` (`/student/**`), powered by Spring Security with **BCrypt** password hashing and form-based sessions.
- **Containerized & Hardened:** Multi-stage **Dockerfile** (`eclipse-temurin:21-jdk` → `21-jre`) running as a **non-root user** (`appuser`), orchestrated with **Docker Compose** and a MySQL healthcheck.
- **Clean Configuration:** All database and third-party API credentials are externalized via `.env` (with a committed `.env.example` template) — zero hardcoded secrets in `application.properties`.
- **Cloud Media Uploads:** Profile photos and course images are uploaded to **Cloudinary** with only secure HTTPS URLs stored in MySQL.
- **Layered Architecture:** Clear separation across `controllers`, `services`, `repositories`, `dto`, `Entities`, `enums`, `config`, and `security`.

---

## Key Features

### Admin Portal (`/admin/**`)
- **Dashboard:** Overview of platform statistics (total users, students, lecturers, new signups this week).
- **User Management:** Create, list, and manage user accounts and statuses.
- **Course Management:** Create, edit, and organize courses with lecturer assignment and course images.
- **Classroom Management:** Manage rooms and capacities.
- **Schedule Management:** Build and maintain class timetables per course, classroom, semester, and academic year.
- **Enrollment Oversight:** Monitor and manage student enrollments.

### Student Portal (`/student/**`)
- **Course Catalog & Enrollment:** Browse courses, view details, and enroll/manage enrollments.
- **Classrooms & Schedule:** View assigned classrooms and personal weekly timetable.
- **Profile Management:** View/edit profile info and upload a profile picture (stored on Cloudinary).

### Authentication (`/login`, `/register`)
- User registration (creates an `ACTIVE` `STUDENT` account).
- Username/password login with BCrypt verification and automatic role-based redirect after sign-in.

---

## Tech Stack

| Layer | Technologies |
|---|---|
| **Backend** | Java 21, Spring Boot 4.0, Spring MVC, Spring Data JPA (Hibernate), Spring Security, Bean Validation |
| **Database** | MySQL 8.0 |
| **Frontend** | Thymeleaf, Tailwind CSS 3, PostCSS |
| **Integrations** | Cloudinary (image storage), ModelMapper, Lombok |
| **DevOps / Build** | Docker, Docker Compose, Gradle 9.2 (wrapper included) |
| **Testing** | JUnit 5, Spring Boot Test, Spring Security Test |

---

## Architecture Overview

```
Browser ──► Spring Boot App (Docker :8081 → :8080)
               ├── SecurityConfig (RBAC + BCrypt)
               ├── Controllers (auth / admin / student / common)
               ├── Services    (business logic + Cloudinary uploads)
               ├── Repositories (Spring Data JPA)
               └── Thymeleaf Views + Tailwind CSS
                      │
                      ├──► MySQL 8.0 (Docker :3307 → :3306, persistent volume)
                      └──► Cloudinary API (image uploads)
```

### Data Model
`Role` ──< `User` (as Student or Lecturer)  
`User` (Lecturer) ──< `Course` ──< `Enrollment` >── `User` (Student)  
`Course` ──< `Schedule` >── `Classroom`

### Project Structure
```text
├── Dockerfile                 # Multi-stage build (JDK 21 → non-root JRE 21)
├── docker-compose.yml         # App + MySQL 8.0 with healthcheck & named volume
├── .env.example               # Template for required environment variables
├── build.gradle               # Spring Boot 4.0 & dependency configuration
├── Report/                    # Project reports & presentation slides
└── src/main/
    ├── java/enroll_management/enroll_management/
    │   ├── config/            # Cloudinary, ModelMapper, global exception handler
    │   ├── controllers/       # admin/, auth/, common/, student/
    │   ├── dto/               # Request/response DTOs
    │   ├── Entities/          # JPA entities (User, Role, Course, Classroom, Schedule, Enrollment)
    │   ├── enums/             # Domain enums (RoleName, UserStatus, CourseStatus, etc.)
    │   ├── exception/         # Custom exceptions
    │   ├── repositories/      # Spring Data JPA repositories
    │   ├── security/          # SecurityConfig & UserDetailsServiceImpl
    │   └── services/          # Business logic & Cloudinary upload service
    └── resources/
        ├── application.properties  # Env-driven configuration (no secrets)
        ├── static/                 # Tailwind CSS config & compiled stylesheet
        └── templates/              # Thymeleaf pages (admin/, auth/, layout/, student/)
```

---

## Quick Start (Docker — Recommended)

### Prerequisites
- [Docker Desktop](https://www.docker.com/products/docker-desktop/) (with Docker Compose v2)
- A [Cloudinary](https://cloudinary.com/) account (for image uploads)

### 1. Clone the repository and configure `.env`
```bash
git clone <your-repo-url>
cd Course-Enrollment
cp .env.example .env
```
Edit `.env` with your own values (database credentials and Cloudinary API keys). Ports default to `APP_PORT=8081` and `MYSQL_HOST_PORT=3307` to avoid conflicts with local services.

### 2. Build and start the containers
```bash
docker compose up -d --build
```
The app waits until MySQL passes its healthcheck, creates the database schema automatically, and starts at:
- **App:** `http://localhost:8081`
- **MySQL (from host):** `127.0.0.1:3307`

### 3. Seed roles (first run only)
Because there is no automatic data seeder yet, insert the required roles before registering:
```bash
set -a && source .env && set +a
docker compose exec mysql mysql -u"$DB_USERNAME" -p"$DB_PASSWORD" "$DB_NAME" -e \
  "INSERT IGNORE INTO roles (role_name, description) VALUES ('ADMIN','Administrator'),('STUDENT','Student'),('LECTURER','Lecturer');"
```
*(Or connect with `mysql -h 127.0.0.1 -P 3307 -u<DB_USERNAME> -p<DB_PASSWORD> <DB_NAME>` and run the `INSERT` statement.)*

### 4. Create an Admin account
1. Sign up normally at `http://localhost:8081/login` (e.g. username `admin`) — this creates a `STUDENT` account with a BCrypt-hashed password.
2. Promote that account to `ADMIN`:
   ```sql
   UPDATE users
   SET role_id = (SELECT role_id FROM roles WHERE role_name = 'ADMIN')
   WHERE username = 'admin';
   ```
3. Log in at `http://localhost:8081/login`.

---

## Useful Docker Commands

```bash
docker compose ps                  # Check container status & health
docker compose logs -f app         # Stream application logs
docker compose up -d --build       # Rebuild after code changes
docker compose down                # Stop containers (keeps MySQL data)
docker compose down -v             # Stop containers and wipe MySQL volume
```

### Local Development (Optional — without Dockerized app)
```bash
# Start only MySQL in Docker, run Spring Boot locally for faster restarts
docker compose up -d mysql
chmod +x gradlew
set -a && source .env && set +a
SPRING_DATASOURCE_URL="jdbc:mysql://localhost:${MYSQL_HOST_PORT:-3307}/${DB_NAME}?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC" \
SPRING_DATASOURCE_USERNAME="$DB_USERNAME" \
SPRING_DATASOURCE_PASSWORD="$DB_PASSWORD" \
SERVER_PORT=8082 ./gradlew bootRun
```

If you modify Tailwind CSS classes, rebuild the stylesheet from `src/main/resources/static/`:
```bash
cd src/main/resources/static
npm install
npm run build:css
```

---

## Planned Improvements

Known areas identified for production hardening:
- **Database migrations:** Replace `ddl-auto=update` with **Flyway** versioned SQL migrations (auto-creating tables and seeding default roles).
- **Security hardening:** Re-enable **CSRF protection** for Thymeleaf forms, enforce `UNIQUE` on `username` instead of `password_hash`, and validate uploaded image MIME types/sizes.
- **Spring profiles:** Split `application-dev.properties` and `application-prod.properties`, and add Spring Boot Actuator healthchecks.
- **Testing & CI:** Expand unit/integration test coverage for auth and enrollment workflows and add a GitHub Actions workflow running `./gradlew test`.
