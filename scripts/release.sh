#!/usr/bin/env bash
set -euo pipefail

cd "$(git rev-parse --show-toplevel)"

fail() {
  echo "Release blocked: $*" >&2
  exit 1
}

[[ "$(git branch --show-current)" == main ]] || fail "check out main first"
[[ -z "$(git status --porcelain --untracked-files=normal)" ]] || fail "main has uncommitted or untracked changes"

remote="$(git config --get branch.main.remote)" || fail "main has no configured upstream remote"
merge_ref="$(git config --get branch.main.merge)" || fail "main has no configured upstream branch"
[[ "$remote" != "." && "$merge_ref" == refs/heads/main ]] || fail "main must track a remote main branch"
remote_head="$(git ls-remote --exit-code --heads "$remote" refs/heads/main | cut -f1)" || fail "cannot read remote main"
[[ "$(git rev-parse HEAD)" == "$remote_head" ]] || fail "main is not synchronized with its upstream"

month="$(date +%Y.%m)"
remote_tags="$(git ls-remote --tags --refs "$remote")" || fail "cannot read remote tags"
local_tags="$(git tag --list "$month.*")"
number="$(
  printf '%s\n%s\n' "$local_tags" "$remote_tags" |
    awk -v prefix="$month." '
      {
        tag = $NF
        sub(/^refs\/tags\//, "", tag)
        if (index(tag, prefix) != 1) next
        suffix = substr(tag, length(prefix) + 1)
        if (suffix ~ /^[1-9][0-9]*$/ && suffix + 0 > max) max = suffix + 0
      }
      END { printf "%.0f", max + 1 }
    '
)"
version="$month.$number"

echo "Preparing release $version"
./mvnw -B org.codehaus.mojo:versions-maven-plugin:2.18.0:set \
  -DnewVersion="$version" -DgenerateBackupPoms=false -DprocessAllModules=true

python3 - "$version" <<'PY'
import sys
import xml.etree.ElementTree as ET

version = sys.argv[1]
ns = {"m": "http://maven.apache.org/POM/4.0.0"}
root = ET.parse("pom.xml").getroot()
app = ET.parse("app/pom.xml").getroot()
client = ET.parse("paperless-ngx-client/pom.xml").getroot()
checks = [
    root.findtext("m:version", namespaces=ns),
    app.findtext("m:parent/m:version", namespaces=ns),
    client.findtext("m:parent/m:version", namespaces=ns),
]
checks.extend(
    dependency.findtext("m:version", namespaces=ns)
    for dependency in app.findall("m:dependencies/m:dependency", ns)
    if dependency.findtext("m:artifactId", namespaces=ns) == "paperless-ngx-client"
)
if len(checks) != 4 or any(value != version for value in checks):
    sys.exit("Release blocked: Maven did not update all reactor versions; inspect the POM changes.")
PY

git add -- pom.xml app/pom.xml paperless-ngx-client/pom.xml
git commit -m "build: release v$version" -m "Co-authored-by: Copilot App <223556219+Copilot@users.noreply.github.com>"
git tag "$version"
if ! git push --atomic "$remote" HEAD:refs/heads/main "refs/tags/$version:refs/tags/$version"; then
  echo "Release commit and tag remain local; inspect them and the remote before retrying." >&2
  exit 1
fi
echo "Release $version pushed successfully."
