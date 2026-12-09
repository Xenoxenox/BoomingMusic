---
status: accepted
---

# Store Audio Energy Profiles Outside `BoomingDatabase`

We store cached audio Energy Profiles and Highlight Segments as compact binary files with a lightweight index under `context.noBackupFilesDir/audio_profiles/` (50 MB LRU cap, invalidated by file fingerprint and algorithm version) instead of adding a Room entity to `BoomingDatabase`.

## Considered Options

- **Add a Room entity to `music_database.db`**: Rejected because `app/src/main/res/xml/backup_descriptor.xml` includes `music_database.db` in Android Auto Backup (25 MB cloud quota). Caching 1-second resolution profiles (~40–70 KB each) for hundreds of 4–5 hour recordings would risk exceeding the quota and force unnecessary schema/backup coupling.
- **Store in `cacheDir`**: Rejected because Android aggressively evicts `cacheDir` under storage pressure, causing repeated multi-second re-decoding of 2–4 GB FLAC files.

## Consequences

- Zero impact on `BoomingDatabase` schema version, Room migrations, `.bmgbak` backups, or Android Auto Backup quota.
- Cache lifecycle (LRU eviction, fingerprint validation, user-triggered clear) is managed explicitly by the audio profile repository.
