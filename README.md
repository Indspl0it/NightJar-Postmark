<p align="center">
  <img src="https://raw.githubusercontent.com/Indspl0it/NightJar-Postmark/main/website/public/favicon.svg" width="96" alt="NightJar Postmark logo">
</p>

<h1 align="center">NightJar Postmark</h1>

<p align="center">An SMS firewall for rooted Android phones.</p>

NightJar Postmark checks every SMS before Android acts on it. It blocks the message types that attacks use, holds
suspicious messages for review, and records every message that your messaging app does not show.

An LSPosed module runs in `com.android.phone` and puts a filter at the head of the inbound SMS chain. It captures each
SMS, WAP push, cell broadcast and SIM PDU, classifies it, and returns Allow, Notify, Hold or Block from a rules
snapshot. The classes cover silent SMS, location requests, SIM data downloads, settings pushes, device management
requests and malformed PDUs. The module keeps the last snapshot in device-protected storage, so blocking works before
the first unlock. The app stores events in an encrypted database, runs the detectors, decodes each PDU field, and
compiles presets and custom rules into the snapshot. It also records the SMS that other apps send.

The version on `main` is 0.5.1. Install it only on a phone that you can recover.

## Requirements

- Android 15 or later on arm64, rooted with Magisk, KernelSU or APatch, with Zygisk.
- Vector or LSPosed.
- GSM, UMTS, LTE or NR SMS, or SMS over IMS. CDMA is not supported.
- Tested on Google Pixel 8a (Android 17) and OnePlus 13 (OxygenOS 16).

## Install

1. Install the APK from the [latest release](https://github.com/Indspl0it/NightJar-Postmark/releases/latest).
2. Enable the NightJar module in Vector or LSPosed.
3. Set **Phone Services** (`com.android.phone`) as the only scope.
4. Reboot the phone and open NightJar.

Every release has the same signing certificate. Check it with `apksigner verify --print-certs` before you install:

```text
SHA-256: BA:4C:89:90:1C:27:D3:FB:D6:B1:24:84:2E:B8:0C:BA:A3:E8:D3:AB:E5:F2:A3:B0:69:25:AC:47:8F:1B:13:8A
```

The [install guide](https://indspl0it.github.io/NightJar-Postmark/install/) covers each step, updates and removal. Read
the [blocking cautions](https://indspl0it.github.io/NightJar-Postmark/safety/blocking-cautions/) before you select a
stricter preset.

## Documentation

- [Introduction](https://indspl0it.github.io/NightJar-Postmark/intro/)
- [Message types](https://indspl0it.github.io/NightJar-Postmark/features/message-types/)
- [Detection](https://indspl0it.github.io/NightJar-Postmark/features/detection/)
- [Architecture](https://indspl0it.github.io/NightJar-Postmark/internals/architecture/)
- [Compatibility](https://indspl0it.github.io/NightJar-Postmark/help/compatibility/)
- [Troubleshooting](https://indspl0it.github.io/NightJar-Postmark/help/troubleshooting/)
- [Limitations](https://indspl0it.github.io/NightJar-Postmark/safety/limitations/)
- [Privacy](https://indspl0it.github.io/NightJar-Postmark/safety/privacy/)
- [Building from source](https://indspl0it.github.io/NightJar-Postmark/dev/building/)

## Project

- [Contributing](CONTRIBUTING.md)
- [Security policy](SECURITY.md)
- [Changelog](CHANGELOG.md)

NightJar Postmark is licensed under the GNU General Public License, version 3 or later. See [LICENSE](LICENSE), and
[NOTICE](NOTICE) for third-party notices.
