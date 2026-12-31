# Smart Scan (Android, Kotlin + Jetpack Compose)

No login required (Google sign-in is optional, for Drive sync). Min Android 10 (API 29).
Needs Google Play services (document scanner + OCR models).

## Build the APK with GitHub (no PC software needed)
1. Create a repository and upload ALL files of this folder (keep the .github folder).
2. If your repo already has app/debug.keystore, KEEP it (it keeps your Google sign-in SHA-1 stable).
3. Open the Actions tab > "Build APK" > when finished, download "SmartScan-debug-apk" (Artifacts) and install app-debug.apk.
Or: open the folder in Android Studio > Build > Build APK(s).

## Features
- Smart scanner + on-device OCR, select text directly on the scanned page
- Smart search (search icon) in names and scanned text, with highlights
- Page editor: crop, rotate, resize, style (Enhance, Colour enhance, Magic colour, Grayscale, B&W, sliders), undo
- Merge 2+ PDFs, import PDFs, compress PDFs, image export size, read aloud
- Export: PDF, Word, Excel (all text), Excel (smart fields), JPEG, TXT
- Settings, Google Drive two-way sync (optional)
- Ads (TEST IDs): app-open at launch, bottom banner, interstitial every 2nd action

## Ads
Replace the TEST IDs in AndroidManifest.xml (APPLICATION_ID) and AdManager.kt before publishing.

## Google Drive setup (optional)
Settings > Connect Google account. In Google Cloud Console:
1. Enable "Google Drive API".
2. OAuth consent screen > Audience: add your Google account under Test users.
3. Credentials > OAuth client ID > type Android: package name com.smartscan.app + the SHA-1 shown in
   Settings (Sign-in help). Wait a few minutes after saving.
