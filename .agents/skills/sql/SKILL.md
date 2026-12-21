---
name: sql
description: Use this when working with SQL, or sqldelight (.sq, .sqm files)
---

# SQL

When making SQL changes, use sqlite3 to test against real `musicsearch.db` database in project directory root.
If file does not exist, or is outdated, run `adb shell "run-as io.github.lydavid.musicsearch.debug cat /data/data/io.github.lydavid.musicsearch.debug/databases/musicsearch.db" > musicsearch.db`.

If a compile error references generated SqlDelight code under `data/database/build/generated/` with no `.sq` changes, the generated sources are stale: run `./gradlew clean` and recompile.
If the errors persist after `clean` (or after adding/removing a `.sqm` file), a stale Gradle build-cache entry is being restored. Find and delete the poisoned entries:

```sh
cd ~/.gradle/caches/build-cache-1
for f in *; do
  tar tf "$f" 2>/dev/null | grep -q "generateCommonMainDatabaseInterface" && echo "$f"
done
# inspect before deleting: tar xf <hash> -O METADATA | strings | grep identity
```

Then `./gradlew clean` and rebuild. (The cache can contain outputs from an old generated package name, e.g. `ly/david/musicsearch/data/database/` instead of `lydavidmusicsearchdatadatabase/`, which shadow the fresh output and cause bogus "Unresolved reference" errors.)

## Migrations (.sqm)

- The new migration file number must be 1 higher than the current highest numbered `.sqm` in `data/database/src/commonMain/sqldelight/migrations/`. Don't worry about gaps in the numbering.
- Never generate these db files locally. An automated task will do it after the changes reach `main` branch.
- Run `./gradlew :data:database:verifyCommonMainDatabaseMigration` to verify migration.

## SqlDelight type inference gotchas

Generated Kotlin parameter types are inferred from SQL usage:

- A `CASE WHEN ... END` expression containing a bind parameter can infer the parameter as `Long` even when compared against TEXT columns (e.g. `length(:query)`). Workaround: avoid CASE over bind parameters; express the guard differently (e.g. `SELECT <expr> WHERE <condition>` returns no row when the condition fails, which the DAO can map to null).
- A bind parameter used only in `table MATCH :param` is inferred as non-null `String`. Add `AND :param IS NOT NULL` alongside it to make the generated parameter nullable (`String?`).
- For FTS5 MATCH expressions, quote user input as a phrase with doubled inner quotes (`"` + `query.replace("\"", "\"\"")` + `"`) so fts5 syntax characters (`- : ^ { } ( ) "` etc.) are treated as literal text. The `"column:"phrase` column-filter form breaks the fts5 parser ("unterminated string").

## Testing FTS5 against real data

Copy `musicsearch.db` to `/tmp` first and test there; never mutate the real database. Use a small `python3` script with bound params rather than heredocs in the `sqlite3` CLI — quoting is error-prone on macOS.

## Listen aggregation queries

Any SQL that aggregates listens (e.g. `MAX(listen.listened_at_ms) AS last_listened_at`, listen counts) must filter soft-deleted listens: include `AND listen.deleted_at_ms IS NULL` in the join. The unknown-listens sentinel is `UNKNOWN_LISTENS_FLAG = -1L` (`data/database/src/commonMain/kotlin/ly/david/musicsearch/data/database/Constants.kt`).

## Applying bulk edits to .sq files

Apply bulk/mechanical edits via assertion-checked scripts (e.g. `python3`): count occurrences of the target text before and after replacing, and assert the expected count. Raw string replacement has produced duplicate-column bugs before. After editing, regenerate (`./gradlew data:database:generateSqlDelightInterface`) and grep the generated output to confirm the change landed as expected (e.g. `grep -c "last_listened_at" data/database/build/generated/sqldelight/code/Database/commonMain/lydavidmusicsearchdatadatabase/ReleaseQueries.kt`).
