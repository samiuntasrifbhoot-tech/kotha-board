# KothaBoard (কথাBoard)

**বললেই AI গুছিয়ে লিখে দেবে।** An original AI Bangla voice-dictation app
for Android — Phase 1 of Tasrif's own keyboard project.

Speak Bangla (or Bangla mixed with English) → the app records your voice →
Google Gemini (with **your own free API key**) cleans it up: fillers and
repeats removed, self-corrections resolved, punctuation added → copy,
share or edit the text. Past dictations are kept in a local history.

This is **not** a keyboard yet — the keyboard (Phase 2) and the
in-keyboard AI voice button (Phase 3) come later. Full feature checklist:
[FEATURES.md](FEATURES.md).

## Download

GitHub Actions builds the APK on every push (artifact **KothaBoard-APK**),
signed with the project's permanent keystore so updates always install
over the previous version.

## First run

1. Install the APK.
2. Open **Settings** and paste your free Google Gemini API key
   (get one at aistudio.google.com — no card needed).
3. Back on the home screen, tap the big mic button and speak.

## Tech

- Native Kotlin, no WebView — `MediaRecorder` (AAC/m4a) →
  Gemini `gemini-2.5-flash-lite` `generateContent` with inline base64 audio.
- minSdk 26, targetSdk 34 — runs on Android 12.
- No ads, no tracking, no premium lock. The API key is stored only
  on-device and is sent only to Google's Gemini API as a header.

## Signing

Release builds are signed in CI from the `ANDROID_KEYSTORE_BASE64` /
`ANDROID_KEYSTORE_PASSWORD` repository secrets (alias `kothaboard`).
The keystore itself is never committed to this repo.
