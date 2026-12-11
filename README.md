# AirGlide 1.3

Send files from Android to Windows, use your phone as a mousepad and keyboard, and view your laptop screen.

## Quick start

1. Run `AirGlide_Laptop_Receiver.exe` and keep it running.
2. Install `AirGlide.apk` on the phone. Upgrading keeps existing app data.
3. Connect both devices to the same Wi-Fi network, or connect the laptop to the phone's hotspot.
4. Open **Files > Connect** and choose the laptop. If discovery fails, expand **Manual connection** and enter the receiver's IP with port `5055`.
5. Choose a file and tap **Send to laptop**. The button stays above navigation. Files arrive in `Downloads/AirGlide_Drop` on Windows, preserving existing downloads.

For a permanent Windows installation, use `Install_AirGlide_Windows.bat`. The phone can share the installer from **Settings > Connection > Install laptop receiver**.

## Navigation

| Screen | Features |
| --- | --- |
| Files (home) | File sending, clipboard, laptop connection, Open mousepad |
| Mousepad | Pointer, clicks, dragging, scrolling, keyboard, screen mirror, More controls |
| Tools | Presentation, media, gamepad, displays, browser, custom shortcuts |
| Themes | Expandable layouts, photo background, color themes |
| Settings | Connection, pointer and scroll speed, feedback, air mouse, automatic lock, complete guide |

Use the **?** button beside a feature for its instructions. Settings contains the complete guide.

## Mousepad

- Move one finger to move the pointer. Tap to click, or tap twice to double-click.
- Tap, hold the second touch, then move to drag. Lift to release.
- Tap with two fingers to right-click, move two fingers to scroll, and pinch to zoom.
- Swipe three fingers up for Task View, down for desktop, or sideways to switch apps.
- **Drag lock** holds the left button until **Release drag** is tapped.
- Classic and Split layouts include left and right buttons. Split adds a scroll strip.

## Connections and mirroring

Wi-Fi supports all controls, files, and mirroring. Bluetooth supports pointer, keyboard, and remote-control commands; files and mirroring still require a reachable Wi-Fi address.

**Mirror screen** opens the laptop view in landscape. Pause/Resume controls streaming. Connection errors appear on screen and retry automatically. Only one phone controls the receiver at a time; use **Release phone** to allow another phone.

If the laptop does not reply, check its IP, the receiver, and the shared network. Guest networks may block device-to-device connections. Controls use UDP `5055`, files and mirroring use TCP `5056`, and discovery uses UDP `5056`.

Use a trusted local network: the current LAN protocol is unencrypted. Windows can prevent input to elevated applications when the receiver runs without administrator rights.

## Build and check

Android requires JDK 21, Android SDK 35, and the Gradle wrapper:

```powershell
./gradlew.bat :app:assembleRelease :app:lintRelease :app:testDebugUnitTest
```

Build and check the native receiver with the .NET SDK:

```powershell
dotnet publish desktop_receiver/AirGlideDesktop.csproj -c Release -r win-x64 --self-contained true -p:PublishSingleFile=true -p:IncludeNativeLibrariesForSelfExtract=true -o desktop_receiver/publish
dotnet run --project desktop_receiver/tests/HttpTransferTests.csproj
```

The built APK is `app/build/outputs/apk/release/app-release.apk`. Distribution files are `AirGlide.apk` and `AirGlide_Laptop_Receiver.exe` at the project root. When releasing, the Android receiver ZIP must contain the same Windows executable.

The Python receiver supports basic controls. Use the native receiver for files and mirroring. See `VALIDATION.md` for verified checks and remaining device tests.

## Uninstall

Use Windows **Settings > Apps > AirGlide Remote > Uninstall**, the receiver's uninstall option, or `Uninstall_AirGlide_Windows.bat`.

