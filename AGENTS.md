# Project rules for OpenCode agents

## Product goal
Build a native Android app (phone, tablet and Android TV-friendly layouts) for browsing and viewing the diafilm collection at https://diafilmy.su/base.php. Replace the site's obsolete Flash viewer with a native viewer. Deliver an installable APK eventually; this repository is a starter, not a finished app.

## Non-negotiable product requirements
1. Browse/search the real site catalogue; load covers lazily; support category/tag filters.
2. Open a film and show its frames in order.
3. Investigate audio/frame relationships before implementing audio. Some films may have one MP3 per frame or a separate audio sequence. Do not claim word-level/timestamp synchronization unless the source actually provides timestamps or equivalent timing metadata.
4. Viewer display modes must remain distinct:
   - `FIT_4_3`: show the entire frame without distortion; unused space is allowed.
   - `FILL_HEIGHT`: preserve aspect ratio, fill viewport height and crop sides if needed.
   - `STRETCH`: independently scale X/Y, intentionally distorting aspect ratio.
5. Controls can be fully hidden. Frame navigation must still work using mouse wheel, touch swipe/tap and keyboard arrows. Long press or a swipe down from the top edge reveals controls. Keep this functional on touch devices and Android TV/keyboard input.
6. Cache catalogue metadata/covers sensibly. Download full film frames/audio only when the user requests offline availability. Do not bulk-download the site.
7. Persist favourites, history, last frame/progress, bookmarks and per-film display override.
8. Theme choices: light, dark, film/beige; consider warm “projection booth” variant after core functionality.
9. Wide-screen 4:3 presentation may optionally use a blurred side background, independently toggleable.
10. Be respectful of site availability, robots/terms and copyright. Do not bypass access controls, anti-bot measures or rate limits.

## Engineering rules
- Never invent endpoints, selectors, URL patterns, metadata, audio timing or site capabilities. Verify against live HTML/network responses and save representative fixtures with source URL and retrieval date.
- Keep site parsing/networking behind a `DiafilmySource` interface. UI and viewer must not depend on HTML selectors.
- Prefer a small, testable HTML parser (Jsoup is already included) until a documented/verified API is found.
- Keep raw site values and normalized app models separate where useful.
- Add parser tests using saved HTML fixtures. Do not make tests depend on live website availability.
- Do not add broad permissions or analytics/telemetry without an explicit product reason.
- Never put credentials, API keys, cookies, private tokens or personal data in source, fixtures or prompts.
- Do not claim a build/test passed unless the command was actually run and its result observed.
- Do not replace frame-linked audio with a generic timer and describe it as synchronized. If a timed slideshow fallback is added, label it clearly as timed playback.
- Avoid speculative refactors. Make focused changes and explain why.
- Keep dependencies minimal; explain new dependencies.
- Do not modify diafilmy.su or attempt to circumvent its restrictions.
- Do not run `sudo apt autoremove` in any Linux setup instructions. Prefer precise, reversible package operations.

## Workflow
1. Read this file and the relevant docs before coding.
2. Inspect the existing code; preserve established architecture.
3. For each task: state assumptions, implement the smallest coherent change, add/update tests, run relevant checks, report exact commands and outcomes.
4. If source research is incomplete, stop at a documented boundary and ask for a targeted decision only when genuinely blocked.
5. Commit only when asked or when the user has explicitly delegated repository commits.

## Model/provider policy
OpenCode models/providers are selected in the user's environment. Do not hard-code Big Pickle, Nemotron or any provider into app code or project configuration. Model availability, free quotas and privacy terms can change; check current provider terms before sending sensitive material. Treat free access as best-effort, not a guaranteed daily allowance.
