# Documentation-to-Implementation Checklist

This checklist maps the supplied 9-page project specification to the source code in this repository. “Implemented in source” means an implementation is present; it is not a claim that a live AWS/PostgreSQL deployment has been tested.

| Specification requirement | Implementation location | Status / dependency |
|---|---|---|
| Email registration/login | `ApiController` `/api/auth/register`, `/api/auth/login` | Implemented in source |
| OAuth2 Google login | `Security.java`, frontend Google sign-in link and OAuth callback handling | Implemented; Google client credentials + callback URI required |
| Nested folders | `ApiController` `/api/folders`, `/api/folders/{id}` | Implemented in source |
| File upload/download | `ApiController` upload init/complete and download; `StorageService` | Implemented; private S3 bucket + IAM + CORS required |
| Viewer/Editor file/folder sharing | `ApiController` `/api/shares`; `require(...)` access checks | Implemented in source |
| Public links with expiry/password | `/api/public-links`, `/api/public/{token}/access`, `/download` | Implemented in source |
| Search and filters | `GET /api/files` | Implemented in source |
| Starred files/folders | `/api/items/{type}/{id}/star`, `/api/starred` | Implemented in source |
| Trash, restore, permanent delete | `/api/trash`, `/api/items/{type}/{id}/restore`, delete endpoints | Implemented in source |
| File versioning | `/api/files/{id}/versions/**` | Implemented in source |
| Image/PDF previews | Frontend preview modal + signed download URL | Implemented in source |
| Activity logs | `/api/activities` and action logging | Implemented in source |
| Tags and labels | `/api/tags`, `/api/items/{type}/{id}/tags/**` | Implemented in source |
| Storage quota and plans | `/api/plans`, `/api/quota`; quota checks on upload | Implemented in source |
| Backend role-based access | JWT filter + `require(...)` permission checks | Implemented in source |
| Signed file URLs | `StorageService` S3 presigner | Implemented; S3 configuration required |
| Input validation | Jakarta Bean Validation request records | Implemented in source |
| Rate limiting | `RateLimitFilter` using Bucket4j | Implemented in source |
| React sidebar/grid/list/navigation | `frontend/src/main.jsx` | Implemented in source |
| Drag/drop upload and progress | `Upload` component | Implemented in source |
| Share modal and permission controls | `ShareModal`, `LinkModal` | Implemented in source |
| Breadcrumb navigation | Drive/folder UI + folder API | Implemented in source |
| Deployment manifests | `render.yaml`, `frontend/vercel.json`, `frontend/netlify.toml` | Templates provided; account-specific deployment required |

## Explicit MVP non-goals
Real-time document co-editing, desktop sync client, and complex enterprise organization management are intentionally outside the supplied MVP scope.

## External items that cannot be prefilled in a source ZIP
- PostgreSQL database URL and credentials
- AWS account, private S3 bucket, IAM credentials/role, and bucket CORS configuration
- Google OAuth client ID/secret and registered callback URL (optional)
- Production JWT secret and deployment provider environment variables

See `SETUP_GUIDE.md` for setup and the manual acceptance-test checklist.
