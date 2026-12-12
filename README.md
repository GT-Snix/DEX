# DEX

Directory Exploration eXperience. A file manager for Android.

I got tired of phone file managers that are either toys or ad farms, and of the Mac and Windows ones being the only file managers that feel right. DEX takes what works on the desktop (a real path bar, folders first, list and grid views, cut/copy/paste, a trash, a properties window that tells you who owns a file) and fits it to a phone instead of copying either one.

It never talks to the internet. It does hold Android's INTERNET permission, but only because Android requires it for Digix to reach adb on 127.0.0.1, the phone itself. DEX never connects anywhere else.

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

- App caches. With Digix running, DEX asks Android to trim every app's cache, which is the same thing Settings does.
- The `cache` folder inside each app's `Android/data` folder.
- Folders in `Android/data`, `obb` and `media` whose app is no longer installed.
- Folders at the top of your storage that no installed app has written to or is named after. These are usually left behind by apps you removed, but they're marked for review, not picked for you.
- Thumbnail caches, APK files for apps you already have, empty folders, and files over 200 MB.

Every item says why it was flagged. Only the safe ones are picked by default. Cleaning skips the trash, and the "freed" number is measured from free space before and after, not guessed.

## Digix

Since Android 11, no normal app can see inside `Android/data` and `Android/obb`, with or without "All files access". That's where most app leftovers live. Digix is DEX's built-in way around it, so you don't need to install a second app.

It works like Shizuku, whose source I read to build it. A small part of DEX's own APK is started with `app_process` as the shell user, the same user `adb shell` runs as. That server hands a binder to DEX through DEX's content provider. It checks that the provider really belongs to `app.dex`, it answers only DEX's uid, and it only does a fixed set of file jobs plus Android's cache trim. It keeps running until the phone restarts.

There are two ways to start it.

Without a computer, using Wireless debugging (pair once, then one tap per restart):

1. Connect to Wi-Fi and turn on Wireless debugging in Developer options.
2. In DEX, open Digix and tap Start pairing. A notification appears.
3. In Wireless debugging, tap "Pair device with pairing code" and type the code into the DEX notification.

After that, Start Digix connects to adb on 127.0.0.1 and runs the start command. You can turn Wireless debugging off once Digix is running. If Wireless debugging is on when you open DEX, Digix starts by itself.

From a computer, with USB debugging on:

```
adb shell sh /sdcard/Android/data/app.dex/files/digix.sh
```

Other apps can't change that script, because Android/data/app.dex is private to DEX.

The adb client is [libadb-android](https://github.com/MuntashirAkon/libadb-android) (used under Apache-2.0). Pairing reads TLS keying material from Android's built-in Conscrypt, which Android marks as hidden, so DEX uses [HiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass) for that one package only.

## Building

You need JDK 21 and the Android SDK (platform 37.1, build tools 36).

```
./build.sh           # builds DEX.apk
./build.sh install   # builds and installs over USB
```

The release build is signed with the local debug key so it installs straight away. On Xiaomi phones, turn on "Install via USB" in Developer options first.

## Limits

- Files inside `Android/data` can be browsed, copied out and deleted, but not opened directly in other apps. Copy them out first.
- Per-app cache clearing hangs on HyperOS, so DEX trims all app caches at once through Android instead.
- Digix stops when the phone restarts. After a restart, start it again from DEX (Wireless debugging) or a computer. When DEX updates, the old Digix steps aside and needs one more start. The per-app cache numbers come from Android's last storage measurement, so they can be a few hours old.
- Search walks folders by name. It skips `Android/data` and `obb`.
- Copy and move don't show a per-file progress bar yet.
- No archive (zip) browsing yet.
