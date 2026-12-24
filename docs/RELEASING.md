# Releasing Aera

## 1. Generate a release keystore

Create a PKCS12 keystore once and store it outside the repository:

```bash
keytool -genkeypair -v \
  -keystore ~/aera-release.keystore \
  -storetype PKCS12 \
  -alias aera \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000
```

Back up the keystore and its passwords. Android requires the same signing key for app updates.

## 2. Configure signing

Gradle reads signing credentials from either an untracked `signing.properties` file at the repository root or environment variables.

Option A: `signing.properties` (ignored by git):

```properties
storeFile=/path/to/aera-release.keystore
storePassword=your-store-password
keyAlias=aera
keyPassword=your-key-password
```

Option B: Environment variables (for CI or shell sessions):

```bash
export AERA_KEYSTORE_PATH=/path/to/aera-release.keystore
export AERA_KEYSTORE_PASSWORD=your-store-password
export AERA_KEY_ALIAS=aera
export AERA_KEY_PASSWORD=your-key-password
```

If neither is configured (or if the keystore file does not exist), `./gradlew assembleRelease` builds an unsigned APK without failing.

## 3. Build the release APK

```bash
./gradlew assembleRelease
```

Outputs are written under `app/build/outputs/apk/release/`.

## 4. Tag a GitHub Release

Pushing a `v*` tag triggers `.github/workflows/android.yml`'s `release` job, which runs unit tests, builds the APK, generates `SHA256SUMS.txt`, and publishes the GitHub Release automatically.

To have CI sign the release APK, add these repository secrets in **Settings > Secrets and variables > Actions**:

- `AERA_KEYSTORE_BASE64`: base64-encoded contents of your keystore (`base64 -w0 ~/aera-release.keystore`)
- `AERA_KEYSTORE_PASSWORD`
- `AERA_KEY_ALIAS`
- `AERA_KEY_PASSWORD`

If those secrets are not configured, CI attaches an installable debug-signed APK and the unsigned R8 release APK instead.

```bash
git tag -a v1.0.0 -m "Aera 1.0.0"
git push origin v1.0.0
```
