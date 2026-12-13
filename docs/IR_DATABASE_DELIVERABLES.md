# Universal Remote — IR Database Import, Coverage & Management Deliverables

## 1. Existing Project Audit
- **Modules:** `:app`, `:core:model`, `:core:security`, `:core:database`, `:core:command`, `:core:protocol:wifi`, `:core:protocol:ir`, `:core:protocol:bluetooth`.
- **Previous Gap:** IR profiles were seeded statically in `DatabaseSeeder` with no import pipeline, no Pronto Hex / CSV / JSON / raw-timing converters, no licence/source attribution tables, no rollback, and Room `version = 1` used `.fallbackToDestructiveMigration()`.

## 2. IR Source Repository Analysis & Licence Report
| Repository | Format | Licence | Redistribution / Rules |
|---|---|---|---|
| `probonopd/irdb` | CSV (`functionname,protocol,device,subdevice,function`) | Permissive (Simon Peter & contributors) | Bundling & commercial use allowed with attribution (`irdb by Simon Peter and contributors`) |
| `MaxPi-Dude/irdb-infrared-remote-control-codes` | JSON / Pronto Hex / Text | Community fork of `irdb` | Attribution preserved |
| `openinfrared/database` | JSON (Pronto Hex) | GPL-2.0 (Copyleft) | Excluded from automated exports (`exportPermittedProfilesJson`) unless user/app complies with GPL-2.0 |
| `crankyoldgit/IRremoteESP8266` | C++ protocol specs / AC state | LGPL-2.1 | Protocol timing reference; stateful AC encoders require full-state protocol support |

## 3. Database Schema & Migration (`UniversalRemoteDatabase` v2)
- Added `MIGRATION_1_2` in `DatabaseModule.kt` (preserving existing user devices/rooms).
- Extended `RemoteProfileEntity` (`remoteModelNumber`, `sourceId`, `licence`, `databaseVersion`, `verificationStatus`, `importJobId`, `importedAt`) and `IRCodeEntity` (`originalButtonName`, `deviceCode`, `subdeviceCode`, `functionCode`, `prontoHex`, `importJobId`, `verificationStatus`).
- Added `IRSourceEntity`, `IRImportJobEntity`, and `IRTestResultEntity`.

## 4. Universal IR Importer & Format Converters (`UniversalIrImporter.kt`)
- **Formats:** `CSV`, `JSON`, `PRONTO_HEX`, `RAW_TIMINGS`.
- **Canonical Command Mapping:** `CommandNameMapper` maps source button names to `RemoteCommandType` (`POWER`, `POWER_ON`, `POWER_OFF`, `VOLUME_UP`, `VOLUME_DOWN`, `MUTE`, `CHANNEL_UP`, `CHANNEL_DOWN`, `HOME`, `MENU`, `BACK`, `OK`, `UP`, `DOWN`, `LEFT`, `RIGHT`, `INPUT_SOURCE`, `GUIDE`, `INFO`, `PLAY`, `PAUSE`, `STOP`, `REWIND`, `FAST_FORWARD`, `NUMBER_0`–`NUMBER_9`, `EXIT`, `SETTINGS`) while preserving `originalButtonName`.
- **Validation & Deduplication:** Rejects invalid carrier frequencies (`<15 kHz` or `>65 kHz`), malformed Pronto Hex (`!= 0000`), invalid raw timings, unmapped buttons, and unsupported protocols; separates duplicates cleanly in `ImportPreview`.
- **Rollback & Export:** `rollbackImport(jobId)` deletes codes/profiles for a job and updates status to `ROLLED_BACK`; `exportPermittedProfilesJson` excludes GPL-2.0 copyleft profiles.

## 5. Device Search, Verification & Admin Import UI
- **Manual / IR Search & Verification (`DiscoveryScreen.kt`):** Search across brand, model, and remote model number; test `POWER` IR pulses; mark `HARDWARE_VERIFIED` only upon explicit user confirmation (`IRTestResultEntity`).
- **Admin Screen (`IrDatabaseAdminScreen.kt`):** Accessible via **Settings → Administrator → IR Database Import & Management (Admin)**; supports source/licence review, dataset preview, commit, import history, rollback, permitted export, and offline integrity check.

## 6. Remaining Unsupported Protocols & Limitations
- Stateful Air Conditioner protocols (e.g., Daikin, Gree, Mitsubishi multi-byte state frames) and non-NEC/Samsung32/Sony12 protocols (`RC5`, `RC6`, `Kaseikyo`) are rejected during CSV protocol encoding unless provided as validated `PRONTO_HEX` or `RAW_TIMINGS`.
- Physical hardware verification requires testing against each target TV/DTH/appliance model; syntactically valid imports remain `VALIDATED` / `REQUIRES_TESTING` until hardware-confirmed.
