package tech.stpnk.wclock.host;

import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.service.dreams.DreamService;
import android.widget.FrameLayout;

import tech.stpnk.wclock.brightness.AmbientBrightnessMapper;
import tech.stpnk.wclock.brightness.BrightnessController;
import tech.stpnk.wclock.brightness.BrightnessSchedule;
import tech.stpnk.wclock.render.ClockWeatherCollageView;
import tech.stpnk.wclock.render.PhotoImageViewRenderer;
import tech.stpnk.wclock.render.PhotoRenderer;
import tech.stpnk.wclock.render.RenderController;
import tech.stpnk.wclock.settings.SettingsRepository;
import tech.stpnk.wclock.util.CrashReporter;
import tech.stpnk.wclock.weather.WeatherRepository;

import java.util.Calendar;

public final class WClockDreamService extends DreamService implements SensorEventListener {
    private RenderController renderController;
    private SettingsRepository settingsRepository;
    private ClockWeatherCollageView clockView;
    private PhotoRenderer photoRenderer;
    private String renderSignature = "";
    private SensorManager sensorManager;
    private Sensor lightSensor;
    private boolean lightSensorRegistered;
    private final BrightnessController brightnessController = new BrightnessController();

    @Override
    public void onAttachedToWindow() {
        super.onAttachedToWindow();
        CrashReporter.install(this);
        setFullscreen(true);
        setScreenBright(false);
        settingsRepository = new SettingsRepository(this);
        SettingsRepository.Settings settings = settingsRepository.load();
        clockView = new ClockWeatherCollageView(this);
        FrameLayout root = new FrameLayout(this);
        PhotoImageViewRenderer photoView = new PhotoImageViewRenderer(this);
        photoView.setFocusTransitionListener(new PhotoImageViewRenderer.FocusTransitionListener() {
            @Override
            public void onFocusProgress(float progress) {
                clockView.setPhotoFocusProgress(progress);
            }
        });
        photoRenderer = photoView;
        root.addView(photoView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        root.addView(clockView, new FrameLayout.LayoutParams(FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        setContentView(root);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        lightSensor = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        rebuildRenderController(settings);
    }

    @Override
    public void onDreamingStarted() {
        super.onDreamingStarted();
        registerLightSensorIfEnabled();
        applySettings();
        if (renderController != null) {
            renderController.start();
        }
    }

    @Override
    public void onDreamingStopped() {
        if (renderController != null) {
            renderController.stop();
        }
        unregisterLightSensor();
        super.onDreamingStopped();
    }

    @Override
    public void onDetachedFromWindow() {
        unregisterLightSensor();
        if (renderController != null) {
            renderController.dispose();
            renderController = null;
        }
        super.onDetachedFromWindow();
    }

    private void registerLightSensorIfEnabled() {
        SettingsRepository.Settings settings = settingsRepository.load();
        if (!settings.autoBrightnessEnabled || sensorManager == null || lightSensor == null || lightSensorRegistered) {
            return;
        }
        lightSensorRegistered = sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL);
    }

    /**
     * The dream service is created once per session, but the user can change photo and
     * weather settings in between two dreams. Rebuild the controller when anything it caches
     * has changed, otherwise the screensaver keeps showing the previous source and provider.
     */
    private void applySettings() {
        if (settingsRepository == null) {
            return;
        }
        SettingsRepository.Settings settings = settingsRepository.load();
        if (!renderSignature.equals(renderSignature(settings))) {
            rebuildRenderController(settings);
        }
        applyBrightness(settings);
    }

    private void rebuildRenderController(SettingsRepository.Settings settings) {
        if (renderController != null) {
            renderController.dispose();
        }
        renderSignature = renderSignature(settings);
        renderController = new RenderController(clockView, photoRenderer, settingsRepository, WeatherRepository.create(settings));
    }

    private String renderSignature(SettingsRepository.Settings settings) {
        return settings.photoFolderPath
                + "|" + settings.photoFolderUri
                + "|" + settings.weatherProvider
                + "|" + settings.weatherApiKey
                + "|" + settings.openWeatherApiKey
                + "|" + settings.yandexWeatherApiKey
                + "|" + settings.visualCrossingApiKey
                + "|" + settings.tomorrowIoApiKey
                + "|" + settings.cityName
                + "|" + settings.latitude
                + "|" + settings.longitude
                + "|" + settings.weatherRefreshMinutes;
    }

    private void applyBrightness(SettingsRepository.Settings settings) {
        if (settings.autoBrightnessEnabled) {
            setScreenBright(false);
            return;
        }
        // Without a usable light sensor the dream follows the same day/evening/night schedule
        // as the application instead of handing brightness control back to the system.
        setScreenBright(true);
        if (clockView == null) {
            return;
        }
        Calendar calendar = Calendar.getInstance();
        BrightnessSchedule schedule = new BrightnessSchedule(7, 19, 23, settings.dayBrightness, settings.eveningBrightness, settings.nightBrightness);
        brightnessController.apply(getWindow(), schedule.brightnessForHour(calendar.get(Calendar.HOUR_OF_DAY)));
    }

    private void unregisterLightSensor() {
        if (sensorManager != null && lightSensorRegistered) {
            sensorManager.unregisterListener(this);
            lightSensorRegistered = false;
        }
    }

    @Override
    public void onSensorChanged(SensorEvent event) {
        if (event == null || event.sensor == null || event.sensor.getType() != Sensor.TYPE_LIGHT || event.values == null || event.values.length == 0) {
            return;
        }
        SettingsRepository.Settings settings = settingsRepository.load();
        if (!settings.autoBrightnessEnabled) {
            setScreenBright(false);
            return;
        }
        setScreenBright(AmbientBrightnessMapper.dreamScreenBrightForLux(event.values[0]));
        AmbientBrightnessMapper mapper = new AmbientBrightnessMapper(settings.autoBrightnessMin, settings.autoBrightnessMax);
        brightnessController.apply(getWindow(), mapper.brightnessForLux(event.values[0]));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

}
