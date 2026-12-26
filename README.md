# Pro Guard™
Privacy-first Android parental-control starter project.

## Modules
- `:admin`: parent dashboard UI.
- `:child`: child-device consent and sharing controls.
- GitHub Actions builds separate debug APKs on pushes to `main`.

## Current milestone
This commit provides the two Android application modules, a dark Compose UI foundation, and a CI workflow. It is a starter UI, **not yet a connected parental-control product**. No location, media, microphone, camera, or usage data is collected or transmitted yet.

## Build
```bash
gradle :admin:assembleDebug :child:assembleDebug
```

Expected APK outputs:
- `admin/build/outputs/apk/debug/admin-debug.apk`
- `child/build/outputs/apk/debug/child-debug.apk`

## Next steps
1. Create a Firebase project and register Android apps `com.proguard.admin` and `com.proguard.child`.
2. Add each app's `google-services.json` privately; do not commit credentials.
3. Add Firebase Authentication, Firestore rules, and explicit device-linking consent.
4. Implement user-controlled location sharing, Android usage summaries, and user-selected media sharing.

## Privacy
No covert recording, hidden camera/microphone activation, or silent media collection. Sharing must be visible, opt-in, and stoppable from the child device.
