package tech.stpnk.wclock.weather;

import tech.stpnk.wclock.settings.SettingsRepository;
import tech.stpnk.wclock.util.NetworkClient;

import java.util.ArrayList;
import java.util.List;

public final class WeatherRepository {
    private final NetworkClient networkClient;
    private final List<WeatherProvider> providers = new ArrayList<WeatherProvider>();
    private WeatherData lastSuccessful;
    private String lastError = "";
    private String lastDiagnostics = "";
    private static String lastDiagnosticsText = "";
    private static WeatherData cachedData;
    private static String cachedKey = "";
    private static long cachedAtMillis;

    public WeatherRepository(NetworkClient networkClient, WeatherProvider primary, WeatherProvider... fallbacks) {
        this.networkClient = networkClient;
        if (primary != null) {
            this.providers.add(primary);
        }
        if (fallbacks != null) {
            for (WeatherProvider provider : fallbacks) {
                if (provider != null) {
                    this.providers.add(provider);
                }
            }
        }
    }

    public static WeatherRepository create(SettingsRepository.Settings settings) {
        NetworkClient networkClient = new NetworkClient("WClock/0.1 contact: github.com/sstpnk/apk-wclock", 10000);
        if ("met-norway".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new MetNorwayProvider());
        }
        if ("weatherapi".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new WeatherApiProvider(settings.weatherApiKey));
        }
        if ("openweather".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new OpenWeatherProvider(settings.openWeatherApiKey));
        }
        if ("wttr-in".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new WttrInProvider());
        }
        if ("yandex".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new YandexWeatherProvider(settings.yandexWeatherApiKey));
        }
        if ("yandex-web".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new YandexWebProvider());
        }
        if ("visualcrossing".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new VisualCrossingProvider(settings.visualCrossingApiKey));
        }
        if ("tomorrowio".equals(settings.weatherProvider)) {
            return new WeatherRepository(networkClient, new TomorrowIoProvider(settings.tomorrowIoApiKey));
        }
        return new WeatherRepository(networkClient, new OpenMeteoProvider(), new MetNorwayProvider(), new WttrInProvider());
    }

    public WeatherData refreshCached(String cityName, double latitude, double longitude, long nowMillis, long refreshIntervalMillis, String cacheKey) {
        if (cachedData != null && cacheKey.equals(cachedKey) && nowMillis - cachedAtMillis < refreshIntervalMillis) {
            lastSuccessful = cachedData;
            lastError = "";
            return cachedData;
        }
        WeatherData data = tryProviders(cityName, latitude, longitude, nowMillis, true);
        if (data != null && !data.stale) {
            cachedData = data;
            cachedKey = cacheKey;
            cachedAtMillis = nowMillis;
        }
        return data;
    }

    public WeatherData refreshForTest(String cityName, double latitude, double longitude, long nowMillis) {
        return tryProviders(cityName, latitude, longitude, nowMillis, false);
    }

    public String lastError() {
        return lastError;
    }

    public String lastDiagnostics() {
        return lastDiagnostics;
    }

    public static String lastDiagnosticsText() {
        return lastDiagnosticsText;
    }

    private WeatherData tryProviders(String cityName, double latitude, double longitude, long nowMillis, boolean fetchNetwork) {
        StringBuilder errors = new StringBuilder();
        StringBuilder diagnostics = new StringBuilder();
        for (int i = 0; i < providers.size(); i++) {
            WeatherProvider provider = providers.get(i);
            try {
                FetchResult result = fetch(provider, cityName, latitude, longitude, nowMillis, fetchNetwork);
                lastSuccessful = result.data;
                lastError = i == 0 ? "" : errors.toString();
                appendDiagnostic(diagnostics, provider.name(), result.forecastFailed ? "OK (no forecast)" : "OK");
                rememberDiagnostics(diagnostics.toString());
                return result.data;
            } catch (Exception error) {
                appendDiagnostic(diagnostics, provider.name(), errorText(error));
                if (errors.length() > 0) {
                    errors.append("; ");
                }
                errors.append(provider.name()).append(": ").append(errorText(error));
            }
        }
        lastError = "Weather failed: " + errors.toString();
        rememberDiagnostics(diagnostics.toString());
        return staleCopy(lastSuccessful);
    }

    private void rememberDiagnostics(String value) {
        lastDiagnostics = value == null ? "" : value;
        lastDiagnosticsText = lastDiagnostics;
    }

    private static void appendDiagnostic(StringBuilder builder, String providerName, String result) {
        if (builder.length() > 0) {
            builder.append("; ");
        }
        builder.append(providerName).append(": ").append(result == null || result.length() == 0 ? "error" : result);
    }

    private static String errorText(Exception error) {
        if (error == null) {
            return "error";
        }
        String message = error.getMessage();
        if (message != null && message.trim().length() > 0) {
            return message.trim();
        }
        return error.getClass().getSimpleName();
    }

    private FetchResult fetch(WeatherProvider provider, String cityName, double latitude, double longitude, long nowMillis, boolean fetchNetwork) throws Exception {
        String body = fetchNetwork ? networkClient.get(provider.buildUrl(latitude, longitude), provider.headers()) : "";
        WeatherData data = provider.parse(cityName, body, nowMillis);
        String forecastUrl = provider.buildForecastUrl(latitude, longitude);
        if (!fetchNetwork || forecastUrl == null) {
            return new FetchResult(data, false);
        }
        try {
            String forecastBody = networkClient.get(forecastUrl, provider.headers());
            return new FetchResult(provider.withForecast(data, forecastBody, nowMillis), false);
        } catch (Exception ignored) {
            // The main document still carries current conditions, so a failed forecast request
            // degrades the result instead of failing the whole provider.
            return new FetchResult(data, true);
        }
    }

    private static final class FetchResult {
        final WeatherData data;
        final boolean forecastFailed;

        FetchResult(WeatherData data, boolean forecastFailed) {
            this.data = data;
            this.forecastFailed = forecastFailed;
        }
    }

    private static WeatherData staleCopy(WeatherData data) {
        if (data == null) {
            return null;
        }
        return new WeatherData(data.providerName, data.cityName, data.updatedAtMillis, true, data.temperatureC, data.weatherCode, data.descriptionRu, data.forecast);
    }
}
