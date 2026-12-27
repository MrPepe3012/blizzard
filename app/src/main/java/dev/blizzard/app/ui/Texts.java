package dev.blizzard.app.ui;

import dev.blizzard.app.FoldersModel;
import dev.blizzard.app.options.KeyNames;
import dev.blizzard.app.options.OptionCatalog;
import dev.blizzard.app.options.Setting;
import dev.blizzard.hub.SavedState;
import java.text.MessageFormat;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.ResourceBundle;
import java.util.function.Supplier;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The texts of the app: in Spanish if the system is, else in English. */
final class Texts {
    private final ResourceBundle bundle;
    private final DateTimeFormatter time;
    private final DateTimeFormatter hour;
    private final Supplier<LocalDate> today;
    private final KeyNames keys;
    private final Locale locale;

    Texts(Locale locale) {
        this(locale, LocalDate::now);
    }

    Texts(Locale locale, Supplier<LocalDate> today) {
        this.locale = locale;
        this.today = today;
        keys = new KeyNames(locale);
        time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
                .withZone(ZoneId.systemDefault());
        hour = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
                .withZone(ZoneId.systemDefault());
        bundle = ResourceBundle.getBundle("dev.blizzard.app.ui.texts", locale,
                ResourceBundle.Control.getNoFallbackControl(ResourceBundle.Control.FORMAT_PROPERTIES));
    }

    String get(String key, Object... values) {
        String text = bundle.getString(key);
        return values.length == 0 ? text : MessageFormat.format(text, values);
    }

    String error(Exception e) {
        String type = e.getClass().getSimpleName();
        return get("error", e.getMessage() == null ? type : e.getMessage() + " (" + type + ")");
    }

    /** An automatic state has the name of the one that was loaded over it. */
    String name(SavedState state) {
        return state.automatic() ? get("options.beforeLoading", state.name()) : state.name();
    }

    String time(Instant instant) {
        return time.format(instant);
    }

    /** Such as "26.3 · Fabric", or empty if it is unknown. */
    static String version(FoldersModel.Folder folder) {
        return folder.version().map(version -> Stream.of(version.minecraft(), version.loader())
                .filter(text -> !text.isEmpty()).collect(Collectors.joining(" · "))).orElse("");
    }

    LocalDate today() {
        return today.get();
    }

    /** The same, but shorter for today and yesterday. */
    String day(Instant instant) {
        LocalDate day = LocalDate.ofInstant(instant, ZoneId.systemDefault());
        if (day.equals(today())) {
            return get("today", hour.format(instant));
        }
        return day.equals(today().minusDays(1)) ? get("yesterday", hour.format(instant)) : time(instant);
    }

    /** The size of a file, such as "12.3 MB". */
    String size(long bytes) {
        double size = bytes / 1024.0;
        String unit = "KB";
        if (size >= 1000) {
            size /= 1024;
            unit = "MB";
        }
        if (size >= 1000) {
            size /= 1024;
            unit = "GB";
        }
        return String.format(locale, size < 10 ? "%.1f %s" : "%.0f %s", size, unit);
    }

    KeyNames keys() {
        return keys;
    }

    /** What the player calls an option. Those that are not in the catalogue keep the name that the game writes. */
    String option(String name) {
        String key = "option." + name;
        return bundle.containsKey(key) ? bundle.getString(key) : name;
    }

    /** What the player sees in the game instead of the value that it writes, or a dash if there is none. */
    String value(String option, String value) {
        if (value == null) {
            return "—";
        }
        return OptionCatalog.find(option).filter(setting -> setting.supports(value)).map(setting -> switch (setting) {
            case Setting.Toggle toggle -> get(Boolean.parseBoolean(value) ? "yes" : "no");
            case Setting.Key key -> keys.name(value);
            case Setting.Choice choice -> get("value." + option + "." + value);
            case Setting.Slider slider -> position(slider, slider.position(value));
        }).orElse(value);
    }

    private String position(Setting.Slider slider, double position) {
        long rounded = Math.round(position);
        String special = "value." + slider.name() + "." + rounded;
        String unit = "unit." + slider.name();
        if (bundle.containsKey(special)) {
            return bundle.getString(special);
        }
        if (bundle.containsKey(unit)) {
            return get(unit, rounded);
        }
        return switch (slider.scale()) {
            case PERCENT, DOUBLE_PERCENT -> get("percent", rounded);
            case FIELD_OF_VIEW -> rounded + "°";
            case WHOLE -> Long.toString(rounded);
            case LOGARITHM -> String.format(locale, "%.2f", slider.scale().value(position));
        };
    }
}
