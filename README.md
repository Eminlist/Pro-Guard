# Pro Guard™ 0.3.0
Privacy-first Android parent/child device-linking app.

## Android apps
- Admin: `com.proguard.admin`
- Child: `com.proguard.child`
- Both keep their application IDs and use the same private signing keystore so future signed updates can install over the existing app. Increment `versionCode` for every update.

## Implemented in 0.3.0
- Firebase Authentication (email/password and Google sign-in).
- Admin creates an 8-character, single-use pairing code valid for 10 minutes.
- Child enters the code to link its signed-in account to the Admin account.
- Admin dashboard receives the linked device record from Cloud Firestore.
- Child can enable/disable the consent flags for location and selected-media sharing; the settings are synchronized to Firestore.
- Premium dark/cyan Compose theme and custom launcher icon for both apps.

## Required Firebase setup
1. In Firebase Console, enable Authentication providers used by the app (Email/Password and Google).
2. Enable Cloud Firestore.
3. Open Firestore **Rules** and publish the contents of `firestore.rules` from this repository. Do not use public read/write rules.
4. Register both Android application IDs above in the same Firebase project and configure the two GitHub Actions Firebase JSON secrets.

The pairing flow will not work until the Firestore rules in `firestore.rules` have been published to the Firebase project.

## GitHub Actions secrets
Firebase:
- `ADMIN_GOOGLE_SERVICES_JSON_B64`
- `CHILD_GOOGLE_SERVICES_JSON_B64`

Signing (same keystore must be retained permanently):
- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

Never commit `google-services.json`, the JKS keystore, or passwords to the repository.

## Build
```bash
gradle :admin:assembleDebug :child:assembleDebug
```

APK outputs:
- `admin/build/outputs/apk/debug/admin-debug.apk`
- `child/build/outputs/apk/debug/child-debug.apk`

## Not yet implemented
Real GPS collection, background location service, Android usage-access statistics, FCM notifications, and user-picked media upload are not implemented in this milestone. The current location/media controls store consent preferences only; they do not collect or transmit location or media. Camera/microphone access is not included and will not run covertly.

## Privacy and safety
Pairing is explicit and visible. Child-side sharing controls remain visible and can be turned off. No hidden app mode, covert recording, or silent media collection.
