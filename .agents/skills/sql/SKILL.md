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
- The generated schema version is highest migration number + 1. After changing migrations, run `./gradlew :data:database:generateCommonMainDatabaseSchema` to regenerate the `.db` snapshot in `sqldelight/databases/` (delete any stale higher-numbered snapshots), and `./gradlew :data:database:verifyCommonMainDatabaseMigration` to verify.

## SqlDelight type inference gotchas

Generated Kotlin parameter types are inferred from SQL usage:

- A `CASE WHEN ... END` expression containing a bind parameter can infer the parameter as `Long` even when compared against TEXT columns (e.g. `length(:query)`). Workaround: avoid CASE over bind parameters; express the guard differently (e.g. `SELECT <expr> WHERE <condition>` returns no row when the condition fails, which the DAO can map to null).
- A bind parameter used only in `table MATCH :param` is inferred as non-null `String`. Add `AND :param IS NOT NULL` alongside it to make the generated parameter nullable (`String?`).
- For FTS5 MATCH expressions, quote user input as a phrase with doubled inner quotes (`"` + `query.replace("\"", "\"\"")` + `"`) so fts5 syntax characters (`- : ^ { } ( ) "` etc.) are treated as literal text. The `"column:"phrase` column-filter form breaks the fts5 parser ("unterminated string").

## Testing FTS5 against real data

Copy `musicsearch.db` to `/tmp` first and test there; never mutate the real database. Use a small `python3` script with bound params rather than heredocs in the `sqlite3` CLI — quoting is error-prone on macOS.
