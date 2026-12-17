# CloudVault – Complete Setup & Submission Guide

This repository implements the MVP and Phase 2 features listed in the supplied Cloud Based Meta File Storage Service specification. It uses Java 17+, Spring Boot, React/Vite, PostgreSQL and private AWS S3 storage.

## 1. Prerequisites
- Java 17 or newer (Java 21 is also supported)
- Node.js 20+ and npm
- PostgreSQL 14+
- AWS account with a private S3 bucket (required for real uploads)
- Google OAuth credentials (optional; only needed for Google sign-in)

## 2. Configure PostgreSQL
Create a database named `cloud_storage`. The application uses Hibernate `ddl-auto: update` to create/update the entities on startup.

```sql
CREATE DATABASE cloud_storage;
```

## 3. Configure backend
In `backend`, copy `.env.example` to `.env` and set: `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `JWT_SECRET`, `AWS_REGION`, `S3_BUCKET`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`, and `FRONTEND_URL`. Use a randomly generated secret of at least 32 UTF-8 bytes for `JWT_SECRET`. The helper scripts load `.env`; Spring Boot does not load a `.env` file automatically. Never commit `.env`.

AWS credentials use the AWS SDK default credential provider chain. Prefer an IAM role in production. Limit the IAM policy to the application bucket and required `s3:GetObject`, `s3:PutObject`, `s3:DeleteObject`, and `s3:HeadObject` operations. Keep the bucket private.

Apply `backend/s3-cors.json` to the bucket and replace `https://YOUR-FRONTEND-DOMAIN` with the deployed frontend origin. For local development allow `http://localhost:5173`. Browser upload/download uses short-lived presigned URLs, so S3 CORS is required.

Optional Google OAuth: set `GOOGLE_CLIENT_ID` and `GOOGLE_CLIENT_SECRET`, enable backend profile `SPRING_PROFILES_ACTIVE=oauth`, and set frontend `VITE_ENABLE_GOOGLE_AUTH=true`. Without that profile, the app runs normally with email/password auth and the Google button stays hidden. In Google Cloud Console, add the backend callback URI `http://localhost:8080/login/oauth2/code/google` (or the production backend equivalent). The app's Google button starts at `/oauth2/authorization/google`.

Run backend from `backend` (the helper scripts load `.env` into the process environment):

```bash
# Windows PowerShell
.\run-local.ps1
# To run tests separately after loading .env, use: .\mvnw.cmd clean test

# macOS/Linux
source .env
bash ./mvnw clean test
bash ./run-local.sh
```

Backend base URL: `http://localhost:8080`; API base URL: `http://localhost:8080/api`.

## 4. Configure frontend
In `frontend`, copy `.env.example` to `.env` and set `VITE_API_URL=http://localhost:8080/api`. Then run:

```bash
npm ci
npm run dev
```

Open `http://localhost:5173`. For a production bundle use `npm run build`.

## 5. Feature coverage
- Email/password registration and login with BCrypt; JWT-protected API; logout token revocation; optional Google OAuth2
- Nested folders; upload/download; rename/move; soft-delete Trash, restore and permanent delete
- Viewer/Editor sharing, inherited folder access, expiring/password-protected public links
- Search, file type/tag/date filters, sorting and pagination; Starred and Shared views
- File version history, upload, download and restore; image/PDF previews
- Activity history; tags and labels; Free/Pro quota plans and quota enforcement
- Bucket4j request rate limiting; signed S3 URLs; responsive React UI, drag-and-drop upload and progress

## 6. Submission checks
1. Run `mvnw clean test` and `npm ci && npm run build` on a machine with internet access to Maven Central/npm.
2. Verify registration/login, `/api/auth/me`, logout and Google OAuth if enabled.
3. Verify upload and download against a configured S3 bucket (including bucket CORS).
4. Create nested folders; rename/move files; check Trash, restore and permanent delete.
5. Test Viewer cannot modify and Editor can modify shared items; test public links with/without password and expiry.
6. Test version history/restore, search, filters, tags, stars, activity and quota limits.
7. Deploy backend, frontend, PostgreSQL and S3; set all secrets in provider secret settings, not in source files.

## 7. Important deployment note
The source archive does not contain your AWS, PostgreSQL-hosting, Google OAuth or deployment credentials. Those are account-specific settings and must be entered by you in the relevant provider dashboards. This repository intentionally includes placeholders only.
