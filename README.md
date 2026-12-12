# DEX

Directory Exploration eXperience. A file manager for Android.

I got tired of phone file managers that are either toys or ad farms, and of the Mac and Windows ones being the only file managers that feel right. DEX takes what works on the desktop (a real path bar, folders first, list and grid views, cut/copy/paste, a trash, a properties window that tells you who owns a file) and fits it to a phone instead of copying either one.

It has no internet permission. Nothing it reads can leave the phone.

## What it does

- Browse phone storage and SD cards. Tap any part of the path bar to jump there, or long-press it to type a path.
- List or grid view, sort by name, date, size or type, hidden files on or off. Folders always come first.
- Long-press to select, then copy, cut, paste, rename, share or delete.
- Deleting moves things to DEX's own trash (`/sdcard/.dex-trash`). You can restore them for 30 days, after that they're removed.
- Quick look for images (pinch to zoom) and text files. Everything else opens in the app you pick.
- Info on any file or folder: real size, item count, which app it belongs to, and whether it's protected.
- Search by name inside any folder.
- Pin folders to the home screen.
- On a tablet or in landscape, Places stays on the left as a sidebar.

## Things it won't let you delete

Some deletes break your phone or your apps, so DEX refuses them, whatever you tap:

- The top of a storage volume.
- The standard folders Android and apps expect to exist (Android, DCIM, Download, Documents, Pictures, Movies, Music and so on). What's inside them is fine to delete.
- `Android/data`, `Android/obb` and `Android/media` themselves.
- The folder of any installed app inside those, because the app keeps its files there. Clear its cache from Cleaner or uninstall the app instead.

Some things only get a second confirmation: your camera folder, screenshots, WhatsApp media, Documents, and anything inside an installed app's folder other than its cache.

## Cleaner

The cleaner looks for:

- App caches. With Shizuku connected, DEX asks Android to trim every app's cache, which is the same thing Settings does.
- The `cache` folder inside each app's `Android/data` folder.
- Folders in `Android/data`, `obb` and `media` whose app is no longer installed.
- Folders at the top of your storage that no installed app has written to or is named after. These are usually left behind by apps you removed, but they're marked for review, not picked for you.
- Thumbnail caches, APK files for apps you already have, empty folders, and files over 200 MB.

Every item says why it was flagged. Only the safe ones are picked by default. Cleaning skips the trash, and the "freed" number is measured from free space before and after, not guessed.

## Shizuku

Since Android 11, no normal app can see inside `Android/data` and `Android/obb`, with or without "All files access". That's where most app leftovers live. [Shizuku](https://shizuku.rikka.app) gets around it: DEX's file service runs as the shell user, the same user `adb shell` uses, and only does a fixed set of file operations.

To set it up, install Shizuku, then start it either with Wireless debugging (from the Shizuku app) or from a computer with the adb command the Shizuku app shows under "Start via connected computer". Then open DEX and allow it when Shizuku asks.

Shizuku stops when the phone restarts, so you'll need to start it again after a reboot. DEX works without it, just without those folders and the cache trim.

## Building

You need JDK 21 and the Android SDK (platform 37.1, build tools 36).

```
./build.sh           # builds DEX.apk
./build.sh install   # builds and installs over USB
```

The release build is signed with the local debug key so it installs straight away. On Xiaomi phones, turn on "Install via USB" in Developer options first.

## Limits

- Files inside `Android/data` can be browsed, copied out and deleted, but not opened directly in other apps. Copy them out first.
- Per-app cache clearing hangs on HyperOS, so DEX trims all app caches at once through Android instead. The per-app cache numbers come from Android's last storage measurement, so they can be a few hours old.
- Search walks folders by name. It skips `Android/data` and `obb`.
- Copy and move don't show a per-file progress bar yet.
- No archive (zip) browsing yet.
