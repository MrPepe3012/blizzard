package dev.blizzard.hub;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** How Qt, and so Prism Launcher, writes text in its configuration files. */
public final class QtText {
    private static final Pattern ESCAPED = Pattern.compile("\\\\(?:x([0-9a-fA-F]{1,4})|(.))");

    private QtText() {
    }

    public static String decode(String text) {
        String content = text.length() > 1 && text.startsWith("\"") && text.endsWith("\"")
                ? text.substring(1, text.length() - 1)
                : text;
        return ESCAPED.matcher(content).replaceAll(match -> Matcher.quoteReplacement(match.group(1) != null
                ? Character.toString((char) Integer.parseInt(match.group(1), 16))
                : decodeLetter(match.group(2))));
    }

    private static String decodeLetter(String letter) {
        return switch (letter) {
            case "n" -> "\n";
            case "r" -> "\r";
            case "t" -> "\t";
            default -> letter;
        };
    }

    public static String encode(String text) {
        StringBuilder result = new StringBuilder("\"");
        boolean afterNumber = false;
        for (char c : text.toCharArray()) {
            // Every hexadecimal digit after a number would be taken as part of it.
            boolean number = c < ' ' || c > '~' || afterNumber && Character.digit(c, 16) >= 0;
            if (number) {
                result.append("\\x").append(Integer.toHexString(c));
            } else if (c == '"' || c == '\\') {
                result.append('\\').append(c);
            } else {
                result.append(c);
            }
            afterNumber = number;
        }
        return result.append('"').toString();
    }
}
