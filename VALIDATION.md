# AirGlide Build & Multi-Level Validation Record (v1.4 Redesign)

Verified on `PHOENIX` (`Windows`) on `2026-12-11`.

## Artifact Inventory & SHA-256 Hashes

| Artifact | Size (bytes) | SHA-256 |
| --- | ---: | --- |
| `AirGlide.apk` | 70,444,831 | `90F2345BD85D15907E7FBE45BE925EF03C56894D10AF1EE6A0FAED8D0EF1AE33` |
| `AirGlide_Laptop_Receiver.exe` | 170,799,911 | `7208FB48CEE852774FB1A065537F967D7B7351F8814B59764AC8380E691CA06E` |
| `app/src/main/assets/receiver/AirGlide_Windows_Receiver.zip` | 69,396,706 | `EEAF8A6DA7D05B8E65D209FF6A8BBD06F0A6FF84937A38BDCF95516986AF859C` |
| `app/src/main/assets/receiver/airglide_receiver.py` | 59,658 | `4B3BC5554302EB66E529E31FBFB4D35DC93C0599DE6D92444515D5AD2146C1FF` |

## Multi-Level Test Verification

1. **Level 1 — Android Domain, Physics, Pairing, Wake-on-LAN & Security Unit Tests (`ExampleUnitTest.kt`):**
   - Command: `.\gradlew.bat :app:testDebugUnitTest --console=plain`
   - Result: **9/9 passed, 0 skipped, 0 failures** (`0.117s`) — `wireFormat_isStable`, `localIpGuard_blocksPublicHostsAndAllowsPrivateSubnets`, `telemetryAckParsing_extractsStatsDisplaysContextOsAndMac`, `filenameSanitizer_stripsPathTraversalAndIllegalChars`, `gamepadPresets_mapExpectedKeys`, `pairingUriParser_validatesLocalIpsAndRejectsUntrustedHosts`, `wakeOnLan_builds102ByteMagicPacket`, `trackpadPhysics_accumulatesSubPixelAndDecaysInertialScroll`, `contextAndOsEnums_mapCleanlyWithFallbacks`.
2. **Level 2 — Android Static Analysis, R8 Shrinking & Release APK Signing:**
   - Commands: `.\gradlew.bat :app:lintRelease :app:assembleRelease --console=plain` and `apksigner.bat verify --print-certs AirGlide.apk`
   - Result: **Passed** (`isMinifyEnabled = true`, `isShrinkResources = true`, release certificate SHA-256 `bf816e7e83317605897429c85779d32d90614c4c9e45b0a27b323743dd6e5ed5`).
3. **Level 3 — .NET Receiver Transfer Boundary & Context Runtime Checks:**
   - Command: `dotnet run --project desktop_receiver\tests\HttpTransferTests.csproj` + `AirGlideDesktop.dll` reflection check
   - Result: **12/12 checks passed** + `NativeInput.ClassifyAppContext` verified (`chrome=BROWSER`, `vlc=MEDIA`, `powerpnt=SLIDES`, `code=EDITOR`) + `GetActiveLanMac()` (`F42679BDE5D4`).
4. **Level 4 — Cross-Platform Python Receiver Tests (`test_protocol.py`):**
   - Command: `py -3 -m unittest discover -s tests -v` (from `desktop_receiver/`)
   - Result: **14/14 passed** (`0.676s`) covering parsing, controller locking, multi-monitor `N:`/`O:`, `:S1:C...:O...` telemetry, `classify_app_context`, and HTTP `/clipboard` + `/outgoing/list` + `/outgoing/file`.
5. **Level 5 — Live Compiled Windows Binary Loopback Integration Check:**
   - Verified `AirGlide_Laptop_Receiver.exe` listening on UDP `5055` and TCP `5056`.
   - Verified live responses: `AIRGLIDE_SERVER_OFFER:PHOENIX:10.71.71.9:5055:OWIN:MF42679BDE5D4`, `AIRGLIDE_ACK:PHOENIX:5055:75:1:0:72:1920x1080:S1:CGENERAL:OWIN:MF42679BDE5D4`, `HTTP /clipboard` (`200`), `HTTP /outgoing/list` (`200`, `[]`), `HTTP /screen?display=1` (`200`, `48491` bytes), and `AIRGLIDE_DISCONNECTED:PHOENIX`.

## Physical Device Deployment Status

- Awaiting physical Android device attachment per user instruction; `adb install` has not been executed yet.
