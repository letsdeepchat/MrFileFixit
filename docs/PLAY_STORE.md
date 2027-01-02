# Play Store checklist

Mr File Fixit is free, has no ads, no accounts and no in-app purchases. Every file is processed on the
device. This page lists what the Play Console asks for and the answers that match the code.

## Build

| Item | Value |
| --- | --- |
| Package | `com.mrfilefixit.app` |
| targetSdk / compileSdk | 36 |
| minSdk | 26 |
| Format | Android App Bundle (`./gradlew :app:bundleRelease`) |
| Shrinking | R8 full mode with resource shrinking |
| Debuggable | No (release build type) |
| Version | 1.4.1 (versionCode 26) |
| Languages | English, Hindi, Tamil, Telugu, Malayalam, Kannada, Chinese (Simplified), Spanish, Arabic (right to left), Korean |

### Upload key

Play requires every upload to be signed with an upload key. The project does not ship one, by design: the
tester APK on GitHub releases is debug-signed and is only for sideloading. When you are ready for Play,
create a key once and add these repository secrets; the `release` CI job then builds a signed bundle:

```
keytool -genkeypair -v -keystore upload.jks -alias upload -keyalg RSA -keysize 4096 -validity 10000
base64 -w0 upload.jks   # paste into MFF_KEYSTORE_B64
```

Secrets: `MFF_KEYSTORE_B64`, `MFF_KEYSTORE_PASSWORD`, `MFF_KEY_ALIAS`, `MFF_KEY_PASSWORD`. Turn on Play App
Signing in the console so Google holds the app signing key.

## Permissions

| Permission | Why |
| --- | --- |
| `ACCESS_NETWORK_STATE` (merged from ML Kit and WorkManager) | Only reads whether a network exists. It cannot send anything. |
| `READ_MEDIA_IMAGES`, `READ_MEDIA_VISUAL_USER_SELECTED` (Android 13+), `READ_EXTERNAL_STORAGE` (Android 12 and older) | Asked with Android's own dialog before the photo picker opens, so App info shows photo access and users can choose limited or full access. |
| `MANAGE_EXTERNAL_STORAGE` (Android 11+), `WRITE_EXTERNAL_STORAGE` (Android 10 and older) | The File Manager on Home: browse, copy, move, rename and delete any file, like Google Files. The user turns it on in system settings; nothing else in the app needs it. |

Removed on purpose: `INTERNET`, `CAMERA`, `ACCESS_MEDIA_LOCATION`, `FOREGROUND_SERVICE` (and its `DATA_SYNC` / `MEDIA_PROCESSING` types),
`POST_NOTIFICATIONS`, `READ_MEDIA_VIDEO`, `READ_MEDIA_AUDIO`,
`com.android.vending.BILLING` and `AD_ID`. Without `INTERNET` the app cannot open a network connection at all. CI
fails if any of them reappears in the merged manifest.

### All files access declaration

Needed from 1.5.0, which declares `MANAGE_EXTERNAL_STORAGE` for the File Manager. Play Console asks for it under
App content > All files access (Permission declaration). Pick "File manager" as the core use case and explain that
users browse, copy, move, rename, delete, zip and unzip files across their storage on the device, with nothing
uploaded. Attach a short video of the File Manager. Risk: Google can refuse the declaration if it decides file
management is not the app's core purpose. If it does, drop the permission and ship the File Manager with SAF folder
picks only (the Safe Folder, categories through MediaStore and ZIP tools still work).

### Photo and Video Permissions declaration

Needed again from 1.1.2 (versionCode 14), which declares `READ_MEDIA_IMAGES` and `READ_MEDIA_VISUAL_USER_SELECTED`.
Play Console asks for it under App content > Photo and video permissions before the bundle can go to review.

Risk: Google's policy (in force since January 2025) allows these permissions only for apps whose core purpose needs
broad, ongoing access to photos. Apps that use photos once or now and then are expected to use the Photo Picker
alone and drop the permissions. Mr File Fixit only edits photos the user picks, so the declaration may be rejected.
If it is, remove the three `<uses-permission>` lines in `app/src/main/AndroidManifest.xml` (and restore their
`tools:node="remove"` entries). `rememberPhotoAccess` then needs no change: Android denies undeclared permissions
without showing a dialog, and the picker opens straight away.

## Data safety form

| Question | Answer |
| --- | --- |
| Does the app collect or share any of the required user data types? | **No** |
| Is all user data encrypted in transit? | Not applicable, no user data leaves the device |
| Can users request that data is deleted? | Not applicable; temporary files are deleted automatically |

Why "No" is accurate: the release build has no `INTERNET` permission (CI fails if one appears), so neither the
app nor any SDK inside it can send data. Text recognition uses ML Kit's bundled models and Remove background a
bundled MediaPipe model; ML Kit's usage statistics, which Google's ML Kit data disclosure lists as device and app information and identifiers,
can never be uploaded. The document scanner UI runs inside Google Play services, which is covered by Google's own
disclosures, not this app's.

## Other App content answers

* **Ads**: No, the app contains no ads.
* **App access**: All functionality is available without login.
* **Target audience**: 18 and over (exam aspirants). Not designed for children.
* **Content rating**: Utility / productivity, no user-generated content, no sharing between users, no
  location, no purchases. Expected rating: Everyone / 3+.
* **News app / health / financial features / government app**: No. The exam presets are a convenience
  and the app shows a disclaimer that it is not affiliated with any exam body; always check the official
  notification. Say the same in the store listing (below), because Play's Misrepresentation policy looks for
  apps that imply a government connection.

## Ratings

"Rate Mr File Fixit" in Settings, and a prompt on the home screen, open the app's Google Play page. The prompt appears
after the third saved or shared result, once more after the twentieth if the answer was "Not now", and then never
again. It asks nothing about whether the user likes the app and offers nothing in return, as Play's ratings policy
requires. The app keeps only a count of results on the phone.

Google's In-App Review library is left out on purpose. Its
[data safety notes](https://developer.android.com/guide/playcore/in-app-review) say it collects the rating and review
text, which would put the "no data collected" answer above in question, and its card may silently not appear.

## Donations

Since 1.0.8 the Play build carries the same optional **UPI and PayPal** support screen as the tester build, and
**no Google Play Billing**: the billing library is gone and the manifest removes `com.android.vending.BILLING`
(`tools:node="remove"`). CI fails if Play Billing appears in the merged manifest. Every tool stays free and support
unlocks nothing.

The "In-app purchases" label on the store listing is set by Play Console, not only by the app. It goes away once
(1) every in-app product and subscription under **Monetize with Play → Products** is deactivated or deleted, and
(2) no release on any track (production, open, closed or internal testing) still serves an older bundle that has
the `BILLING` permission. Roll out 1.0.8 or later to every track, then wait for the listing to refresh (can take a
day or more).

Since 1.1.0 the screen is copy-only: a UPI card and a PayPal card, each with the payee name, the ID as plain
text and a Copy button. There is no QR code, no clickable link, no browser, `upi://` or payment intent, and no Save
or Share QR. The user pastes the ID into their own app. If Play review ever asks for the screen to go, build with
`-Pmff.donations=false` to drop it.

* **Data safety:** unchanged.
* **Financial features:** No. The app does not process payments.

## Privacy policy and website

The policy text lives in three places that must say the same thing:

* **In the app:** Settings > Privacy policy, a full-screen page that works offline.
* **For Play Console:** [`docs/privacy-policy.html`](privacy-policy.html), served by GitHub Pages at
  https://letsdeepchat.github.io/MrFileFixit/privacy-policy.html. Use that URL in App content > Privacy policy.
* **In the repository:** [`PRIVACY.md`](../PRIVACY.md).

[`docs/index.html`](index.html) is the app's website (https://letsdeepchat.github.io/MrFileFixit/), the Website
field in Store settings. `docs/_config.yml` keeps this folder's engineering notes out of the site.

GitHub Pages is turned on once by the repository owner: Settings > Pages > Deploy from a branch > `main` > `/docs`.

## Store listing assets

* Icon 512 x 512 PNG, feature graphic 1024 x 500, at least 2 phone screenshots (Home, Exam, PDF, Image,
  Scan screens in light and dark).
* Short description (80 chars): "Resize exam photo & signature to KB, compress PDF, scan docs. Works offline."
* Category: Productivity.
* Full description: open with the disclaimer that the app is independent, is not a government app and is not
  affiliated with any exam body, then an "Official sources" list with one homepage per exam body named in the app
  (the same URLs as `sourceUrl` in exam_rules.json). Play rejected earlier versions under Misleading Claims for
  missing source links, then for an unreachable one (afcat.cdac.in, which Play's reviewers could not open, so the
  AFCAT preset was removed). Avoid C-DAC and regional hosts. The current text is in the project's
  `store-assets/full-description-*.txt`.
* Keep keywords in readable sentences and bullets. Play's metadata policy rejects repeated or unrelated keywords, and
  the full description is limited to 4,000 characters.
* Don't use exam bodies' logos or emblems in the icon, screenshots or feature graphic.
* Translations: the app ships ten languages. All but English and Hindi are machine translations and should be
  checked by a native speaker before they are used for store listings in those languages.

## Before the first upload

Things only the account owner can do:

1. **Upload key.** Create it and add the four `MFF_KEYSTORE_*` secrets (see "Upload key" above). Then push a
   `v*` tag; the `release` job uploads `app-release-bundle` (the `.aab`) as a workflow artifact.
2. **Privacy policy.** Host `docs/privacy-policy.html` publicly and paste its URL in Play Console > App content.
3. **Exam presets.** Check each profile in `feature-exam/src/main/assets/exam_rules.json` against its latest
   official notification and set `lastVerified`. Until then the app shows "Not verified" on it.
4. **Console forms.** Data safety: "No". Ads: No. No foreground service declaration is needed.
   Target audience 18+.
5. **Device check.** Install the release build from CI (`app-release-ci` artifact) and try OCR, Scan and Remove
   background once, to confirm they work without internet.
