# Firebase setup for Pro Guard

Register two Android apps in the same Firebase project:

- Admin application ID: `com.proguard.admin`
- Child application ID: `com.proguard.child`

Download the matching `google-services.json` for each app. Place them locally at:

- `admin/google-services.json`
- `child/google-services.json`

These files are ignored by Git. Do not commit them to this public repository.

## GitHub Actions configuration

For cloud builds, add two GitHub Actions repository secrets:

- `ADMIN_GOOGLE_SERVICES_JSON_B64`: base64 encoding of the Admin JSON file.
- `CHILD_GOOGLE_SERVICES_JSON_B64`: base64 encoding of the Child JSON file.

Linux/macOS encoding command:
`base64 -w 0 admin/google-services.json` (on macOS use `base64 admin/google-services.json | tr -d '\n'`).

Then workflow jobs can decode the secrets into the two module paths before Gradle runs.

## Firebase console

Enable Authentication (Email/Password for parent accounts) and Cloud Firestore. Use restrictive Firestore Security Rules: users may read/write only their own account and explicitly linked devices. Never use public read/write rules.

This commit adds Firebase SDK dependencies only. Authentication screens, device pairing, database schema/rules, and data synchronization are the next implementation milestones. No personal data is collected by this setup alone.
