# Version file format

The update check reads **one small text file** hosted anywhere over HTTPS
(raw.githubusercontent.com, GitHub Pages, your server...).

Two layouts are used in the wild:

```
updatedVersion/updatedVersionCode.ver          (inside the app repo - RiPlay)
updates/VersionCode-<AppName>.ver              (central updates repo - CentralUpdates)
```

## Grammar

Blank lines are ignored. Lines starting with `#` or `//` are comments.

### 1. Key/value (recommended)

```ini
versionCode=118
versionName=0.8.9
product=RiPlay
notes=Bug fixes and new player UI
```

Aliases:

| Value | Accepted keys |
|---|---|
| version code | `versionCode`, `version_code`, `code` |
| version name | `versionName`, `version_name`, `version`, `name` |
| product | `product`, `productName`, `product_name`, `app` |
| notes | `notes`, `releaseNotes`, `release_notes`, `changelog` |

`\n` inside a value is turned into a newline (useful for multi-line notes on a
single line). If at least a code or a name is present the key/value layout wins
over the legacy line.

### 2. Legacy one-liner

```
<versionCode>-<versionName>-<productName>
```

Examples:

```
117-0.8.8-RiPlay          -> code=117, name=0.8.8,   product=RiPlay
43-v0.0.43-Ri             -> code=43,  name=0.0.43,  product=Ri
117-0.8.9-rc.1-RiPlay     -> code=117, name=0.8.9-rc.1, product=RiPlay
1.4.0                     -> code=0,   name=1.4.0   (name-only, semantic compare)
```

The **first** segment is the code and the **last** one is the product, so
hyphens inside the version name are preserved. A product containing `-` is not
supported by the legacy line: use the key/value layout in that case.

### 3. Flat JSON

```json
{
  "versionCode": 118,
  "versionName": "0.8.9",
  "product": "RiPlay",
  "notes": "Bug fixes"
}
```

Same keys/aliases as the key/value layout. Nested JSON is not required nor
parsed: keep the version fields at the top level (extra fields are ignored).

## Comparison

1. If the remote **and** the installed version both have a versionCode > 0,
   the code decides (`remote.code > local.code`).
2. Otherwise the version names are compared segment by segment (split on `.`):
   numeric segments are compared numerically (`1.10.0 > 1.9.9`). A numeric
   segment wins over a non-numeric one, so `1.0.0` is newer than `1.0.0-rc1`.

The leading `v` of a version name is ignored (`v0.8.9` == `0.8.9`).

## Update the file from CI

Example GitHub Actions step (release workflow, after the artifacts are
published):

```yaml
- name: Publish update feed
  env:
    VERSION_CODE: ${{ github.run_number }}
    VERSION_NAME: ${{ github.ref_name }}   # e.g. v0.8.9
  run: |
    FILE=updatedVersion/updatedVersionCode.ver
    NAME="${VERSION_NAME#v}"
    printf '%s-%s-%s\n' "$VERSION_CODE" "$NAME" "RiPlay" > "$FILE"
    git config user.name  "github-actions"
    git config user.email "github-actions@github.com"
    git add "$FILE"
    git commit -m "chore(update): $NAME"
    git push
```

For the central repository, write `updates/VersionCode-<App>.ver` instead.

## Caching

GitHub raw and CDNs may cache the file. `UpdateConfig(cacheBusting = true)`
(the default) appends `?t=<timestamp>` to the check URL. On the server side,
serve the file with `Cache-Control: no-cache`.
