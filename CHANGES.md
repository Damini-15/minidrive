# CloudVault – Change Log (for explaining to the teacher)

Each entry says **what** changed, **why**, **how it works**, and the **files** involved.
Newest changes are added at the bottom.

---

## 1. Database password moved out of the code
- **Why:** the MySQL password was written in `application.properties`, which is uploaded to GitHub. Anyone who can see the repo could read it.
- **How:** `application.properties` now says `spring.datasource.password=${DB_PASSWORD}` and imports an optional local file. The real password lives in `application-local.properties`, which is listed in `.gitignore` and never uploaded. `application-local.properties.example` shows teammates what to fill in.
- **Files:** `application.properties`, `.gitignore`, `application-local.properties.example`

## 2. Remove profile photo
- **Why:** users could upload a photo but never delete it.
- **How:** new API `DELETE /api/profile/avatar` sets the user's avatar to empty and deletes the image from S3. The Profile page shows a red "Remove photo" button (with a confirmation) only when a photo exists.
- **Files:** `AccountController`, `ProfileService`, `js/app.js`

## 3. Crop / adjust photo before upload
- **Why:** photos were uploaded exactly as chosen, so faces could be cut off in the round avatar.
- **How:** after choosing a photo, a dialog shows it inside a circle. The user drags to move it and zooms with a slider or the mouse wheel. The page draws the result on an HTML `<canvas>` and uploads a 400×400 JPEG. No backend change was needed.
- **Files:** `js/app.js` (`cropPhoto`), `js/ui.js` (modal `onClose`), `dashboard.css`

## 4. Shared page: "Shared with me" and "Shared by me"
- **Why:** users could only see files others shared with them, not what they had shared.
- **How:** new API `GET /api/files/shared-by-me` returns every share the user created (as owner or by re-sharing) with the recipient, permission and date. The Shared page now has two tabs with counts. In "Shared by me" a user can manage a file's sharing or stop sharing it.
- **Files:** `FileController`, `FileService.sharedByMe`, `FileShareRepository`, `Dtos.SharedByMeDto`, `js/app.js`, `dashboard.css`

## 5. Neater dashboard
- **Why:** the file-type tiles and recent-file cards were too large.
- **How:** CSS only. Smaller icons (38px → 26px), tiles, Quick access cards, Recently uploaded rows and Recent-page cards.
- **Files:** `dashboard.css`

## 6. Trash auto-delete after 30 days
- **Why:** deleted files kept a `deleted_at` timestamp but were never removed, so they stayed in S3 forever.
- **How:** deleting a file is a *soft delete* (`is_deleted = true`, `deleted_at = now`), so it can be restored. A scheduled job (`TrashPurgeJob`) runs a minute after startup and every night at 03:00. It finds files whose `deleted_at` is older than `app.trash.retention-days` (30) and deletes them from S3, the database and the shares table, then logs it in the activity history. The Trash page shows "N days left" for each file, in red when 3 or fewer remain.
- **Files:** `TrashPurgeJob`, `FileService.purgeExpiredTrash`, `FileRepository`, `MinidriveApplication` (`@EnableScheduling`), `application.properties`, `js/app.js`

---

## 7. Public share links with expiry and password
- **For the user:** open a file → Share → "Create a public link". Choose 1, 7 or 30 days and an optional password. Anyone with the link can view or download the file without an account. The owner can copy or disable a link at any time and see how often it was opened.
- **Why:** normal sharing only works with people who already have an account.
- **How:** a new table `share_links` stores a long random token, the file, the expiry date and the password as a BCrypt hash. The public page `share.html` and the `/api/public/**` routes are the only parts that work without login. The server checks that the link exists, has not expired, the file is not in the trash and the password is right. After 5 wrong passwords the link is locked for 5 minutes. Only the file owner can create links.
- **Files:** `ShareLink`, `ShareLinkRepository`, `ShareLinkService`, `ShareLinkController`, `SecurityConfig`, `share.html`, `js/share.js`, `js/app.js`

## 8. Search inside documents
- **For the user:** the search box finds files by name **or by the words inside** PDF and Word files, and shows a short piece of the matching text. It includes files shared with you. Images are found by name only.
- **Why:** people often remember what a document says, not what it is called.
- **How:** when a file is uploaded, the server reads its text (PDFBox for PDF; a `.docx` is a zip file, so Java's zip reader is enough) and saves it in a separate table `file_texts`. Search uses MySQL `LOCATE`, only on files the user is allowed to see. Files uploaded earlier are read once, shortly after the app starts. Scanned PDFs (pictures of pages) have no text to read.
- **Memory point:** the text is kept in its own table, so normal file lists never load it. The search returns only a 120-character piece, not the whole text.
- **Limit:** `LOCATE` checks every document one by one. For a very large system a MySQL FULLTEXT index or a search engine would be the next step.
- **Files:** `FileText`, `FileTextRepository`, `FileTextService`, `TextIndexBackfill`, `FileService`, `Dtos`, `js/app.js`

---

## A note on file versions and storage
Keeping old versions means storing extra copies, so versions were first left out. They were added later with three limits to control that cost (see entry 16).


---

## 9. Starred (favourite) files
- **For the user:** click the star next to a file. All starred files appear on the new "Starred" page.
- **How:** one new column `starred` in the `files` table. `PATCH /api/files/{id}/star` switches it and `GET /api/files/starred` lists them. Only the owner can star a file.
- **Files:** `File`, `FileService`, `FileController`, `Dtos`, `js/app.js`, `js/ui.js`, `dashboard.css`

## 10. Bulk actions
- **For the user:** tick several files (or all), then Download ZIP, Move or Delete them together.
- **How:** `POST /api/files/bulk/trash`, `/bulk/move` and `/bulk/download`. The server first checks the user's permission on **every** selected file, so if one is not allowed nothing happens. The ZIP is written straight to the response, one file at a time, so the server never holds all files in memory. Limit: 50 files at a time.
- **Files:** `FileService`, `FileController`, `js/app.js`, `dashboard.css`

## 11. Share notifications
- **For the user:** the bell shows a red number when someone shares a file with you or changes your access. Clicking it lists the messages and marks them read. Activity history is still available from the same box.
- **How:** a new table `notifications`. Sharing a file adds a row for the receiver. The page asks the server every 30 seconds (this is called *polling*). Instant push using WebSockets would be a possible improvement.
- **Files:** `Notification`, `NotificationRepository`, `NotificationService`, `FileShareService`, `AccountController`, `js/app.js`, `dashboard.css`

---

## 12. Cleaner selection and star buttons
- Tick boxes are hidden until you click **Select files**; **Cancel** leaves selection mode. In that mode, clicking anywhere on a row ticks it.
- Custom-styled round-corner tick boxes, and the selected colour now covers the whole row.
- The star moved into the row's button group so all stars line up in one column.
- **Files:** `js/app.js` (`fileTable`, `fileActions`), `dashboard.css`


---

## 13. Stay logged in after restarting the app
- **Why:** login sessions were kept only in memory, so every restart logged everyone out.
- **How:** `server.servlet.session.persistent=true` makes the built-in Tomcat server save sessions to disk when the app stops and load them when it starts. Sessions still expire after 30 minutes of inactivity.
- **Files:** `application.properties`

---

## 14. Smooth, no-blink interface
- **Why:** the page showed "Loading..." and redrew everything after each action, so it flickered.
- **How:**
  - The old content stays on screen until the new content is ready (no "Loading..." flash).
  - Only what changed is redrawn: the sidebar, header, storage panel and bell are left alone if nothing is different. Clicking a star changes only that button.
  - Thumbnails already downloaded are reused, so pictures do not flash.
  - After a refresh, the header and storage numbers are painted at once from `sessionStorage` (cleared on logout), then updated from the server.
  - Gentle fade and slide animations, softer shadows and borders; users with "reduce motion" see none.
  - Login errors show inside the form instead of a pop-up.
- **Files:** `js/app.js`, `js/ui.js`, `script.js`, `dashboard.css`, `style.css`, the HTML pages

---

## 15. Fix: star colour and Move dialog
- **Problem:** clicking a star saved it but the star did not turn yellow until refresh; the single-file Move dialog could stay open.
- **Cause:** these requests reply "204 No Content" (success with an empty body), and the page read the empty reply as a failure.
- **Fix:** treat an empty reply as success.
- **Files:** `js/app.js` (`act`)

---

## 16. File versions (with 3 limits)
- **For the user:** upload a file with the same name as one you already have and the app asks: **New version** or **Keep both**. A file with more than one version shows a small **v2 / v3** tag. Clicking it opens the history, where you can download an old version, restore it, or upload another. Only the owner sees the history; people you shared with always get the current version.
- **Why:** if you upload a wrong or older draft over your work, you can get the earlier one back.
- **The 3 limits (so storage is not wasted):**
  1. **Only 3 versions are kept** (the current one and 2 older). A 4th upload deletes the oldest from S3 and the database. Setting: `app.versions.max=3`.
  2. **Old versions count in the user's storage quota.** The storage panel shows them as "Old versions", and an upload that would cross the quota is refused.
  3. **Identical content is never saved twice.** The SHA-256 hash (a fingerprint of the file's bytes) is compared with the current and older versions.
- **How it is made:** the `files` row always holds the current version; a new table `file_versions` holds only the older ones. Each upload gets its own S3 key, so nothing is overwritten. Uploading a new version moves the current copy's details into `file_versions` and points the file at the new copy. Restore swaps an old copy back to current (it gets the next version number), so it uses no extra space.
- **Also handled:** search reads the current version's text; deleting a file permanently (or the 30-day trash job) removes all its versions; a new version must be the same file type.
- **If asked "is this wasteful?":** at most 3 copies per file, only for files the user chose to update, charged to that user's own quota. It uses cloud storage, not server memory.
- **Files:** `FileVersion`, `FileVersionRepository`, `FileVersionService`, `FileVersionController`, `File`, `FileService`, `StorageService`, `Dtos`, `application.properties`, `js/app.js`, `dashboard.css`

---

## 17. Five interface upgrades
All keep the same indigo colours. No database or server code changed; these are all in the web page.

**a) Upload progress and drop area**
- **For the user:** drag files onto the page and a "Drop to upload" screen appears. A small box in the corner shows a progress bar for every file, with a tick or the reason it failed.
- **How:** the browser's `fetch` cannot report upload progress, so uploads use `XMLHttpRequest`, whose `upload.onprogress` event says how many bytes have been sent. At 100% it shows "Saving to cloud..." while the server stores the file in S3.
- **File:** `js/uploads.js`

**b) Quick search (⌘K on Mac, Ctrl+K on Windows)**
- **For the user:** press the keys, type, and open any file, folder, page or action using only the keyboard.
- **How:** pages and actions are filtered in the browser. Files use the existing search API (names and text inside). It waits 180 ms after typing stops (*debouncing*) and ignores answers that arrive late.
- **File:** `js/palette.js`

**c) Grid view**
- **For the user:** two buttons switch between a list and large picture cards. The choice is remembered.
- **How:** it is the same HTML with a different CSS class, so selection, stars and version tags work in both and nothing reloads. The choice is saved in `localStorage`.
- **File:** `js/app.js`, `dashboard.css`

**d) Right-click menu**
- **For the user:** right-click a file or folder to preview, share, rename, move, see versions or delete.
- **How:** the page catches the `contextmenu` event and draws its own menu, showing only what the user has permission to do. The server still checks permission on every request.
- **File:** `js/menu.js`

**e) Dark mode**
- **For the user:** the moon/sun button at the top switches themes. It is remembered. It covers the dashboard and the public share page (not the login pages).
- **How:** colours are CSS variables; dark mode gives the same variables darker values. A tiny script runs before the page is drawn so there is no white flash.
- **Files:** `dashboard.css`, `js/theme-init.js`

**Also fixed:** on narrow (phone) screens the profile picture in the top bar was hidden.

---

## 18. Preparing to put the app online (deployment)
- **Plan:** Render runs the app, TiDB Cloud (MySQL-compatible) stores the data, and AWS S3 stores the files. Render provides the HTTPS link.
- **Dockerfile:** a recipe Render follows. It first builds the jar with Maven, then runs it on a small Java image, with memory limits that suit a free server.
- **No passwords in the code:** the database login and AWS keys are typed into Render as *environment variables*. `.dockerignore` stops the local password file from being copied into a build.
- **Sign-up switch:** setting `APP_REGISTRATION_ENABLED=false` stops new accounts, so strangers cannot use our storage. Existing users can still log in.
- **Port:** hosting services choose the port, so the app reads `PORT` and uses 8080 when it is not set.
- **Online settings:** SQL logging is off, the login cookie is only sent over HTTPS, and the app trusts Render's forwarded headers.
- **Files:** `Dockerfile`, `.dockerignore`, `AuthService`, `application.properties`

---

## Production readiness: PostgreSQL, Docker, Render
- **Databases:** local development keeps using MySQL (default URL in `application.properties`). The `prod` profile (`application-prod.properties`, set automatically by the Dockerfile) uses PostgreSQL. Both drivers are in `pom.xml`; Hibernate picks the SQL dialect from the JDBC URL.
- **Env vars on Render:** `DB_HOST`, `DB_NAME`, `DB_USERNAME`, `DB_PASSWORD` (or one `DB_URL` JDBC string), plus `AWS_S3_BUCKET`, `AWS_REGION`, `AWS_ACCESS_KEY_ID`, `AWS_SECRET_ACCESS_KEY`.
- **Portability fixes:** document search was MySQL-only native SQL (`locate`, `MEDIUMTEXT`). It is now one HQL query that runs on both, and the text column type is chosen by Hibernate per database.
- **Docker:** non-root image, health check, `docker-compose.yml` (app + Postgres), `.env.example`, `render.yaml` blueprint.
- **Hardening:** `/actuator/health` for health checks; internal error messages no longer sent to the browser; SameSite/HttpOnly/Secure session cookie; graceful shutdown; SQL logging off; DB pool size configurable.
