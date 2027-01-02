# Locked features

The owner tested these features and they work. They are **done and locked**. Earlier changes to one feature broke
others that had been working, so this file exists to stop that from happening again.

## Rules for anyone changing this repository (people and AI sessions)

1. **Do not change a locked feature** unless the owner asks for a change to that exact feature in so many words.
   A request about another feature is not permission to touch a locked one, even "just a small cleanup".
2. **Do not edit a locked feature's files as a side effect.** Refactors, renames, formatting passes, dependency
   bumps, shared-helper changes and "while I was here" fixes that reach into locked code are out of scope.
3. **Shared files** (for example `ImageToolViewModel.kt`, `ImageToolScreen.kt`, `AndroidImageProcessor.kt`,
   `ProcessingModule.kt`, navigation, strings) hold both locked and unlocked tools. When working on an unlocked tool,
   change only the lines that belong to that tool. Do not reorder, rename or restyle code of locked tools.
4. **Shared building blocks** (theme, `core-ui` components, `Result` / job pipeline, decoding and encoding, temp
   files, sharing, strings of other tools) are used by locked features. Change them only when the work cannot be
   done another way, and then say so in the pull request, with what was checked to show that locked features still
   behave the same.
5. **Keep the existing tests of locked features passing unchanged.** Do not edit, skip or delete them to make a
   build green.
6. To **unlock** a feature, the owner asks for it. Move its row to "Unlocked" below in the same pull request as the
   change, with the date and the reason. Lock it again when the owner confirms it works.

## Locked (working, do not touch)

Locked on 2026-12-28 at version 1.2.4 (versionCode 21), main commit `be3c4dd`.

| Area | Feature | Main code |
| --- | --- | --- |
| App shell | Home, navigation, walkthrough, recent files, rating prompt, language picker (10 languages, EN/हि icon), blue and pink theme, dark mode, Settings, More, Support (donations), Help | `app/` |
| Exam forms | Exam catalog and picker, 19 exam profiles, photo / signature / thumb / declaration / certificate fixer, live pass/fail checker, disclaimer | `feature-exam/`, `core-domain/.../exam/`, `feature-exam/src/main/assets/exam_rules.json` |
| PDF tools | Merge, Split, Organize (extract and reorder), Rotate, Delete pages, Images to PDF, PDF to images, Compress, Watermark, Page numbers, Protect, Unlock | `feature-pdf/`, `core-processing/.../pdf/` |
| Office conversions | Word, PowerPoint and Excel to PDF and back | `core-office/`, `core-processing/.../convert/`, `feature-pdf/` |
| Image tools | Resize (incl. Custom resize), Crop, Rotate (live preview), Compress, Convert (incl. to PDF), Edit, Remove background, Erase object, batch mode, metadata stripping on export | `feature-image/` (except Enhance), `core-processing/.../image/` (except Enhance rendering), `core-domain/.../image/` (except `enhance/`) |
| Scan | ML Kit document scanner, scan filters, Enhance scan, quick OCR, scan icons | `feature-scan/`, `core-processing/.../scan/`, `core-domain/.../scan/` |
| Text recognition | OCR screen: auto-detect, five scripts, searchable PDF, TXT and Word export | `feature-ocr/`, `core-processing/.../ocr/` |
| Storage and sharing | SAF pickers, saving to Download/Mr File Fixit, opening the saved folder, FileProvider sharing, temp-file cleanup, DataStore preferences | `core-storage/` |
| Build and release | Convention plugins, version catalog, CI, network-isolation check, R8, Play bundle workflow | `build-logic/`, `gradle/`, `.github/` |

## Unlocked (being worked on)

| Feature | Since | Why | Main code |
| --- | --- | --- | --- |
| Image **Enhance** (Pixel clarity, Beautify, 2x/4x upscale) | 2026-12-28 | Results are not good enough; being fixed | `core-domain/.../image/enhance/`, Enhance parts of `core-processing/.../image/ImageEffectsRendering.kt`, Enhance options in `feature-image/` |
| **Resume** builder | 2026-12-28 | Being upgraded to premium, customisable templates with PDF, Word and PowerPoint export | `feature-resume/`, `core-domain/.../resume/`, `core-office/` resume writers |
| **Biodata** maker | 2026-12-28 | Same upgrade as Resume | `feature-resume/`, `core-domain/.../biodata/` |
| Image **Crop** size rounding only (the rest of Image tools stays locked) | 2026-12-29 | Owner asked to fix test-report issues: a 1:1 crop of a 4000 x 3000 photo came out 3000 x 2999 | `pixelSpan` in `core-domain/.../image/ImagePlan.kt`, the two region-size lines in `renderPlan` of `core-processing/.../image/AndroidImageProcessor.kt` |
| PDF tools **damaged-file message** only (the tools themselves stay locked) | 2026-12-29 | Owner asked to fix test-report issues: a damaged PDF showed "Something went wrong ... IOException" instead of "This file looks damaged or incomplete." | `openDocument` with its new `load()`, the `PdfRenderer` opens and `damaged()` in `core-processing/.../pdf/PdfBoxPdfProcessor.kt` |
| Biodata **Word page frame** (additive; Office conversions stay locked) | 2026-12-29 | Owner asked to fix test-report issues: the Word file lost the gold frame and corner ornaments the PDF has | optional `pageArt` of `core-office/.../docx/DocxWriter.kt` (conversions never pass it), `core-processing/.../convert/PageArt.kt`, the DOCX branch of `AndroidDocumentExporter.kt` |
| App shell **privacy policy screen** only (additive; the rest of the app shell stays locked) | 2027-01-01 | Owner asked for the privacy policy to open inside the app instead of a GitHub page | new `app/.../settings/PrivacyPolicyScreen.kt`, `app/src/main/assets/privacy/`, one link row in the Privacy section of `SettingsScreen.kt`, `PrivacyPolicyRoute` in `MffApp.kt`, two new strings per locale |
| App shell **launcher icon** only | 2027-01-01 | Owner asked for the store icon and app icon to match the blue wand brand | `app/src/main/res/drawable/ic_launcher_*.xml`, `mipmap-anydpi/ic_launcher.xml` |
| Home / More **resume card text** only (`home_resume_body`) and Resume hub text | 2027-01-01 | Text still said "PDF or Word" after PowerPoint export shipped | `home_resume_body` in `app/.../values*/strings.xml`, `resume_hub_resume_body` in `feature-resume/.../values*/strings.xml` |
| Image **Rotate: Mirror and Flip upside down** only (additive; the rest of Image tools stays locked) | 2027-01-01 | Owner asked for Mirror as a fourth choice beside 90°/180°/270°, with an optional vertical flip | `ImageOp.Mirror` and `mirror` in `core-domain/.../image/ImagePlan.kt`, the mirror scale in `ImageRendering.render`, `mirror` in `AndroidImageProcessor.renderPlan`, rotate options in `ImageToolViewModel.kt` / `ImageToolScreen.kt`, `RotatePreview.kt`, "mirror" in batch serialization |
| App shell **More: ZIP tools entry** only (additive) | 2027-01-01 | Owner asked for ZIP create/extract inside More, without a new bottom tab | `MoreTool.ZIP`, `zipScreen` and `ZipRoute` in `MffApp.kt`, one row in `MoreScreen.kt`; new `feature-files/zip/`, `core-domain/.../archive/`, `core-processing/.../archive/` |
| App shell **"Open with" viewer and player** (additive) | 2027-01-01 | Owner asked for a universal offline viewer, a video/audio player and "Open with" for common file types | new `app/.../viewer/`, `OpenRequest` handling in `MainActivity.kt` and `MffApp.kt`, `ViewerActivity` and the foreground-service lines in `app/src/main/AndroidManifest.xml`; new `feature-files/viewer/`, `feature-player/`, `core-media/` |
| App shell **More: Video & music player and File viewer rows** only (additive) | 2027-01-01 | Owner reported the player was not showing in the app: it opened only through "Open with" from other apps | two rows in `MoreScreen.kt`, new `app/.../more/OpenFileLauncher.kt`, four new strings per locale |
| App shell **Settings: default viewer and open-source licences rows** only (additive) | 2027-01-01 | "Set as default file viewer" helper the owner asked for, and the LGPL notice the FFmpeg audio decoder requires | new `app/.../settings/OpenWithSettings.kt`, two rows and one section in `SettingsScreen.kt`, new strings |
| Build and release **manifest check for media playback** and version numbers only | 2027-01-01 | Background music needs one `mediaPlayback` foreground service; every other type and POST_NOTIFICATIONS still fail CI | the foreground-service lines in `.github/workflows/ci.yml`, new Media3 / zip4j entries in `gradle/libs.versions.toml`, new modules in `settings.gradle.kts`, `versionCode`/`versionName` in `app/build.gradle.kts` |
| App shell **launch (splash) screen** only | 2027-01-01 | Owner reported the launch screen showing the old green file icon instead of the current logo | `app/src/main/res/values/splash.xml`, `app/src/main/res/drawable/splash_logo.xml`, `installSplashScreen()` in `MainActivity.kt`, the activity theme in `AndroidManifest.xml`, the `core-splashscreen` library in `gradle/libs.versions.toml` and `app/build.gradle.kts` |
| Support **Become a Sponsor preview** only (additive; the rest of Support stays locked) | 2027-01-01 | Owner asked for a "Preview sponsor experience" demo with the sample sponsor Lokira Labs, and a sponsor slot for the launch screen that stays empty for now | new `app/.../support/SponsorSplash.kt`, the preview card in `SponsorScreen.kt`, `LaunchSponsorCredit()` in `MainActivity.kt`, `launchSponsor` and `DEMO_SPONSOR_NAME` in `core-domain/.../support/Sponsorship.kt`, seven new strings per locale |
| Support **sponsor preview design and Lokira Labs logo** only | 2027-01-02 | Owner reported the Lokira Labs logo missing from the preview and the design looking dull | `SponsorSplash.kt`, `SponsorLogos` in `SponsorScreen.kt`, `app/src/main/res/drawable-nodpi/sponsor_lokira_labs.webp`, `Sponsor` (optional `tagline` and `active`), `demoSponsor` and `activeLaunchSponsor` in `Sponsorship.kt` |
| **Video and music player** upgrade (feature-player only) | 2027-01-02 | Owner reported +10 s jumping back and speed failing on AAC (and asked to check WAV), and asked for equalizer, sleep timer, queue, media info, speed 0.25x to 4x, screenshot, play as audio, 100% scaling, subtitle files, HW / SW decoder, A-B repeat and a ⋮ menu | `feature-player/` |
| App shell **Home: File Manager card and tools grid** | 2027-01-02 | Owner asked for a File Manager at the top of Home and a tools grid (Video Player, Music Player, File Viewer, ZIP tools, Resume, Exam forms), keeping the five bottom tabs | `HomeScreen.kt` (`HomeTool`, `ToolTile`, the order of Home), the Home `onOpen` mapping, `fileManagerScreens` and the two routes in `MffApp.kt`, five new strings per locale |
| **File Manager and media library** (new) | 2027-01-02 | Owner asked for a full file manager (categories, Starred, Safe Folder, Recent, storage, search, sort, copy, move, rename, delete, share, ZIP) and folder-based video and music libraries | new `feature-files/.../manager/`, `feature-files/src/main/AndroidManifest.xml`, `res/xml/manager_file_paths.xml`, datastore and zip4j in `feature-files/build.gradle.kts` |
| Storage permissions **for the File Manager** only | 2027-01-02 | Owner chose All files access (like Google Files) over SAF | `MANAGE_EXTERNAL_STORAGE`, `WRITE_EXTERNAL_STORAGE` (maxSdk 29) and `requestLegacyExternalStorage` in `app/src/main/AndroidManifest.xml`, the storage grep in `.github/workflows/ci.yml`, the File Manager paragraph of `app/src/main/assets/privacy/`, `docs/SECURITY.md`, `docs/PLAY_STORE.md` |
| App shell **Home: nine equal cards** | 2027-01-02 | The owner's second polish request: Scan, Image and PDF join the grid in a set order, every card the same height | `HomeTool`, `ToolTile` and the grid in `HomeScreen.kt`, the Home `onOpen` mapping in `MffApp.kt`, `home_scan_body`, `home_image_body`, `home_pdf_body` |
| App shell **More tab** | 2027-01-02 | The owner's second polish request: no tool twice; More holds only settings and appearance, default app, support and app info | `MoreScreen.kt`, its wiring and `moreRoutes` / `homeRoutes` in `MffApp.kt`, `PLAY_PAGE` in `PlayListing.kt`, `more_*` strings |
| Theme **selected chips, choices, drop zones and secondary colours** (look only; every tool behaves as before) | 2027-01-02 | The owner's second polish request: the logo gradient on every selected chip, choice and drop zone in Image and PDF tools, in light and dark | new `core-ui/.../BrandChip.kt` (replaces `FilterChip` in image, ocr, scan, resume, files and player screens), `Choices.kt`, `UploadDropZone` in `ToolLayout.kt`, `BeforeAfter.kt`, the secondary tokens in `Color.kt` |
| **Media libraries: instant opening** | 2027-01-02 | The owner's second polish request: no "Open settings" flash and no wait | new `manager/MediaIndex.kt`, `MediaLibrary.kt`, `FileManagerViewModel.kt`, `ManagerNavigation.kt`, the warm-up line in `MainActivity.kt`, more extensions in `ViewableKind.kt` and `FileRules.kt` |
| **One player, mini-player bar and media controls** | 2027-01-02 | The owner's second polish request: everything that plays goes through one session, with a bar in the app and controls in the notification and on the lock screen | `feature-player/` (`PlayerHolder`, `PlaybackService`, `MiniPlayerBar`, `ArtworkLoader`, `MediaItems`), the `MiniPlayerBar()` lines in `MffApp.kt` and `ViewerActivity.kt` |
| **Player codecs** | 2027-01-02 | The owner's second polish request: AC3, E-AC3 and FLV files seek, and a failing hardware decoder falls back to software; stereo TrueHD and mono WAV files labelled "front centre" play | `SeekableAc3Extractor.kt`, `SeekableFlvExtractor.kt`, `fallback` and `codecSelector` in `PlayerHolder.kt`, `PlayerRenderers.kt`, `tools/ffmpeg/truehd_stereo.patch` and the rebuilt `core-media` libraries |
| App shell **rotation crash** only | 2027-01-02 | Found while testing: rotating the phone after visiting the PDF tab closed the app (a fault in the list-detail library) | the `LocalConfiguration` line in `core-ui/.../SwipeableTabs.kt` |
| Exam forms and PDF tools **keyboard and rotation** only (everything else in them stays locked) | 2027-01-02 | The owner approved two fixes: Exam forms opened with the keyboard up, so the first Back only closed it, and PDF tools kept two panes after the phone was turned back upright | the `focusTarget` box and `FollowWindowSize` line in `ExamRoute.kt`, the `FollowWindowSize` line in `PdfRoute.kt`, new `core-ui/.../navigation/PaneFixes.kt` |
| **Trim tool** (new) | 2027-01-02 | The owner's second polish request: cut songs and videos into a new file | new `feature-player/.../trim/`, the Trim entries in both players and in the file lists, `media3-transformer` in `gradle/libs.versions.toml` |
