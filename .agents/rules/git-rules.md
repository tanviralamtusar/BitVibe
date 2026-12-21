---
trigger: always_on
---

## Git Rules

### Branch Strategy
```
main          → the only long-lived branch: production (every push touching the app
                publishes a new Android release)
feature/*     → short-lived, branched from main, merged back by PR
fix/*         → short-lived bug fixes, same flow
```

There is no `develop`/staging branch. Remember that a push to `main` ships: the
`Android APK` workflow builds, signs and publishes the APK as the latest GitHub Release.

### Commit Messages
```
feat: add A-B loop fine-tune buttons
fix: keep album art after track change
refactor: extract playlist repository
chore: bump media3 to latest version
docs: describe release signing in README
```

### Workflow
```bash
git checkout main
git pull origin main
git checkout -b feature/sleep-timer
# ... make changes ...
git add .
git commit -m "feat: add sleep timer"
git push origin feature/sleep-timer
# Create PR → CI builds the APK (downloadable from the run) → test it on a phone → merge to main
```

### Versioning
`versionName` in `app/build.gradle.kts` is `MAJOR.MINOR.PATCH`. Every change that reaches `main`
bumps it once, in the same PR, by the biggest kind of change in that PR:

| Change | Example | Bump |
|---|---|---|
| Major feature update (a big new area, a redesign, or a change that breaks how users work) | 1.4.2 → 2.0.0 | MAJOR +1, MINOR and PATCH reset to 0 |
| New minor feature (`feat:`) | 1.4.2 → 1.5.0 | MINOR +1, PATCH reset to 0 |
| Bug fix (`fix:`) | 1.4.2 → 1.4.3 | PATCH +1 |
| No user-visible change (`refactor:`, `chore:`, `docs:`, `ci:`, `test:`) | 1.4.2 → 1.4.2 | none |

- One bump per PR, not per commit: a PR with two features and a fix goes 1.4.2 → 1.5.0.
- A major update's commit uses `feat!:` or has a `BREAKING CHANGE:` footer, so history shows why.
- Never edit `versionCode`: CI sets it from the run number, and the self-updater compares that.
