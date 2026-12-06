"""Detect new upstream carrier releases and expose them to the workflow.

Compares the latest stable GitHub release of ByeByeDPI and qWDTT with the pinned
tags in native-transports.lock.json. Writes GITHUB_OUTPUT keys:
  changed, byedpi_tag, byedpi_commit, qwdtt_tag, qwdtt_commit
"""
import json
import os
import sys
import urllib.request

LOCK = "native-transports.lock.json"
UPSTREAM = {
    "byedpi": "romanvht/ByeByeDPI",
    "qwdtt": "SpaceNeuroX/proxy-turn-vk-android",
}


def api(url):
    request = urllib.request.Request(
        url,
        headers={
            "User-Agent": "qbThrone-upstream-watch",
            "Accept": "application/vnd.github+json",
        },
    )
    token = os.environ.get("GITHUB_TOKEN")
    if token:
        request.add_header("Authorization", f"Bearer {token}")
    with urllib.request.urlopen(request, timeout=30) as response:
        return json.load(response)


def latest_stable_tag(repo):
    releases = api(f"https://api.github.com/repos/{repo}/releases?per_page=10")
    for release in releases:
        if not release.get("prerelease") and not release.get("draft"):
            return release["tag_name"]
    raise SystemExit(f"no stable release for {repo}")


def tag_commit(repo, tag):
    """Commit a tag points to, dereferencing annotated tag objects."""
    ref = api(f"https://api.github.com/repos/{repo}/git/ref/tags/{tag}")
    target = ref["object"]
    if target["type"] == "tag":
        annotated = api(target["url"])
        return annotated["object"]["sha"]
    return target["sha"]


def main():
    lock = json.load(open(LOCK, encoding="utf-8"))
    changes = {}
    for name, repo in UPSTREAM.items():
        latest = latest_stable_tag(repo)
        pinned = lock["artifacts"][name].get("tag")
        if latest != pinned:
            changes[name] = (latest, tag_commit(repo, latest))
            print(f"{name}: {pinned} -> {latest}")

    outputs = {"changed": "true" if changes else "false"}
    for name, (tag, commit) in changes.items():
        outputs[f"{name}_tag"] = tag
        outputs[f"{name}_commit"] = commit

    with open(os.environ["GITHUB_OUTPUT"], "a", encoding="utf-8") as out:
        for key, value in outputs.items():
            out.write(f"{key}={value}\n")

    if not changes:
        print("upstream is unchanged")


if __name__ == "__main__":
    sys.exit(main())
