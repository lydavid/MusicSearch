"""mitmproxy addon for MusicSearch E2E golden-response fixtures.

The E2E flows exercise the app's real networking/parsing code against MusicBrainz.
To make them reliable (no dependence on the live server), responses are recorded
once and replayed from committed golden fixtures under `.maestro/responses/`.

Modes (env `E2E_MODE`):
  serve   (default)  Replay recorded responses. On a cache miss, pass through to
                     the live server and log the miss; if `E2E_STRICT=1`, return
                     a 502 instead so the flow fails loudly.
  record             Pass through to the live server AND record 2xx JSON
                     responses into the store (used by the refresh workflow).

Scope (env `E2E_MB_HOST`, default `musicbrainz.org`):
  Only requests whose host matches are stubbed/recorded. Everything else
  (coverartarchive.org, wikidata, spotify, platform checks, ...) is passed
  through untouched. Set `E2E_MB_HOST=*` to match any host (local testing
  against a custom MusicBrainz instance).

Keying:
  Requests are keyed by exact URL content: path + query parameters sorted
  (so parameter order is irrelevant but `inc=`, `limit=`, `offset=`, `query=`
  etc. all participate). The manifest maps that key to a per-response file.

Store layout (`E2E_RESPONSES_DIR`, default `.maestro/responses`):
  manifest.json                      key -> {file, url, status, recordedAt}
  <slug>-<hash>.json                 one recorded response body per file
"""

from __future__ import annotations

import hashlib
import json
import os
import time
from pathlib import Path
from urllib.parse import parse_qsl, urlencode, urlsplit

from mitmproxy import http

MODE = os.environ.get("E2E_MODE", "serve")
STRICT = os.environ.get("E2E_STRICT", "0") == "1"
RESPONSES_DIR = Path(os.environ.get("E2E_RESPONSES_DIR", ".maestro/responses"))
MANIFEST_PATH = RESPONSES_DIR / "manifest.json"
_HOSTS = [h.strip().lower() for h in os.environ.get("E2E_MB_HOST", "musicbrainz.org").split(",") if h.strip()]
MATCH_ANY = "*" in _HOSTS


def _log(msg: str) -> None:
    print(f"[e2e-mitm] {msg}", flush=True)


def _host_matches(host: str | None) -> bool:
    if not host:
        return False
    host = host.lower()
    if MATCH_ANY:
        return True
    return any(host == h or host.endswith("." + h) for h in _HOSTS)


def _key(flow: http.HTTPFlow) -> str:
    """Exact URL content key: path + sorted query params (host handled by scope)."""
    parts = urlsplit(flow.request.url)
    params = sorted(parse_qsl(parts.query, keep_blank_values=True))
    return parts.path + ("?" + urlencode(params) if params else "")


def _fname(key: str) -> str:
    slug = key.split("?", 1)[0].strip("/").replace("/", "-") or "root"
    digest = hashlib.sha1(key.encode()).hexdigest()[:8]
    return f"{slug}-{digest}.json"


def _load_manifest() -> dict:
    if MANIFEST_PATH.exists():
        try:
            return json.loads(MANIFEST_PATH.read_text())
        except Exception:  # noqa: BLE001 - corrupt manifest; start fresh
            _log(f"warning: could not parse {MANIFEST_PATH}; starting empty")
    return {"version": 1, "responses": {}}


def _save_manifest(manifest: dict) -> None:
    RESPONSES_DIR.mkdir(parents=True, exist_ok=True)
    MANIFEST_PATH.write_text(json.dumps(manifest, indent=2, sort_keys=True) + "\n")


_MANIFEST = _load_manifest()


def request(flow: http.HTTPFlow) -> None:
    if MODE != "serve":
        return  # record mode always passes through
    if not _host_matches(flow.request.host):
        return  # out of scope: untouched
    key = _key(flow)
    entry = _MANIFEST.get("responses", {}).get(key)
    if entry and (RESPONSES_DIR / entry["file"]).exists():
        body = (RESPONSES_DIR / entry["file"]).read_bytes()
        flow.response = http.Response.make(
            int(entry.get("status", 200)),
            body,
            {"Content-Type": "application/json"},
        )
        _log(f"STUB HIT {flow.request.method} {flow.request.url}")
        return
    _log(f"MISS {flow.request.method} {flow.request.url}")
    if STRICT:
        flow.response = http.Response.make(
            502, b'{"error": "golden response miss"}', {"Content-Type": "application/json"}
        )


def response(flow: http.HTTPFlow) -> None:
    if MODE != "record":
        return
    if not _host_matches(flow.request.host):
        return  # out of scope: untouched
    resp = flow.response
    if resp is None or not (200 <= resp.status_code < 300):
        return
    if "json" not in resp.headers.get("content-type", "").lower():
        return  # only record JSON (images/binary pass through, unrecorded)
    key = _key(flow)
    fname = _fname(key)
    RESPONSES_DIR.mkdir(parents=True, exist_ok=True)
    (RESPONSES_DIR / fname).write_bytes(resp.get_content() or b"")
    _MANIFEST.setdefault("responses", {})[key] = {
        "file": fname,
        "url": flow.request.url,
        "status": resp.status_code,
        "recordedAt": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
    }
    _save_manifest(_MANIFEST)
    _log(f"RECORDED {flow.request.method} {flow.request.url} -> {fname}")