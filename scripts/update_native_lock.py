"""Update pinned carriers and start a new beta version.

Reads BYEDPI_TAG/BYEDPI_COMMIT and QWDTT_TAG/QWDTT_COMMIT from the environment
(only the changed ones), recomputes the SHA-256 of every pinned binary and bumps
VERSION_CODE/VERSION_NAME in nb4a.properties. Prints the new version name.
"""
import hashlib
import json
import os
import re

LOCK = "native-transports.lock.json"
PROPERTIES = "nb4a.properties"
JNI = os.path.join("app", "src", "main", "jniLibs")


def sha256(path):
    digest = hashlib.sha256()
    with open(path, "rb") as source:
        for chunk in iter(lambda: source.read(1 << 20), b""):
            digest.update(chunk)
    return digest.hexdigest()


def main():
    lock = json.load(open(LOCK, encoding="utf-8"))
    updated = []

    for name in ("byedpi", "qwdtt"):
        tag = os.environ.get(f"{name.upper()}_TAG")
        commit = os.environ.get(f"{name.upper()}_COMMIT")
        if not tag:
            continue
        entry = lock["artifacts"][name]
        entry["tag"] = tag
        entry["commit"] = commit
        for relative in list(entry["files"]):
            target = os.path.join(JNI, relative)
            if not os.path.isfile(target):
                raise SystemExit(f"missing carrier binary: {relative}")
            entry["files"][relative] = sha256(target)
        updated.append(f"{name} {tag}")

    if not updated:
        raise SystemExit("no carrier changed")

    with open(LOCK, "w", encoding="utf-8") as out:
        json.dump(lock, out, indent=2, ensure_ascii=False)
        out.write("\n")

    lines = open(PROPERTIES, encoding="utf-8").read().splitlines()
    values = dict(line.split("=", 1) for line in lines if "=" in line)
    version_code = int(values["VERSION_CODE"]) + 1
    version_name = values["VERSION_NAME"]
    match = re.search(r"qb\.(\d+)$", version_name)
    if match:
        version_name = version_name[: match.start()] + f"qb.{int(match.group(1)) + 1}"
    else:
        version_name = f"{version_name}-beta"

    rewritten = []
    for line in lines:
        if line.startswith("VERSION_CODE="):
            rewritten.append(f"VERSION_CODE={version_code}")
        elif line.startswith("VERSION_NAME="):
            rewritten.append(f"VERSION_NAME={version_name}")
        else:
            rewritten.append(line)
    with open(PROPERTIES, "w", encoding="utf-8", newline="\n") as out:
        out.write("\n".join(rewritten) + "\n")

    print(f"updated: {', '.join(updated)}")
    print(f"version: {version_name} ({version_code})")


if __name__ == "__main__":
    main()
