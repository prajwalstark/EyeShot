# DJI camera integration — investigation and implementation

The brief said: *"Investigate official DJI SDK compatibility for both supported cameras before
implementing remote control or live-feed features. Do not assume that a generic DJI SDK supports
these exact devices."* This page records what was checked, what was found, and what EyeShot does
as a result.

## Sources checked

The sources were read directly from DJI's official GitHub organisation, `dji-sdk`.

| Source | Finding |
|---|---|
| `dji-sdk/Mobile-SDK-Android-V5`: supported products list | **Aircraft only**: Matrice series, Mavic 3 Enterprise/3TA, Mini 3/4 Pro and similar. **No Osmo handheld or action cameras.** Not usable for either camera. |
| `dji-sdk/Osmo-GPS-Controller-Demo`: README, `docs/protocol.md`, `docs/protocol_data_segment.md`, `docs/Q&A.md`, sample C sources | DJI's published **DJI R SDK Bluetooth LE protocol** for **Osmo Action 4, Osmo Action 5 Pro, Osmo Action 6 and Osmo 360**. **Osmo Pocket 3 is not listed.** |

## Result per camera

| | Osmo Action 5 Pro | Osmo Pocket 3 |
|---|---|---|
| Official third-party interface | Yes: DJI R SDK over BLE | **None published** |
| Connection with on-camera approval | Yes | — |
| Camera status (mode, resolution, fps, EIS, battery, record time, space left, temperature) | Yes (push, command 0x1D02) | — |
| Start/stop recording | Yes (0x1D03) | — |
| Mode switch | Yes (0x1D04); not exposed in the UI | — |
| **Live video feed** | **No** | **No** |
| **Exposure control (shutter/ISO/WB)** | **No** | **No** |
| EyeShot behaviour | Experimental BLE link for status and recording | Manual guide mode only |

Because neither camera offers a live feed to third-party apps, Shoot Mode's live view uses the
**phone's** camera as a framing aid, and says so in the app. Settings are always applied by the user
on the camera itself. EyeShot shows them, with step-by-step setup guides per camera.

EyeShot does **not** use reverse-engineered or unofficial access to Pocket 3. Such access could
break with firmware updates, and it is not something DJI supports.

## Protocol details implemented (`camera/integration/.../djiprotocol`)

| Element | Value |
|---|---|
| GATT service | `0xFFF0`; notify characteristic `0xFFF4`; write characteristic `0xFFF5` |
| Advertisement filter | Manufacturer data bytes 0, 1, 4 = `AA 08 FA` |
| Frame layout | SOF `0xAA` · ver/len (LE, bits 9:0 = length) · CmdType (bit 5 = response) · ENC · 3 reserved bytes · SEQ (LE) · CRC16 over bytes 0–9 · CmdSet · CmdId · payload · CRC32 (LE) |
| CRC16 | Reflected poly 0x8005 (table 0xA001), init 0x3AA3 |
| CRC32 | Reflected poly 0x04C11DB7 (0xEDB88320), init 0x3AA3 |
| Connection handshake | Command 0x0019. Four steps; first pairing requires approval on the camera (verify_mode 1, then the camera replies verify_mode 2 with verify_data 0 = approved). |
| Status subscription | 0x1D05 (push_mode 3, freq 20) |
| Device IDs | 0xFF33 Action 4 · **0xFF44 Action 5 Pro** · 0xFF55 Action 6 · 0xFF66 Osmo 360 |
| Controller device_id | `0x33FF0000`, the value used by DJI's demo controller |

**Verification.** `DjiProtocolTest` encodes the example frame from DJI's documentation:

```
AA 1B 00 01 00 00 00 00 05 00 57 EE 1D 04 00 00 33 FF 0A 01 47 39 36 F4 FA E1 D0
```

The test reproduces it byte-for-byte, with CRC16 0xEE57 and CRC32 0xD0E1FAF4. The decoder and
stream reassembler are tested too.

**Not verified.** The live BLE flow (scan, GATT connect, MTU 247, notifications, handshake, status
push and record control) has **not been run against a physical Osmo Action 5 Pro**. That is why it is
marked **Experimental** in the app.

## Permissions

The adapter requests permissions only when the user taps *Find & connect*:

- **Android 12+:** `BLUETOOTH_SCAN` (declared `neverForLocation`) and `BLUETOOTH_CONNECT`.
- **Android 9–11:** legacy `BLUETOOTH`, `BLUETOOTH_ADMIN` and `ACCESS_FINE_LOCATION`. The OS requires
  location permission for BLE scanning on these versions; EyeShot uses no location data.
- `android.hardware.bluetooth_le` is declared `required=false`, so the app installs on any phone.

## Adding another camera

1. Create `camera/<device>` with a `CameraProfile` and `CameraRules`. Register it in
   `camera/integration/CameraCatalog.kt`.
2. If an official interface exists, implement `CameraDeviceAdapter` and add it to the registry in
   `DeviceIntegrationManager`.

Everything else — the settings engine, guides and Shoot Mode — works from the profile automatically.
