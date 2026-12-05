# Releasing qbThrone

GitHub Actions are intentionally not used. Everything is built and published
from the development machine.

## Versioning

`nb4a.properties` holds the version:

```properties
PACKAGE_NAME=com.throne.unified
VERSION_NAME=2.1.2-qb.1
VERSION_CODE=116
```

- `VERSION_NAME` must sort as semver newer than the previous release. The first
  fork release is `2.1.2-qb.1`; follow-ups can be `2.1.2-qb.2`, `2.1.3-qb.1`, etc.
  Avoid `2.1.1-qb.*` while users still have `2.1.1`, because semver treats
  `2.1.1-qb.1` as older than `2.1.1`.
- `VERSION_CODE` must increase for every published APK. `versionCode` is
  `VERSION_CODE * 1000 + build`; local release builds use `build = 0`, so bump
  `VERSION_CODE` by at least 1 per release.
- Package id stays `com.throne.unified`; changing it breaks updates.

## Build

```powershell
Set-Location C:\Users\Vladislav\Desktop\Servers\throne-unified
.\buildScript\local_release.ps1 stable
```

The script:
1. runs `:app:assembleOssRelease`;
2. clears `dist/`;
3. runs `buildScript/release_assets.py`, which checks the package id, ABI,
   signature and channel, then writes the APKs, `SHA256SUMS` and
   `qbthrone-update.json`.

The release APKs are arm64-v8a and x86_64. `armeabi-v7a` is not published:
the native ByeDPI/qWDTT binaries are not built for 32-bit.

`preview` requires `-pre.` in `VERSION_NAME` (for example
`2.1.2-pre.qb.1`).

## Publish on GitHub (manual)

The repository is private during development, so releases and the in-app
updater cannot be used yet. When the repository is public:

1. Verify that the current commit is the intended release commit.
2. Create a tag matching the version, for example `v2.1.2-qb.1`.
3. Open GitHub → Releases → **Draft a new release**.
4. Choose the tag, title it `v2.1.2-qb.1`, and attach everything from `dist/`:
   - `qbThrone...apk` files;
   - `SHA256SUMS`;
   - `qbthrone-update.json`.
5. Publish the release. Do not mark it as a pre-release unless it should only
   appear for users who enabled beta updates.

`UpdateChecker` reads `mrSYMB/qbThrone` releases, verifies the APK signature
against the installed app and the optional `UPDATE_SIGNER_SHA256` pin, then
hands the APK to `PackageInstaller`.

## Signing

The release key is `keystore/throne-unified-release.jks` (alias
`throne-unified`). Passwords are in the untracked `keystore.properties`.
Never commit either file, and never change the key: updates are only accepted
when the new APK is signed by the same certificate.

## Updates while private

While the repository is private, GitHub API/raw requests from the app return
404 without authentication. Test the APK locally; the updater becomes usable
after `Settings → General → Change visibility → Public`.
