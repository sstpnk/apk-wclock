package tech.stpnk.wclock.brightness;

import android.app.Activity;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;

import tech.stpnk.wclock.settings.SettingsRepository;

import static org.junit.Assert.assertEquals;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = {19, 28})
public class BrightnessControllerTest {
    @Test
    public void zeroSurvivesPersistenceAndReachesWindowInAutoAndManualModes() {
        try (ActivityController<Activity> activity = Robolectric.buildActivity(Activity.class).setup()) {
            SettingsRepository repository = new SettingsRepository(activity.get());
            SettingsRepository.Settings settings = SettingsRepository.Settings.defaults();
            settings.autoBrightnessMin = 0.0f;
            settings.autoBrightnessMax = 1.0f;
            settings.dayBrightness = 0.0f;
            settings.eveningBrightness = 0.0f;
            settings.nightBrightness = 0.0f;
            repository.save(settings);

            SettingsRepository.Settings loaded = repository.load();
            BrightnessController brightness = new BrightnessController();
            AmbientBrightnessMapper mapper = new AmbientBrightnessMapper(loaded.autoBrightnessMin, loaded.autoBrightnessMax);
            brightness.apply(activity.get().getWindow(), mapper.brightnessForLux(0.0f));
            assertEquals(0.0f, activity.get().getWindow().getAttributes().screenBrightness, 0.0f);

            BrightnessSchedule schedule = new BrightnessSchedule(7, 19, 23,
                    loaded.dayBrightness, loaded.eveningBrightness, loaded.nightBrightness);
            for (int hour : new int[] {2, 12, 20}) {
                brightness.apply(activity.get().getWindow(), schedule.brightnessForHour(hour));
                assertEquals(0.0f, activity.get().getWindow().getAttributes().screenBrightness, 0.0f);
            }
        }
    }

    @Test
    public void valuesOutsideTheSupportedRangeAreClamped() {
        try (ActivityController<Activity> activity = Robolectric.buildActivity(Activity.class).setup()) {
            BrightnessController brightness = new BrightnessController();
            brightness.apply(activity.get().getWindow(), -0.5f);
            assertEquals(0.0f, activity.get().getWindow().getAttributes().screenBrightness, 0.0f);
            brightness.apply(activity.get().getWindow(), 1.5f);
            assertEquals(1.0f, activity.get().getWindow().getAttributes().screenBrightness, 0.0f);
        }
    }
}
