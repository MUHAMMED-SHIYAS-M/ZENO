# ZENO GitHub Auto-Updates Setup

Push your changes to GitHub and your installed ZENO app automatically detects new updates over **Wi-Fi or 4G/5G** (no PC server needed).

## One-Time Setup

1. Create a **public** GitHub repo (e.g. `ZENO`) — public repos let ZENO check `version.json` over HTTPS with no token.
   *(For a private repo, use a public release repo or Cloudflare/local server instead.)*
2. Push `d:\ZENO` to `main`:
   ```powershell
   cd D:\ZENO
   git init
   git add .
   git commit -m "Initial ZENO v0.2.0"
   git branch -M main
   git remote add origin https://github.com/<YOUR_USERNAME>/<YOUR_REPO>.git
   git push -u origin main
   ```
3. Wait ~2–3 minutes for **GitHub Actions → Build & Publish ZENO Update** to finish. It automatically publishes:
   - `app-standard-debug.apk` + `version-standard.json`
   - `app-advanced-debug.apk` + `version-advanced.json`
4. Open **ZENO → Settings → App Updates** on your phone and paste:
   - **Standard build:**
     `https://github.com/<YOUR_USERNAME>/<YOUR_REPO>/releases/download/latest/version-standard.json`
   - **Advanced build:**
     `https://github.com/<YOUR_USERNAME>/<YOUR_REPO>/releases/download/latest/version-advanced.json`
5. Tap **Check Updates**. With **Auto-check for updates on launch** turned on, future builds appear automatically as an **Update available** banner on Home!

## How to Release Any Future Update

1. Bump `versionCode` (e.g. `2 → 3`) and `versionName` (e.g. `"0.2.0" → "0.3.0"`) in `app/build.gradle.kts`.
2. Commit and `git push`.
3. GitHub Actions builds both APKs and updates the `latest` release automatically.

> **Important Android signing note:** For in-place upgrades without uninstalling, the APK signature must match the previously installed APK.
> - To keep signatures identical across GitHub Actions runs, generate one personal `.jks` keystore and add it to GitHub Secrets (or download your base APK from the GitHub Actions release).
