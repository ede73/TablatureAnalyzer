# Android Internal testing releases

Android releases are manual, two-step operations. There is no push, merge, schedule, or automatic publish trigger. Both workflows are restricted to the Google Play **Internal testing** track.

## Build, review, then publish

1. In GitHub, open **Actions → Build Android AAB → Run workflow** from `main`. Choose `main` or another app source ref that has already been merged into `main`.
2. Wait for the build to finish successfully. The run uploads `tabanalyzer-android-release-<run-id>`, containing the signed `androidApp-release.aab` and `provenance.json`. Review the run's source SHA and AAB SHA-256. The artifact is retained for 90 days.
3. When ready to release that exact build, open **Actions → Publish Android AAB to Internal testing → Run workflow** from `main` and enter the successful build run ID.
4. The publish workflow confirms the selected run came from the successful manual build workflow on `main`, checks the package and Internal track provenance, verifies the AAB checksum and signature, then uploads that artifact to Internal testing. It does not rebuild the app.

Builds use version code `1,000,000 + GitHub build workflow run number` and version name `1.0.<run number>`. The first bundle may need to be uploaded manually in Play Console. That does not prevent later workflow builds; choose a build run ID only after deciding which exact artifact to publish.

## GitHub configuration

The release workflows use the `android-internal-testing` Actions environment and repository variable `TABANALYZER_ANDROID_RELEASE_ALLOWED_ACTORS`, a JSON array of GitHub usernames. Both the dispatching user and triggering actor must be in the allowlist. Configure these environment secrets:

| Secret | Used by | Value |
| --- | --- | --- |
| `TABANALYZER_UPLOAD_KEYSTORE_BASE64` | Build | Base64-encoded Android upload keystore |
| `TABANALYZER_UPLOAD_STORE_PASSWORD` | Build | Keystore password |
| `TABANALYZER_UPLOAD_KEY_ALIAS` | Build | Upload key alias |
| `TABANALYZER_UPLOAD_KEY_PASSWORD` | Build | Upload key password |
| `TABANALYZER_PLAY_SERVICE_ACCOUNT_JSON` | Publish | Google service-account JSON contents |

Keep the upload keystore and service-account JSON out of source control and logs. Preserve a secure offline keystore backup. The publisher service account has app-scoped app/release viewing and the Play Console **Release apps to testing tracks** permission for Tablature Analyzer. Play Console groups Internal, closed, and open testing under this permission, so it cannot technically be limited to Internal at the account-permission layer. The GitHub publish workflow is hard-coded to `track: internal`; it has no track input. The service account has no Production release permission, account administration, payments, tester-list management, or access to unrelated apps.

## Current setup state

The Play Console app record is `org.tablatureanalyzer`; the Internal testing track and tester list exist. A signed API 36 AAB with version code 2 has been built locally for the owner's initial manual upload. The CI upload-signing secrets and actor allowlist variable are configured. A dedicated service account in the `tablatureanalyzer-play-2026` Cloud project has the Android Publisher API enabled and app-scoped Play access. Its JSON key is stored in the macOS login Keychain and as the GitHub `TABANALYZER_PLAY_SERVICE_ACCOUNT_JSON` environment secret; no key file is retained in the repository or local signing directory. The build workflow signs and stores the AAB artifact only. The separate publish workflow validates that exact artifact and uploads it to Internal testing only when manually dispatched.

The Play Console app creation flow had automatic protection enabled, which adds an installer check and may affect sideloaded builds; review that setting in Play Console if it matters to testing.

References: [Android Publisher API getting started](https://developers.google.com/android-publisher/getting_started) and [Play Console user permissions](https://support.google.com/googleplay/android-developer/answer/9844686?hl=en).
