<p align="center">
  <img src="docs/logo.png" alt="DEX logo" width="160">
</p>

<h1 align="center">DEX</h1>

<p align="center">Directory Exploration eXperience. A file manager for Android.</p>

<p align="center"><a href="https://github.com/GT-Snix/dex/releases/latest">Download the latest APK</a></p>

---

I got tired of phone file managers that are either toys or ad farms, and of the Mac and Windows ones being the only file managers that feel right. DEX takes what works on the desktop, like a real path bar, folders first, cut/copy/paste, a trash, and an info window that tells you which app a file belongs to, and fits it to a phone instead of copying either one.

It also does the two things I actually needed. It refuses deletes that would break the phone or an app, and it finds the junk other apps leave behind. For that it can open `Android/data` and `Android/obb`, which Android has kept from every file manager since Android 11, without making you install a second app.

## Install

Download `DEX-<version>.apk` from [Releases](https://github.com/GT-Snix/dex/releases/latest) and open it on your phone. Android will ask you to allow installs from whichever app you opened it with. When DEX first starts, it asks for "All files access", which every real file manager needs.

It needs Android 11 or newer. I use it daily on a Poco running HyperOS 3 (Android 16). That's the only phone it has been tested on so far.

## What it does

The home screen shows how your storage is used, split into images, video, documents, audio, apps and everything else. Below that are your places as tiles (Phone, Downloads, Camera, Pictures, Documents, Movies, Music, any SD card, and folders you pin), and your recent files. At the bottom you switch between Home, Browse and Clean.

Browsing works like this:

- The path under the header is a row of buttons. Tap any part to jump there, or long-press to type a path.
- Chips filter the folder by type: PDF, sheets, images, video, audio, text, documents, archives, APKs. Only types that are actually in the folder show up.
- Folders always come first. Sort by name, date, size or type. Switch between list and grid, and show or hide hidden files.
- Tap a file to slide up Quick Look: a preview (images, the first page of a PDF, the start of a text file, an app's icon), what it is, and Open, Share, Move, Delete.
- Long-press to select several, then copy, move, rename, share, look at info or delete.
- Info on anything shows its real size, item count, which app it belongs to, and whether DEX protects it.
- Search by name inside any folder.
- In landscape or on a tablet, the home screen stays on the left as a sidebar.

Deleting from the browser moves things to DEX's own trash, `/sdcard/.dex-trash`. You can restore them for 30 days. After that they're removed.

## What it won't let you delete

Some deletes break your phone or your apps, so DEX refuses them, whatever you tap:

- The top of a storage volume.
- The standard folders Android and apps expect to exist (Android, DCIM, Download, Documents, Pictures, Movies, Music and so on). What's inside them is fine to delete.
- `Android/data`, `Android/obb` and `Android/media` themselves.
- The folder of any installed app inside those, because the app keeps its files there. Clear its cache or uninstall the app instead.

Some things only need a second confirmation: your camera folder, screenshots, WhatsApp media, Documents, and anything inside an installed app's folder other than its cache. Protected items show a small lock.

## Cleaner

The cleaner looks for:

- App caches. With Digix running, DEX asks Android to trim every app's cache, the same way Settings does.
- The `cache` folder inside each app's `Android/data` folder.
- Folders in `Android/data`, `obb` and `media` whose app is no longer installed.
- Folders at the top of your storage that no installed app has written to or is named after. These are usually left behind by apps you removed, but they're marked for review rather than picked for you.
- Thumbnail caches, APK files for apps you already have, empty folders, and files over 200 MB.

Every item says why it was flagged, and only the safe ones are picked by default. Cleaning skips the trash. The "freed" number is measured from free space before and after, not estimated.

## Digix

Digix is DEX's built-in helper for the folders Android hides. It works like [Shizuku](https://github.com/RikkaApps/Shizuku), whose source I read to build it, but it lives inside DEX, so there's nothing else to install.

When you start Digix, a small part of DEX's own APK runs with `app_process` as the shell user, the same user `adb shell` runs as. That server hands a binder to DEX through DEX's content provider. It checks that the provider really belongs to `app.dex`, it answers only DEX, and it only does a fixed set of file jobs plus Android's cache trim. It keeps running until the phone restarts.

There are two ways to start it.

**Without a computer**, using Wireless debugging. You pair once, then it's one tap after each restart:

1. Connect to Wi-Fi and turn on Wireless debugging in Developer options.
2. In DEX, open Digix and tap Start pairing. A notification appears.
3. In Wireless debugging, tap "Pair device with pairing code" and type the code into the DEX notification.

After that, Start Digix connects to adb on the phone itself and starts the server. You can turn Wireless debugging off once Digix is running. If Wireless debugging is on when you open DEX, Digix starts by itself.

**From a computer**, with USB debugging on:

```
adb shell sh /sdcard/Android/data/app.dex/files/digix.sh
```

Other apps can't change that script, because `Android/data/app.dex` is private to DEX.

## Privacy

DEX never talks to the internet. It does hold Android's INTERNET permission, but only because Android requires it even to reach adb on 127.0.0.1, the phone itself. The only connection DEX ever opens is that one, to start Digix. Ports found over the network are only used if this phone announced them.

## Building

You need JDK 21 and the Android SDK (platform 37.1, build tools 36).

```
./build.sh           # builds DEX.apk
./build.sh install   # builds and installs over USB
```

The adb client comes from JitPack, so the first build needs network access.

On Xiaomi phones, turn on "Install via USB" in Developer options before installing over USB.

## Credits

- [libadb-android](https://github.com/MuntashirAkon/libadb-android) for the adb client and Wireless debugging pairing (used under Apache-2.0).
- [AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass). Pairing reads TLS keying material from Android's built-in Conscrypt, which Android marks as hidden, so DEX unlocks that one package only.
- [Shizuku](https://github.com/RikkaApps/Shizuku), for showing how a shell-user server can hand a binder to an app.

## Limits

- Release APKs are signed with my local debug key. Installing a future release over this one works only if I keep using that key. If Android ever refuses an update, uninstall and reinstall.
- Files inside `Android/data` can be browsed, copied out and deleted, but not opened directly in other apps. Copy them out first.
- Per-app cache clearing hangs on HyperOS, so DEX trims all app caches at once through Android instead. Per-app cache sizes come from Android's last storage measurement, so they can be a few hours old.
- Digix stops when the phone restarts, and needs one more start after DEX updates.
- The Apps figure on the storage card is Android's own count of app code and data when Digix is running. Without Digix, DEX can only see the size of the installed APK files.
- Search walks folders by name and skips `Android/data` and `obb`.
- Copy and move don't show per-file progress yet, and zip files can't be browsed yet.
