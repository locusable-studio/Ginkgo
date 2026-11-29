import argparse
from collections import defaultdict
from datetime import datetime, timedelta, timezone
import json
import os
import re
import subprocess

DAY_ZONE = timezone(timedelta(hours=8))
VERSION = r"v[0-9]+\.[0-9]+\.[0-9]+"
MARKER = "<!-- ginkgo-daily-release -->"
SECTION = re.compile(rf"^#{{1,2}} ({VERSION}) {re.escape(MARKER)}\n", re.MULTILINE)


def api(repo, suffix="", *, method="GET", paginate=False, body=None):
    args = ["gh", "api", "--method", method]
    if paginate:
        args += ["--paginate", "--slurp"]
    if body is not None:
        args += ["--input", "-"]
    args.append(f"repos/{repo}/releases{suffix}")
    result = subprocess.run(args, input=None if body is None else json.dumps(body),
                            text=True, stdout=subprocess.PIPE, check=True)
    return json.loads(result.stdout) if result.stdout else None


def version(tag):
    return tuple(map(int, tag[1:].split(".")))


def note_content(body):
    body = body.strip()
    heading, _, rest = body.partition("\n")
    if heading.rstrip() == "## What's new":
        body = rest.strip()
    lines = []
    fence = ""
    for line in body.splitlines():
        marker = re.match(r"^ {0,3}(`{3,}|~{3,})(.*)$", line)
        if marker:
            if not fence:
                fence = marker[1]
            elif marker[1].startswith(fence) and not marker[2].strip():
                fence = ""
        elif not fence:
            line = re.sub(r"^( {0,3})#{1,2}(?=[ \t])", r"\1###", line)
        lines.append(line)
    return "\n".join(lines)


def release_notes(release):
    tag, body = release["tag_name"], (release["body"] or "").strip()
    if MARKER not in body:
        note = note_content(body)
        if not note:
            raise ValueError(f"Missing release notes for {tag}")
        return {tag: note}
    sections = list(SECTION.finditer(body))
    if not sections or sections[0].start() != 0 or len(sections) != body.count(MARKER):
        raise ValueError(f"Malformed consolidated notes for {tag}")
    notes = {}
    for index, section in enumerate(sections):
        end = sections[index + 1].start() if index + 1 < len(sections) else len(body)
        member = section[1]
        note = note_content(body[section.end():end])
        if member in notes or not note:
            raise ValueError(f"Duplicate or empty notes for {member} in {tag}")
        notes[member] = note
    if tag not in notes:
        raise ValueError(f"Consolidated notes for {tag} omit its own version")
    return notes


def format_notes(notes):
    tags = sorted(notes, key=version, reverse=True)
    body = "\n\n".join(f"## {tag} {MARKER}\n\n{notes[tag]}" for tag in tags) + "\n"
    return tags, body


def asset_signature(release):
    return sorted((asset["id"], asset["name"], asset["state"], asset["size"],
                   asset["browser_download_url"], asset.get("digest")) for asset in release["assets"])


def check_assets(release, *, keep):
    tag = release["tag_name"]
    apk = f"Ginkgo-{tag[1:]}.apk"
    assets = release["assets"]
    names = sorted(asset["name"] for asset in assets)
    if (names != [apk, "update.json"] and (keep or names != [apk])) or any(
        asset["state"] != "uploaded" or asset["size"] <= 0 for asset in assets
    ):
        raise ValueError(f"Unexpected release assets for {tag}")
    if not keep and release.get("immutable"):
        raise ValueError(f"Cannot remove immutable release {tag}")


def plan_for_tag(releases, latest_id, tag):
    days = defaultdict(list)
    for release in releases:
        if (release["draft"] or release["prerelease"] or not release["published_at"]
                or not re.fullmatch(VERSION, release["tag_name"])):
            continue
        published = datetime.fromisoformat(release["published_at"].replace("Z", "+00:00"))
        days[published.astimezone(DAY_ZONE).date()].append((published, release["id"], release))

    for day, entries in days.items():
        if not any(release["tag_name"] == tag for _, _, release in entries):
            continue
        keep, *remove = [release for _, _, release in sorted(entries, reverse=True)]
        if keep["tag_name"] != tag:
            raise ValueError(f"{tag} is not the last published stable release on {day}")
        if not remove:
            return None
        if any(release["id"] == latest_id for release in remove):
            raise ValueError(f"Consolidating {day} would remove the current Latest release")
        check_assets(keep, keep=True)
        notes = release_notes(keep)
        for release in remove:
            check_assets(release, keep=False)
            for member, note in release_notes(release).items():
                if notes.setdefault(member, note) != note:
                    raise ValueError(f"Conflicting release notes for {member}")
        tags, body = format_notes(notes)
        return day, keep, remove, tags, body
    raise ValueError(f"No published stable release found for {tag}")


def verify_release(repo, release, body):
    fresh = api(repo, f"/{release['id']}")
    keys = ("id", "tag_name", "published_at", "draft", "prerelease", "immutable")
    if (any(fresh.get(key) != release.get(key) for key in keys)
            or fresh["body"] != body or asset_signature(fresh) != asset_signature(release)):
        raise ValueError(f"Release {release['tag_name']} changed or did not save as expected")


def consolidate(repo, *, tag, apply):
    pages = api(repo, "?per_page=100", paginate=True)
    latest = api(repo, "/latest")
    plan = plan_for_tag((release for page in pages for release in page), latest["id"], tag)
    if plan is None:
        print(f"{tag}: no earlier stable releases on its UTC+8 publication day")
        return
    day, keep, remove, tags, body = plan
    removed = ", ".join(release["tag_name"] for release in remove)
    print(f"{day} UTC+08:00: keep {tag}; notes {', '.join(tags)}; remove {removed}", flush=True)
    if not apply:
        return
    verify_release(repo, keep, keep["body"])
    for release in remove:
        verify_release(repo, release, release["body"])
    if keep["body"] != body:
        api(repo, f"/{keep['id']}", method="PATCH", body={"body": body})
        verify_release(repo, keep, body)
    for release in remove:
        api(repo, f"/{release['id']}", method="DELETE")


def main():
    parser = argparse.ArgumentParser(description="Consolidate stable releases on a tag's UTC+8 publication day.")
    parser.add_argument("--repo", default=os.environ.get("GITHUB_REPOSITORY"))
    parser.add_argument("--tag", required=True, help="New stable release to keep.")
    parser.add_argument("--apply", action="store_true", help="Update release notes and delete superseded releases for this day.")
    args = parser.parse_args()
    if not args.repo:
        parser.error("--repo or GITHUB_REPOSITORY is required")
    try:
        consolidate(args.repo, tag=args.tag, apply=args.apply)
    except (ValueError, subprocess.CalledProcessError) as error:
        raise SystemExit(str(error)) from error


if __name__ == "__main__":
    main()
