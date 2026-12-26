package dev.blizzard.app.prism;

import dev.blizzard.hub.QtText;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * A configuration file of Prism Launcher. It can change one of its general options and leaves every other byte as it
 * was.
 */
public final class IniFile {
    /** Files without it have an older format, which Prism still reads. */
    private static final String VERSION = "ConfigVersion";

    /** With their line endings. One character per byte, so that nothing is lost. */
    private final List<String> lines;

    public IniFile(byte[] content) {
        this(splitLines(new String(content, StandardCharsets.ISO_8859_1)));
    }

    private IniFile(List<String> lines) {
        this.lines = lines;
    }

    private static List<String> splitLines(String text) {
        List<String> lines = new ArrayList<>();
        int start = 0;
        while (start < text.length()) {
            int end = text.indexOf('\n', start);
            end = end < 0 ? text.length() : end + 1;
            lines.add(text.substring(start, end));
            start = end;
        }
        return lines;
    }

    public byte[] bytes() {
        return String.join("", lines).getBytes(StandardCharsets.ISO_8859_1);
    }

    public Optional<String> get(String key) {
        int index = find(key);
        if (index < 0) {
            return Optional.empty();
        }
        String line = lines.get(index);
        String value = new String(line.substring(line.indexOf('=') + 1).strip().getBytes(StandardCharsets.ISO_8859_1),
                StandardCharsets.UTF_8);
        return Optional.of(isOld() ? decodeOld(value) : QtText.decode(value));
    }

    public IniFile with(String key, String value) {
        String ending = lines.stream().anyMatch(line -> line.endsWith("\r\n")) ? "\r\n" : "\n";
        String encoded = isOld() ? encodeOld(value) : QtText.encode(value);
        String line = key + "=" + new String(encoded.getBytes(StandardCharsets.UTF_8), StandardCharsets.ISO_8859_1)
                + ending;
        List<String> changed = new ArrayList<>(lines);
        int index = find(key);
        if (index >= 0) {
            changed.set(index, line);
            return new IniFile(changed);
        }
        int end = endOfGeneral();
        if (end > 0 && !changed.get(end - 1).endsWith("\n")) {
            changed.set(end - 1, changed.get(end - 1) + ending);
        }
        changed.add(end, line);
        return new IniFile(changed);
    }

    public IniFile without(String key) {
        List<String> changed = new ArrayList<>(lines);
        int index = find(key);
        if (index >= 0) {
            changed.remove(index);
        }
        return new IniFile(changed);
    }

    private boolean isOld() {
        return find(VERSION) < 0;
    }

    /** The line of a general option, or -1. The general ones may also come before any section. */
    private int find(String key) {
        boolean general = true;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (line.startsWith("[")) {
                general = line.equals("[General]");
            } else if (general && line.startsWith(key) && line.substring(key.length()).stripLeading().startsWith("=")) {
                return i;
            }
        }
        return -1;
    }

    /** The position after the last general option. */
    private int endOfGeneral() {
        int end = 0;
        boolean general = true;
        for (int i = 0; i < lines.size(); i++) {
            String line = lines.get(i).strip();
            if (line.startsWith("[")) {
                general = line.equals("[General]");
            }
            if (general && !line.isEmpty()) {
                end = i + 1;
            }
        }
        return end;
    }

    private static String decodeOld(String value) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            if (c == '\\' && i + 1 < value.length()) {
                c = value.charAt(++i);
                c = c == 'n' ? '\n' : c == 't' ? '\t' : c;
            }
            result.append(c);
        }
        return isQuotedOld(result) ? result.substring(1, result.length() - 1) : result.toString();
    }

    private static String encodeOld(String value) {
        String text = isQuotedOld(value) ? '"' + value + '"' : value;
        return text.replace("\\", "\\\\").replace("#", "\\#").replace("\n", "\\n").replace("\t", "\\t");
    }

    /** Old files only take the quotes as such around these characters. */
    private static boolean isQuotedOld(CharSequence text) {
        String value = text.toString();
        return value.length() > 1 && value.startsWith("\"") && value.endsWith("\"")
                && (value.contains(";") || value.contains("=") || value.contains(","));
    }
}
