# Release Checklist

Target: `v0.1.11`

## Before Publishing

- Run `.\gradlew.bat testDebugUnitTest assembleDebug assembleRelease bundleRelease`.
- Install the APK on:
  - Android 4.4 tablet or emulator.
  - Modern Android phone.
  - Android TV or TV emulator.
- Verify:
  - Full-screen mode starts from launcher.
  - Screensaver service is visible in Android settings.
  - Settings open by touch and TV remote/menu key.
  - Photo wall renders real images and animates at 30 FPS target.
  - Photos return after app pause/resume or screensaver stop/start with the same selected source.
  - Neither pause/resume nor a new photo leaves dark gaps or empty white cards in the photo wall.
  - Tapping a photo wall image pauses the cycle, expands the image within the screen, and the next tap resumes the wall.
  - While a photo is expanded, the clock and weather panels leave the screen completely and return with the photo after a tap or timeout.
  - An expanded photo wall image returns to the normal cycle after the configured timeout, while timeout `0` waits for an explicit tap.
  - Photo frame pans oversized images before switching.
  - Screensaver picks up a changed photo folder and weather provider on its next start.
  - Weather provider change shows `Запрос погоды` at the bottom and refreshes data.
  - Weather provider dropdown includes Yandex Weather, Visual Crossing, and Tomorrow.io with the correct key field visibility.
  - Yandex Weather (web) works without an API key and shows current conditions when its forecast page is unavailable.
  - OpenWeather forecast cards show dates, not long numbers.
  - Weather failure shows a short user-facing error for about one minute.
  - Brightness schedule applies without Google Play Services, in the app and in the screensaver.
  - Refusing photo access shows a hint in settings, and granting it reloads the wall.
- Publish signed release APK and AAB.
- Create a Git tag only when the public release is approved.
- Create GitHub Release only after final manual device testing.

## Versioning

- Android `versionName`: `0.1.11`.
- Android `versionCode`: `12`.
- Runtime build number is generated at build time in UTC.
