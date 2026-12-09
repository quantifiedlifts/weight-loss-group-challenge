#!/usr/bin/env python3
"""Create a Cloudflare Pages deployment from /tmp/pages-manifest.json.

Durable copy — the earlier /tmp/cf-deploy.py was wiped on VM restart.
Usage (after scripts/pages-deploy.py has uploaded assets):
  python3 scripts/cf-deploy.py
Prints the deployment id + URL, or the API error.
"""
import json
import subprocess
import sys

MANIFEST_FILE = "/tmp/pages-manifest.json"
ACCOUNT_ID = "e36b660d397dbaac795aa87bddb11066"
PROJECT = "weight-loss-group-challenge"

man = json.load(open(MANIFEST_FILE))
manifest = man["manifest"]

js = (
    "async () => {"
    " const fd = new FormData();"
    " fd.append('manifest', JSON.stringify(%s));"
    " fd.append('branch', 'main');"
    " return cloudflare.request({ method: 'POST',"
    "  path: `/accounts/%s/pages/projects/%s/deployments`, body: fd });"
    "}"
    % (json.dumps(manifest), ACCOUNT_ID, PROJECT)
)

r = subprocess.run(
    ["/opt/hatch/bin/cloudflare", "execute", "--arguments-json",
     json.dumps({"code": js, "truncate": False})],
    capture_output=True, text=True, timeout=180,
)
print(r.stdout[-3000:])
print(r.stderr[-1000:], file=sys.stderr)
