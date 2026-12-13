# JSS BitChat — Simple Feature Code Flow & Team PPT Guide

> **Who this file is for:** The **JSSATE Bengaluru ISE** project team preparing slides (**PPT**) and viva/demo explanations.  
> **For deep technical line-by-line code links:** see [docs/IMPLEMENTATION_DESIGN.md](docs/IMPLEMENTATION_DESIGN.md) and [ARCHITECTURE.md](ARCHITECTURE.md).

---

## 1. One-Line Summary (For Slide 1 & Opening Pitch)

**JSS BitChat** is an **offline campus communication Android app** that lets students **Chat, Broadcast Announcements, Share Notes, Send Files, and Make Voice Calls** using **only Bluetooth** — with **zero Wi-Fi, zero mobile data, and zero central server**.

---

## 2. How the Code Works in 4 Simple Layers

Every feature in the app follows the exact same 4-step path:

```text
1. Screen (UI)      -> User taps a button (Send, Call, Broadcast, Share File)
2. ViewModel        -> Checks input and passes the action to the Repository
3. Repository       -> Saves locally to Room DB (jss_bitchat.db) first, then hands to BLE Mesh
4. Bluetooth Engine -> Sends packets over BLE GATT / L2CAP to nearby phones (up to 5 hops)
```

- **Why save in Room DB first?** Even if Bluetooth is temporarily off, your message, note, or announcement is never lost.
- **Why 12 modules?** Splitting UI (`:feature:*`), business logic (`:core:domain`), database (`:core:database`), Bluetooth (`:core:bluetooth`), mesh routing (`:core:mesh`), and packet encoding (`:core:protocol`) keeps every team feature clean and easy to maintain.

---

## 3. Simple Code Flow for All 7 Features

### Feature 1: Start Mesh & Discover Nearby Phones (`Mesh` Tab)
- **What user does:** Taps **Start Mesh** on the Mesh tab.
- **Simple code flow:**
  1. `MeshScreen` checks Bluetooth & Runtime Permissions, then calls `MeshViewModel.startMesh()`.
  2. `MeshForegroundService` starts a persistent notification so Bluetooth keeps running even if the screen turns off.
  3. `MeshSessionController` starts `BleMeshEngine`:
     - **Advertises** this phone so nearby phones can see it (`BleAdvertiser`).
     - **Scans** for nearby JSS BitChat phones (`BleScanner`).
     - Opens a **GATT Server** & **GATT Client** (`BleConnectionManager`) so any two phones can talk both ways.
  4. Once connected, both phones exchange `AppPayload.PeerPresence` (name, department, role) and show green **Live** peer cards.

### Feature 2: 1-on-1 & Group Chats (`Chats` Tab)
- **What user does:** Opens a friend or group channel, types a message, and taps **Send**.
- **Simple code flow:**
  1. `ChatScreen` -> `ChatViewModel.sendMessage()` -> `CampusMeshRepository.sendMessage()`.
  2. Repository saves the message in Room (`messages` table) with status `QUEUED`.
  3. Packet is encoded (`DirectText` or `GroupText`) with a 76-byte `MeshPacket` header (`TTL = 5` hops).
  4. `MeshRouter` sends it over BLE. Middle phones forward it once (skipping duplicates via `DuplicateCache`).
  5. When the receiver gets a 1-on-1 message, their phone automatically sends an `ACK` back, updating your UI from **Queued** -> **Delivered ✓✓**.

### Feature 3: Campus Broadcasts / Announcements (`Broadcasts` Tab)
- **What user does:** Taps the **Broadcast** button, picks a tag (`Department`, `Academic`, `Emergency`, etc.), and posts.
- **Simple code flow:**
  1. `AnnouncementsScreen` -> `AnnouncementsViewModel.publish()` -> `CampusMeshRepository.publishAnnouncement()`.
  2. Saved immediately to `announcements` table in Room DB.
  3. Sent via `MeshRouter.sendBroadcast()` (`PeerId.BROADCAST`).
  4. Every nearby phone receives it, saves it offline, triggers a top popup + Bell notification, and relays it up to **5 hops** so everyone in range sees it.

### Feature 4: Shared Study Notes (`Notes` Tab)
- **What user does:** Creates a study note (`Title`, `Category`, `Content`) or opens/copies an existing note.
- **Simple code flow:**
  1. `NotesScreen` -> `NotesViewModel` -> `CampusMeshRepository.publishSharedNote()`.
  2. Saved in `shared_notes` table in Room DB for offline reading and one-tap **Copy**.
  3. Broadcast across nearby BLE phones using `AppPayload.SharedNoteBroadcast`.

### Feature 5: Peer-to-Peer File Sharing (`Files` Tab)
- **What user does:** Selects an online peer, picks a file (up to `64 KB`), and sends it; receiver taps **Preview** or **Open**.
- **Simple code flow:**
  1. `FilesScreen` -> `FilesViewModel` -> `CampusMeshRepository.sendFile()`.
  2. Sends `FileOffer` (filename, size, total chunks) first.
  3. Splits file into `1.5 KB` chunks (`FileChunk`), sending each chunk one-by-one and waiting for BLE `ACK` so the Bluetooth queue never chokes.
  4. Receiver saves chunks in memory (`incomingChunks`), reassembles the file in app storage, marks `COMPLETED` in `file_transfers` table, and lets user **Preview** inside the app or **Open** with Android `FileProvider`.

### Feature 6: Offline Bluetooth Voice Calling (`Mesh` / `Chats` Tab)
- **What user does:** Taps the **Call** icon next to an online peer; receiver sees a full-screen incoming call page and taps **Answer**.
- **Simple code flow:**
  1. **Ring Signal:** `VoiceCallManager.startCall()` opens an L2CAP audio server (`BleL2capVoiceSocket`) and sends `AppPayload.CallSignal(INVITE)` over BLE mesh.
  2. **Incoming Ring:** Receiver's `VoiceCallManager` wakes the call UI (`MainActivity`), plays the phone's ringtone, and shows a high-priority call notification.
  3. **Live Voice Audio (`BluetoothVoiceSession`):**
     - Captures mic audio at `8 kHz` (`AudioRecord` with hardware Echo Canceler + Noise Suppressor).
     - Compresses audio **4:1** using `AdpcmVoiceCodec` (IMA-ADPCM).
     - Streams audio over a fast **BLE L2CAP socket** (`BleL2capVoiceSocket`), or automatically falls back to unACKed `PacketType.CONTROL` BLE frames (`MeshSessionController.sendControl`) so voice never stalls on retry loops.
     - Receiver decodes ADPCM back to PCM and plays via `AudioTrack` with **Mute**, **Speaker/Earpiece**, and **Hang Up** controls.

### Feature 7: Hub, Profile, Notifications & Live Room DB (`Top Bar`)
- **JSS BitChat Icon (Top Left):** Opens `BrandFeaturesAndDbDialog` with 4 demo tabs: **Features**, **Design**, **Team**, and **Room DB** (shows live table row counts and rows stored inside `jss_bitchat.db`).
- **Bell Icon:** Shows unread alerts (`NotificationsDialog`) + animated top popup (`IncomingPopupBanner`) + Android tray alerts (`MeshAlertNotifier`).
- **Avatar Icon:** Opens `ProfileEditorDialog` to update your name/department/role and broadcast it live to connected peers.

---

## 4. Slide-by-Slide Team PPT Outline (10 Slides)

| Slide # | Slide Title | Key Bullet Points on Slide | What to Say (Speaker Note) |
| :---: | :--- | :--- | :--- |
| **1** | **Title Slide** | **JSS BitChat: Offline Campus Mesh Communication Over BLE**<br>Dept. of ISE, JSSATE Bengaluru · Team Members & Guide | "Our project solves campus communication when Wi-Fi and mobile signal fail — using only Bluetooth Low Energy." |
| **2** | **Problem Statement** | Basement labs, crowded college fests, exam halls, rural areas, and emergencies suffer from zero cellular bars and overloaded Wi-Fi. | "Students still need to message classmates, receive urgent announcements, share notes, or call nearby peers without internet." |
| **3** | **Our Solution** | 100% Offline Android App · Zero Internet · Zero Server<br>Supports: **1-on-1 & Group Chats, Broadcasts, Notes, Files, and Voice Calls** over BLE Mesh. | "Every phone acts as both sender/receiver and relay, passing messages up to 5 hops away." |
| **4** | **System Architecture** | Show the 4-layer stack (`:feature:*` -> `:core:domain` -> `:core:database` + `:core:ui` -> `:core:bluetooth` + `:core:mesh` + `:core:protocol`). | "We built a clean 12-module Android architecture so UI, database, mesh routing, and Bluetooth hardware are cleanly separated." |
| **5** | **How Multi-Hop BLE Works** | 76-byte `MeshPacket` header · `TTL = 5` hops · `DuplicateCache` (no loops) · `AckManager` (`Delivered ✓✓`). | "A packet jumps phone-to-phone up to 5 hops; each phone remembers seen packet IDs so packets never loop forever." |
| **6** | **Messaging, Broadcasts & Notes** | Offline-first Room SQLite storage (`jss_bitchat.db`) · Live popup alerts · Category-tagged Broadcasts & Notes. | "Everything saves to Room SQLite first, then floods over BLE — so nothing is lost if a peer walks out of range." |
| **7** | **Chunked File Sharing** | Splits files (up to `64 KB`) into `1.5 KB` chunks · Sequentially ACKed · Built-in Preview & `FileProvider` Open. | "Because Android BLE caps single packets at 512 bytes, we split files into 1.5 KB chunks and reassemble them safely on the receiver." |
| **8** | **Offline Bluetooth Voice Calls** | BLE `INVITE/ACCEPT/HANGUP` signaling · 4:1 IMA-ADPCM speech codec (`AdpcmVoiceCodec`) · L2CAP CoC + `CONTROL` fallback · Speaker/Mute/Echo Cancel. | "Unlike typical Bluetooth chat apps, we also added live voice calling over Bluetooth using 4:1 ADPCM compression and hardware echo cancellation." |
| **9** | **Team Contributions & Demo Setup** | Show **Shreya R Hipparagi** (Project Lead & Android Architecture/Integration/Voice/DB/UI) alongside initial team modules (Sanjay, Shreya T, Lohit). | "Even inside the app's Hub → Team tab, we clearly document who built each part and how it integrates into the final Android app." |
| **10** | **Live Demo & Future Scope** | Live 2-phone demo flow (Mesh -> Chat -> Broadcast -> Voice Call -> Room DB Inspector).<br>Future: End-to-End Encryption (ECDH + AES-GCM) & higher-hop routing. | "Now we will demonstrate live offline chat, broadcasts, file transfer, voice calling, and the live Room DB inspector on two real phones." |

---

## 5. Quick Viva Q&A (Ready Answers for the Team)

- **Q: Does this app use Wi-Fi, Hotspot, or Internet?**  
  **A:** No. It uses **only Bluetooth Low Energy (BLE)** for discovery, messaging, broadcasts, notes, files, and voice calling.
- **Q: Why can't a normal Android app send large files or audio in one BLE packet?**  
  **A:** Android BLE caps single GATT writes/notifications at **512 bytes**. We solve this with `FrameFragmenter` (MTU-bounded packet framing), `1.5 KB` ACK-paced file chunks, and `4:1` IMA-ADPCM compressed voice frames.
- **Q: What prevents messages from looping endlessly between nearby phones?**  
  **A:** `MeshRouter` uses a `DuplicateCache` (drops already-seen `packetId`s), never sends a packet back to the phone it arrived from, and decrements `TTL` (`5 -> 0`) on every hop.
- **Q: Where is data stored if there is no cloud database?**  
  **A:** Locally on each phone using **Room SQLite** (`jss_bitchat.db`, 6 tables) and **Jetpack DataStore** for user identity and profile.
