package dev.blizzard.app.ui;

import dev.blizzard.hub.SavedState;
import java.text.MessageFormat;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Locale;
import java.util.ResourceBundle;

/** The texts of the app: in Spanish if the system is, else in English. */
final class Texts {
    private final ResourceBundle bundle;
    private final DateTimeFormatter time;

    Texts(Locale locale) {
        time = DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT).withLocale(locale)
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
}
