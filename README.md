# My Bike Service Book (Online Neon PostgreSQL)

Rebuilt Kotlin + Jetpack Compose (Material 3) Android source code for `com.mybikeservicebook.app`, connected **online directly to your Neon PostgreSQL database** (matching the exact live schema: `users`, `password_resets`, `bikes`, `service_records`, `spare_parts`, `bill_attachments`, `maintenance_reminders`, `media_files`).

## Key Fixes Over the Original APK

1. **IPv4-First DNS**: Mobile networks (especially Jio/Airtel/Vi in India) intermittently drop IPv6 TLS handshakes to AWS `us-east-2` Neon poolers. `NeonDatabaseClient` sorts IPv4 addresses ahead of IPv6.
2. **Automatic Retries + Cold-Start Timeouts**: Retries up to 3 times with backoff on HTTP `429/502/503/504`, `neon:retryable`, DNS blips, and socket timeouts (`30s` connect / `60s` read / `60s` write / `90s` call timeout).
3. **Accurate Error Diagnostics**: Replaces the generic `"Network error connecting to Neon database"` catch-all with specific DNS, TLS/SSL, timeout, HTTP status, and PostgreSQL error messages.
4. **Disk-Cached `neon-file://` Image Loading**: `NeonImageFetcher` caches downloaded bike photos and bill thumbnails under `cacheDir/neon_media/` so Coil doesn't re-fetch base64 blobs on every recomposition.
5. **Foreign-Key Safe Writes & Clean Media Uploads**: Sends SQL `NULL` (not `""`) for nullable `bikes.photo_file_id`, compresses & EXIF-rotates images before `Base64.NO_WRAP` upload, and deletes `media_files` safely after FK rows are removed.
6. **Git-Safe Configuration**: Reads `NEON_SQL_URL` and `NEON_CONNECTION_STRING` from `local.properties` (gitignored) into `BuildConfig` so database credentials are never committed to GitHub.

> **Security Recommendation**: Because direct client-to-DB apps still embed `BuildConfig` credentials inside the compiled APK, consider placing a small backend REST API between the Android app and Neon PostgreSQL and rotating your DB password before public distribution.

## Setup & Build

Add your Neon credentials to `local.properties` (already gitignored):

```properties
sdk.dir=/opt/android-sdk
NEON_SQL_URL=https://<your-neon-pooler-host>/sql
NEON_CONNECTION_STRING=postgresql://<user>:<password>@<your-neon-pooler-host>/<db>?sslmode=require
# Optional overrides (defaults are configured in app/build.gradle.kts)
NEON_AUTH_URL=https://<your-branch-auth-host>/neondb/auth
NEON_JWKS_URL=https://<your-branch-auth-host>/neondb/auth/.well-known/jwks.json
NEON_AUTH_ORIGIN=http://localhost:3000
```

> **Neon Console Checklist**: Under **Settings → Better Auth**, enable **Sign-up with Email**, **Sign-in with Email**, **Verify at Sign-up → Verification code** (6-digit OTP), and **Revoke sessions on password reset**. Before disabling **Allow Localhost** for production, add your app domain to **Trusted Domains** and set `NEON_AUTH_ORIGIN` to match it.

Then build via Android Studio or CLI:

```bash
gradle assembleDebug
```
