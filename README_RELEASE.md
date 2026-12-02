# BD Admission Android release

## One-time keystore setup

Create one release keystore and keep a private backup. Do not commit the keystore or passwords.

Example keytool command:

```bash
keytool -genkeypair -v -keystore release.keystore -alias bd-admission -keyalg RSA -keysize 2048 -validity 10000
```

Add these GitHub Actions secrets in the app repository:

- ANDROID_KEYSTORE_BASE64: base64 text of release.keystore
- ANDROID_KEYSTORE_PASSWORD
- ANDROID_KEY_ALIAS
- ANDROID_KEY_PASSWORD

Base64 encode example:

```bash
base64 -w 0 release.keystore > release.keystore.base64
```

## Release flow

1. Bump versionCode and versionName in app/build.gradle and AndroidManifest.xml.
2. Sync app/src/main/assets/index.html with the current website index.html.
3. Run the Android Release workflow with tag, release name and changelog.
4. After the GitHub release is published, set Vercel Production env vars and redeploy:
   - APK_URL: direct APK asset download URL
   - APK_VERSION_CODE: new versionCode
   - APK_VERSION_NAME: new versionName
   - APK_CHANGELOG: changelog text shown in the app dialog
5. Verify https://bd-admission.vercel.app/api/apk-url returns the new values.

## v2.0.0 migration note

The v1.0.1 signing keystore is unavailable, so v2.0.0 uses the new applicationId com.rahat.bdadmission.v2. It installs beside the old app instead of failing with a signature mismatch. The old app update dialog should say: "New BD Admission ready. Update click kore new app install koro. Install hole purono app ta uninstall kore dio." After v2.0.0 opens, it prompts once per day to uninstall the old package until the old app is removed. The old app cannot enforce once-per-day prompts because its installed code checks on every launch and sends no per-device identifier. The new app enforces once-per-day update prompts and installs later updates from inside the app. The website does not call /api/apk-url, so web visitors see no update dialog.
