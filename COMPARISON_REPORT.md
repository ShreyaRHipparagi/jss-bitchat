# JSS BitChat — Architecture & Feature Comparison Report

**Compared Repositories:**
- **Our Repo:** `ShreyaRHipparagi/jss-bitchat` (12-module Android Offline BLE Mesh App)
- **Reference Repo:** `https://github.com/29-codeee/JSS-Bitchat` (inspected at `/tmp/JSS-Bitchat-compare`, HEAD `71d1123`)

---

## 1. Executive Verdict

| Dimension | Winner | Summary |
| :--- | :--- | :--- |
| **Software Architecture & Modularity** | **Our Repo (`jss-bitchat`)** | 12 cleanly separated Gradle modules (`:app`, 6 `:core:*`, 5 `:feature:*`) vs. `29-codeee`'s single `:app` module containing a 3,162-line `BitChatRepository.kt` God-class. |
| **Test Suite Isolation** | **Our Repo (`jss-bitchat`)** | **28 suites / 140 unit tests** passing across 6 independent modules vs. **26 test files / 113 `@Test` functions** inside `:app`. |
| **Demo, Inspection & File UX** | **Our Repo (`jss-bitchat`)** | Built-in **4-tab JSS BitChat Hub** (`Features`, `Design`, `Team`, live **Room DB Inspector**), top-bar Profile Editor, Notification Bell + Popup Banner, and in-app **File Preview + Open**. |
| **Security & E2EE** | **`29-codeee/JSS-Bitchat`** | Application-layer **ECDH P-256 + SHA-256 KDF + AES-256-GCM** blind-relay encryption across DMs, private groups, file chunks, and voice frames. |
| **BLE Radio & Transfer Hardening** | **`29-codeee/JSS-Bitchat`** | `BluetoothGatt.refresh()` cache clearing (`status=1` prevention), `requestHighPriority()`, adaptive scan duty cycling, and `FileChunkRequest` missing-chunk recovery. |
| **Bluetooth Voice Calling** | **Complementary** | **Ours** adds **BLE L2CAP CoC sockets** (`BleL2capVoiceSocket`) + `PacketType.CONTROL` ADPCM fallback; **`29-codeee`** adds **raw binary AES-GCM voice frames**, **VAD silence suppression**, and **Walkie-Talkie (Hold-to-Talk)** mode. |

---

## 2. Detailed Architecture Comparison

### Our Repo (`ShreyaRHipparagi/jss-bitchat`)
- **Gradle Modules (12):**
  - `:app` — Navigation shell, Foreground Service, Hub, Profile, Notifications, Call overlay
  - `:core:protocol` *(pure JVM)* — `MeshPacket` binary codec, `AppPayload`, `AdpcmVoiceCodec`
  - `:core:mesh` *(pure JVM)* — Controlled flooding `MeshRouter`, `DuplicateCache`, `ForwardingQueue`, `AckManager`
  - `:core:bluetooth` — BLE scanner/advertiser, GATT client/server, `BleConnectionManager`, `BleL2capVoiceSocket`
  - `:core:database` — Room SQLite v1 (`jss_bitchat.db`, 6 tables) + DataStore `UserProfileStore`
  - `:core:domain` — `CampusMeshRepository`, `MeshSessionController`, `VoiceCallManager`, `BluetoothVoiceSession`
  - `:core:ui` — Shared Material 3 theme and reusable campus components
  - `:feature:chat`, `:feature:announcements`, `:feature:notes`, `:feature:files`, `:feature:mesh`
- **Strength:** Strict compile-time boundaries (`:core:protocol` and `:core:mesh` have zero Android dependencies), easy to maintain, and easy to present in a technical demo.

### Reference Repo (`29-codeee/JSS-Bitchat`)
- **Gradle Modules (1):** `settings.gradle.kts` contains only `include(":app")`.
- **Key Bottleneck:** `bitchat-android/app/src/main/java/com/jss/bitchat/data/repository/BitChatRepository.kt` is **3,162 lines** in a single class handling E2EE crypto, group sync, chunk recovery, calling glue, Room queries, and alerts together.
- **Extra Root Components:** Also bundles the legacy Node.js + Express + PostgreSQL/PGlite companion web server (`server.js`, `app.js`, `database/`, `db/`) in the same repository root.

---

## 3. Extra Features Found in `29-codeee/JSS-Bitchat`

1. **Multi-Hop Blind-Relay End-to-End Encryption (`core/security/MeshE2eeCrypto.kt`, `DataStoreKeyPairStore.kt`)**
   - Persistent per-device **ECDH P-256 (`secp256r1`)** keypairs stored in DataStore.
   - Derives pairwise **AES-256-GCM** session keys with Additional Authenticated Data (`senderPeerHex->recipientPeerHex`).
   - Intermediate relay phones forward `EncryptedEnvelope` / binary voice ciphertexts blindly and cannot read DMs, group messages, files, or audio.

2. **Private E2EE Group Management (`MeshAppPayload.GroupSync`, `BitChatDatabase` v4)**
   - Create private groups with chosen peers, add/remove members, rename groups, leave groups, and sync membership pairwise (`memberListJson` in Room v4).

3. **Selective Missing-Chunk File Recovery (`MeshAppPayload.FileChunkRequest`)**
   - Monitors transfer stalls, paces outbound chunks against `ForwardingQueue` depth, and sends `FileChunkRequest(missingIndices)` to recover dropped chunks (supporting up to 512 KB files and file attachments on Study Notes).

4. **Full Delete Controls (`deleteConversation`, `deleteMessage`, plus bulletin/note/file delete)**
   - Users can delete entire conversations, long-press individual message bubbles to delete, and remove announcements, notes, and shared files (cleaning up saved local files).

5. **Voice Calling Enhancements (`core/voice/VoiceFrameCodec.kt`, `BleVoiceCallManager.kt`, `VoiceCallScreen.kt`)**
   - **22-byte binary E2EE voice frames** (`0x56` `'V'` magic + raw AES-256-GCM) with zero JSON/Base64 overhead.
   - **Voice Activity Detection (VAD)** skips transmitting silent frames.
   - **Walkie-Talkie (Hold-to-Talk)** toggle (`isPttMode`) mid-call + live TX/RX level meters.

6. **BLE Radio & Battery Hardening (`BleGattClient.kt`, `BleConnectionManager.kt`, `BleScanner.kt`)**
   - `refreshDeviceCache()` calls `BluetoothGatt.refresh()` before service discovery to eliminate stale Android GATT handle errors (`status=1`).
   - Retries `discoverServices()`, requests `CONNECTION_PRIORITY_HIGH` during handshakes/calls, prompts to turn Bluetooth ON via `BluetoothAdapter.ACTION_REQUEST_ENABLE`, and uses adaptive scan/advertise duty cycling (`SCAN_MODE_BALANCED` / `LOW_POWER`).

---

## 4. Features Unique to Our Repo (`ShreyaRHipparagi/jss-bitchat`)

1. **4-Tab JSS BitChat Hub (`BrandFeaturesAndDbDialog.kt`)** — One-tap header Hub showing **Features**, **Design**, **Team & Lead** attribution, and a live **Room DB Inspector** (schema version, main/WAL sizes, live table counts, and live row browser across all 6 tables).
2. **BLE L2CAP CoC Voice Socket (`BleL2capVoiceSocket.kt`)** — Streaming Bluetooth LE L2CAP Connection-Oriented Channel (API 29+) with automatic `PacketType.CONTROL` GATT fallback.
3. **In-App File Preview + External Open (`FilesScreen.kt`)** — Built-in preview modal plus `FileProvider` external launch directly from the Files transfer queue.
4. **Top-Bar Profile Editor & Notification Feed (`ProfileEditorDialog.kt`, `NotificationsDialog.kt`, `IncomingPopupBanner.kt`)** — Live profile avatar editor synced over BLE + unread Bell sheet and top popup alerts.

---

## 5. Recommended Next Upgrades for Our Repo

If you want to combine **our clean 12-module architecture** with the strongest engineering upgrades from `29-codeee/JSS-Bitchat`:

1. **Port `refreshDeviceCache()` + `requestHighPriority()`** into `:core:bluetooth` (`BleGattClient.kt` / `BleConnectionManager.kt`) to make real-device BLE reconnects rock solid.
2. **Port binary voice framing + VAD + Walkie-Talkie mode** into `:core:protocol` and `:core:domain` (`BluetoothVoiceSession.kt`).
3. **Add message/chat/note/announcement deletion** in `:core:database` and `:core:domain`.
4. **Add a clean `:core:security` module** (ECDH P-256 + AES-256-GCM) while keeping `CampusMeshRepository` modular instead of monolithic.
