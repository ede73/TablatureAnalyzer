# Android Internal testing releases

The Android release workflow is manual and restricted to Google Play's **Internal testing** track. It has no Production, closed testing, or open testing path. The workflow definition must be dispatched from `main`; its `source_ref` input independently chooses the app commit to build.

## Operations

Run **Actions → Android Internal release → Run workflow** from `main`. The selected `source_ref` must point to a commit already merged into `main`:

- `build_verify`: build and verify a signed AAB from `source_ref`, then retain the AAB and provenance for 90 days. It does not contact Play.
- `build_and_publish_internal`: use Gradle Play Publisher to choose an available version code and publish the newly built AAB to Internal.
- `publish_existing_internal`: upload the exact AAB from a prior successful run, identified by its workflow run ID. The workflow verifies the artifact checksum and signature before upload. Use this when the first app bundle must be uploaded manually in Play Console.

Each build assigns a monotonically increasing CI version code (`1,000,000 + workflow run number`) and a `1.0.<run number>` version name. For Play uploads, Gradle Play Publisher's `AUTO` strategy selects an available version code. Releases are serialized so two Play edits cannot race.

## GitHub configuration

Create the `android-internal-testing` Actions environment and configure these **environment secrets**:

| Secret | Value |
| --- | --- |
| `TABANALYZER_UPLOAD_KEYSTORE_BASE64` | Base64-encoded Android upload keystore |
| `TABANALYZER_UPLOAD_STORE_PASSWORD` | Keystore password |
| `TABANALYZER_UPLOAD_KEY_ALIAS` | Upload key alias |
| `TABANALYZER_UPLOAD_KEY_PASSWORD` | Upload key password |
| `TABANALYZER_PLAY_SERVICE_ACCOUNT_JSON` | Google service-account JSON contents |

Add this **repository variable** as a JSON array of GitHub usernames allowed to dispatch releases, for example `["release-owner"]`. The workflow checks both the dispatching user and the actor who initiated the run. Do not put credentials in repository variables.

Use a dedicated upload key and preserve a secure offline backup. Give the Play service account app-level access to view app information and release to the **Internal testing** track only. Do not grant Production, closed testing, open testing, account administration, payments, or unrelated app access. Never commit or paste the keystore or JSON key into chat or source control.

## Play Console owner setup

The **Tablature Analyzer** app record with package name `org.tablatureanalyzer` now exists in the user's existing Play Console developer account. The app-creation form had automatic protection enabled, which adds an installer check and may affect sideloaded builds; review that setting in Play Console before uploading a bundle.

The Internal testing track and tester email list are set up, and Play shows **Select testers** complete. Keep using this existing list; no duplicate list is needed. The remaining track checklist item is to create and roll out an Internal release.

Then complete these account-owner actions:

1. Create or select a Google Cloud project and enable the Google Play Android Developer API.
2. Create a dedicated service account, download its JSON key, and grant it app-level access in Play Console for app information and Internal testing releases only.
3. Create and back up the upload keystore. Configure the five environment secrets above and the actor allowlist variable.
4. If Play requires the first bundle through the Console UI, run `build_verify`, download its `tabanalyzer-android-release-<run-id>` artifact, and complete the initial Internal release in Play Console. That AAB's version code is then consumed; publish future updates with `build_and_publish_internal`, which builds a new bundle and asks Play for the next available version code. Use `publish_existing_internal` only for a previously built AAB that has not already been uploaded to Play.

Do not dispatch a Play upload until API access, signing credentials, and the GitHub environment are ready. The app record exists, but no app bundle has been uploaded or published by this setup task.

References: [Play Console create and set up an app](https://support.google.com/googleplay/android-developer/answer/9859152), [Android Publisher API getting started](https://developers.google.com/android-publisher/getting_started), and [Gradle Play Publisher](https://github.com/Triple-T/gradle-play-publisher).
