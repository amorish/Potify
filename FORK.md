# Fork notes

**Audioaura** (`jasonbburks/Audioaura`, downstream GPL-3.0 fork) builds on [Potify](https://github.com/amorish/Potify), [Revera](https://github.com/caruno-git/Revera), [Orpheon](https://github.com/kota-zo/Orpheon), and [Myspoti](https://github.com/kota-zo/myspoti), keeping all upstream copyright and GPL-3.0 license notices (`LICENSE`, `AGENTS.md`, `THIRD_PARTY_NOTICES.md`).

Modifications in Audioaura:

- Rebranded front-facing identity to **Audioaura** (keeping `app.potify.dev` / `app.potify.automixlab` for side-by-side install alongside Spotify; downloads saved under `Download/Audioaura` with backwards-compatible reads of `Download/Potify`, `Download/Revera`, `Download/Orpheon`, and `Music/Orpheon`).
- Multi-mode theme engine: **Tidal Dark** default, **Classic Spotify Dark**, restrained **Liquid Glass** (artwork-reactive mesh backdrop, translucent bottom nav pill & mini-player capsule, Glass Tint slider, thermal throttling), and **Custom 1–3 Color Theme Builder** (Hex/RGB, contrast-safe Light & Dark palettes).
- Single-row headers & filters across Home and Your Library (default landing screen), tucked `[sliders]` source filter sheet (Spotify / YouTube / Radio / Offline Only), synced Show/Hide Live Radio tab toggle with shuffle guard, `Grid / List / Compact` cycling, `Recently Updated` independent per-pill sorts, and unified badges.
- Context-generated deterministic radio covers (`RadioCoverMetadataParser`, `RadioCoverGenerator`, Glide fallback, per-station customize sheet, Settings toggles), custom MP3/AAC/HLS (`.m3u8`)/HTTP streams modal, and explicit live stream status/Retry UI.
- Adaptive Now Playing upgrades: `Art | Behind | Video` switcher with Behind-screen video Scrim Dim slider, tap-to-flip hyperlinked credits, compact Source/Quality chip switching Spotify ↔ YouTube, `About This Song`, Wikipedia `About the Artist` client with memory/disk cache, sticky synced lyrics with `Resume sync` pill, independent Audiobook vs. Podcast speeds, and mini-player drag-up Queue gesture.
- Retains upstream Spotify Web Player auth/sync, YouTube Music playback/stations/two-way liked sync, Rust ARM64 CDN transport (`orpheon-audio-transport`), 60/120 fps `am-lyrics` engine, Cast, Extensions, Home Widget, Android Auto, Android TV, and Wear OS support.

Upstream license (GPL-3.0) and credits to Potify, Revera, Orpheon, and Myspoti are preserved unchanged.
