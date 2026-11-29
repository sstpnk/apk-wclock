package tech.stpnk.wclock.weather;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads the public Yandex.Pogoda pages for the configured coordinates.
 *
 * <p>The main page is server rendered with the current conditions and today's range. The five-day
 * forecast is server rendered on a separate page, so the provider requests that page as well and
 * parses the "Today/Tomorrow/..." blocks that repeat the morning, day, evening and night parts.
 * If the forecast page fails, the provider still returns current conditions.</p>
 */
public final class YandexWebProvider implements WeatherProvider {
    private static final String BROWSER_USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Safari/537.36";
    private static final double MMHG_TO_HPA = 1.33322;
    private static final int MAX_DESCRIPTION_LENGTH = 40;
    private static final int FORECAST_DAYS = 5;

    private static final Pattern TAG = Pattern.compile("<[^>]*>");
    private static final Pattern SCRIPT_BLOCK = Pattern.compile("(?is)<script\\b[^>]*>.*?</script\\s*>");
    private static final Pattern STYLE_BLOCK = Pattern.compile("(?is)<style\\b[^>]*>.*?</style\\s*>");
    private static final Pattern NOSCRIPT_BLOCK = Pattern.compile("(?is)<noscript\\b[^>]*>.*?</noscript\\s*>");
    private static final Pattern NUMERIC_ENTITY = Pattern.compile("&#(x?)([0-9a-fA-F]{1,6});");
    private static final Pattern INVISIBLE = Pattern.compile("[\\u200b\\u200c\\u200d\\u200e\\u200f\\u2060\\ufeff]");
    private static final Pattern SPACES = Pattern.compile("[\\s\\u00a0\\u202f\\u2007\\u2009\\u2028\\u2029]+");

    private static final Pattern TEMPERATURE = Pattern.compile(
            "Температура воздуха\\s*([+\\-\\u2212]?\\d{1,3})\\s*°",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern CONDITION = Pattern.compile(
            "погода сейчас:\\s*([^.<\\n]{1," + MAX_DESCRIPTION_LENGTH + "})",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern FAQ_CONDITION = Pattern.compile(
            "Сейчас в\\s+[^,]{1,60},\\s*([^.]{1," + MAX_DESCRIPTION_LENGTH + "}),\\s*температура",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern HUMIDITY = Pattern.compile(
            "Влажность\\s*(\\d{1,3})\\s*%",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern PRESSURE = Pattern.compile(
            "Давление\\s*(\\d{2,4}(?:[.,]\\d+)?)\\s*мм\\s*рт\\.?\\s*ст",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TODAY_RANGE = Pattern.compile(
            "Сегодня:\\s*([+\\-\\u2212]?\\d{1,3})\\s*(?:…|\\.{2,3}|—|–|-)\\s*([+\\-\\u2212]?\\d{1,3})\\s*°",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern DAY_PARTS = Pattern.compile(
            "Температура утром\\s*([+\\-\\u2212]?\\d{1,3})\\s*°\\s*,\\s*дн[её]м\\s*([+\\-\\u2212]?\\d{1,3})\\s*°"
                    + "\\s*,\\s*вечером\\s*([+\\-\\u2212]?\\d{1,3})\\s*°\\s*,\\s*ночью\\s*([+\\-\\u2212]?\\d{1,3})\\s*°",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    /**
     * A forecast day on the five-day page:
     * "Сегодня, 25 октября:утром температура воздуха +6°, ощущается как +2°, ясно, скорость ветра ...".
     * Groups: 1 day of month, 2 month name, 3 morning °C, 4 morning condition, 5 day °C,
     * 6 day condition, 7 evening °C, 8 evening condition, 9 night °C, 10 night condition.
     */
    private static final Pattern FORECAST_DAY = Pattern.compile(
            "(?:Сегодня|Завтра|Понедельник|Вторник|Среда|Четверг|Пятница|Суббота|Воскресенье)"
                    + ",\\s*(\\d{1,2})\\s+([а-яё]+):\\s*"
                    + "утром\\s*(?:температура воздуха\\s*)?([+\\-\\u2212]?\\d{1,3})\\s*°"
                    + "[^.]{0,120}?,\\s*([^,]{1," + MAX_DESCRIPTION_LENGTH + "}),\\s*скорость ветра"
                    + ".*?днём\\s*([+\\-\\u2212]?\\d{1,3})\\s*°"
                    + "[^.]{0,120}?,\\s*([^,]{1," + MAX_DESCRIPTION_LENGTH + "}),\\s*скорость ветра"
                    + ".*?вечером\\s*([+\\-\\u2212]?\\d{1,3})\\s*°"
                    + "[^.]{0,120}?,\\s*([^,]{1," + MAX_DESCRIPTION_LENGTH + "}),\\s*скорость ветра"
                    + ".*?ночью\\s*([+\\-\\u2212]?\\d{1,3})\\s*°"
                    + "[^.]{0,120}?,\\s*([^,]{1," + MAX_DESCRIPTION_LENGTH + "}),\\s*скорость ветра",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE | Pattern.DOTALL);

    @Override
    public String name() {
        return "Яндекс Погода (web)";
    }

    @Override
    public String buildUrl(double latitude, double longitude) {
        return String.format(Locale.US, "https://yandex.ru/pogoda/ru?lat=%.5f&lon=%.5f", latitude, longitude);
    }

    @Override
    public String buildForecastUrl(double latitude, double longitude) {
        return String.format(Locale.US,
                "https://yandex.ru/pogoda/ru/details/5-day-weather?lat=%.5f&lon=%.5f",
                latitude, longitude);
    }

    @Override
    public Map<String, String> headers() {
        Map<String, String> headers = new LinkedHashMap<String, String>();
        headers.put("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        headers.put("Accept-Language", "ru-RU,ru;q=0.9,en;q=0.5");
        headers.put("User-Agent", BROWSER_USER_AGENT);
        return Collections.unmodifiableMap(headers);
    }

    @Override
    public WeatherData parse(String cityName, String body, long updatedAtMillis) throws Exception {
        String text = toPlainText(body);
        if (text.length() == 0) {
            throw new IllegalStateException("Yandex page is empty");
        }
        if (text.contains("Подтвердите, что запросы отправляли вы")) {
            throw new IllegalStateException("Yandex page is a captcha");
        }
        Matcher temperature = TEMPERATURE.matcher(text);
        if (!temperature.find()) {
            throw new IllegalStateException("Yandex page has no current temperature");
        }
        String condition = condition(text);
        int code = codeFromDescription(condition);

        WeatherData data = new WeatherData(
                name(),
                cityName,
                updatedAtMillis,
                false,
                number(temperature.group(1)),
                code,
                condition.length() == 0 ? WeatherCodeMapper.openMeteoDescription(code) : condition,
                Collections.<ForecastDay>emptyList());

        data.humidityPercent = intMatch(HUMIDITY.matcher(text));
        data.pressureHpa = numberMatch(PRESSURE.matcher(text)) * MMHG_TO_HPA;
        applyTodayRange(data, text);
        return data;
    }

    @Override
    public WeatherData withForecast(WeatherData current, String forecastBody, long updatedAtMillis) {
        List<ForecastDay> forecast = parseForecast(toPlainText(forecastBody), updatedAtMillis);
        if (forecast.isEmpty()) {
            return current;
        }
        WeatherData merged = new WeatherData(
                current.providerName,
                current.cityName,
                current.updatedAtMillis,
                current.stale,
                current.temperatureC,
                current.weatherCode,
                current.descriptionRu,
                forecast);
        merged.humidityPercent = current.humidityPercent;
        merged.pressureHpa = current.pressureHpa;
        merged.precipitationProbability = current.precipitationProbability;
        merged.todayMinTempC = forecast.get(0).minTempC;
        merged.todayMaxTempC = forecast.get(0).maxTempC;
        return merged;
    }

    private static List<ForecastDay> parseForecast(String text, long updatedAtMillis) {
        List<ForecastDay> days = new ArrayList<ForecastDay>();
        if (text.length() == 0) {
            return days;
        }
        Matcher matcher = FORECAST_DAY.matcher(text);
        while (days.size() < FORECAST_DAYS && matcher.find()) {
            double morning = number(matcher.group(3));
            double day = number(matcher.group(5));
            double evening = number(matcher.group(7));
            double night = number(matcher.group(9));
            double min = Math.min(Math.min(morning, day), Math.min(evening, night));
            double max = Math.max(Math.max(morning, day), Math.max(evening, night));
            String condition = matcher.group(6).trim();
            days.add(new ForecastDay(
                    isoDate(updatedAtMillis, days.size(), matcher.group(1), matcher.group(2)),
                    codeFromDescription(condition),
                    min,
                    max,
                    0));
        }
        return days;
    }

    /**
     * The page names the day and month ("25 октября"), so the date comes from the page instead of
     * the device clock. The year is taken from the parse time and corrected across New Year.
     */
    private static String isoDate(long baseMillis, int offsetDays, String dayOfMonth, String monthName) {
        int month = monthNumber(monthName);
        int day = (int) number(dayOfMonth);
        if (month == 0 || day < 1 || day > 31) {
            Calendar calendar = Calendar.getInstance();
            calendar.setTimeInMillis(baseMillis);
            calendar.add(Calendar.DAY_OF_MONTH, offsetDays);
            return new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(calendar.getTime());
        }
        Calendar base = Calendar.getInstance();
        base.setTimeInMillis(baseMillis);
        int baseMonth = base.get(Calendar.MONTH) + 1;
        int year = base.get(Calendar.YEAR);
        if (baseMonth == 12 && month == 1) {
            year += 1;
        } else if (baseMonth == 1 && month == 12) {
            year -= 1;
        }
        return String.format(Locale.US, "%04d-%02d-%02d", year, month, day);
    }

    private static int monthNumber(String name) {
        String value = name == null ? "" : name.toLowerCase(Locale.ROOT);
        if (value.startsWith("январ")) return 1;
        if (value.startsWith("феврал")) return 2;
        if (value.startsWith("март")) return 3;
        if (value.startsWith("апрел")) return 4;
        if (value.startsWith("мая")) return 5;
        if (value.startsWith("июн")) return 6;
        if (value.startsWith("июл")) return 7;
        if (value.startsWith("август")) return 8;
        if (value.startsWith("сентябр")) return 9;
        if (value.startsWith("октябр")) return 10;
        if (value.startsWith("ноябр")) return 11;
        if (value.startsWith("декабр")) return 12;
        return 0;
    }

    private static String condition(String text) {
        String value = match(CONDITION.matcher(text));
        if (value.length() == 0) {
            value = match(FAQ_CONDITION.matcher(text));
        }
        return capitalize(value);
    }

    private static void applyTodayRange(WeatherData data, String text) {
        Matcher range = TODAY_RANGE.matcher(text);
        if (range.find()) {
            double first = number(range.group(1));
            double second = number(range.group(2));
            data.todayMinTempC = Math.min(first, second);
            data.todayMaxTempC = Math.max(first, second);
            return;
        }
        Matcher parts = DAY_PARTS.matcher(text);
        if (parts.find()) {
            double min = Double.MAX_VALUE;
            double max = -Double.MAX_VALUE;
            for (int i = 1; i <= parts.groupCount(); i++) {
                double value = number(parts.group(i));
                min = Math.min(min, value);
                max = Math.max(max, value);
            }
            data.todayMinTempC = min;
            data.todayMaxTempC = max;
        }
    }

    private static int codeFromDescription(String description) {
        String value = description.toLowerCase(Locale.ROOT);
        if (value.contains("гроза")) return 95;
        if (value.contains("град")) return 96;
        if (value.contains("снег") || value.contains("метель")) return 75;
        if (value.contains("ливень")) return 82;
        if (value.contains("дождь") || value.contains("морось")) return 63;
        if (value.contains("туман") || value.contains("дымка")) return 45;
        if (value.contains("пасмурно")) return 3;
        if (value.contains("облачно с прояснениями") || value.contains("переменная облачность")) return 2;
        if (value.contains("малооблачно")) return 1;
        if (value.contains("облачно")) return 3;
        if (value.contains("ясно") || value.contains("солнечно")) return 0;
        return 2;
    }

    private static String toPlainText(String html) {
        String value = html == null ? "" : html;
        // Script payloads repeat the same words in a browser-only form and can contain raw "<"
        // characters, so drop them before the tag pass. The visible blocks stay in the HTML.
        value = SCRIPT_BLOCK.matcher(value).replaceAll(" ");
        value = STYLE_BLOCK.matcher(value).replaceAll(" ");
        value = NOSCRIPT_BLOCK.matcher(value).replaceAll(" ");
        value = TAG.matcher(value).replaceAll(" ");
        value = decodeEntities(value);
        value = INVISIBLE.matcher(value).replaceAll("");
        value = SPACES.matcher(value).replaceAll(" ");
        return value.trim();
    }

    private static String decodeEntities(String html) {
        Matcher matcher = NUMERIC_ENTITY.matcher(html);
        StringBuffer buffer = new StringBuffer();
        while (matcher.find()) {
            int radix = matcher.group(1).length() > 0 ? 16 : 10;
            int codePoint = Integer.parseInt(matcher.group(2), radix);
            matcher.appendReplacement(buffer, Matcher.quoteReplacement(new String(Character.toChars(codePoint))));
        }
        matcher.appendTail(buffer);
        return buffer.toString()
                .replace("&nbsp;", " ")
                .replace("&deg;", "°")
                .replace("&minus;", "\u2212")
                .replace("&quot;", "\"")
                .replace("&apos;", "'")
                .replace("&mdash;", "—")
                .replace("&ndash;", "–")
                .replace("&laquo;", "«")
                .replace("&raquo;", "»")
                .replace("&amp;", "&");
    }

    private static String match(Matcher matcher) {
        return matcher.find() ? matcher.group(1).trim() : "";
    }

    private static int intMatch(Matcher matcher) {
        return matcher.find() ? (int) number(matcher.group(1)) : 0;
    }

    private static double numberMatch(Matcher matcher) {
        return matcher.find() ? number(matcher.group(1)) : 0.0;
    }

    private static double number(String value) {
        String normalized = value.trim()
                .replace('\u2212', '-')
                .replace("+", "")
                .replace(',', '.');
        try {
            return Double.parseDouble(normalized);
        } catch (NumberFormatException error) {
            return 0.0;
        }
    }

    private static String capitalize(String value) {
        if (value.length() == 0) {
            return value;
        }
        return value.substring(0, 1).toUpperCase(Locale.ROOT) + value.substring(1);
    }
}
