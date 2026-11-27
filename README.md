# Smart Scan (Android, Kotlin + Jetpack Compose)

No login required (Google sign-in is optional, for Drive backup). Min Android 10 (API 29).
Needs Google Play services (scanner + OCR models).

## Features
- Smart scanner (auto edge-detect, crop, filters, gallery import, multi-page) with on-device OCR
- Select text directly on the page (tap a line, or long-press and drag)
- Smart search: tap the search icon; searches names and text inside scans, highlights matches
- Page editor: crop (free, A4, 1:1, 4:3), rotate, resize, style (Enhance, Colour enhance, Magic colour,
  Grayscale, B&W, brightness / contrast / saturation sliders), undo last edit, add / delete pages
- Merge 2+ PDFs (pick order), import PDFs from device
- Small PDFs: PDFs embed JPEGs directly; Settings > PDF quality, and Compress PDF per scan
- Image export size (Original / 2000 / 1280 / 800 px)
- Read aloud (speed in Settings)
- Export: PDF, Word, Excel (all text), Excel (smart fields), JPEG, TXT
- Settings: theme, PDF quality, image size, speech speed, Downloads copy, Google Drive, clear temp files
- Google Drive backup / restore (optional) into a "Smart Scan" folder
- Ads: app-open ad at launch, bottom banner, interstitial after every 2nd action (TEST ad IDs)

## Build
1. Android Studio: open folder, sync, Build > Build APK(s).
2. GitHub: push; .github/workflows/build.yml builds app-debug.apk (Artifacts of the run).

## Ads
Replace the TEST IDs in AndroidManifest.xml (APPLICATION_ID) and AdManager.kt before publishing.

## Google Drive setup (only needed for the optional Drive feature)
The app is signed with the fixed key in app/debug.keystore, so the SHA-1 never changes:

    SHA-1: EB:4C:0D:F4:1D:FC:38:04:1A:BD:E6:24:48:AE:DE:97:B5:B7:2B:93
    Package name: com.smartscan.app

1. console.cloud.google.com > create a project > APIs & Services > Library > enable "Google Drive API".
2. OAuth consent screen: User type External, fill app name and email, add your Google account under "Test users".
3. Credentials > Create credentials > OAuth client ID > Application type "Android".
   Enter package name and the SHA-1 above.
4. Install the APK, Settings > Connect Google account.
For a public Play Store release, create your own release keystore and register its SHA-1 the same way.
