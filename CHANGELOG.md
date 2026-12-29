# Changelog

## v0.1.12 - Photo-wall rendering and bitmap lifetime

### Changed

- Allow brightness down to 0.0 for the ambient-light range and manual day/evening/night values, including persistence and applying window brightness. Keep existing defaults and saved nonzero values unchanged.
- Apply the configured ambient-light brightness range to the system screensaver window as well as the main activity.
- Size wall thumbnails to the actual card geometry with a small filtering margin; decode above that size and filter down rather than rounding down to a visibly undersized bitmap. Keep the higher-resolution decode for expanded photos.
- Account separately for the final thumbnail and temporary decode/scale/rotation buffers. Bound the total photo estimate to one third of the Java heap, capped at 16 MiB on Android 4.4 and 32 MiB on newer versions.
- Reuse one hidden, attached photo-card slot between replacements instead of continuously creating and detaching views. Clear its drawable while hidden and leave displayed bitmap lifetime to Android.
- Decode wall and expanded photos on one worker per renderer, stopped when the renderer is released.
- Log bounded photo counts, estimated bitmap bytes and process heap usage once per minute in ordinary builds, without photo paths or names. These estimates do not measure GPU allocations.
- Keep version `0.1.12`, versionCode `13` and build number `612260944`; build numbers no longer change automatically with the build time.

### Fixed

- Remove the View's scheduled frame callback when pausing, as well as Handler tasks. Rapid pause/resume cycles now keep one render loop instead of accumulating loops.
- Let Android release displayed photo bitmaps after rendering has finished, on all supported Android versions.
- Keep the outgoing photo until its replacement has finished entering, and prevent overlapping replacement cycles.
- Bound photo-wall thumbnails by card area and a shared memory estimate that includes outgoing cards and decode/rotation headroom. Keep card geometry independent of thumbnail resolution.
- Load a higher-resolution image when a wall photo is expanded, then restore its thumbnail when it collapses.
- Use monotonic time for photo intervals so changing the system clock does not disrupt photo changes.
- Guard document-tree scanning on Android 4.4 and persist only the granted read access when a folder is selected.

## v0.1.11 - Focused photo view and Yandex web weather

### Added

- Add a `Yandex Weather (web)` source that needs no API key: it reads the server-rendered `pogoda.yandex.ru` pages for the configured coordinates and returns current temperature, condition, humidity, pressure and a five-day forecast with per-day minimum/maximum and condition. The forecast lives on a separate page, so the provider makes two requests; if that page fails it still returns current conditions.
- When a photo wall card is expanded, move the clock and weather panels fully below the screen on the same animation timeline. A repeat tap or the configured timeout returns them with the photo, leaving the expanded image unobstructed.

### Fixed

- Run `clean testDebugUnitTest` without failing: the Robolectric home directory is now recreated when the test task runs, after `clean` has deleted the build directory.
- Allow auto-brightness to reach 0.02 at the dark end of its configured range.

### Changed

- Move the Android application ID from `com.sstpnk.wclock` to `tech.stpnk.wclock`. Android treats this release as a separate application from earlier versions.

## v0.1.10 - Photo wall flicker fixes

### Fixed

- Stop clearing and rescanning the photo source on every pause and resume: the wall keeps its views and bitmaps, so returning from settings or from screen-off no longer shows a dark frame while the folder is rescanned on the UI thread.
- Start photo wall cards at a visible alpha instead of full transparency, so a new photo no longer enters as a black flash.
- Release a retired card's bitmap one frame after the card is detached, so a legacy hardware renderer cannot draw an already emptied white card.
- Release the photo layer when its view is detached from the window, which is now the only place photos are given back.
- Throttle repeated decode attempts when a photo cannot be decoded instead of spawning a decode thread on every frame.
- Restore the focused card's position, rotation and stacking order when tap-to-focus collapses, and stop the focus state from leaving the wall in a permanent transition.
- Reload the photo wall after a photo permission grant instead of leaving it empty until the next restart.
- Show a permission hint in the settings when photo access was refused permanently.
- Parse OpenWeather forecast days as dates instead of printing raw epoch seconds in the forecast cards.
- Reload photo and weather settings at every screensaver start.
- Follow the day/evening/night brightness schedule in screensaver mode when auto-brightness is off.

## v0.1.9 - Photo wall focus timeout

### Added

- Add a configurable auto-collapse timeout for expanded photo wall images, defaulting to 60 seconds.
- Allow timeout `0` to keep expanded photo wall images open until the next explicit tap.

## v0.1.8 - Weather providers and photo reload fix

### Added

- Add selectable weather providers for Yandex Weather, Visual Crossing, and Tomorrow.io, including provider-specific API key fields.

### Fixed

- Reload the selected photo source after the ImageView photo renderer is recycled, so photos return reliably after pause/resume or screensaver stop/start.

## v0.1.7 - Photo wall focus and stability

### Added

- Add tap-to-focus for photo wall images: tapping a photo pauses new photo entries and expands the selected image to fit the screen without stretching; the next tap returns to the normal photo wall cycle.

### Fixed

- Prevent repeated fade-out scheduling from leaving retired photo views active, which could cause short flicker, missing photos, or white photo cards.
- Ignore stale asynchronous bitmap decode results after the photo renderer is cleared or recycled.

## v0.1.6 - Code hardening and repository cleanup

### Fixed

- Remove global cleartext traffic allowance by switching the wttr.in fallback provider from HTTP to HTTPS.
- Avoid per-frame `Calendar.getInstance()` allocation in the main render view.
- Use a single weather refresh executor instead of creating a new thread for every refresh.

### Changed

- Remove dead render/time helper classes and unused weather/settings fields.
- Consolidate duplicated weather repository creation in one factory method.
- Simplify render controller setup and display settings propagation.
- Keep the original launcher PNG assets because the vector icon experiment did not reduce the final APK size in a meaningful way.
- Replace the custom project license with the standard MIT License.
- Rework the README into a bilingual Russian/English product page.

## v0.1.4 - Vsync render pacing

### Fixed

- Pace continuous rendering with `postInvalidateOnAnimation()` on Android 4.1+ to reduce full-screen flicker on legacy hardware renderers.
- Move photo frame bitmap decoding out of the draw frame, matching the photo wall prefetch path.
- Route weather status redraws through the same vsync invalidation path.

### Changed

- Remove temporary flicker diagnostic switches from release settings.
- Keep retired photo bitmaps alive briefly before recycling so pending hardware-rendered frames cannot reference recycled memory.

## v0.1.3 - Photo wall smoothness fix

### Fixed

- Move photo wall bitmap decoding out of the draw frame to prevent flicker and dropped frames when a new photo flies in.
- Recycle queued and stale prepared bitmaps safely when the photo source changes.
- Tighten the clock panel width on dense screens when seconds are enabled.

### Changed

- Prefetch the next photo wall bitmap before the display interval elapses.
- Cache render settings between frame updates instead of reading preferences every frame.

## v0.1.2 - Settings and overlay polish

### Fixed

- Tighten clock panel width when seconds are enabled.
- Reduce weather panel width and height when the five-day forecast is disabled.
- Keep five-day forecast and weather panel opacity controls on one settings row.

### Changed

- Add separate clock and weather panel opacity settings.
- Improve settings layout with dropdowns for photo mode, photo order, weather source, location mode, refresh interval, and weather icon style.
- Add display toggles for clock, weather, and five-day forecast blocks.
- Improve photo frame pan smoothness and expose pan speed in settings.
- Increase weather overlay readability with larger text, spacing, and icons.

## v0.1.1 - First test release

### Fixed

- Align clock and weather panels to the same lower edge in landscape mode.
- Reduce excess clock panel padding.
- Increase spacing between weather detail lines.
- Group MET Norway hourly forecast data into distinct forecast days.
- Add legacy Android TLS trust support for current MET Norway certificates.

### Changed

- Publish signed release APK builds with resource shrink and R8 minification.

## v0.1.0 - Public beta

Published as the initial signed GitHub Release.

### Added

- Android 4.4 compatible full-screen clock app.
- Android Daydream/screensaver service.
- Local photo wall mode with animated entry, rotation, frame, and fade-out.
- Local photo frame mode with cover-fit scaling and pan across oversized images.
- Current weather and five-day forecast overlay.
- Open-Meteo and MET Norway providers without API keys.
- Optional WeatherAPI.com and OpenWeather providers.
- Manual location settings with city label and coordinates.
- Weather refresh interval setting.
- Burn-in protection through periodic overlay position shifts.
- Schedule-based brightness control.
- Build number display in settings.
- Unit tests for rendering, weather parsing, settings normalization, and brightness schedule.

### Known Limitations

- Weather UI and settings are intentionally minimal for the first public beta.
