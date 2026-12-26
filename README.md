# Courtchkpro

[![Build Courtchkpro debug APK](https://github.com/jakofall1980-hash/Courtchkpro/actions/workflows/android-debug-apk.yml/badge.svg?branch=main)](https://github.com/jakofall1980-hash/Courtchkpro/actions/workflows/android-debug-apk.yml)

Courtchkpro is a native Android QLD Court Alert app, built with Kotlin and Jetpack Compose.

## ▶️ Run the build

**[Open the workflow and press “Run workflow”](https://github.com/jakofall1980-hash/Courtchkpro/actions/workflows/android-debug-apk.yml)**

1. Open the link above (sign in to GitHub if asked).
2. Press **Run workflow**.
3. Keep the branch set to **main**, then press the green **Run workflow** button.
4. Wait for the run to get a green tick — a full build takes about 4 minutes.

You don't normally need to do this by hand: **every push to `main` starts the build automatically.**

## ⬇️ Download the APK

**[Download the latest Courtchkpro debug APK (.zip)](https://nightly.link/jakofall1980-hash/Courtchkpro/workflows/android-debug-apk/main/courtchkpro-debug-apk.zip)**

That link always points at the artifact from the latest successful build on `main`, so it stays current without editing this file. The download is a zip containing `app-debug.apk`.

Prefer GitHub itself? Open the [Actions tab](https://github.com/jakofall1980-hash/Courtchkpro/actions), open the latest successful **Build Courtchkpro debug APK** run, and download **courtchkpro-debug-apk** from the **Artifacts** section at the bottom of the run page. (GitHub artifacts expire after a while — if the download has expired, just run the workflow again.)

## 📱 Install on your phone

1. Download the zip using the link above.
2. Extract it and tap **`app-debug.apk`**.
3. If Android asks, allow installs from your browser or files app — that's normal for a debug build installed outside the Play Store.
4. Open Courtchkpro from your app drawer.

## How the build works

The workflow lives at [`.github/workflows/android-debug-apk.yml`](.github/workflows/android-debug-apk.yml) and runs on GitHub Actions — no Android Studio or local SDK needed:

- Triggers on every push to `main`/`master`, and manually via **Run workflow** (`workflow_dispatch`).
- Sets up JDK 21 and the Android SDK (`platform-tools` only — the legacy `tools` package Google removed is deliberately not installed).
- Installs the SDK platform this project compiles against: `platforms;android-37.0` (API 37 platforms carry a minor version; there is no plain `android-37` package) plus `build-tools;37.0.0`.
- Generates the standard debug keystore the build expects (it's gitignored, so a fresh checkout doesn't have one).
- Builds with `./gradlew assembleDebug` and uploads the result as the **courtchkpro-debug-apk** artifact.

> **Note:** this is a *debug* build for testing on your own device. It is not signed for the Play Store. A release build will need a proper upload keystore, with its passwords kept in GitHub Actions secrets — never committed to the repo.

## Secrets

This app contains no secrets: no API keys and no email password. Email
alerts are sent by the Courtchkpro backend, which holds its email API key
in server environment variables. Keep real keys out of this repo and out
of the APK — anything embedded in an APK can be extracted.
