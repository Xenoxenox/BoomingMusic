<div align="center">

<img src="metadata/en-US/images/icon.png" width="160" height="160" alt="Booming Music icon">

# Booming Music

### Modern design. Pure sound. Fully yours.

[![Latest Release](https://img.shields.io/github/v/release/mardous/BoomingMusic?style=for-the-badge&label=Release&logo=github)](https://github.com/mardous/BoomingMusic/releases/latest)
[![F-Droid version](https://img.shields.io/f-droid/v/com.mardous.booming?style=for-the-badge&label=F-Droid&logo=fdroid)](https://f-droid.org/packages/com.mardous.booming/)
[![Downloads](https://img.shields.io/github/downloads/mardous/BoomingMusic/total?style=for-the-badge&logo=github&label=Downloads)](https://github.com/mardous/BoomingMusic/releases)
[![License: GPL v3](https://img.shields.io/github/license/mardous/BoomingMusic?style=for-the-badge&color=orange&label=License&logo=gnu)](LICENSE.txt)
[![Contributor Covenant](https://img.shields.io/badge/Contributor_Covenant-2.1-4baaaa.svg?style=for-the-badge&logo=contributorcovenant)](CODE_OF_CONDUCT.md)
[![Telegram Channel](https://img.shields.io/badge/Telegram-Join_Chat-blue?style=for-the-badge&logo=telegram)](https://t.me/mardousdev)

<a href="https://play.google.com/store/apps/details?id=com.mardous.booming"><img src="assets/badge-playstore.png" height="60" alt="Play Store"></a>
<a href="https://f-droid.org/packages/com.mardous.booming/"><img src="assets/badge-fdroid.png" height="60" alt="F-Droid"></a>
<a href="https://apt.izzysoft.de/packages/com.mardous.booming/"><img src="assets/badge-izzyondroid.png" height="60" alt="IzzyOnDroid"></a>
<a href="https://github.com/mardous/BoomingMusic/releases"><img src="assets/badge-github.png" height="60" alt="GitHub Release"></a>
<a href="https://www.openapk.net/boomingmusic/com.mardous.booming/"><img src="assets/badge-openapk.png" height="60" alt="OpenAPK"></a>
<a href="https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/mardous/BoomingMusic/"><img src="assets/badge-obtainium.png" height="60" alt="Obtainium"></a>

</div>

## 🗂️ Table of Contents

- [🌊 v1.4.3 Release Highlights](#-v143-release-highlights)
- [✨ Key Features](#-key-features)
- [📸 Screenshots](#-screenshots)
- [🧩 Roadmap](#-roadmap)
- [🤝 Contributing](#-contributing)
- [💖 Support Development](#-support-development)
- [🔗 Useful Links](#-useful-links)
- [🙌 Credits](#-credits)
- [⚖️ License](#-license)

## 🌊 v1.4.3 Release Highlights

Booming Music **v1.4.3** brings **Long-Form Audio Energy Profile Visualization** and **Upward-Drag Precision Scrubbing** for 4–5+ hour recordings (ASMR streams, podcasts, audiobooks):

- **Single-Row Energy Profile Seekbar** (`Standard` / `Squiggly` / `Waveform`) – Symmetric rounded-bar energy waveform integrated into `MusicSlider` across all 7 Now Playing styles with automatic theme contrast adaptation; short music tracks stay clean and MiniPlayer keeps a linear progress bar.
- **Automatic Highlight Segment Detection** – For **Long-Form Audio** (default threshold `≥ 15 min`, configurable), scores sustained **ASMR Binaural** triggers (`|L - R|` channel asymmetry + high-frequency texture + RMS loudness, with `< 30 s` transient spike suppression and `≤ 25 s` gap merging) or **General Loudness**, highlighted directly on the waveform and scrub tooltip (`H:MM:SS · 高能 #N`) with boundary haptic ticks.
- **Two-Stage Non-Blocking Analysis & LRU Cache** – Instant playback with background Stage 1 coarse sampling and Stage 2 dense refinement (with streaming fallback for unseekable formats), cached up to 50 MB by file fingerprint in `noBackupFilesDir/audio_profiles/`.
- **Gesture-Only Two-Tier Zoom Strip (`10m ↔ 2m`)** – Zero extra buttons on the player UI. Drag upward (`≥ 36 dp`) while scrubbing **Long-Form Audio** to reveal a read-only `10m` local waveform window; drag higher (`≥ 96 dp`) to switch smoothly into second-level `2m` precision (`< 76 dp` hysteresis return), then release to commit and auto-dismiss.

> **v1.4.3 更新亮点（长音频声能轮廓与手势微调）**  
> 专为 4–5 小时以上长音频设计的单行对称声能进度条，全面适配全部 7 套播放皮肤与动态取色；自动识别 ASMR 双声道 / 通用响度高能区段并在拖动时提供边界震动与 `H:MM:SS · 高能 #N` 极简提示；**按住长音频波形上滑（`≥ 36dp`）**即可展开只读 `10m` 局部放大视图，继续上滑（`≥ 96dp`）无跳变切入 `2m` 秒级精调，松手即精准定位并自动收起。

<div align="center">
<table>
<tr>
<td align="center" width="33%"><img src="assets/screenshots/Waveform_Highlights.jpg" alt="Waveform Highlights & Tooltip" width="220"/><br/><sub><b>Single-Row Energy Profile</b><br/>Highlight segments &amp; minimal scrub tooltip</sub></td>
<td align="center" width="33%"><img src="assets/screenshots/Waveform_Zoom_10m.jpg" alt="Upward-Drag 10m Zoom Strip" width="220"/><br/><sub><b>Upward-Drag 10m Zoom Strip</b><br/>Drag up (&ge; 36 dp) for local highlight overview</sub></td>
<td align="center" width="33%"><img src="assets/screenshots/Waveform_Zoom_2m.jpg" alt="Higher-Drag 2m Precision Tier" width="220"/><br/><sub><b>Two-Tier 2m Precision Scrub</b><br/>Drag higher (&ge; 96 dp) &amp; release to auto-dismiss</sub></td>
</tr>
</table>
</div>

## ✨ Key Features

- 🌊 **Energy Profile & Long-Form Highlights** – Symmetric waveform seekbar, binaural ASMR highlight detection, and upward-drag `10m`/`2m` fine scrubbing for multi-hour recordings.

- 🎼 **Automatic Lyrics Download & Editing** – Automatically fetch, sync, and edit lyrics with ease.
- 💬 **Word-by-Word Synced Lyrics** – Enjoy immersive real-time lyric playback with word-level timing.
- 🌍 **Translated Lyrics Support** – Display dual-language lyrics via TTML or LRC with translations.
- 🔊 **Built-in Equalizer** – Powerful EQ with up to 15 fully configurable bands and customizable profiles.
- 🎧 **AutoEq Support** – Import professionally tuned headphone correction profiles for the most accurate sound possible.
- 🔄 **Gapless Playback** – Smooth transitions between songs with zero interruption.
- 🧠 **Smart Playlists** – Auto-generated lists like *Recently Played*, *Most Played*, and *History*.
- 📈 **Native Scrobbling** – Seamlessly sync your listening history with **Last.fm** and **ListenBrainz**.
- 🎧 **Bluetooth & Headset Controls** – Manage playback easily via connected devices.
- 🚗 **Android Auto Integration** – Full hands-free experience on the road.
- 🎨 **Material You Design** – Dynamic theming for a modern and personal interface.
- 📂 **Folder Browsing** – Play songs directly from any folder.
- ⏰ **Sleep Timer** – Automatically stop playback after a set time.
- 🧩 **Widgets** – Lock screen and home screen controls for quick access.
- 🔖 **Tag Editor** – Edit song metadata such as title, artist, and album info.
- 🔉 **ReplayGain Support** – Maintain consistent volume across all tracks.
- 🖼️ **Automatic Artist Images** – Download artist artwork for a polished library look.
- 🚫 **Library Filtering** – Easily exclude or include folders with blacklist/whitelist options.

## 📸 Screenshots

<div align="center">
<table>
<tr>
<td align="center" width="25%"><img src="assets/screenshots/Home.jpg" alt="Home" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Player_Expressive.jpg" alt="Expressive Player" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Player_Gradient.jpg" alt="Gradient Player" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Favorites.jpg" alt="Favorites" width="180"/></td>
</tr>
<tr>
<td align="center" width="25%"><img src="assets/screenshots/Lyrics_Full.jpg" alt="Immersive Lyrics" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Lyrics_Player.jpg" alt="Player Lyrics" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Lyrics_Editor.jpg" alt="Lyrics Editor" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Tag_Editor.jpg" alt="Tag Editor" width="180"/></td>
</tr>
<tr>
<td align="center" width="25%"><img src="assets/screenshots/EQ.jpg" alt="EQ" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/AutoEq.jpg" alt="AutoEq" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Sound_Settings.jpg" alt="Sound Settings" width="180"/></td>
<td align="center" width="25%"><img src="assets/screenshots/Info.jpg" alt="Info Sheet" width="180"/></td>
</tr>
</table>
</div>

## 🧩 Roadmap

- [ ] 📦 Independent library scanner (no MediaStore dependency)
- [ ] 🎨 Multi-artist support (split & index properly)
- [ ] 🎵 Improved genre handling
- [ ] 🔁 Last.fm integration (import/export playback data)
- [ ] 💿 Enhanced artist pages (separate albums and singles visually)
- [ ] 🌐 Jellyfin & Navidrome integration

## 🤝 Contributing

Booming Music is open-source — contributions are **always welcome!**
Check the [Contributing Guide](CONTRIBUTING.md) for details.

If you enjoy the app or want to support its development, give the repo a ⭐ — it really helps!
You can also:
- Open issues
- Submit pull requests
- Suggest new ideas

**Translations:** Managed on [Hosted Weblate](https://hosted.weblate.org/projects/booming-music/).

[![Translation Status](https://hosted.weblate.org/widget/booming-music/horizontal-auto.svg)](https://hosted.weblate.org/projects/booming-music/)

## 💖 Support Development

Booming Music is an open-source project developed and maintained with passion in my spare time.
If you enjoy the app and the free features it offers, please consider supporting me to help cover
development costs and dedicate more time to new features.

Your support is greatly appreciated and keeps me motivated to continue improving Booming Music!

<div align="center">

<a href="https://ko-fi.com/christiaam" target="_blank">
<img src="https://storage.ko-fi.com/cdn/brandasset/v2/support_me_on_kofi_red.png" alt="Support me on Ko-fi" style="border: 0px; height: 40px;" />
</a>

</div>

## 🔗 Useful Links

- 🔐 **[Requested Permissions](https://github.com/mardous/BoomingMusic/wiki/Advanced-Info#-permissions)**  
  What the app needs and why

- 🚘 **[Android Auto Setup](https://github.com/mardous/BoomingMusic/wiki/Advanced-Info#-android-auto-setup)**  
  How to enable and troubleshoot

- 🎧 **[Supported Formats](https://github.com/mardous/BoomingMusic/wiki/Advanced-Info#-supported-formats)**  
  Compatible audio formats

- 💬 **[Community](https://github.com/mardous/BoomingMusic/wiki/Community)**  
  Users and contributors

- 🌐 **[Translations](https://hosted.weblate.org/projects/booming-music/)**  
  Help us translate Booming Music into your language

- ❓ **[FAQ](https://github.com/mardous/BoomingMusic/wiki/FAQ)**  
  Common questions

## 🙌 Credits

Build upon the work of: [Retro Music Player](https://github.com/RetroMusicPlayer/RetroMusicPlayer). Also thanks to:

- [Gramophone](https://github.com/FoedusProgramme/Gramophone)
- [AutoEq](https://github.com/jaakkopasanen/AutoEq)
- [AMLV](https://github.com/dokar3/amlv)
- [LRCLib](https://lrclib.net/)
- [Better Lyrics](https://better-lyrics.boidu.dev/)
- [Lyrically API](https://lyrics.paxsenix.org/) (by [Alex](https://github.com/Paxsenix0))

## ⚖️ License

```
GNU General Public License - Version 3

Copyright (C) 2025 Christians Martínez Alvarado

This program is free software: you can redistribute it and/or modify
it under the terms of the GNU General Public License as published by
the Free Software Foundation, either version 3 of the License, or
(at your option) any later version.

This program is distributed in the hope that it will be useful,
but WITHOUT ANY WARRANTY; without even the implied warranty of
MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
GNU General Public License for more details.

You should have received a copy of the GNU General Public License
along with this program.  If not, see <http://www.gnu.org/licenses/>.
```

---

<p align="center"><a href="#readme">⬆️ Back to top</a></p>
