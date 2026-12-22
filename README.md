<div align="center">

<img src="docs/banner.svg" alt="TG Downloader" width="100%">

[![Release](https://img.shields.io/github/v/release/BlazeFTL/Telegram-Downloader?style=for-the-badge&color=7E57C2)](https://github.com/BlazeFTL/Telegram-Downloader/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/BlazeFTL/Telegram-Downloader/total?style=for-the-badge&color=A86500)](https://github.com/BlazeFTL/Telegram-Downloader/releases)
![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?style=for-the-badge&logo=android&logoColor=white)
![Kotlin](https://img.shields.io/badge/Kotlin-Compose-7F52FF?style=for-the-badge&logo=kotlin&logoColor=white)

**Paste a `t.me` link or browse your chats, and download large files fast.**<br>
No ads. No analytics. No middle servers.

[**Download APK**](https://github.com/BlazeFTL/Telegram-Downloader/releases/latest) · [Features](#features) · [Build it yourself](#build-it-yourself)

</div>

## Screenshots

| Home | Downloads | Settings |
|:---:|:---:|:---:|
| <img src="docs/screenshots/home.png" width="260" alt="Home"> | <img src="docs/screenshots/downloads.png" width="260" alt="Downloads"> | <img src="docs/screenshots/settings.png" width="260" alt="Settings"> |
| **Queue and folder** | **Look & feel** | **Storage** |
| <img src="docs/screenshots/queue.png" width="260" alt="Download settings"> | <img src="docs/screenshots/appearance.png" width="260" alt="Appearance"> | <img src="docs/screenshots/storage.png" width="260" alt="Storage"> |

## Features

| | | |
|:---:|---|---|
| <img src="docs/icons/bolt.svg" width="28" alt=""> | **Fast** | TDLib engine, live speed and time left |
| <img src="docs/icons/link.svg" width="28" alt=""> | **Links** | Paste or share a `t.me` link to the app |
| <img src="docs/icons/chat.svg" width="28" alt=""> | **Browse** | Saved Messages, channels and groups, with search |
| <img src="docs/icons/queue.svg" width="28" alt=""> | **Queue** | 1 to 6 parallel downloads, pause and resume, background service |
| <img src="docs/icons/shield.svg" width="28" alt=""> | **Private** | Talks only to Telegram |
| <img src="docs/icons/palette.svg" width="28" alt=""> | **Yours** | Color themes, UI scale, bottom bar styles |

## Download

Get the latest APK from [**Releases**](https://github.com/BlazeFTL/Telegram-Downloader/releases/latest).

| APK | For |
|---|---|
| `arm64-v8a` | Most phones |
| `armeabi-v7a` | Older 32-bit phones |
| `x86_64` / `x86` | Emulators, Chromebooks |
| `universal` | Any device, larger file |

Then sign in with your phone number, code and 2-step password (if set). If the app asks for API keys, get them at [my.telegram.org](https://my.telegram.org).

## Build it yourself

Fork the repo, then open **Actions → Build APK → Run workflow**.

| Option | What it does |
|---|---|
| **Release** | Builds every arch + universal and publishes a GitHub release with a changelog |
| **Bump version** | `1.0.0 → 1.0.1 … 1.0.9 → 1.1.0`, saved in `version.properties` |
| **Reduce APK size** | R8, resource shrinking, English-only resources, compressed native libs |
| **ABI** | Arch for non-release builds |
| **TDLib version** | Default `1.8.15`; or `master`, a tag or a commit |

APKs appear under the run’s **Artifacts** as plain `.apk` files. TDLib is compiled from official [`tdlib/td`](https://github.com/tdlib/td) source. The first build of each arch is slow; later builds use the cache.

<details>
<summary><b>Optional: built-in API keys</b></summary>

Add `TG_API_ID` and `TG_API_HASH` under **Settings → Secrets and variables → Actions**. Without them, the app asks for keys at sign-in.

</details>

<details>
<summary><b>Signing</b></summary>

Every build is signed with `app/ci.keystore`, so updates install over older builds with no setup. The key is public, so only install APKs from this repository.

</details>


> TG Downloader is an independent third-party application and is not affiliated with or endorsed by Telegram.
