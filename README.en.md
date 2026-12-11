<div align="center">

# SwiftPlayer for Android

**Seek without the spinner.**

A native Android player for self-hosted home theater — local files and Emby, with a liquid-glass UI, one-thumb gestures, cast browsing and online subtitle search.

*[中文说明](README.md) · English*

![License](https://img.shields.io/badge/License-GPL--3.0-blue)
![Platform](https://img.shields.io/badge/Platform-Android%207.0%2B-green)
![Kotlin](https://img.shields.io/badge/Kotlin-1.9+-purple)
![Player](https://img.shields.io/badge/Engine-Media3%20%2F%20ExoPlayer-orange)
![Emby](https://img.shields.io/badge/Emby-%E5%8E%9F%E7%94%9F%20API%20%E5%AE%A2%E6%88%B7%E7%AB%AF-teal)
[![Download](https://img.shields.io/github/v/release/cptbt22/SwiftPlayer-Android?label=Download&color=success)](https://github.com/cptbt22/SwiftPlayer-Android/releases/latest)

![SwiftPlayer demo: drag to seek, commit on release, long-press for speed](docs/demo.gif)

</div>

---

## Why this exists

Self-hosted media players all share one annoyance: you drag the seek bar and the picture freezes while a spinner catches up. A two-hour film, you want to skip the intro — three drags later, you have given up.

The usual options each miss something:

| Option | The gap |
|---|---|
| NAS built-in players | Long buffering when seeking over the internet |
| Third-party Emby / Jellyfin clients | Mostly WebView shells; gestures and seeking feel sluggish |
| MX Player / VLC | Local files only — no Emby library |
| Emby official client | Tap-based gestures, no progressive seek or commit-on-release |

SwiftPlayer is written in native Kotlin on top of Media3. Two mechanisms remove the wait:

| Mechanism | What it does | What it saves |
|---|---|---|
| **LAN preference for Emby** | Stores a WAN and a LAN address, probes every 60s (1.5s timeout). At home it talks to your NAS directly | No round-trip through your WAN link |
| **Preview seek** | Dragging only updates the HUD preview (target time, delta, thumbnail). One `seekTo` is committed when you release; `ACTION_CANCEL` commits nothing | No seek storm while dragging |

Buffer policy: 15s to start, 60s ceiling, 45s back-buffer. Network streams use `SeekParameters.CLOSEST_SYNC`, local files keep `EXACT`.

> Since v2.6.0 the **LAN / SMB tab has been removed**. Client-side SMB authentication and protocol negotiation kept reporting "wrong username or password" on some NAS builds; the troubleshooting cost outweighed the benefit. The app is now local + Emby only. Emby itself still supports a configurable LAN address for direct connection.

## Features

### One-thumb playback

Every control is reachable with a single thumb — lying down, on a train, eating noodles:

- **Progressive horizontal seek** with a power-curve acceleration (`|x|^1.7`): small drags fine-tune by seconds, large drags jump 20+ minutes. HUD previews the target time, the delta and a thumbnail; nothing is committed until you release
- **Portrait playback**: portrait videos go full-screen vertically, landscape stay landscape. A toolbar button cycles auto / landscape / portrait, and the choice is remembered
- **Long-press speed**: 2x on press, drag right for 3x / 4x, left back to 2x, restore on release
- **Double-tap**: left / right ±10s, centre play-pause
- **Vertical drag**: brightness on the left half, volume on the right

### Two sources, one entry point

| Source | What you get |
|---|---|
| **Local** | System media library plus "all files access" browsing, including dot-folders; **video frame thumbnails**, duration, resolution |
| **Emby** | Native API client, not a WebView — see below |

### Liquid-glass UI (v2.6.0)

Home, cards, tabs, buttons and icons were rebuilt in **Liquid Glass** style:

- **Aurora background** — violet / cyan / pink / blue diffusion blooms showing through the glass
- **Glass material** — gradient stroke (bright at top, dim at bottom, simulating a top-left light) over a translucent fill, giving the panels thickness
- **Selected pill** — violet→pink gradient with a specular highlight and outer glow
- **Gradient icons** — tabs and list icons are vector gradients instead of flat colours
- **Launcher icon** — glass disc with a gradient play triangle

### Emby, integrated properly

Not "it can open an Emby link" — the library actually works on the phone:

- **Cast browsing** aggregated by filmography, with avatar grid and in-page search
- **Cast on the detail page** (v2.6.0) — actors appear right on the film detail (avatar, name, role); tap one to see all of their films and play any of them
- **Genre filter** with per-genre counts, filtered locally
- **Favourites**, **server-wide search**, **similar titles**
- **Two-way progress sync** via the official Playback Check-ins API — start on the phone, resume on the TV from the same second
- **Continue watching** with progress bars on the posters
- **External subtitles** parsed and side-loaded in one tap
- **Subtitle search** (v2.6.0) — search the Xunlei subtitle library from the player: CID-based exact file match plus fuzzy title search, ranked by match quality and Simplified-Chinese preference. Downloaded subtitles are mounted **without interrupting playback**. For Emby network streams only three byte ranges are fetched via HTTP Range to compute the CID — no need to download the whole film
- **Admin delete** for library entry, media file and metadata
- **LAN preference** so seeking at home bypasses the WAN
- **Built-in DoH resolver**: when system DNS returns nothing, it falls back to DNS-over-HTTPS (AliDNS, bootstrapped by IP literals) — self-hosted domains that only publish AAAA records still resolve
- **Layered diagnostics**: on failure it reports resolved A/AAAA records, per-address TCP timing and the HTTP status, so you can see which layer broke

### Speech-to-subtitle

No subtitle track? The app sends audio through the system speech recogniser and overlays live subtitles. Eight languages:

> 日本語 · 한국어 · 简体中文 · 繁體中文 · English · Français · Deutsch · Español

Useful for unsubtitled foreign films, series and documentaries. One toggle in the player toolbar.

### Engineering details

- **One network exit for everything** ( learned the hard way, three times ): Emby API / Glide posters / video stream / progress sync / subtitle downloads all share one `DnsProvider` (system DNS first, DoH fallback). Configuring only one spot always leaves a gap — symptoms range from "list works, posters blank" to "posters work, video black"
- **Local thumbnails**: frame extraction on IO thread + in-memory LRU cache + in-flight de-duplication, so scrolling stays smooth
- **Explicit back stack**: detail → cast filmography → playback → back, multi-level navigation is restored from snapshots instead of guessed from an origin enum
- **Forced dark theme** + M3 roles, consistent UI regardless of system light/dark mode
- Core gesture strategy is covered by unit tests

## Who is it for

- ✅ You use Emby and want better one-thumb gestures and a native experience
- ✅ You keep mkv/mp4 files locally and want hidden-folder browsing, thumbnails and external subtitles
- ✅ You watch unsubtitled foreign films and want live speech subtitles or online subtitle search
- ✅ You want a good-looking interface — liquid-glass styling

Not a fit if you need LAN SMB direct access, transcoding profiles, multi-user management, or Jellyfin server support (Emby only for now).

## Requirements

- Android 7.0 (API 24) or newer
- Emby server 4.x (cast and genre browsing need scraped metadata)
- Speech-to-subtitle depends on the system speech recognition service
- Subtitle search requires a network connection

## Download

| Version | Size | Requires | Link |
|---|---|---|---|
| **Latest v2.6.0** | 4.4 MB | Android 7.0+ | **[GitHub Releases](https://github.com/cptbt22/SwiftPlayer-Android/releases/latest)** |

- All builds share the same signing key, so updates install straight over the previous version — no uninstall needed.
- Android will ask you to allow installs from unknown sources the first time.
- Checksums and older builds are on the [Releases](https://github.com/cptbt22/SwiftPlayer-Android/releases) page.

## Build

```bash
git clone https://github.com/cptbt22/SwiftPlayer-Android.git
# open in Android Studio, or:
./gradlew :app:assembleDebug
```

No signing key ships with the repo. For a release build, either put your own `swiftplayer-release.jks` in the project root (already gitignored) and provide `SP_STORE_PASSWORD` / `SP_KEY_ALIAS` / `SP_KEY_PASSWORD`, or configure `sp.store.password` / `sp.key.alias` / `sp.key.password` in `local.properties`. Without a key the release build falls back to debug signing.

## Troubleshooting

**Emby says "cannot connect to server".**

Run *Test connection* — it returns a layered report:

| Result | Meaning | Fix |
|---|---|---|
| `DNS failed` | The host publishes only AAAA records and the current network returns none | v2.5.6+ retries over DoH automatically; if it still fails, the network has no working IPv6 route to the NAS |
| `TCP timeout` | Address resolved but nothing answers | Port not forwarded, or no IPv6 egress |
| `HTTP 401` | Reachable, credentials wrong | Check username / password |

**Seeking still stutters.**

The video comes from a transcoding stream, so seeking asks the server to re-segment. Add the **LAN address** when setting up the server — at home the app switches to it automatically.

**Subtitle search finds nothing.**

- CID matching needs file bytes: local files work directly; Emby streams require the server to support HTTP Range requests
- Title search strips resolution / codec / release-group noise; obscure cuts may have no subtitles
- If both fail, try a different title keyword or fall back to speech-to-subtitle

## Project structure

```
app/src/main/java/com/swiftplayer/
├── player/          # gesture state machine, seek policy (pure, testable), seek HUD, speech subtitles
├── data/emby/       # Emby API / repository (address preference, playback decision, progress sync)
├── data/subtitle/   # Xunlei subtitle library: CID hashing, title search, download
├── data/net/        # DnsProvider: unified system DNS + DoH exit
└── ui/              # two home tabs, Emby view states + explicit back stack, player controls
```

## Tech

[Kotlin](https://kotlinlang.org) · [Media3/ExoPlayer](https://github.com/androidx/media) · [OkHttp](https://github.com/square/okhttp) · [Glide](https://github.com/bumptech/glide) · [Material Components](https://github.com/material-components/material-components-android)

Subtitle search uses Xunlei's public subtitle service, for personal use only.

## Disclaimer

This is an unofficial third-party client for Emby servers, not affiliated with Emby LLC. *Emby* is a trademark of Emby LLC. *Android* is a trademark of Google LLC. For personal and educational use only — respect the laws of your jurisdiction and support legitimate content.

## License

[GPL-3.0](LICENSE) © 2026 SwiftPlayer contributors
