#!/usr/bin/env python3
"""Cloudflare Pages direct-upload for the Weight Loss Group Challenge site.

Durable copy of the deploy recipe (the /tmp copies are wiped on restart).
Usage:
  1. Get a fresh upload JWT first:
     /opt/hatch/bin/cloudflare execute --json-output-file /tmp/cf-upload-token.json \
       --arguments-json '{"code": "async () => { return cloudflare.request({ method: \"GET\", path: `/accounts/${accountId}/pages/projects/weight-loss-group-challenge/upload-token` }); }", "truncate": false}'
  2. python3 scripts/pages-deploy.py
  3. Create the deployment with cloudflare execute (FormData: manifest JSON + branch=main).
     See the deploy notes in README.md.

Auth: the JWT in /tmp/cf-upload-token.json (30 min life). No secrets in this file.
"""
import base64
import json
import os
import sys
import urllib.request

import blake3

DIST = os.path.join(os.path.dirname(__file__), "..", "web", "dist")
B64DIR = "/tmp/pages-b64"


def build_manifest():
    os.makedirs(B64DIR, exist_ok=True)
    manifest, hashes, mime = {}, [], {}
    for root, _, files in os.walk(DIST):
        for f in sorted(files):
            p = os.path.join(root, f)
            rel = os.path.relpath(p, DIST)
            data = open(p, "rb").read()
            ext = os.path.splitext(rel)[1][1:]
            h = blake3.blake3(base64.b64encode(data) + ext.encode("ascii")).hexdigest()[:32]
            manifest["/" + rel] = h
            hashes.append(h)
            open(os.path.join(B64DIR, h), "wb").write(base64.b64encode(data))
            mt = {
                "html": "text/html",
                "css": "text/css",
                "js": "application/javascript",
                "svg": "image/svg+xml",
                "png": "image/png",
                "webmanifest": "application/manifest+json",
            }.get(ext, "application/octet-stream")
            mime[h] = mt
    out = {"manifest": manifest, "hashes": hashes, "mime": mime}
    json.dump(out, open("/tmp/pages-manifest.json", "w"))
    return out


def call(jwt, path, payload):
    req = urllib.request.Request(
        f"https://api.cloudflare.com/client/v4{path}",
        data=json.dumps(payload).encode(),
        headers={"Authorization": f"Bearer {jwt}", "Content-Type": "application/json"},
        method="POST",
    )
    with urllib.request.urlopen(req, timeout=120) as r:
        return json.load(r)


def main():
    tok = json.load(open("/tmp/cf-upload-token.json"))
    jwt = json.loads(tok["content"][0]["text"])["result"]["jwt"]
    man = build_manifest()
    hashes, mime = man["hashes"], man["mime"]
    print("files:", len(hashes))

    print("--- check-missing ---")
    missing = call(jwt, "/pages/assets/check-missing", {"hashes": hashes})
    print(json.dumps(missing)[:600])
    missing_hashes = missing.get("result", hashes)

    print("--- upload", len(missing_hashes), "files ---")
    items = [
        {
            "key": h,
            "value": open(f"/tmp/pages-b64/{h}", "rb").read().decode(),
            "metadata": {"contentType": mime[h]},
            "base64": True,
        }
        for h in missing_hashes
    ]
    up = call(jwt, "/pages/assets/upload", items)
    print(json.dumps(up)[:600])

    print("--- upsert-hashes ---")
    ups = call(jwt, "/pages/assets/upsert-hashes", {"hashes": hashes})
    print(json.dumps(ups)[:600])
    print("DONE")


if __name__ == "__main__":
    main()
