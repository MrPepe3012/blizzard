package dev.blizzard.app.options;

import java.util.List;
import java.util.regex.Pattern;

/** An option that has its own control in the editor. */
public sealed interface Setting {
    String name();

    /** False for the formats of other versions, which cannot be shown in the control without changing them. */
    boolean supports(String value);

    record Toggle(String name) implements Setting {
        @Override
        public boolean supports(String value) {
            return value.equals("true") || value.equals("false");
        }
    }

    record Choice(String name, List<String> values) implements Setting {
        @Override
        public boolean supports(String value) {
            return values.contains(value);
        }
    }

    record Key(String name) implements Setting {
        private static final Pattern NAME = Pattern.compile("key\\.(keyboard|mouse)(\\.[a-z0-9]+)+");

        @Override
        public boolean supports(String value) {
            return NAME.matcher(value).matches();
        }
    }

    /** What the player sees is a position between a minimum and a maximum, such as degrees or a percentage. */
    record Slider(String name, double min, double max, double step, Scale scale) implements Setting {
        private static final double TOLERANCE = 1e-6;

        @Override
        public boolean supports(String value) {
            try {
                if (scale == Scale.WHOLE) {
                    Integer.parseInt(value);
                }
                double position = position(value);
                return position >= min - TOLERANCE && position <= max + TOLERANCE;
            } catch (NumberFormatException e) {
                return false;
            }
        }

        public double position(String value) {
            return scale.position(Double.parseDouble(value));
        }

        public String value(double position) {
            double value = scale.value(position);
            return scale == Scale.WHOLE ? Integer.toString((int) Math.round(value)) : Double.toString(value);
        }
    }

    /** How the game writes what the player sees. */
    enum Scale {
        /** The same whole number. */
        WHOLE,
        /** From 0 to 100, written from 0 to 1. */
        PERCENT,
        /** From 0 to 200, written from 0 to 1. */
        DOUBLE_PERCENT,
        /** Degrees from 30 to 110, written from -1 to 1. */
        FIELD_OF_VIEW,
        /** From -200 to 100, written as a power of 10. */
        LOGARITHM;

        private static final double DECIMALS = 1e6;

        public double position(double value) {
            return switch (this) {
                case WHOLE -> value;
                case PERCENT -> value * 100;
                case DOUBLE_PERCENT -> value * 200;
                case FIELD_OF_VIEW -> 70 + value * 40;
                case LOGARITHM -> Math.log10(value) * 100;
            };
        }

        public double value(double position) {
            double value = switch (this) {
                case WHOLE -> position;
                case PERCENT -> position / 100;
                case DOUBLE_PERCENT -> position / 200;
                case FIELD_OF_VIEW -> (position - 70) / 40;
                case LOGARITHM -> Math.pow(10, position / 100);
            };
            // A rounded logarithm would be in another position.
            return this == LOGARITHM ? value : Math.round(value * DECIMALS) / DECIMALS;
        }
    }
}
