# Android signing key

The first signing key (`composeApp/nocturne-release.jks`) was committed together with its password, so anyone can sign
an APK that installs over Nocturne. Deleting the file doesn't undo that. The fix is a new key that only the owner has.

Android only takes updates signed by the key it already knows, so the old key signs a proof that hands over to the new
one, and that proof travels inside every APK (`packaging/android/sign_rotated.sh`):

- Android 9 and newer: moves to the new key with the first update. After that an APK signed by the old key alone is refused.
- Android 8: doesn't know about key changes and keeps checking the old key.

## Switching over

1. Run the **Android key change test** workflow. It updates the current release in place on Android 8 to 14 with a
   throwaway key. Go on only when every version is green.
2. On your own computer: `bash packaging/android/new_key.sh`. It makes `~/nocturne-android-key` with the key, its
   password and a public fingerprint.
3. Copy that folder to two safe places that aren't GitHub (a password manager and an offline drive). **If the new key
   is lost, nobody on Android 9+ can ever update again without reinstalling and losing their data.**
4. GitHub: Settings → Secrets and variables → Actions, two new repository secrets, each with the content of the file of
   the same name: `NOCTURNE_NEW_KEYSTORE_BASE64`, `NOCTURNE_NEW_KEYSTORE_PASSWORD`.
5. Put the fingerprint (public) into `packaging/android/new_signer.sha256` and push. From then on a build whose APK
   isn't signed by both keys fails (`packaging/android/check_signer.sh`), so a missing secret can't slip out as a release.
6. Release as usual, with a small rollout first.

There's no way back after step 6: people who updated only take APKs signed by the new key.
