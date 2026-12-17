# Release guide

## Prepare a stable revision

Publish tested milestones through the Gradle release task. Keep experiments in a separate worktree or build from an export of the reviewed commit. Never run Gradle during a live debugger or hot swap.

1. Fetch both branches and tags. Check GitHub releases as well as tags. All Minecraft versions share the same tag namespace. Choose a free version and set `mod_version` in `gradle.properties`.
2. Write `docs/releases/<version>.md` in English. Describe what changed, the measured coverage and known failures. Include a `HOW TO TEST:` block with commands and expected results for each feature. The plugin prepends [base.md](releases/base.md). Keep secrets out of the repository. Supply `github.token` as a private Gradle property.
3. Build from a clean source tree with JDK 21, the wrapper and no stale `versions/*/bin` output. Gradle clean alone leaves IDE classes in place. Use a fresh checkout if the working tree has unrelated edits.

```sh
./gradlew :tungsten:clean :1.21.11:clean :1.21.11:build --no-build-cache --max-workers=1
python -m unittest discover -s deploy/runner -p "test_*.py"
```

Check both exit codes. Inspect the final remapped JAR, its Fabric metadata, the nested Tungsten JAR and bytecode for the changes you intend to ship. Use [the checklist](CHECKLIST.md) for checkpoint and adjacent regression tests. Record results in [progress](ai/progress.md) and link the relevant [video reports](VIDEO_REPORTS.md). A successful build alone cannot establish gameplay behaviour.

## Publish and verify

Commit the reviewed files with the owner's Git identity. Push the same commit to `main` and `1.21.11`. Verify both remote heads before publishing. The plugin targets the `1.21.11` branch. The matching Gradle project selects the Minecraft version.

```sh
./gradlew :1.21.11:githubRelease --max-workers=1
gh release view v<version> --json url,tagName,isDraft,isPrerelease,assets
git ls-remote origin refs/heads/main refs/heads/1.21.11 refs/tags/v<version>
```

Replace `<version>` with the value of `mod_version`. Only use the scoped task. It creates the tag and publishes the assets. Do not tag manually, use an unscoped release task or create a release via the CLI. After an interrupted upload, inspect the remote release and tag before retrying.

Verify the tag commit, publication status, release notes, file size and SHA-256 digest of `unionclef-1.21.11-<version>.jar` against the local remapped file. If GitHub omits the digest, download the asset to a separate directory and hash it. The standalone Tungsten asset is for inspection. Install only the UnionClef JAR, which already includes Tungsten. Stop the bench and builders and release the equipment reservation.
