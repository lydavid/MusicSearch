# E2E golden responses

Committed MusicBrainz responses replayed during the Maestro E2E runs so the
`Test E2E` workflow does not depend on the live `musicbrainz.org` server
(timeouts / 5xx / rate limits from outside our control have made the E2E job
flaky).

The app is byte-identical to production — interception happens at the network
level via [mitmproxy](https://mitmproxy.org/) on the CI runner, so the real
HTTP / JSON-parsing / rendering code paths are exercised. See
`.maestro/mitm/addon.py` for the interception logic and
`.github/workflows/test-e2e.yml` (serve mode) /
`.github/workflows/e2e-record-responses.yml` (record mode) for wiring.

## Layout

```
.maestro/responses/
  manifest.json                 key -> { file, url, status, recordedAt }
  <slug>-<hash>.json            one recorded response body per file
```

- **Key** = exact request URL *content*: the path plus query parameters sorted
  (parameter order is irrelevant, but `inc=`, `limit=`, `offset=`, `query=`, …
  all participate). This is what the addon matches on.
- **File name** = a slug of the path plus an 8-char SHA-1 of the key, so
  different queries against the same endpoint never collide.
- Only `2xx` JSON responses from the MusicBrainz host are stored. Everything
  else (`coverartarchive.org`, Wikidata, Spotify, image bytes, platform
  checks, …) is passed through untouched and never recorded.

## Refreshing

Responses are refreshed by `.github/workflows/e2e-record-responses.yml`
(monthly cron + manual `workflow_dispatch`). It runs the same `.maestro/pr`
flows against **live** MusicBrainz in record mode, commits the captured
responses, and opens a pull request for review. Merge the PR and the next
`Test E2E` run will replay the fresh data.

To refresh locally:

```sh
E2E_MODE=record E2E_MB_HOST=musicbrainz.org \
  mitmdump --listen-port 8080 -s .maestro/mitm/addon.py &
# point the device/emulator at the proxy, install the mitmproxy CA, then run:
maestro test .maestro/pr
```

## Serve mode (what `Test E2E` does)

`E2E_MODE=serve` (the default) replays a recorded response on an exact-key hit.
On a miss it **passes through to the live server and logs the miss** by default,
so an incomplete store never breaks a run — it just behaves like the old
live-only flow for the missing URLs. Set `E2E_STRICT=1` to turn misses into a
hard `502` (fails the flow loudly) once the store is known-complete.

## Notes / gotchas

- The app **caches search results in its local DB**: a repeated identical query
  is served from cache and never hits the network. On CI this is a non-issue
  (fresh AVD per run), but it means a flow only exercises the network the first
  time it runs a given query.
- Maestro's plain-string `assertVisible` is an **exact match** against the
  rendered node text. Artist rows render as `Name (disambiguation)` in a single
  node, so assertions must include the disambiguation (or use a regex).