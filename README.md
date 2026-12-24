<p align="center">
  <img src="docs/logo.png" alt="DEX logo" width="160">
</p>

<h1 align="center">DEX</h1>

<p align="center">Directory Exploration eXperience. A file manager for Android, made by a Pokédex kid who grew up.</p>

<p align="center"><a href="https://github.com/GT-Snix/dex/releases/latest">Download the latest APK</a></p>

---

<p align="center">
  <img src="docs/pixel/device.svg" width="48" alt=""> <img src="docs/pixel/folder.svg" width="48" alt=""> <img src="docs/pixel/search.svg" width="48" alt=""> <img src="docs/pixel/lock.svg" width="48" alt=""> <img src="docs/pixel/broom.svg" width="48" alt=""> <img src="docs/pixel/trash.svg" width="48" alt=""> <img src="docs/pixel/key.svg" width="48" alt="">
</p>

When I was a kid, the best thing about the Pokémon games wasn't the battles. It was the Pokédex: a red device that knew every creature you'd met, gave each one a number, and told you exactly what it was. I wanted my phone's files to feel like that. So DEX is a red-topped little machine where every file gets an entry number, a type and a one-line description, and nothing is a mystery.

I got tired of phone file managers that are either toys or ad farms, and of the Mac and Windows ones being the only file managers that feel right. DEX takes what works on the desktop, like a real path bar, folders first, cut/copy/paste, a trash, and an info window that tells you which app a file belongs to, and fits it to a phone instead of copying either one.

It also does the two things I actually needed. It refuses deletes that would break the phone or an app, and it finds the junk other apps leave behind. For that it can open `Android/data` and `Android/obb`, which Android has kept from every file manager since Android 11, without making you install a second app.

## Install

Download `DEX-<version>.apk` from [Releases](https://github.com/GT-Snix/dex/releases/latest) and open it on your phone. Android will ask you to allow installs from whichever app you opened it with. When DEX first starts, it asks for "All files access", which every real file manager needs.

It needs Android 11 or newer. I use it daily on a Poco running HyperOS 3 (Android 16). That's the only phone it has been tested on so far.

## Entries

Every part of DEX, logged the way the Pokédex would log it.

### No. 001 Home

<img src="docs/pixel/device.svg" width="48" height="48" alt="" align="left">**Type:** Overview<br>**Habitat:** The first screen you see

<br clear="left">


The home screen shows how your storage is used, split into images, video, documents, audio, apps and everything else. Below that are your places as tiles (Phone, Downloads, Camera, Pictures, Documents, Movies, Music, any SD card, and folders you pin), and your recent files. At the bottom you switch between Home, Browse, Clean and Control.

### No. 002 Browse

<img src="docs/pixel/folder.svg" width="48" height="48" alt="" align="left">**Type:** Explorer<br>**Habitat:** Every folder on the phone

<br clear="left">

Every file in a folder gets its own number, just like the old entries. Browsing works like this:

- The path under the header is a row of buttons. Tap any part to jump there, or long-press to type a path.
- Chips filter the folder by type: PDF, sheets, images, video, audio, text, documents, archives, APKs. Only types that are actually in the folder show up.
- Folders always come first. Sort by name, date, size or type. Switch between list and grid, and show or hide hidden files.
- Tap a file to slide up Quick Look: a preview (images, the first page of a PDF, the start of a text file, an app's icon), what it is, and Open, Share, Move, Delete.
- Long-press to select several, then copy, move, rename, share, look at info or delete.
- Info on anything shows its real size, item count, which app it belongs to, and whether DEX protects it.
- Search by name inside any folder.
- In landscape or on a tablet, the home screen stays on the left as a sidebar.

### No. 003 Trash

<img src="docs/pixel/trash.svg" width="48" height="48" alt="" align="left">**Type:** Rescue<br>**Habitat:** `/sdcard/.dex-trash`

<br clear="left">

Deleting from the browser moves things to DEX's own trash, `/sdcard/.dex-trash`. You can restore them for 30 days. After that they're removed.

### No. 004 Guard

<img src="docs/pixel/lock.svg" width="48" height="48" alt="" align="left">**Type:** Protector<br>**Habitat:** Anywhere a delete would hurt

<br clear="left">


Some deletes break your phone or your apps, so DEX refuses them, whatever you tap:

- The top of a storage volume.
- The standard folders Android and apps expect to exist (Android, DCIM, Download, Documents, Pictures, Movies, Music and so on). What's inside them is fine to delete.
- `Android/data`, `Android/obb` and `Android/media` themselves.
- The folder of any installed app inside those, because the app keeps its files there. Clear its cache or uninstall the app instead.

Some things only need a second confirmation: your camera folder, screenshots, WhatsApp media, Documents, and anything inside an installed app's folder other than its cache. Protected items show a small lock.

### No. 005 Cleaner

<img src="docs/pixel/broom.svg" width="48" height="48" alt="" align="left">**Type:** Sweeper<br>**Habitat:** Caches and the leftovers of uninstalled apps

<br clear="left">


The cleaner looks for:

- App caches. With Digix running, DEX asks Android to trim every app's cache, the same way Settings does.
- The `cache` folder inside each app's `Android/data` folder.
- Folders in `Android/data`, `obb` and `media` whose app is no longer installed.
- Folders at the top of your storage that no installed app has written to or is named after. These are usually left behind by apps you removed, but they're marked for review rather than picked for you.
- Thumbnail caches, APK files for apps you already have, empty folders, and files over 200 MB.

Every item says why it was flagged, and only the safe ones are picked by default. Cleaning skips the trash. The "freed" number is measured from free space before and after, not estimated.

### No. 006 Digix

<img src="docs/pixel/key.svg" width="48" height="48" alt="" align="left">**Type:** Key<br>**Habitat:** `Android/data` and `Android/obb`, which Android hides

<br clear="left">


Digix is DEX's built-in helper for the folders Android hides. It works like [Shizuku](https://github.com/RikkaApps/Shizuku), whose source I read to build it, but it lives inside DEX, so there's nothing else to install.

When you start Digix, a small part of DEX's own APK runs with `app_process` as the shell user, the same user `adb shell` runs as. That server hands a binder to DEX through DEX's content provider. It checks that the provider really belongs to `app.dex`, it answers only DEX, and it only does a fixed set of jobs: file work, Android's cache trim, the read-only reports in the control room, stopping, disabling or removing apps that aren't part of the system, and switching the settings a mode changes. Once a minute, while the phone is awake, it also notes the battery level, so the times in Modes are measured. It keeps running until the phone restarts.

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

### No. 007 Privacy

<img src="docs/pixel/search.svg" width="48" height="48" alt="" align="left">**Type:** Homebody<br>**Habitat:** This phone, and nowhere else

<br clear="left">


DEX never talks to the internet. It does hold Android's INTERNET permission, but only because Android requires it even to reach adb on 127.0.0.1, the phone itself. The only connection DEX ever opens is that one, to start Digix. Ports found over the network are only used if this phone announced them.

### No. 008 Control room

<img src="docs/pixel/device.svg" width="48" height="48" alt="" align="left">**Type:** Watcher<br>**Habitat:** The Control tab

<br clear="left">


Everything I could get the phone to say about itself, in one place:

- Live memory, battery, power draw and CPU core speeds. With Digix, also temperatures and the busiest processes.
- Every app with its real size, the data it used in the last 30 days, when you last opened it, where it came from and what it's allowed to do.
- Apps worth checking: ones that hold strong powers (reading the screen, SMS, device admin) or hide from the launcher, and didn't come from a store.
- Apps you haven't opened in 60 days, and preinstalled extras the phone doesn't need.
- With Digix, which apps last used the camera, microphone and location, and whether they did it in the background.
- Boot state, hardware details, and 18 raw reports you can search and save.

You can stop, disable or uninstall apps from here. DEX refuses to touch system apps, except for a short list of known extras, and those can be brought back.

It isn't a virus scanner. It looks at what apps are allowed to do and where they came from, not at their code. Real sizes and last-used dates need Android's usage access, which Digix switches on by itself.

### No. 009 Extractor

<img src="docs/pixel/folder.svg" width="48" height="48" alt="" align="left">**Type:** Opener<br>**Habitat:** Any archive you tap

<br clear="left">


Tap an archive to see what's inside, then extract it into a new folder next to it. It reads ZIP, RAR (old and RAR5), 7z, TAR and its gz, bz2, xz and zst versions, ISO, CAB, LHA, CPIO and DEB, plus split RAR and 7z sets, as long as all the parts are in one folder. DEX also shows up under "Open with" for archives in other apps, and those extract to Downloads.

- Password-protected ZIPs work. Password-protected RAR and 7z files don't yet, and DEX says so.
- Nothing can be written outside the new folder, even if the archive tries.
- If extracting fails or you cancel, the half-finished folder is removed.

### No. 010 Modes

<img src="docs/pixel/key.svg" width="48" height="48" alt="" align="left">**Type:** Shapeshifter<br>**Habitat:** Control, then Modes. Needs Digix

<br clear="left">


Calls only, Battery saver, Performance, Game, and Pro, where you pick everything yourself: refresh rate, game frame-rate limit, brightness, screen timeout, battery saver, background data, mobile data, Wi-Fi, Bluetooth and location.

- After every change DEX asks Android what the setting is now. If the phone refused or ignored it, DEX tells you.
- Normal puts everything back the way it was before the first mode, even after a restart.
- Battery times come only from what was measured on your phone in that mode, always as a range. Until there's enough to go on, it says "Not measured yet".

No app can overclock a phone without root, so Performance only lifts limits. Frame-rate limits work only for apps Android knows as games.

### No. 011 Diagnostics

<img src="docs/pixel/search.svg" width="48" height="48" alt="" align="left">**Type:** Medic<br>**Habitat:** Control, then Diagnostics

<br clear="left">


Battery temperature, voltage, current and cycles; every capacity figure the phone gives, each with its source; all temperature sensors; live motion, light and proximity sensors; and tests for the screen, touch, speaker, vibration and storage speed.

## Signing

Releases are signed with DEX's own release key. If you want to check that an APK really came from this repo, its signing certificate's SHA-256 is:

```
22cb853921b1f149dc8585e542076d450183d0e1860128b9bd8e3d8197bc53b2
```

You can check it with `apksigner verify --print-certs DEX-<version>.apk`. If you built DEX yourself, it's signed with your own debug key instead, and Android won't let one replace the other without uninstalling first.

## Building

You need JDK 21 and the Android SDK (platform 37.1, build tools 36).

```
./build.sh           # builds DEX.apk (signed with your debug key)
./build.sh install   # builds and installs over USB
```

The adb client comes from JitPack, so the first build needs network access.

On Xiaomi phones, turn on "Install via USB" in Developer options before installing over USB.

## Credits

- The Pokédex from the Pokémon games, the reason DEX looks the way it does: the red header, the numbered entries, the feeling of a device that knows everything in your pocket. DEX is a fan's tribute, not an official product. It isn't affiliated with or endorsed by Nintendo, Game Freak, Creatures or The Pokémon Company, and Pokémon and Pokédex are their trademarks. No art, names or other assets from the games are used: the logo and the pixel sprites here are original.

- [libarchive](https://www.libarchive.org), through [libarchive-android](https://github.com/zhanghai/libarchive-android) (Apache-2.0), for reading archives.
- [libadb-android](https://github.com/MuntashirAkon/libadb-android) for the adb client and Wireless debugging pairing (used under Apache-2.0).
- [AndroidHiddenApiBypass](https://github.com/LSPosed/AndroidHiddenApiBypass). Pairing reads TLS keying material from Android's built-in Conscrypt, which Android marks as hidden, so DEX unlocks that one package only.
- [Shizuku](https://github.com/RikkaApps/Shizuku), for showing how a shell-user server can hand a binder to an app.

## Limits

- Files inside `Android/data` can be browsed, copied out and deleted, but not opened directly in other apps. Copy them out first.
- Per-app cache clearing hangs on HyperOS, so DEX trims all app caches at once through Android instead. Per-app cache sizes come from Android's last storage measurement, so they can be a few hours old.
- Digix stops when the phone restarts, and needs one more start after DEX updates.
- The Apps figure on the storage card is Android's own count of app code and data when Digix is running. Without Digix, DEX can only see the size of the installed APK files.
- The control room, modes, diagnostics and extractor are new and have only run on an Android 16 emulator so far. Anything a phone won't tell DEX shows as a dash. Battery health is an estimate.
- Search walks folders by name and skips `Android/data` and `obb`.
- Copy and move don't show per-file progress yet. Archives can be extracted, but DEX can't make them yet.
