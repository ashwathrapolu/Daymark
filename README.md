# Daymark — macOS + Android task manager (test build)

Daymark is an **independently written, native two-platform task manager** with a visual layout and workflow inspired by Things 3. It does **not** modify, bundle, unlock, patch, or use code or design assets from the uploaded Things DMG. It is named differently and does not connect to Things Cloud.

## What is included

| Part | Technology | Purpose |
|---|---|---|
| `mac/` | SwiftUI + Swift Package Manager | Native macOS task manager, macOS 13+ |
| `android/` | Kotlin + Jetpack Compose | Native Android companion, Android 8+ (API 26+) |
| `server/` | Python 3 standard library + SQLite | Private Wi-Fi task-sync relay on your Mac |
| `.github/workflows/build.yml` | GitHub Actions | Builds both apps and tests the server |
| `tests/` | Python unittest | Sync transaction, conflict-field, idempotency tests |

### Already implemented

- Familiar Inbox, Today, Upcoming, Anytime, Someday, Logbook lists
- Projects grouped under areas; create projects and areas on both platforms
- Tasks, notes, tags, deadlines, planned start dates, checklists, This Evening
- Search; complete / un-complete; delete (tombstones to keep devices consistent)
- Local on-device caches and an **offline mutation queue** on both platforms
- Automatic foreground sync every 4 seconds (Mac) or 6 seconds (Android), plus manual sync
- Independent changes to different fields merge without overwriting each other; repeated requests are deduplicated
- Basic token-based authorization; no online account, subscription, or third-party cloud

### Not yet at Things 3 feature parity

This is a **working source-code prototype**, not a pixel-perfect or function-complete clone. In particular it does not yet implement: drag-and-drop ordering, repeating task materialization, timed notifications, calendar events, quick-entry from other macOS apps, comprehensive keyboard shortcuts, advanced date natural-language parsing, polished Things animations, or a dedicated phone background sync service. A task's `repeatRule` field is reserved for later; repeat schedules are **not active** in this version. There is no integration with or transfer of data from Things Cloud.

## Start on your Mac

1. Extract this ZIP onto your Mac.
2. Make sure `python3 --version` works in Terminal (Python 3.9+).
3. In Terminal, from the extracted project directory, run:

   ```bash
   python3 server/server.py
   ```

   Or open `scripts/start-sync.command` in Terminal. Keep it running to sync.
4. Note the **Android address** (typically `http://192.168.x.x:8787`) and the **Sync token** printed by the server. The token is stored in `~/.daymark/server.json`; tasks are in `~/.daymark/tasks.sqlite3`.
5. Build the Mac app using **Xcode's Command Line Tools** (or full Xcode):

   ```bash
   bash scripts/build-mac.sh
   ```

   Open `dist/Daymark.app`. The Mac client defaults to `http://127.0.0.1:8787` and automatically reads its token from `~/.daymark/server.json` if you started the server on the same user account.

   Alternatively, use the **Daymark-macOS-App** build artifact from GitHub Actions. It contains a `.app` zipped by the macOS build runner. It is locally ad-hoc signed, **not notarized**. If macOS blocks first opening, use Finder's **Control-click → Open** rather than disabling Gatekeeper.

## Build and install on Android

The ZIP includes source code, **not a precompiled APK**. You can build with Android Studio, or without installing Android Studio by using the included GitHub Actions workflow:

1. Create a new GitHub repository and upload **the contents of this extracted project** (including `.github/workflows/build.yml`) at the repository root. If uploading through GitHub's web interface, ensure the hidden `.github` folder is included.
2. Open **Actions → Build macOS and Android → Run workflow** (or push to the main branch).
3. After the run, download the `Daymark-Android-Debug-APK` artifact and extract `app-debug.apk`.
4. Copy the APK to your Android phone and install it. Allow installation from your chosen file manager only when prompted.
5. Connect the phone to the **same private Wi-Fi** as your Mac. Keep the server running on your Mac.
6. In Daymark on the phone, tap **Settings** (top right) and paste the Android address and sync token from step 4 of the Mac setup. Tap **Save & Sync**.
7. Create a task on one device; the other should show it on its next foreground sync. Test completing a task on the phone and see it update on the Mac (or vice versa).

### Important connection notes

- `127.0.0.1` works **only on the Mac**. Android requires the Mac's local LAN IP displayed by the server.
- If the Mac's IP changes, update the Android server address.
- If the phone cannot connect, check that both devices are on the same private Wi-Fi and allow incoming connections to Python in the macOS Firewall when prompted.
- If Android uses a VPN, guest Wi-Fi isolation, mobile data, or if the Mac sleeps, sync may not work.
- Changes remain queued locally and retry when the server becomes reachable **while the app is open**.
- The app currently uses **plain HTTP** on the local network. Even with the token, traffic is not encrypted. **Do not port-forward, expose the server to the internet, or use it on untrusted public Wi-Fi.** For remote sync, replace the relay with an authenticated HTTPS server.
- There is no conflict UI. When the same field is changed on both devices while offline, the last operation received by the relay wins. Edits to *different* task fields can merge.

## API contract

The Python relay exposes two authenticated endpoints:

- `GET /api/state`: `{"schemaVersion": 1, "revision": N, "items": [...]}`
- `POST /api/ops`: `{"ops": [{"op_id": "uuid", "id": "item-id", "kind": "task|project|area", "fields": {"title": "..."}}]}`

All calls must send `Authorization: Bearer <sync-token>`. Mutations are idempotent by `op_id`. Server-side SQLite stores state plus revision and a deduplication journal. Deletions are tombstones (`deleted: true`), not hard deletes.

Task data fields are shared between the native Mac and Android implementations: `id`, `kind`, `title`, `notes`, `whenBucket`, `startDate`, `deadline`, `projectId`, `areaId`, `tags`, `checklist`, `completed`, `completedAt`, `deleted`, `createdAt`, `updatedAt`, `heading`, `sortOrder`, `repeatRule`, and `revision`.

## Test the sync relay

```bash
python3 -m unittest discover -s tests -v
```

## Build status / validation

- Python relay: implemented, unit-tested and an API smoke test was run in the working environment.
- Swift sources: pass the Swift parser check on Linux.
- Android sources: project files and CI are provided; an Android SDK and Android/Gradle compilation were not available in the working environment.
- Mac app: Xcode/macOS runtime is not available in the working environment, so the native app has not been compiled or launched here.
- Both native app builds must pass the provided GitHub Actions jobs before being considered a verified installable release.

## Privacy and design

Daymark is intended for private testing, not production deployment. It re-creates common task management interaction patterns using original code, text, icons and styling. No Things.app binary or copyrighted imagery is included.
