# Unbuilt — see inside anything

Point your phone at a gadget, an animal, a plant or a vehicle. Unbuilt identifies it with Claude and
turns it into an engineering-style teardown you can explore:

- **Labelled overlay** on your photo, with a leader to every part it found.
- **Drawing sheets** in ISO style: a cutaway section with hatching, balloons and a parts list, an
  exploded isometric view, and a classification sheet (Linnaean taxonomy for living things, a
  product taxonomy plus power, data and fluid flows for machines).
- **Exploded 3D model** you can orbit, pull apart with an explode slider, X-ray and cut away.
- **Live AR**: place the teardown at real size on a table, explode it in place, tap parts to
  highlight them, and **measure the real object** (box or ruler) to rescale every number.
- **Remix studio**: restyle every drawing (Blueprint, Patent 1890, Codex sketch, Neon, Toy kit,
  Mono), ask Claude to redesign it in a new theme (steampunk, solar-punk, deep sea, your own idea…),
  or generate AI concept art with Google Gemini.
- **Export** to PDF (vector, multi-page, A4/A3/Letter/Tabloid), PNG up to 8K, layered SVG, DXF (R12,
  layers per line type, mm units), a 1:1 DXF of the section, OBJ, or the raw JSON spec.
- **Cloud sync** across devices through your own Supabase project (email magic link or Google).
- Light, dark and AMOLED themes, five accents plus a custom colour, contrast levels, reduce motion and
  tuned haptics.

It is made for curiosity and creative projects first; the drawings just happen to look professional.

| Workspace | Overlay | Blueprint section | Remix styles |
|---|---|---|---|
| ![](docs/screenshots/01_workspace_light_cobalt.png) | ![](docs/screenshots/03_project_overlay_light.png) | ![](docs/screenshots/04_project_diagram_dark_blueprint.png) | ![](docs/screenshots/09_remix_styles_dark.png) |

More in [`docs/screenshots`](docs/screenshots).

## About the measurements

> **Reference only. Not certified for manufacture or compliance.**

A single photo cannot give certified dimensions, and Unbuilt never pretends it can:

- **AR measurement** captures the real **overall size** (width, height and depth of the envelope).
- **Every internal part is an AI estimate**, scaled to fit that envelope.
- Every number carries its **source** (`AR`, `USER` or `EST`) and a **tolerance** (for example ±15 %).
- Every sheet's title block says *REFERENCE ONLY — NOT CERTIFIED FOR MANUFACTURE OR COMPLIANCE*.

## Install

Download the APK for your phone (almost every recent phone is `arm64-v8a`) and open it to install.
If you installed a build signed with a different key, uninstall the old one first.

Four sample teardowns (a mechanical watch, a honeybee, a sunflower and an e-scooter) work with no
keys or account, so you can explore everything except scanning straight away.

## Keys (bring your own)

Open **Settings → AI**:

| Key | Used for | Where to get one |
|---|---|---|
| Anthropic API key | Scanning, concept remixes | console.anthropic.com |
| Google Gemini API key (optional) | AI concept art | aistudio.google.com |

- Keys are encrypted with the Android Keystore, never synced, and excluded from backup and device
  transfer.
- **Test** checks a key with the free list-models call; it does not spend tokens.
- The Claude model and analysis depth (Quick, Detailed, Exhaustive) are chosen in Settings. The
  Gemini image model can be changed there too.
- Each scan or remix is a paid API call on your own account.

## Cloud sync (optional)

The app works fully offline. To sync between devices:

1. Create a project at supabase.com.
2. In the SQL editor, run [`supabase/schema.sql`](supabase/schema.sql). It creates the `projects`
   table, row-level security so each user sees only their own rows, and a private `project-assets`
   storage bucket whose files are readable only by their owner. It is safe to run again.
3. **Authentication → URL configuration**: add `unbuilt://login-callback` as a redirect URL.
4. **Authentication → Providers**: email is on by default. For Google, enable the Google provider
   with a **Web** OAuth client ID from Google Cloud, and also create an **Android** OAuth client
   there with package name `app.unbuilt` and the SHA-1 of the key that signed your APK
   (`keytool -list -v -keystore ~/.android/debug.keystore -storepass android` for debug and
   preview builds).
5. Give the app your project URL, anon key and Google web client ID, either at build time in
   `local.properties`:

   ```properties
   supabase.url=https://YOUR-PROJECT.supabase.co
   supabase.anonKey=YOUR-ANON-KEY
   google.webClientId=YOUR-WEB-CLIENT-ID.apps.googleusercontent.com
   ```

   (or the environment variables `SUPABASE_URL`, `SUPABASE_ANONKEY`, `GOOGLE_WEBCLIENTID`), or at
   run time in **Settings → Cloud sync → Server settings**.

Sync is local-first: edits are saved on the phone, then pushed and pulled in the background
(last write wins, on change and every 6 hours, Wi-Fi-only if you choose). Photos and art are uploaded
to `project-assets/<your user id>/<project id>/`.

## Build

Requirements: JDK 21 and the Android SDK with platform **android-37.2** (AGP downloads it if missing).

```bash
./gradlew :core:model:test :core:mesh:test :core:drawing:test :app:testDebugUnitTest   # JVM + Robolectric tests
./gradlew :app:assembleDebug                    # debug APKs per ABI (unminified)
./gradlew :app:assemblePreview                  # R8-shrunk APKs per ABI, signed with the debug key
./gradlew :app:recordRoborazziDebug --tests 'app.unbuilt.ui.ScreenshotTest'   # screenshots → app/build/screenshots
./gradlew :app:lintDebug
```

For a store release, add your own signing config to the `release` build type.

## How it's built

```
core/model    Teardown spec: subject, classification, envelope, parts, flows. JSON schema, validation, units.
core/mesh     Procedural meshes for each part shape (box, cylinder, torus, shell, half-sections…).
core/drawing  Spec → drawing sheets (section, exploded, classification, overlay); SVG and DXF writers; styles.
app           Compose UI, CameraX + ML Kit framing, Claude and Gemini clients, SceneView 3D and ARCore,
              Room storage, PDF/PNG export, Supabase auth and sync (WorkManager).
supabase      schema.sql
```

Everything you see (overlay, sheets, 3D, AR and every export) is derived from one validated spec, so
the views always agree. Claude returns that spec as structured JSON (a schema generated from the
model classes), streamed so the analysis screen can show progress.

## Test on a device

These need real hardware and could not run in CI:

- [ ] Camera preview, framing box and the plant/category hint; gallery import; share-to-Unbuilt.
- [ ] A real scan with your Anthropic key; cancel mid-scan; a bad key shows the Settings prompt.
- [ ] 3D tab: orbit, explode slider detents, X-ray, cutaway, tap a part.
- [ ] AR: place at real size, explode, tap to highlight, depth occlusion where supported.
- [ ] AR measure (box and ruler); **Use size** rescales the parts; **Use & re-analyse** sends the measured size to Claude.
- [ ] PDF export opens and prints at the right paper size (PDF isn't testable on the JVM).
- [ ] Gemini art: generate, save, share.
- [ ] Sign-in by magic link and by Google; sync a project between two devices; delete syncs.
- [ ] Dark/AMOLED, accents, high contrast, reduce motion, haptic intensity.

## Known limits

- Robolectric has no `PdfDocument`, so PDF output is only checked on devices.
- Saved AI art appears in the Remix studio, not yet on the project screen.
- Internal layouts are plausible educational estimates, not reverse-engineered truth.
