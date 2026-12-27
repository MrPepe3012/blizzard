package dev.blizzard.hub;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import java.io.IOException;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The resource packs that an instance has turned on, in its options.txt. */
public final class PackNames {
    /** Written like the game does. */
    private static final Gson GSON = new Gson();
    /** Old versions do not write it. */
    private static final String FILE = "file/";
    private static final Pattern LISTS = Pattern.compile("(?m)^((?:resourcePacks|incompatibleResourcePacks):)(.*?)(\\r?)$");

    private PackNames() {
    }

    /** The names of the active packs, the ones that are applied first at the beginning. */
    public static List<String> active(Path options) throws IOException {
        if (!Files.exists(options)) {
            return List.of();
        }
        List<String> names = names(OptionsFile.read(options).values().getOrDefault("resourcePacks", ""));
        return names == null ? List.of() : names.stream()
                .map(name -> name.startsWith(FILE) ? name.substring(FILE.length()) : name).toList();
    }

    /** Null if it is not a list of names. */
    private static List<String> names(String value) {
        try {
            String[] names = GSON.fromJson(value, String[].class);
            return names == null || List.of(names).stream().anyMatch(Objects::isNull) ? null : List.of(names);
        } catch (JsonParseException | NullPointerException e) {
            return null;
        }
    }

    /** Keeps a pack active after changing the name of its file. */
    static void rename(Path options, String from, String to) throws IOException {
        rename(options, from, to, Charset.forName(System.getProperty("native.encoding", "UTF-8")));
    }

    /** {@code system} is the character set in which versions before 1.13 wrote their options. */
    static void rename(Path options, String from, String to, Charset system) throws IOException {
        if (!Files.exists(options)) {
            return;
        }
        byte[] content = Files.readAllBytes(options);
        Charset charset = OptionsFile.charset(content);
        boolean old = !charset.equals(StandardCharsets.UTF_8);
        String known = old ? new String(from.getBytes(system), charset) : from;
        String wanted = old ? new String(to.getBytes(system), charset) : to;
        String text = new String(content, charset);
        String changed = LISTS.matcher(text).replaceAll(line -> Matcher.quoteReplacement(line.group(1)
                + rename(line.group(2), known, wanted) + line.group(3)));
        if (!changed.equals(text)) {
            HubFolder.write(options, changed.getBytes(charset));
        }
    }

    private static String rename(String value, String from, String to) {
        List<String> names = names(value);
        if (names == null || !names.contains(from) && !names.contains(FILE + from)) {
            return value;
        }
        return GSON.toJson(names.stream().map(name -> name.equals(from) ? to : name.equals(FILE + from) ? FILE + to
                : name).toList());
    }
}
