# TorBox Manager – Android wrapper

A WebView app that loads your own TorBox Manager server. The server address is
entered on first launch and stored on the device.

## Build the APK (no Android Studio needed)
1. Create a new GitHub repo and upload everything in this folder (keep `.github/`).
2. Open the repo's **Actions** tab → **Build APK** → **Run workflow**
   (it also runs on every push to `main`).
3. When it finishes, open the run and download the `torbox-manager-apk` artifact.
4. Unzip it and install `app-debug.apk` on your phone (allow "install unknown apps").

## Changing the server
Long-press the app icon → **Change server**. If the server can't be reached,
the error screen also has a **Change server** button.
