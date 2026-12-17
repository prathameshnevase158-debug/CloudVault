# CloudVault

CloudVault is a Google Drive-inspired storage application built with React, Spring Boot, PostgreSQL and private AWS S3 objects.

## Architecture and schema

The browser communicates only with the Spring REST API. PostgreSQL persists `users`, `storage_plans`, `folders`, `files`, `file_versions`, `shares`, `link_shares`, `stars`, `activities`, `tags`, and `item_tags`. The API issues short-lived S3 URLs only after access validation. Files retain their metadata and version lineage in PostgreSQL.

## API

Authentication: `POST /api/auth/register`, `POST /api/auth/login`, `POST /api/auth/logout`, `GET /api/auth/me`; Google starts at `/oauth2/authorization/google`.

Core resources: folders (`POST /api/folders`, `GET /api/folders/{id}`), files (`GET /api/files`, upload init/complete, download, trash and permanent deletion), shares (`/api/shares`), public links (`/api/public-links`), versions (`/api/files/{id}/versions`), tags (`/api/tags`), activity (`/api/activities`) and plans/quota (`/api/plans`, `/api/quota`). All non-public API calls require `Authorization: Bearer <JWT>`.

## Environment

Copy `backend/.env.example` and `frontend/.env.example`. Configure `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, a production-grade `JWT_SECRET`, `AWS_REGION`, `S3_BUCKET`, AWS credentials, `FRONTEND_URL`, and optional `GOOGLE_CLIENT_ID`/`GOOGLE_CLIENT_SECRET` (enable `SPRING_PROFILES_ACTIVE=oauth` to activate Google login). Register `{backend-url}/login/oauth2/code/google` in Google Cloud.

## Development and testing

Create the PostgreSQL database, then run `backend\\mvnw.cmd clean test` and `backend\\mvnw.cmd spring-boot:run`. In `frontend`, run `npm install`, `npm run build`, or `npm run dev`. The API is served on port 8080 and the Vite app on port 5173.

## Deployment

`render.yaml` configures a Render Java service. Deploy `frontend` to Vercel or Netlify; `frontend/vercel.json` and `frontend/netlify.toml` provide SPA routing. Supply all environment values through the provider secret manager. Use a private S3 bucket and IAM permissions limited to `GetObject`, `PutObject`, and `DeleteObject` for its application prefix. Use TLS for all production endpoints.

## Features

JWT/BCrypt email authentication, Google OAuth2, token revocation on logout, PostgreSQL persistence, private AWS S3 presigned upload/download URLs with object validation, nested folders, search/filter/sort/pagination, soft-delete trash, shares with inherited folder permissions, password-protected expiring public links, stars, activity logs, tags/labels, file-version upload/history/restore, image/PDF previews, and persistent storage plans/quota enforcement. The React/Vite/Tailwind UI provides protected routes, responsive navigation, breadcrumbs, search, drag/drop uploads and progress.

## Architecture

`React + Vite → Spring Boot REST API → PostgreSQL + private AWS S3 bucket`

## Local setup

See [`SETUP_GUIDE.md`](SETUP_GUIDE.md) for the full environment setup, S3 CORS configuration, Windows commands, feature checklist and submission test plan. Apply [`backend/s3-cors.json`](backend/s3-cors.json) to your private bucket before browser uploads.


1. Create PostgreSQL database `cloud_storage`.
2. Copy values from `backend/.env.example` and `frontend/.env.example` into secure local environment configuration. Set a unique JWT secret and S3 details.
3. Install Maven 3.9+ and run `mvn spring-boot:run` in `backend`.
4. Run `npm install` and `npm run dev` in `frontend`.

`VITE_API_URL` defaults to `http://localhost:8080/api`. The API expects a private S3 bucket and uses AWS's default credential-provider chain; only short-lived signed URLs reach the browser. Deployment targets: Vercel/Netlify for `frontend`, Render/Railway/EC2 for `backend`, and Supabase/RDS for PostgreSQL.

## Security

Never commit `.env` files. Configure production HTTPS, scoped IAM permissions (`GetObject`, `PutObject`, `DeleteObject` for the bucket), a 32+ byte JWT secret, and Google OAuth callback URLs for the backend. Requests use `Authorization: Bearer <JWT>` except `/api/auth/**` and `/api/public/**`.
