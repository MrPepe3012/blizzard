package dev.blizzard.app.prism;

import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The command that Prism Launcher runs before each game. Prism does not open the game if it fails or does not exist,
 * so Windows checks first whether Blizzard is still installed, and ignores its failures but not those of the user's
 * own command.
 */
public final class HookCommand {
    /** It has a space so that Prism always quotes its path, whatever other characters it has. */
    public static final String PROGRAM_NAME = "Blizzard Sync.exe";

    private static final String SHELL = "cmd /d /c ";
    private static final String CALL = "call ";
    private static final String AND = " && ";
    private static final String IGNORE_FAILURE = " || exit 0";
    private static final Pattern RUN = Pattern.compile(
            "if exist \"([^\"]*" + Pattern.quote(PROGRAM_NAME) + ")\" \"\\1\" pre" + Pattern.quote(IGNORE_FAILURE) + "$");
    /** The Windows shell would give them another meaning than Prism. */
    private static final Pattern SPECIAL = Pattern.compile("[&|<>^%\r\n]");
    /** The shell takes them for options in the name of a program. */
    private static final Pattern PROGRAM_WITH_SLASHES = Pattern.compile("(\"[^\"]*/.*|[^\\s\"]*/.*)");

    private HookCommand() {
    }

    /** Adds Blizzard after another command, which may be empty. Empty if they cannot be combined. */
    static Optional<String> add(String command, String program) {
        String original = remove(command).strip();
        if (SPECIAL.matcher(original).find() || PROGRAM_WITH_SLASHES.matcher(original).matches()) {
            return Optional.empty();
        }
        String path = '"' + program.replace("\\", "\\\\") + '"';
        String run = "if exist " + path + " " + path + " pre" + IGNORE_FAILURE;
        return Optional.of(SHELL + (original.isEmpty() ? "" : CALL + original + AND) + run);
    }

    static boolean contains(String command, String program) {
        return add(command, program).filter(command::equals).isPresent();
    }

    /** Gives back the command that Blizzard was added to. */
    static String remove(String command) {
        var run = RUN.matcher(command);
        if (!command.startsWith(SHELL) || !run.find()) {
            return command;
        }
        String original = command.substring(SHELL.length(), Math.max(SHELL.length(), run.start()));
        return original.startsWith(CALL) && original.endsWith(AND)
                ? original.substring(CALL.length(), original.length() - AND.length())
                : "";
    }
}
