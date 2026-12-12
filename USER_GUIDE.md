# JSS BitChat — User & Multi-Device Demo Guide

JSS BitChat works **100% offline** over Bluetooth Low Energy (BLE). You can disable Wi-Fi and Mobile Data on every test phone.

For the implementation HLD/LLD, Mermaid flow diagrams, code paths, database schema, and security boundaries, see [docs/IMPLEMENTATION_DESIGN.md](docs/IMPLEMENTATION_DESIGN.md). For the illustrated overview of every tab, see the [Feature Guide PDF](docs/JSS_BitChat_Feature_Guide.pdf).

---

## 1. Installing on 2 or More Devices

To test real BLE discovery, chats, broadcasts, notes, and file sharing, install the debug APK on **at least 2 Android phones** (Android 8.0 / API 26 or newer). To demonstrate multi-hop forwarding, use **3–4 phones** spaced apart so Phone A and Phone C can only reach each other through Phone B.

```mermaid
flowchart LR
    A["Phone A<br/>(Shreya - CR)<br/>Wi-Fi OFF, BT ON"] <-->|"BLE Hop 1"| B["Phone B<br/>(Relay Node)<br/>Wi-Fi OFF, BT ON"]
    B <-->|"BLE Hop 2"| C["Phone C<br/>(Rohan - Student)<br/>Wi-Fi OFF, BT ON"]
```

### Install Options
- **Via ADB:**
  ```bash
  adb install -r app/build/outputs/apk/debug/app-debug.apk
  adb shell am start -n com.jss.bitchat.debug/com.jss.bitchat.MainActivity
  ```
- **Via Direct APK Copy:** Transfer `app/build/outputs/apk/debug/app-debug.apk` to the second phone, tap to open, and allow *Install unknown apps*.

---

## 2. Step-by-Step Walkthrough

### Step 1 — Set Identity & Start the Mesh (`Mesh` Tab)
1. Open the **Mesh** tab (bottom right).
2. Tap the **Edit (pencil)** icon on your profile card and enter a distinct name, department, and role (e.g., `Shreya RH` / `ISE · Year 3` / `CR`).
3. Ensure **Bluetooth is ON** (if it is off, tap **Turn On Bluetooth** directly inside the amber banner).
   - *Android 8–11 devices:* Also enable **Location (GPS)** so Android permits BLE scanning.
4. Tap **Start Mesh** on both phones and approve **Nearby devices / Bluetooth** permissions.
5. Wait a few seconds:
   - The top status pill turns emerald: **`Mesh · 1`**.
   - The second phone appears under **Nearby & Known Peers** with live signal bars and a green online dot.
   - **Mesh Engine Telemetry** shows live `ENGINE`, `SCAN`, `LINK`, and `ACK` events.

### Step 2 — Direct 1-on-1 & Group Chats (`Chats` Tab)
- **Direct Chat:** Tap the **Chat** icon next to any peer on the **Mesh** tab, or select them from **Quick Direct Message** at the top of **Chats**.
- **Delivery Confirmation:** Messages start as **`Queued`**, update to **`Relayed`** when forwarded, and turn green **`Delivered ✓✓`** when the destination phone's end-to-end ACK returns.
- **Group Channels:** Tap **+** in **Chats** to create a campus/team channel and message all reachable mesh peers.

### Step 3 — Departmental & Campus Broadcasts (`Broadcasts` Tab)
- Tap the **Megaphone** action in the top Campus Broadcasts banner or the floating **Megaphone** button in the bottom-right corner. Both open the same composer.
- Choose a category tag (`Department`, `Academic`, `Campus Update`, `Emergency`, `Community`), enter a headline & body, optionally pin as featured, and tap **Broadcast**.
- Connected phones receive and display the broadcast automatically with your role badge.
- Broadcast delivery depends on active nearby BitChat peers and Bluetooth routes; a locally published card is not a recipient-by-recipient delivery receipt. Do not rely on it as the sole emergency alert channel.

### Step 4 — Bluetooth Voice Calls (`Mesh` Tab)
- Start the mesh on both phones and wait for the target peer to show **Connected**.
- Tap the phone icon next to that peer. The caller sees **Calling**; the receiving phone shows an incoming call screen with **Answer** and **Decline**.
- The receiver rings using the phone’s default ringtone. Answer to open the call controls; use **Mute**, **Speaker/Earpiece**, and **End call** as needed.
- Grant microphone permission when Android asks. Calls need an active BLE mesh connection; they do not use the mobile carrier or internet.
- Audio prefers a direct BLE L2CAP stream between the two calling phones, with BLE GATT mesh audio as a fallback when supported. A third phone relaying messages does not guarantee it can bridge direct L2CAP audio. The call screen reports the active transport and packet counters.
- For calls while the screen is off, allow **Full-screen notifications** for JSS BitChat in Android’s app special-access settings if Android has disabled that access, and keep app notifications enabled. Android 14+ controls full-screen access separately from normal notifications.

### Step 5 — Offline Study Notes (`Notes` Tab)
- Tap the blue **Note (+)** button, choose a subject (`ISE / CS`, `AI & ML`, `Mathematics`, `Electronics`, `General`), and tap **Share Note**.
- Nearby phones store the note in their local Room database so it stays readable offline anytime.

### Step 6 — Peer-to-Peer File Sharing (`Files` Tab)
- Select a **`(Live)`** connected peer chip.
- Tap **Pick & Send File** and choose any small file (**up to 64 KiB** for BLE GATT chunk streaming).
- The receiving phone shows an offer with **Accept** and **Decline**. Chunks start only after the recipient accepts.
- Watch chunk progress (`x/y chunks`, `0–100%`) complete. Received files are saved inside the app under `filesDir/received/`.
- Start Mesh before selecting a file. An offline selection is marked `WAITING`; the current implementation does not automatically resume that outgoing transfer when Mesh later starts.

---

## 3. Troubleshooting & Device Notes

| Symptom / Condition | Cause & Resolution |
|---|---|
| **"Bluetooth is Turned Off"** amber banner | Tap **Turn On Bluetooth** directly inside the Mesh card, or enable Bluetooth in Quick Settings. |
| **"Location Services Required"** (Android 8–11) | Android OS requires GPS/Location enabled for BLE scanning on API 26–30. Tap **Enable Location**. |
| **Peers don't appear after tapping Start Mesh** | Verify both devices show `Mesh Active` with `Scanning ON · Advertising ON` and are within ~10 meters. Check that OEM battery savers (Xiaomi HyperOS / Realme ColorOS) are not killing background Bluetooth. |
| **Incoming call does not open over the lock screen** | Allow Android’s **Full-screen notifications** special access for JSS BitChat and enable notifications for the Incoming calls channel. The call notification remains available if Android restricts full-screen launch. |
| **Call says peer is unavailable** | Keep the mesh running on both phones and wait for the peer to show **Connected** before calling. Move the phones closer if the BLE link drops. |
| **File transfer rejected ("exceeds 64 KiB limit")** | Inline BLE GATT chunk transfers support files up to **64 KiB** (1.5 KiB per chunk). Share smaller study notes, code files, or compressed text documents. |
| **Message exceeds packet size limit** | Single chat messages, broadcasts, and notes must fit inside **4,020 bytes** (UTF-8 JSON envelope). Split longer text across multiple messages or share as a `.txt` file under **Files**. |

### Live ADB Verification Command
```bash
adb logcat -s BluetoothGattServer BluetoothLeAdvertiser BluetoothLeScanner AndroidRuntime
```
