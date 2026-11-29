package tech.stpnk.wclock.weather;

import java.util.Collections;
import java.util.Map;

public interface WeatherProvider {
    String name();

    String buildUrl(double latitude, double longitude);

    /**
     * Optional second document that holds the multi-day forecast.
     *
     * <p>Providers that return everything from {@link #buildUrl} keep the {@code null} default.</p>
     */
    default String buildForecastUrl(double latitude, double longitude) {
        return null;
    }

    default Map<String, String> headers() {
        return Collections.emptyMap();
    }

    WeatherData parse(String cityName, String body, long updatedAtMillis) throws Exception;

    /**
     * Adds the multi-day forecast from the second document to the data parsed from the main one.
     * Providers without {@link #buildForecastUrl} keep the default and return {@code current}.
     */
    default WeatherData withForecast(WeatherData current, String forecastBody, long updatedAtMillis) {
        return current;
    }
}
