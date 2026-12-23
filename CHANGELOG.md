# Changelog

User-visible changes are recorded here. Keep new work under **Unreleased**; move it to a dated release section when a release/tag is published. Companion APK version numbers below do not imply a GitHub release.

## Unreleased

### Changed

- Keep delayed appointments pending and retry them on the next supported working day until the launch-and-return action succeeds.
- Allow a booked afternoon task delayed past 18:05 to run later on the same Beijing calendar day, and log the late execution.
- Confirm the home screen before opening Feishu. Try Back once for the recognized Huawei USB connection dialog and log the attempt.
- Keep Feishu in the foreground for 20 seconds instead of 5.
- Document how to turn off Huawei mistouch prevention when it blocks the home screen after wake.

### Added

- Record schedule registration attempts, API outcomes, cancellation, delivery metadata, clock drift and receiver-to-service delays. Increase the two rotating diagnostic files to 2 MiB each.

- Wait for the wake activity to become visible and confirm the display is ON before launching Feishu; screen-off app switches no longer count as success.

- Device-local rotating task diagnostics record service/accessibility lifecycle, scheduled deliveries, delays and action outcomes. An explicitly armed debug test runs ten scheduled Feishu actions, starting five minutes later at two-minute intervals, independently of the normal calendar.

- Companion 0.3.2 follows the official mainland China 2026 holiday calendar: skip days off, include weekend makeup workdays, and pause with an update notice when the next year's calendar is missing.

- Companion 0.3 optional weekday schedule: one persisted random Feishu launch-and-return appointment in each window, 08:35–08:50 and 17:50–18:05 in Asia/Shanghai, Monday–Friday. Includes exact-alarm permission setup, boot/update recovery, next-run/result display, per-window duplicate protection, and retry of delayed appointments until success. Screen timeout remains unchanged.

- Companion 0.2 quick-action page: pair a browser once, wake the phone, open Feishu for five seconds after foreground confirmation, and return to the launcher. Preserve the original automatic screen timeout. ([#2](https://github.com/SoYuCry/android-remote-browser/pull/2))
- Single-use pairing codes, remembered device credentials, individual/global revocation, authenticated action requests, and duplicate/concurrent request protection.
- Accessibility-based foreground/launcher verification, bounded wake time, and explicit failure/interruption status.
- Windows build script and optional parallel installation on port 6081 when an existing APK's signing key is unavailable.
- Device, HTTP, browser-controller, and VNC-handshake regression checks.
- Add experimental Android Companion App that runs the noVNC `:6080` proxy as an Android foreground service with boot receiver and status dashboard.
- Add scripts to prepare noVNC assets, build the Companion APK, and install it through ADB.
- Public README and documentation polish.
- Open-source hygiene files: contributing guide, security notes, release checklist, and examples.
- Runtime scripts for droidVNC-NG, noVNC proxy, recovery, and battery-friendly persistence.

### Changed

- Rename the user-facing schedule permission to “定时执行权限” and clarify that status is shown inside the Android Companion app.

- Companion bundles and gzip-compresses noVNC JavaScript and caches static resources using versioned URLs. HTML and API responses remain uncached.
- Companion's root URL opens the quick-action page; full screen control remains available at `/vnc.html` with its existing VNC authentication.
- Chinese and English READMEs explain both entry points, first-time pairing, screen behavior, parallel installation, and connection-speed expectations.

### Fixed

- Report VNC health correctly in the Companion dashboard (`828dbba`).

### Compatibility

- Quick actions require enabling the Companion accessibility service; secure lock screens require manual unlocking.
- The launch-and-return workflow has been tested on Android 15. Other OEM behavior and unattended reboot recovery are not yet verified.
- The new web build requires Node.js and the pinned npm dependencies; the legacy Go proxy is unchanged.
