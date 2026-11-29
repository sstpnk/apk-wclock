package tech.stpnk.wclock.host;

import android.app.Activity;
import android.content.Intent;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.Window;
import android.view.WindowManager;
import android.widget.FrameLayout;

import tech.stpnk.wclock.brightness.AmbientBrightnessMapper;
import tech.stpnk.wclock.brightness.BrightnessController;
import tech.stpnk.wclock.brightness.BrightnessSchedule;
import tech.stpnk.wclock.render.ClockWeatherCollageView;
import tech.stpnk.wclock.render.PhotoImageViewRenderer;
import tech.stpnk.wclock.render.PhotoRenderer;
import tech.stpnk.wclock.render.RenderController;
import tech.stpnk.wclock.settings.SettingsActivity;
import tech.stpnk.wclock.settings.SettingsRepository;
import tech.stpnk.wclock.util.CrashReporter;
import tech.stpnk.wclock.util.PhotoPermissions;
import tech.stpnk.wclock.weather.WeatherRepository;

import java.util.Calendar;

public final class MainActivity extends Activity implements SensorEventListener {
    private RenderController renderController;
    private ClockWeatherCollageView clockView;
    private PhotoRenderer photoRenderer;
    private SettingsRepository settingsRepository;
    private String weatherRepositorySignature = "";
    private SensorManager sensorManager;
    private Sensor lightSensor;
    private boolean lightSensorRegistered;
    private final BrightnessController brightnessController = new BrightnessController();

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        CrashReporter.install(this);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        getWindow().setFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN, WindowManager.LayoutParams.FLAG_FULLSCREEN);
        hideSystemUi();

        settingsRepository = new SettingsRepository(this);
        sensorManager = (SensorManager) getSystemService(SENSOR_SERVICE);
        lightSensor = sensorManager == null ? null : sensorManager.getDefaultSensor(Sensor.TYPE_LIGHT);
        rebuildRenderHost(settingsRepository.load());
        requestPhotoPermissionIfNeeded();
    }

    @Override
    protected void onResume() {
        super.onResume();
        hideSystemUi();
        SettingsRepository.Settings settings = settingsRepository.load();
        applyConfiguredBrightness(settings);
        if (!weatherRepositorySignature.equals(weatherSignature(settings))) {
            resetRenderController(settings, photoRenderer);
            renderController.forceRefreshNow();
        }
        renderController.start();
    }

    @Override
    protected void onPause() {
        unregisterLightSensor();
        renderController.stop();
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        if (renderController != null) {
            renderController.dispose();
            renderController = null;
        }
        super.onDestroy();
    }

    @Override
    public boolean onKeyUp(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_DPAD_CENTER || keyCode == KeyEvent.KEYCODE_MENU || keyCode == KeyEvent.KEYCODE_ENTER) {
            openSettings();
            return true;
        }
        return super.onKeyUp(keyCode, event);
    }

    private void hideSystemUi() {
        getWindow().getDecorView().setSystemUiVisibility(
                View.SYSTEM_UI_FLAG_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                        | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                        | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION
                        | View.SYSTEM_UI_FLAG_LAYOUT_STABLE);
    }

    private void rebuildRenderHost(SettingsRepository.Settings settings) {
        if (renderController != null) {
            renderController.dispose();
            renderController = null;
        }
        clockView = new ClockWeatherCollageView(this);
        clockView.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_UP && clockView.isSettingsButtonHit(event.getX(), event.getY())) {
                    openSettings();
                    return true;
                }
                if (event.getAction() == MotionEvent.ACTION_UP && photoRenderer instanceof PhotoImageViewRenderer) {
                    ((PhotoImageViewRenderer) photoRenderer).handlePhotoWallTap(event.getX(), event.getY());
                    return true;
                }
                return true;
            }
        });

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
        resetRenderController(settings, photoRenderer);
    }

    private void resetRenderController(SettingsRepository.Settings settings, PhotoRenderer photoRenderer) {
        if (renderController != null) {
            renderController.dispose();
        }
        weatherRepositorySignature = weatherSignature(settings);
        renderController = new RenderController(clockView, photoRenderer, settingsRepository, WeatherRepository.create(settings));
    }

    private String weatherSignature(SettingsRepository.Settings settings) {
        return settings.weatherProvider
                + "|" + settings.weatherApiKey
                + "|" + settings.openWeatherApiKey
                + "|" + settings.cityName
                + "|" + settings.latitude
                + "|" + settings.longitude
                + "|" + settings.weatherRefreshMinutes;
    }

    private void openSettings() {
        startActivity(new Intent(this, SettingsActivity.class));
    }

    private void applyConfiguredBrightness(SettingsRepository.Settings settings) {
        if (settings.autoBrightnessEnabled && registerLightSensor()) {
            return;
        }
        applyScheduledBrightness(settings);
    }

    private void applyScheduledBrightness(SettingsRepository.Settings settings) {
        Calendar calendar = Calendar.getInstance();
        BrightnessSchedule schedule = new BrightnessSchedule(7, 19, 23, settings.dayBrightness, settings.eveningBrightness, settings.nightBrightness);
        brightnessController.apply(getWindow(), schedule.brightnessForHour(calendar.get(Calendar.HOUR_OF_DAY)));
    }

    private boolean registerLightSensor() {
        if (sensorManager == null || lightSensor == null) {
            return false;
        }
        if (!lightSensorRegistered) {
            lightSensorRegistered = sensorManager.registerListener(this, lightSensor, SensorManager.SENSOR_DELAY_NORMAL);
        }
        return lightSensorRegistered;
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
            return;
        }
        AmbientBrightnessMapper mapper = new AmbientBrightnessMapper(settings.autoBrightnessMin, settings.autoBrightnessMax);
        brightnessController.apply(getWindow(), mapper.brightnessForLux(event.values[0]));
    }

    @Override
    public void onAccuracyChanged(Sensor sensor, int accuracy) {
    }

    private void requestPhotoPermissionIfNeeded() {
        if (!PhotoPermissions.isRuntimePermissionNeeded() || PhotoPermissions.isGranted(this)) {
            return;
        }
        requestPermissions(new String[]{PhotoPermissions.requiredPermission()}, 20);
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == 20 && PhotoPermissions.isGranted(this)) {
            // The folder could not be read before, so the wall has to look at it again.
            renderController.forceRefreshNow();
        }
    }
}
