# AGENTS.localplus.md

> Local+ fork overlay. Read this after the upstream `AGENTS.md`. Where the two disagree on fork identity, build inputs, privacy, or release policy, this file wins.

## Fork identity

- Upstream: `HapeLee/legado-with-MD3`.
- Kotlin namespace: `io.legado.app` (do not rename source packages).
- Android application ID: `io.legato.localplus`; debug ID: `io.legato.localplus.debug`.
- Display name: `Legado MD3 Local+`.
- Product identity: `legado-md3-local-plus`.
- Deep links: `legadolp://` is the Local+ scheme. `legado://` and `yuedu://` remain compatibility aliases.
- Default Web port: `18222`; WebSocket port: `18223`.
- Default WebDAV directory: `legado-local-plus`.
- Notification channel IDs use the `localplus_channel_` prefix.
- Firebase analytics and upstream online updates are disabled in this fork.

These facts override the upstream `AGENTS.md` sentence that still describes the upstream application ID.

## Remotes and push policy

- `upstream` is fetch-only. Its push URL must remain `DISABLED`.
- `origin` is the private fork; `public` is the public release repository. Push policy is enforced by the pre-push hook: private `origin` keeps the existing gate, public `public` only accepts fast-forward `main` / `squash-release` branches and new `v*` tags.
- Never commit directly to `main`. Do all development on `localplus/dev1`; release-only branches are `squash-only` and `squash-release`.
- Release flow: squash the current `localplus/dev1` tree into one commit whose parent is the current public `main` tip; push `squash-only` to private `origin` as backup, keep `squash-release` on the same commit, then push `squash-release` to `public` for both `main` and `squash-release`. Pushing `squash-release` triggers `.github/workflows/localplus-release.yml` in the public repository (free Actions) and creates the tag and public GitHub Release. Never commit feature work to release-only branches.
- `scripts/release-publish.ps1` automates the squash/public push flow (`-DryRun`, `-NoPush`, `-Watch`); manual commands remain the fallback.
- Release names use `<localVersion>-upstream-<upstreamVersion>`; the local version is `<major>.<minor+1>.<patch>` derived from the upstream base (e.g. upstream `3.26.34` → `3.27.0-upstream-3.26.34`, with the patch bumped for further local releases on the same upstream); `versionCode = 10000 + RELEASE_N`, where `RELEASE_N` comes from the private release stamp and is carried unchanged to the public release branch.
- A public release build must never recompute `versionCode` from its own commit count; use `release-gate.ps1 -Mirror`.

## Upstream-first development

- Reuse upstream behavior instead of reimplementing it.
- Put new Local+ code in `io.legado.app.localplus` unless a narrow upstream integration point is unavoidable.
- Every changed upstream file must be listed in `docs/upstream-divergence.md` with the reason.
- Keep `main` mergeable with `upstream/main`.
- Do not refactor, reformat, or move upstream code beyond the current slice.

## Build and install

Use the repository scripts rather than ad-hoc commands:

```powershell
pwsh -NoProfile -File scripts/install-agent-profile.ps1
pwsh -NoProfile -File scripts/check-env.ps1
pwsh -NoProfile -File scripts/build-install.ps1 -Mode debug -Product core --dry-run
pwsh -NoProfile -File scripts/build-install.ps1 -Mode debug -Product core
```

Requirements:

- JDK 21 (Temurin).
- Android SDK Platform 37.2 and Build Tools 37.0.0.
- Full Git history; a shallow checkout is rejected for version generation.
- On Windows, `GRADLE_USER_HOME` and the project must be on the same drive because of KSP issue #1079.
- `debug` produces one universal APK signed by the committed debug keystore.
- `release`/`noR8` keep upstream ABI splits; the install script verifies ABI and version code.

## SDD / TDD / BDD

- SDD: `specs/<feature>/spec.md` is the source of truth. Use RFC 2119 keywords, EARS sentences, acceptance criteria, explicit out-of-scope items, and test mappings.
- TDD: write a failing JVM test for pure logic; use instrumented tests for Android behavior. Never claim a test that does not exist.
- BDD: `features/*.feature` documents critical user flows. Every scenario carries a coverage tag and a row in `features/README.md`.
- Do not create duplicate specs or Gherkin scenarios for unchanged upstream features.
- `io.legado.app.localplus.*` has an 80% line-coverage gate; upstream code is measured but not initially gated.

## Privacy gate

- Run `scripts/install-agent-profile.ps1` once per clone.
- Commit hooks cover staged changes, commit messages, merge commits, and pushed ranges.
- `pre-push` refuses `upstream` and unknown remotes, fails closed when visibility cannot be verified, and restricts public pushes to release refs (`main`, `squash-release`, new `v*` tags).
- The local deny list is gitignored and generated from machine account, Git identity, GitHub account, host name, and checkout leaf. Never commit it.
- `scripts/privacy-gate-allow-list.txt` contains path-scoped, exact public URLs and upstream example values. It is not a global term exception: the literal is removed only for the matching path, and the remainder is still checked.
- `scripts/privacy-gate.ps1 -Strict -Pushed -Range HEAD~1..HEAD` is the release-branch gate. `-All` is an audit; do not use its warnings as a release pass.
- Tracked files must not contain real paths, account names, real names, email addresses, tokens, private keys, release keystores, phone numbers, or device serials.
- Only `keystore/debug.keystore` may be committed as a keystore. Release keys stay in local untracked files or CI secrets.
- `BUILD_HOST_HASH` is a hash only; never store the raw host name in BuildConfig or assets.

## Verification and delivery

- Minimum checks: privacy self-test, identity check, focused unit tests, debug assemble, APK identity inspection, and `git diff --check`.
- Report exact commands and real results. Never claim a build passed when it did not.
- `docs/upstream-divergence.md` is updated in the same change as an upstream edit.
