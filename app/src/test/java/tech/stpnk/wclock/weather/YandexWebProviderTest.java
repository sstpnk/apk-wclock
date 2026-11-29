package tech.stpnk.wclock.weather;

import org.junit.Test;

import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

public class YandexWebProviderTest {
    private static final long PARSE_TIME = 1792917900000L;

    private static final String PAGE =
            "<html><body>"
                    + "<div class=\"summary\">Тверской район, погода сейчас: <span>Ясно</span>.\u200c "
                    + "Сегодня осадков не ожидается, Температура воздуха <b>+8</b>&#176;, ощущается как +4°."
                    + " Скорость ветра 2,8 м/с, юго-восточный. Давление 759 мм рт. ст.. Влажность 64%.</div>"
                    + "<div class=\"faq\">Сейчас в\u00a0Москве ясно, температура воздуха +8°."
                    + " Сегодня: +5\u2060…\u2060+11\u2060°, ясно, без осадков.</div>"
                    + "</body></html>";

    /** Server-rendered text of /pogoda/ru/details/5-day-weather captured from the live page. */
    private static final String FORECAST_PAGE =
            "<div>Москва, Тверской район (Тверской район, Москва, Россия)Отмена"
                    + "Сегодня, 25 октября:утром температура воздуха +6°, ощущается как +2°, ясно,"
                    + " скорость ветра 3 м/с, юго-восточный, влажность 68%, давление 759 мм рт. ст."
                    + "днём +11°, ощущается как +7°, ясно, скорость ветра 3,7 м/с, юго-восточный,"
                    + " влажность 53%, давление 758 мм рт. ст."
                    + "вечером +8°, ощущается как +3°, ясно, скорость ветра 4,1 м/с, юго-восточный,"
                    + " влажность 51%, давление 757 мм рт. ст."
                    + "ночью +5°, ощущается как 0°, облачно с прояснениями, скорость ветра 4 м/с,"
                    + " юго-восточный, влажность 51%, давление 757 мм рт. ст."
                    + "уф-индекс: 1, низкиймагнитное поле: cлабая бурятемпература воды днём +10°"
                    + "Сегодня, 25 октябряОщущаетсяВетер, м/сВлажностьДавление, мм рт. ст.Утром+6°ясно</div>"
                    + "<div>Завтра, 26 октября:утром температура воздуха +4°, ощущается как \u22121°,"
                    + " облачно с прояснениями, скорость ветра 3,5 м/с, юго-восточный, влажность 52%,"
                    + " давление 757 мм рт. ст."
                    + "днём +9°, ощущается как +4°, облачно с прояснениями, скорость ветра 3,4 м/с,"
                    + " юго-восточный, влажность 43%, давление 757 мм рт. ст."
                    + "вечером +7°, ощущается как +2°, облачно с прояснениями, скорость ветра 4 м/с,"
                    + " юго-восточный, влажность 45%, давление 757 мм рт. ст."
                    + "ночью +4°, ощущается как \u22121°, пасмурно, скорость ветра 3,5 м/с,"
                    + " юго-восточный, влажность 49%, давление 758 мм рт. ст.</div>"
                    + "<div>Вторник, 27 октября:утром температура воздуха +4°, ощущается как 0°, пасмурно,"
                    + " скорость ветра 2,5 м/с, юго-восточный, влажность 52%, давление 760 мм рт. ст."
                    + "днём +8°, ощущается как +4°, пасмурно, скорость ветра 2,2 м/с, юго-восточный,"
                    + " влажность 48%, давление 760 мм рт. ст."
                    + "вечером +7°, ощущается как +3°, пасмурно, скорость ветра 2,2 м/с, юго-восточный,"
                    + " влажность 51%, давление 761 мм рт. ст."
                    + "ночью +4°, ощущается как 0°, пасмурно, скорость ветра 2 м/с, южный,"
                    + " влажность 54%, давление 761 мм рт. ст.</div>"
                    + "<div>Среда, 28 октября:утром температура воздуха +3°, ощущается как \u22121°,"
                    + " облачно с прояснениями, скорость ветра 1,8 м/с, юго-восточный, влажность 59%,"
                    + " давление 762 мм рт. ст."
                    + "днём +8°, ощущается как +4°, малооблачно, скорость ветра 2,5 м/с, юго-восточный,"
                    + " влажность 56%, давление 761 мм рт. ст."
                    + "вечером +7°, ощущается как +3°, облачно с прояснениями, скорость ветра 2,7 м/с,"
                    + " юго-восточный, влажность 56%, давление 760 мм рт. ст."
                    + "ночью +5°, ощущается как +1°, пасмурно, скорость ветра 2,5 м/с, юго-восточный,"
                    + " влажность 68%, давление 760 мм рт. ст.</div>"
                    + "<div>Четверг, 29 октября:утром температура воздуха +5°, ощущается как +1°, пасмурно,"
                    + " скорость ветра 2,5 м/с, юго-восточный, влажность 80%, давление 759 мм рт. ст."
                    + "днём +9°, ощущается как +6°, пасмурно, скорость ветра 2 м/с, юго-восточный,"
                    + " влажность 71%, давление 758 мм рт. ст."
                    + "вечером +8°, ощущается как +5°, пасмурно, скорость ветра 2,9 м/с, юго-восточный,"
                    + " влажность 72%, давление 757 мм рт. ст."
                    + "ночью +7°, ощущается как +4°, пасмурно, скорость ветра 2,9 м/с, юго-восточный,"
                    + " влажность 79%, давление 757 мм рт. ст.</div>";

    @Test
    public void parsesCurrentConditionsAndTodayRange() throws Exception {
        WeatherData data = new YandexWebProvider().parse("Москва", PAGE, 1000L);

        assertEquals("Яндекс Погода (web)", data.providerName);
        assertEquals("Москва", data.cityName);
        assertEquals(8.0, data.temperatureC, 0.01);
        assertEquals(0, data.weatherCode);
        assertEquals("Ясно", data.descriptionRu);
        assertEquals(64, data.humidityPercent);
        assertEquals(759.0 * 1.33322, data.pressureHpa, 0.05);
        assertEquals(5.0, data.todayMinTempC, 0.01);
        assertEquals(11.0, data.todayMaxTempC, 0.01);
        assertTrue("Without the second page the provider has no forecast", data.forecast.isEmpty());
    }

    @Test
    public void parsesFiveDayForecastFromTheForecastPage() throws Exception {
        YandexWebProvider provider = new YandexWebProvider();
        WeatherData data = provider.withForecast(
                provider.parse("Москва", PAGE, PARSE_TIME), FORECAST_PAGE, PARSE_TIME);

        assertEquals(5, data.forecast.size());
        assertDay(data.forecast.get(0), "2026-10-25", 5.0, 11.0, 0);
        assertDay(data.forecast.get(1), "2026-10-26", 4.0, 9.0, 2);
        assertDay(data.forecast.get(2), "2026-10-27", 4.0, 8.0, 3);
        assertDay(data.forecast.get(3), "2026-10-28", 3.0, 8.0, 1);
        assertDay(data.forecast.get(4), "2026-10-29", 5.0, 9.0, 3);
        assertEquals(5.0, data.todayMinTempC, 0.01);
        assertEquals(11.0, data.todayMaxTempC, 0.01);
        assertEquals(8.0, data.temperatureC, 0.01);
        assertEquals(64, data.humidityPercent);
    }

    @Test
    public void keepsCurrentConditionsWhenForecastPageIsMissing() throws Exception {
        WeatherData data = new YandexWebProvider().parse("Москва", PAGE, PARSE_TIME);

        assertEquals(8.0, data.temperatureC, 0.01);
        assertTrue(data.forecast.isEmpty());
        assertEquals(5.0, data.todayMinTempC, 0.01);
        assertEquals(11.0, data.todayMaxTempC, 0.01);
    }

    @Test
    public void parsesNegativeTemperatures() throws Exception {
        String html = "<div>Москва, погода сейчас: Малооблачно."
                + " Температура воздуха \u22127°, ощущается как \u221210°."
                + " Давление 742 мм рт. ст. Влажность 81%.</div>"
                + "<div>Сегодня: \u22127…\u22122°, малооблачно, без осадков</div>";

        WeatherData data = new YandexWebProvider().parse("Москва", html, 1000L);

        assertEquals(-7.0, data.temperatureC, 0.01);
        assertEquals(1, data.weatherCode);
        assertEquals(-7.0, data.todayMinTempC, 0.01);
        assertEquals(-2.0, data.todayMaxTempC, 0.01);
    }

    @Test
    public void fallsBackToDayPartsWhenRangeIsMissing() throws Exception {
        String html = "<div>погода сейчас: Пасмурно. Температура воздуха +9°, влажность 70%.</div>"
                + "<div>Температура утром +6°, днем +11°, вечером +8°, ночью +5°.</div>";

        WeatherData data = new YandexWebProvider().parse("Москва", html, 1000L);

        assertEquals(3, data.weatherCode);
        assertEquals(5.0, data.todayMinTempC, 0.01);
        assertEquals(11.0, data.todayMaxTempC, 0.01);
    }

    @Test
    public void ignoresBrowserOnlyScriptPayloads() throws Exception {
        String html = "<div>погода сейчас: Ясно. Температура воздуха +3°, влажность 80%.</div>"
                + "<script>self.__next_f.push([1,\"Сегодня: +100…+200°\"])</script>";

        WeatherData data = new YandexWebProvider().parse("Москва", html, 1000L);

        assertEquals(3.0, data.temperatureC, 0.01);
        assertEquals("Script payloads must not become today's range", 0.0, data.todayMaxTempC, 0.01);
    }

    @Test
    public void rejectsPagesWithoutWeather() {
        try {
            new YandexWebProvider().parse("Москва", "<html><body>Подтвердите, что запросы отправляли вы</body></html>", 1000L);
            fail("Captcha page must not be parsed as weather");
        } catch (Exception expected) {
            assertTrue(expected.getMessage().contains("captcha"));
        }
    }

    @Test
    public void datesComeFromThePageAndCrossNewYear() throws Exception {
        String day = "<div>Сегодня, 31 декабря:утром температура воздуха \u22125°, ощущается как \u22129°,"
                + " ясно, скорость ветра 2 м/с, южный, влажность 80%, давление 760 мм рт. ст."
                + "днём \u22121°, ощущается как \u22125°, ясно, скорость ветра 2 м/с, южный,"
                + " влажность 70%, давление 760 мм рт. ст."
                + "вечером \u22123°, ощущается как \u22127°, ясно, скорость ветра 1 м/с, южный,"
                + " влажность 75%, давление 760 мм рт. ст."
                + "ночью \u22126°, ощущается как \u221210°, ясно, скорость ветра 1 м/с, южный,"
                + " влажность 85%, давление 760 мм рт. ст.</div>";
        long newYear = 1798793100000L; // 2027-01-01 in Moscow

        YandexWebProvider provider = new YandexWebProvider();
        WeatherData data = provider.withForecast(provider.parse("Москва", PAGE, newYear), day, newYear);

        assertEquals(1, data.forecast.size());
        assertEquals("2026-12-31", data.forecast.get(0).date);
    }

    @Test
    public void buildsCoordinateUrlAndBrowserHeaders() {
        YandexWebProvider provider = new YandexWebProvider();

        assertEquals("https://yandex.ru/pogoda/ru?lat=55.75580&lon=37.61730",
                provider.buildUrl(55.7558, 37.6173));
        assertEquals("https://yandex.ru/pogoda/ru/details/5-day-weather?lat=55.75580&lon=37.61730",
                provider.buildForecastUrl(55.7558, 37.6173));

        Map<String, String> headers = provider.headers();
        assertTrue(headers.get("Accept").contains("text/html"));
        assertTrue(headers.get("User-Agent").contains("Mozilla"));
        assertEquals("ru-RU,ru;q=0.9,en;q=0.5", headers.get("Accept-Language"));
        assertFalse(headers.containsKey("X-Yandex-Weather-Key"));
    }

    private static void assertDay(ForecastDay day, String date, double min, double max, int code) {
        assertEquals(date, day.date);
        assertEquals(min, day.minTempC, 0.01);
        assertEquals(max, day.maxTempC, 0.01);
        assertEquals(code, day.weatherCode);
    }
}
