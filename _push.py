#!/usr/bin/env python3
"""Create the color-blind repo and push all files via GitHub API."""
import base64, json, os, urllib.request, urllib.error, sys

TOKEN = open("/home/linuxuser/agents/client/workspace/projects/app-lock/.tok").read().strip()
OWNER = "noormohammadsiddiki4-byte"
REPO = "color-blind"
API = "https://api.github.com"
ROOT = "/home/linuxuser/agents/client/workspace/projects/color-blind-android"

def req(method, path, data=None):
    url = API + path
    body = json.dumps(data).encode() if data is not None else None
    r = urllib.request.Request(url, data=body, method=method)
    r.add_header("Authorization", "Bearer " + TOKEN)
    r.add_header("Accept", "application/vnd.github+json")
    r.add_header("User-Agent", "cb-uploader")
    if body:
        r.add_header("Content-Type", "application/json")
    try:
        with urllib.request.urlopen(r) as resp:
            return resp.status, json.loads(resp.read().decode() or "{}")
    except urllib.error.HTTPError as e:
        return e.code, json.loads(e.read().decode() or "{}")

# 1. create repo (ignore if exists)
st, resp = req("POST", "/user/repos", {
    "name": REPO,
    "description": "Color Blind — a fast, clean search engine (Android app)",
    "private": False,
    "auto_init": False,
})
print("create repo ->", st, resp.get("message", "OK"))

# 2. push every file
def walk(base):
    out = []
    for dp, dn, fn in os.walk(base):
        if ".git" in dp:
            continue
        for f in fn:
            full = os.path.join(dp, f)
            rel = os.path.relpath(full, base)
            out.append((full, rel))
    return out

files = walk(ROOT)
ok = 0
for full, rel in files:
    with open(full, "rb") as fh:
        content = base64.b64encode(fh.read()).decode()
    st, ex = req("GET", f"/repos/{OWNER}/{REPO}/contents/{rel}")
    payload = {"message": "Add " + rel, "content": content, "branch": "main"}
    if st == 200 and "sha" in ex:
        payload["sha"] = ex["sha"]
    st, resp = req("PUT", f"/repos/{OWNER}/{REPO}/contents/{rel}", payload)
    print(f"{rel} -> {st} {resp.get('message','OK')}")
    if st in (200, 201):
        ok += 1

print(f"\n{ok}/{len(files)} files uploaded")
