This is a Kotlin Multiplatform project.

Use `./gradlew data:database:generateSqlDelightInterface` after changing `.sq` files.

Use `./gradlew :data:database:verifyCommonMainDatabaseMigration` after changing `.sqm` files.

Use `./gradlew detektMetadataCommonMain` after changing common source set.

Run `./gradlew check`, `./gradlew konsist-test:test --rerun-tasks`, and `./gradlew :android:app:assembleFDroidDebug` before reporting done.

## Testing & Gradle facts

- Repository tests live in `data/repository/src/jvmTest` (not `commonTest`).
- Don't bother rerecording paparazzi snapshots. When we push, CI will rerecord them.
- Capture Gradle exit codes with `./gradlew <task> > /tmp/x.log 2>&1; echo $?`. Never judge success through a pipe (e.g. `| tail`): `$?` then reports the pipe's last command, not Gradle.

## Suspect stale build state first

If a compile error or test failure looks impossible — unresolved references in generated SqlDelight code under `data/database/build/generated/`, or a snapshot test that passes in isolation but fails in a full run — run `./gradlew clean` and retry before investigating deeper. Stale generated sources or poisoned build-cache entries cause these; see the `sql` skill for cache troubleshooting.

## Checking whether a failure is pre-existing

Only after `./gradlew clean` fails to fix it: stash your changes (`git stash push -u`), run the exact failing task on the clean tree, then `git stash pop`. If it still fails, the failure is pre-existing and unrelated to your change.
