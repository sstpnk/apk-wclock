package tech.stpnk.wclock.render;

import android.app.Activity;
import android.os.Looper;
import androidx.test.core.app.ApplicationProvider;

import tech.stpnk.wclock.settings.SettingsRepository;
import tech.stpnk.wclock.weather.ForecastDay;
import tech.stpnk.wclock.weather.WeatherData;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.Robolectric;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowChoreographer;

import java.util.Collections;
import java.time.Duration;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class RenderControllerTest {
    @Test
    public void rapidPauseResumeKeepsOnlyOneFrameLoop() {
        ShadowChoreographer.setPaused(true);
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16L));
        try (ActivityController<Activity> activity = Robolectric.buildActivity(Activity.class).setup()) {
            ClockWeatherCollageView view = new ClockWeatherCollageView(activity.get());
            activity.get().setContentView(view);
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16L));
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16L));
            assertTrue(view.isAttachedToWindow());
            SettingsRepository.Settings settings = SettingsRepository.Settings.defaults();
            settings.weatherRefreshMinutes = Integer.MAX_VALUE;
            RecordingPhotoRenderer photos = new RecordingPhotoRenderer();
            RenderController controller = new RenderController(view, photos, new CountingSettingsSource(settings), null);
            try {
                controller.start();
                Shadows.shadowOf(Looper.getMainLooper()).idle();
                for (int i = 0; i < 10; i++) {
                    controller.stop();
                    controller.start();
                    Shadows.shadowOf(Looper.getMainLooper()).idle();
                }
                int before = photos.frames;

                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(16L));

                assertEquals("Only one callback may render at each vsync after repeated resume",
                        1, photos.frames - before);
                controller.stop();
                before = photos.frames;
                Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(32L));
                assertEquals("Paused controller must not render", before, photos.frames);
            } finally {
                controller.dispose();
            }
        }
    }

    @Test
    public void frameDelayTargetsAtLeastThirtyFramesPerSecond() {
        assertEquals(33L, RenderController.FRAME_DELAY_MS);
    }

    @Test
    public void weatherStatusCompletionIsDelayedLongEnoughToBeVisible() {
        assertEquals(1500L, RenderController.weatherCompletionDelayMillis(1000L, 1000L));
        assertEquals(500L, RenderController.weatherCompletionDelayMillis(1000L, 2000L));
        assertEquals(0L, RenderController.weatherCompletionDelayMillis(1000L, 2600L));
    }

    @Test
    public void staleWeatherDataKeepsVisibleErrorStatus() {
        WeatherData fresh = weather(false);
        WeatherData stale = weather(true);

        assertEquals("", RenderController.weatherStatusAfterRefresh(fresh, "Weather failed"));
        assertEquals("Weather failed", RenderController.weatherStatusAfterRefresh(stale, "Weather failed"));
        assertEquals("Weather failed", RenderController.weatherStatusAfterRefresh(null, "Weather failed"));
    }

    @Test
    public void frameUpdatesUseCachedSettingsUntilExplicitRefresh() {
        CountingSettingsSource settingsSource = new CountingSettingsSource(SettingsRepository.Settings.defaults());
        RenderController controller = new RenderController(
                new ClockWeatherCollageView(ApplicationProvider.getApplicationContext()),
                settingsSource,
                null);

        controller.refreshSettings();
        controller.updateViewStateForTest(1000L, false);
        controller.updateViewStateForTest(1033L, false);
        assertEquals("Frame updates should reuse the cached settings snapshot", 1, settingsSource.loadCount);

        settingsSource.settings = SettingsRepository.Settings.defaults();
        settingsSource.settings.showSeconds = true;
        controller.updateViewStateForTest(1066L, false);
        assertEquals("Settings changes should not be polled on every frame", 1, settingsSource.loadCount);

        controller.refreshSettings();
        assertEquals("Explicit refresh should load settings once", 2, settingsSource.loadCount);
    }

    @Test
    public void frameUpdatesApplyPhotoSettingsToSeparateRenderer() {
        SettingsRepository.Settings settings = SettingsRepository.Settings.defaults();
        settings.photoFolderPath = "/tmp/photos";
        settings.photoDisplayMode = "frame";
        settings.photoOrderMode = "sequential";
        settings.focusedPhotoTimeoutSeconds = 45;
        RecordingPhotoRenderer photoRenderer = new RecordingPhotoRenderer();
        RenderController controller = new RenderController(
                new ClockWeatherCollageView(ApplicationProvider.getApplicationContext()),
                photoRenderer,
                new CountingSettingsSource(settings),
                null);

        controller.updateViewStateForTest(1000L, false);

        assertEquals("/tmp/photos", photoRenderer.path);
        assertEquals("frame", photoRenderer.mode);
        assertEquals("sequential", photoRenderer.order);
        assertEquals(45, photoRenderer.focusTimeout);
    }

    @Test
    public void slowOverlayUpdatesStillRefreshClockEverySecond() {
        SettingsRepository.Settings settings = SettingsRepository.Settings.defaults();

        assertEquals(1000L, RenderController.overlayInvalidateIntervalMillis(settings));

        settings.showSeconds = true;
        assertEquals(1000L, RenderController.overlayInvalidateIntervalMillis(settings));
    }

    private WeatherData weather(boolean stale) {
        return new WeatherData("test", "Moscow", 1L, stale, 1.0, 0, "Clear", Collections.<ForecastDay>emptyList());
    }

    private static final class CountingSettingsSource implements RenderController.SettingsSource {
        SettingsRepository.Settings settings;
        int loadCount;

        CountingSettingsSource(SettingsRepository.Settings settings) {
            this.settings = settings;
        }

        @Override
        public SettingsRepository.Settings load() {
            loadCount++;
            return settings;
        }
    }

    private static final class RecordingPhotoRenderer implements PhotoRenderer {
        String path;
        String mode;
        String order;
        int focusTimeout;
        int frames;

        @Override
        public void setPhotoSource(String path, String uri) {
            this.path = path;
        }

        @Override
        public void setDisplaySettings(boolean collageEnabled, String photoDisplayMode, String photoOrderMode, int maxVisiblePhotos, int photoChangeSeconds, int focusedPhotoTimeoutSeconds, int framePanSpeedPxPerSecond) {
            this.mode = photoDisplayMode;
            this.order = photoOrderMode;
            this.focusTimeout = focusedPhotoTimeoutSeconds;
        }

        @Override
        public void renderFrame() {
            frames++;
        }

        @Override
        public void recycle() {
        }
    }
}
