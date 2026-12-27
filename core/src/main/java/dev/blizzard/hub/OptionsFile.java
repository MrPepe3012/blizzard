package dev.blizzard.hub;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;

/** The contents of an options.txt: one "name:value" per line, in the order in which the game wrote them. */
public record OptionsFile(Map<String, String> values) {
    static final String VERSION = "version";
    static final String KEY_PREFIX = "key_";
    private static final Pattern KEY_NUMBER = Pattern.compile("-?[0-9]+");

    public OptionsFile {
        values = Collections.unmodifiableMap(new LinkedHashMap<>(values));
    }

    /** Reads the options of an instance, whatever its version. */
    public static OptionsFile read(Path file) throws IOException {
        byte[] content = Files.readAllBytes(file);
        return parse(new String(content, charset(content)));
    }

    /**
     * Before 1.13 the game wrote its options in the character set of the system. Which one does not matter: this
     * gives each byte a character, and so the same bytes when it is written again.
     */
    static Charset charset(byte[] content) {
        try {
            StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(content));
            return StandardCharsets.UTF_8;
        } catch (CharacterCodingException e) {
            return StandardCharsets.ISO_8859_1;
        }
    }

    /** Skips lines without a value, as the game does. */
    public static OptionsFile parse(String text) {
        Map<String, String> values = new LinkedHashMap<>();
        text.lines().forEach(line -> {
            int colon = line.indexOf(':');
            if (colon >= 0) {
                values.put(line.substring(0, colon), line.substring(colon + 1));
            }
        });
        return new OptionsFile(values);
    }

    public String format() {
        StringBuilder text = new StringBuilder();
        values.forEach((name, value) -> text.append(name).append(':').append(value).append('\n'));
        return text.toString();
    }

    /** The data version of the game that wrote the options, or 0 if unknown. */
    public int version() {
        try {
            return Integer.parseInt(values.getOrDefault(VERSION, "0"));
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    /**
     * Whether the options show which kind of version wrote them. The oldest ones wrote no version, but numbers for the
     * keys. Without either, the game has not written them yet: they may come with a modpack.
     */
    boolean hasKnownVersion() {
        return version() > 0 || values.entrySet().stream().anyMatch(option -> option.getKey().startsWith(KEY_PREFIX)
                && KEY_NUMBER.matcher(option.getValue()).matches());
    }

    int versionOr(int other) {
        return hasKnownVersion() ? version() : other;
    }
}
