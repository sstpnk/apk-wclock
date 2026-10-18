package com.sstpnk.wclock.weather;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class OpenWeatherProviderTest {
    @Test
    public void forecastDatesAreIsoDaysRatherThanRawEpochSeconds() throws Exception {
        String json = "{"
                + "\"current\":{\"temp\":15.5,\"humidity\":70,\"pressure\":1013,"
                + "\"weather\":[{\"id\":500,\"description\":\"небольшой дождь\"}]},"
                + "\"daily\":["
                + "{\"dt\":1789516800,\"temp\":{\"day\":18,\"night\":11,\"min\":10,\"max\":19},\"pop\":0.4,"
                + "\"weather\":[{\"id\":500,\"description\":\"небольшой дождь\"}]},"
                + "{\"dt\":1789603200,\"temp\":{\"day\":20,\"night\":12,\"min\":11,\"max\":21},\"pop\":0.1,"
                + "\"weather\":[{\"id\":800,\"description\":\"ясно\"}]}"
                + "]}";

        WeatherData data = new OpenWeatherProvider("key").parse("Москва", json, 1000L);

        assertEquals(2, data.forecast.size());
        assertEquals("2026-09-16", data.forecast.get(0).date);
        assertEquals("2026-09-17", data.forecast.get(1).date);
        assertEquals(15.5, data.temperatureC, 0.01);
        assertEquals(1013.0, data.pressureHpa, 0.01);
        assertEquals(40, data.precipitationProbability);
    }

    @Test
    public void missingApiKeyFailsBeforeAnyRequest() {
        try {
            new OpenWeatherProvider("").buildUrl(55.0, 37.0);
            throw new AssertionError("An empty OpenWeather key must not build a request URL");
        } catch (IllegalStateException expected) {
            assertEquals("OpenWeather key is empty", expected.getMessage());
        }
    }
}
