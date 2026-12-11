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

- **Shreya R Hipparagi (Project Lead — Newly Designed & Built All):** Designed the 12-module Android architecture, built the offline Bluetooth mesh engine, delivery ticks, `1.5 KB` chunked file transfer, offline Room SQLite DB (`6` tables), Material 3 UI (`Chats`, `Broadcasts`, `Notes`, `Files`, `Mesh`), Notification Bell, live popups, Profile sync, DB Inspector, adaptive app icon, documentation, and `135` verified unit tests + real 2-phone testing.
- **Sanjay (`kessanjay` — Initial Networking):** Contributed starter standalone Bluetooth files and draft notes; upgraded by Shreya for Bluetooth-OFF recovery, Location permissions, background service compliance, and two-phone stability.
- **Shreya T (`tuppad.shreya29` — Initial Web Mockup):** Created a static HTML/CSS/JS campus website mockup; replaced with native Jetpack Compose screens wired to Bluetooth & Room by Shreya R Hipparagi.
- **Lohit (`lohith umadi` — Web Database API `DataBase-L`):** Built a Node.js + PostgreSQL server prototype for the static web mockup; replaced for offline Android with on-device **Room SQLite (`jss_bitchat.db`)** by Shreya R Hipparagi.

---

## 4. Two-Phone Demo Steps (2 Minutes)

1. Tap **JSS BitChat** at the top-left -> walk reviewers through **Features**, **Architecture**, **Team & Lead**, and **Room DB** (`jss_bitchat.db`).
2. Tap your **Profile Avatar** (top-right) -> show Name, Role, Peer ID, and **Save & Sync**.
3. Open **Mesh** tab -> tap **Start Mesh** on both phones -> wait ~2 seconds for `Mesh · 1` and live peer status.
4. Send a **DM Chat**, **Broadcast**, **Study Note**, or **File** -> point out the live **Popup Banner**, **Bell badge**, **`Delivered ✓✓`**, **File Preview / Open**, and live count increment inside **Room DB**.
