# TG Fetch

Private Telegram downloader for Android. Paste a `t.me` link, or browse Saved Messages / channels / groups,
and download large files through TDLib (the same engine TeleTorrent uses).

* Light UI, no ads, no analytics, no servers of ours.
* TDLib is **built from the official `tdlib/td` source** in CI. No third-party binaries.
* Queue, pause/resume, stall watchdog, reconnect re-send, foreground service, instant save with all-files access.

## Setup (GitHub)

1. Get `api_id` / `api_hash` at <https://my.telegram.org> -> API development tools.
2. Repo -> Settings -> Secrets and variables -> Actions:
   * `TG_API_ID`, `TG_API_HASH` (optional: without them the app asks on first launch)
   * `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD` (optional, keeps the same signing key on every build)
3. Push to `main` (or run the workflow). First run compiles TDLib (~40-60 min), then it is cached.
4. APKs: Actions -> run -> Artifacts. Tag `v*` also creates a GitHub release.

Pin TDLib: set `TD_REF` in `.github/workflows/build.yml` to a commit SHA or tag.

## Speed notes

Free accounts are throttled server-side by Telegram (`FLOOD_PREMIUM_WAIT`). Extra connections cannot bypass it;
TDLib already pipelines file parts. Raise "Parallel downloads" in Settings to run several files at once.
