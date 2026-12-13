# Signed updates

CI signs every file the in-app updater may download with an Ed25519 key. Once the app has the public key built in,
it refuses any update whose signature is missing or wrong, so someone with write access to Releases (or to the
`update-files-*` branches) can't push a tampered installer to users.

## What gets signed

- Every release file built by CI (`.apk`, `Nocturne-Setup.exe`, `.deb`, `.rpm`, `.tar.gz`, `.dmg`, `.ipa`) gets a
  `<file>.sig` next to it on the release.
- The desktop patch lists get `<list>-<version>.json.sig` on their `update-files-<os>` branch. The list holds the
  SHA-256 of every file, and the app already checks each patched file against it, so the pieces are covered too.

A `.sig` is one line: `<sha256 hex of the file> <base64 Ed25519 signature>`. The signature covers
`nocturne-update:<version>:<sha256 hex>`, so an older signed file can't be passed off as a newer version.
`packaging/sign_update.py` writes them; `UpdateSigning.kt` checks them.

iOS isn't checked: the app hands the `.ipa` link to the sideloader (TrollStore, SideStore, AltStore), which downloads it
itself, so the app never holds the file.

## Turning it on

You need Python 3 with `pip install cryptography`, or OpenSSL 3 (macOS's own `openssl` is LibreSSL and may not do
Ed25519: use `brew install openssl@3` or the Python way).

1. Make a key pair on your own machine. Either:

   ```sh
   python3 packaging/sign_update.py keygen
   ```

   which prints both values, or with OpenSSL:

   ```sh
   openssl genpkey -algorithm ed25519 -out nocturne-update.pem
   # secret: base64 of the raw 32-byte private seed
   openssl pkey -in nocturne-update.pem -outform DER | tail -c 32 | base64
   # public key: base64 of the raw 32-byte public key
   openssl pkey -in nocturne-update.pem -pubout -outform DER | tail -c 32 | base64
   ```

2. GitHub: Settings → Secrets and variables → Actions → New repository secret, name `UPDATE_SIGNING_KEY`, value the
   **secret** line (base64 of the 32-byte seed; the whole PEM file also works).
3. Run a release. The "Sign updates" job now signs, and warns that the app doesn't check yet. Check that the release
   has `.sig` files and that `update-files-windows` / `update-files-linux` have `…-<version>.json.sig`.
4. Put the **public key** line into `UPDATE_PUBLIC_KEY` in
   `composeApp/src/commonMain/kotlin/app/nocturne/data/UpdateSigning.kt` and release that build.
   From then on a release without the secret, or with a secret that doesn't match that key, fails before it's published.

Keep the private key offline (a password manager, not the repo) and never commit it. Losing it means builds that
check signatures can't take updates anymore: they'd need a manual reinstall of a build with a new public key.
If it leaks, ship a build with a new public key at once and change the secret.

## How the app behaves

- `UPDATE_PUBLIC_KEY` empty: no checks, exactly as before.
- Set: the installer must match its `.sig`, or the update shows "Update signature check failed" and nothing is
  installed. A patch list without a valid signature is skipped and the (checked) installer is used instead.
- Until a release's installer has its `.sig` (CI signs after every build is done), automatic checks don't offer it.
