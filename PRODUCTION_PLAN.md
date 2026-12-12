# JSS BitChat — Project Plan, Fixes & 2-Phone Demo Guide

**Project Lead & Architect:** Shreya R Hipparagi (`JSSATE Bengaluru · Dept. of ISE`)  
**Repository:** [github.com/ShreyaRHipparagi/jss-bitchat](https://github.com/ShreyaRHipparagi/jss-bitchat)  

---

## 1. What Was Fixed & Built

| Area | Issue Found | Fix Implemented |
|---|---|---|
| **Large BLE Transfers** | Android limits single GATT packets to **512 bytes**, while `MTU 517` allowed `514`-byte fragments that threw an error. | Capped GATT fragment payloads at `512` bytes and synchronized server notifications (`onNotificationSent`). |
| **File Streaming Reliability** | Sending all chunks at once without waiting for ACKs overwhelmed the queue and falsely showed `100%`. | Sent `1.5 KB` file chunks sequentially with real E2E ACK confirmation and preserved out-of-order chunks. |
| **Opening Received Files** | Received files only showed a folder path on screen with no way to read or open them. | Added built-in **Preview** dialog plus **Open** button using Android `FileProvider`. |
| **JSS BitChat Hub (Demo Page)** | Clicking the app icon did nothing; demo presenters needed features, architecture, team work, and DB visible inside the app. | Clicking **JSS BitChat** opens **JSS BitChat Hub** with 4 clear tabs: `Features`, `Architecture`, `Team & Lead`, and live `Room DB`. |
| **Notifications & Popups** | No top-bar Bell icon, no popup banners for incoming messages, and no background alerts. | Added top-bar **Notification Bell**, animated **Popup Banner**, and Android tray notifications with deep links. |
| **My Profile & UI Polish** | Profile editing was hidden; `FACULTY` chip wrapped vertically next to `"Dr. Meera Rao"`; dialogs clipped under keyboard. | Added top-bar **My Profile Avatar**, fixed `CampusTagChip` single-line layout + name ellipsizing, and made all dialogs scrollable. |
| **Broadcast composer access** | The Broadcasts composer needed a clear entry point from both ends of the feed. | The same composer opens from the campaign icon in the top hero banner and the floating megaphone button at the bottom-right. |
| **Bluetooth voice calls** | Calls had a compact alert dialog and no lock-screen wake path for incoming calls. | Added a full-screen call page with Answer/Decline/End and audio controls, Android default incoming ringtone, high-priority full-screen call notification, and lock-screen wake flags. Android 14+ requires Full-screen intent special access; Android may fall back to the call notification if that access is disabled. |

---

## 2. How the App Works (Simple View)

```mermaid
flowchart TB
    UI["App Screens (Chats · Broadcasts · Notes · Files · Mesh · Hub · Profile)"]
    Repo["App Manager & Alerts (Saves locally · Sends messages · Triggers popups)"]
    DB["Offline Room DB (jss_bitchat.db · 6 Tables)"]
    BLE["Bluetooth Mesh Engine (5-Hop Flooding · Delivery Ticks · 512B Chunks)"]

    UI --> Repo
    Repo --> DB
    Repo --> BLE
```

---

## 3. Who Built What

- **Shreya R Hipparagi (Project Lead — Newly Designed & Built All):** Designed the Android architecture, built the offline Bluetooth mesh engine, delivery ticks, `1.5 KB` chunked file transfer, Bluetooth voice calls (L2CAP with GATT mesh fallback), offline Room SQLite DB (`6` tables), Material 3 UI (`Chats`, `Broadcasts`, `Notes`, `Files`, `Mesh`), Notification Bell, live popups, Profile sync, DB Inspector, adaptive app icon, documentation, and `140` unique unit tests.
- **Sanjay (`kessanjay` — Initial Networking):** Contributed starter standalone Bluetooth files and draft notes; upgraded by Shreya for Bluetooth-OFF recovery, Location permissions, background service compliance, and two-phone stability.
- **Shreya T (`tuppad.shreya29` — Initial Web Mockup):** Created a static HTML/CSS/JS campus website mockup; replaced with native Jetpack Compose screens wired to Bluetooth & Room by Shreya R Hipparagi.
- **Lohit (`lohith umadi` — Web Database API `DataBase-L`):** Built a Node.js + PostgreSQL server prototype for the static web mockup; replaced for offline Android with on-device **Room SQLite (`jss_bitchat.db`)** by Shreya R Hipparagi.

---

## 4. Two-Phone Demo Steps (2 Minutes)

1. Tap **JSS BitChat** at the top-left -> walk reviewers through **Features**, **Architecture**, **Team & Lead**, and **Room DB** (`jss_bitchat.db`).
2. Tap your **Profile Avatar** (top-right) -> show Name, Role, Peer ID, and **Save & Sync**.
3. Open **Mesh** tab -> tap **Start Mesh** on both phones -> wait ~2 seconds for `Mesh · 1` and live peer status.
4. Send a **DM Chat**, **Broadcast**, **Study Note**, or **File** -> point out the live **Popup Banner**, **Bell badge**, **`Delivered ✓✓`**, **File Preview / Open**, and live count increment inside **Room DB**.
5. Place a **Bluetooth call** between the connected phones. Verify the incoming ringtone, full-screen Answer/Decline page, connected transport, and End call controls. For lock-screen wake on Android 14+, confirm Full-screen intent special access is enabled.

### Current verification note

The latest local build passed all `140` unique JVM unit tests and was installed on the connected A001 and Realme RMX5116 phones. Both Android 16 devices report full-screen intent access granted. The Broadcasts FAB and incoming/outgoing call screens rendered on-device in the previous device run. A fresh screen-off incoming call and completed live audio session were not verified after adding the lock-screen notification path; repeat the call walkthrough above with one phone locked and the other available.
