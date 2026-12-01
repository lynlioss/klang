# Installer audit — December 2026

The reported Play Protect warning matches Google's **Hostile downloaders** category.
It establishes Google's classification, but does not identify the code or downloaded
APK responsible. Downloading APKs or declaring `REQUEST_INSTALL_PACKAGES` alone
does not establish that an app meets that classification.

Sources: [warning definitions](https://developers.google.com/android/play-protect/warning-strings),
[classification criteria](https://developers.google.com/android/play-protect/phacategories#hostile-downloaders),
[appeal guidance](https://developers.google.com/android/play-protect/warning-dev-guidance).

## Scope and evidence

Reviewed the host source at release v1.0.29, Spotify Sync v1.2.6, and the released
sources for Music Import v1.0.0 and Jam v1.1.0. Downloaded the public release APKs,
checked their hashes against GitHub's asset digests and published checksum files,
inspected their merged manifests and DEX references, and verified APK signatures
with Android's `apksig` library. Also compared Klang v1.0.28's signing certificate.

All five APKs had valid v2 signatures. Klang v1.0.28 and v1.0.29 use the same signing
certificate. No inspected APK bundles another APK. Only Klang requests permission
to install apps; the three service plugins do not. Klang's release passes the
repository check excluding Python, FFmpeg, yt-dlp and optional plugin APKs.

This was a static installer audit, not an exhaustive malware analysis or a
reproduction of Google's private Play Protect verdict on an affected device.
The screenshot labels the affected app Klang, but does not distinguish the
already-installed host from the newer Klang APK being offered by its updater.

## Findings before this change

**Plugin installation was the broadest app-installation surface.**
`PluginDownload` accepted a user-selected GitHub repository and fetched its stable
manifest and APK. It checked HTTPS, GitHub redirect hosts, checksums, package name
and version. However, those expected values came from the same repository, and
there was no pinned publisher certificate. A repository owner could publish a
different APK and its matching checksum. This does not make the implementation
malware, but makes this path a plausible contributor to a downloader classification.

**The self-updater also downloaded APKs, with fewer checks.** It selected
`klang.apk`, falling back to any APK in the release. Before opening Android's
installer, it checked neither the published checksum nor package, version code or
signing identity. Metadata and transfer sizes were unbounded, and redirects used
the connection's defaults. Android still prevents an incompatible signer from
replacing an installed package, and requires installation confirmation. The
updater's missing checks were opportunities for earlier rejection, not proof of
silent installation or the reason for Google's verdict.

**No silent APK installation path was found.** Both host features were initiated
by UI buttons and shared an `ACTION_VIEW` APK handoff to Android's installer.
Startup performed release checks, not automatic APK downloads. No root-based
installer, device-owner installation or `PackageInstaller` silent-install flow
was found in the inspected paths. The shipped `Runtime.exec` call in Klang maps
to PostHog's logcat integration, not an installer; session replay is disabled by
Klang's configuration. AndroidX `ProfileInstaller` installs ART optimization
profiles, not Android apps.

**Two plugins update executable extractor code separately.** Spotify Sync and
Music Import invoke `YoutubeDL.updateYoutubeDL` while preparing an explicit song
download, throttled to once per day. The cached youtubedl-android 0.18.1 updater
fetches the stable `yt-dlp/yt-dlp` release and replaces a Python executable archive
without a separate checksum or signature check in that updater. This is not an
APK installation and runs under the plugin's UID. It remains a separate trust
surface; this change leaves the extractor and playback behavior intact.
Spotify Sync's bundled extractor has an embedded hash check. Jam has no comparable
remote code updater in the reviewed source; LRCLIB is declarative JSON.

**Installed-plugin discovery trusts self-described identity.** It validates that
the embedded package/service declarations match the installed service, but a
repository URL in metadata is not cryptographic proof of authorship. Browser
installation does not change that trust model. New service plugins still require
enabling in Klang.

## Changes

- Plugin APK download code and APK candidate fields are removed. Recommended,
  custom and update actions open a GitHub release page using Android's browser
  category. The user downloads and installs the APK in their browser, then
  returns to Klang for service discovery and enabling. JSON plugin checks and
  installation remain supported.
- The host updater accepts only the exact `klang.apk` URL for a stable official
  release. It requires GitHub's SHA-256 asset digest and published size, caps
  downloads at 64 MiB, and permits only HTTPS GitHub/CDN redirects.
- Before opening Android's installer, it checks the downloaded package name,
  expected release version, increasing version code, and the current signing
  certificates against the installed app. This intentionally requires retaining
  the current signing key; debug-signed builds cannot update to official APKs.
- Downloads respond to cancellation, reject incomplete or modified data, and
  delete rejected files. Startup also removes old plugin APKs from private cache.
- Installing Klang updates remains an explicit user action. Missing install
  permission opens Android's settings before downloading; installation still
  requires Android's confirmation and Play Protect checks.

Keeping self-updates means keeping `REQUEST_INSTALL_PACKAGES`. These changes
reduce the installation surface and add verifiable checks; they do not promise
that an existing Play Protect classification will disappear. A false
classification can require an appeal using the exact affected release APK.

For an appeal involving Klang v1.0.29, the inspected public APK has SHA-256
`a0315a619eef2aa872ebc5a501a54931b18bccf3fa3a92d4b9c27a1407500abe`.
Its signing-certificate SHA-256 is
`b49a8a3d52ce6f7f2668e15875a069ddda4bafdd5b794838e08ddecebc549943`.
