package dev.blizzard.hub;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Decides what to do with the packs of a folder. It compares three lists, by {@link #key}: the common one, the one of
 * the folder, and what the folder is known to have received or sent.
 */
final class PackPlan {
    /** A pack as it was the last time that it was read. */
    record Known(String name, long size, long time, String hash) {
        boolean isSame(Known other) {
            return other != null && hash.equals(other.hash);
        }
    }

    enum Kind {
        /** The folder has what the others have. */
        SETTLE(false),
        /** It is nowhere any more. */
        FORGET(false),
        /** From the folder to the others. */
        BRING(false),
        /** The same, instead of the one that they had. */
        UPDATE(false),
        /** From the others to the folder. */
        GIVE(false),
        /** The user has changed its name in the folder. */
        RENAME_COMMON(false),
        /** The user has deleted it from the folder. */
        DELETE_COMMON(false),
        /** From the others to the folder, instead of the one that it had. */
        REPLACE(true),
        RENAME_LOCAL(true),
        DELETE_LOCAL(true);

        /** Whether the game of the folder may be using what it changes. */
        final boolean needsClosedGame;

        Kind(boolean needsClosedGame) {
            this.needsClosedGame = needsClosedGame;
        }
    }

    /** {@code to} is the new name of the file, if it changes. */
    record Step(Kind kind, String key, String to) {
        Step(Kind kind, String key) {
            this(kind, key, null);
        }
    }

    private final Map<String, Known> common;
    private final Map<String, Known> seen;
    private final Map<String, Known> local;
    /** Names that are taken by something that is not a pack, or not yet. */
    private final Set<String> occupied;
    /** Whether a content can be restored by the user. */
    private final Predicate<String> isDeleted;
    private final List<Step> steps = new ArrayList<>();
    /** What is about to become common. */
    private final Set<String> brought = new HashSet<>();
    /** Names that something is about to take or to leave. */
    private final Set<String> claimed = new HashSet<>();

    private PackPlan(Map<String, Known> common, Map<String, Known> seen, Map<String, Known> local,
            Set<String> occupied, Predicate<String> isDeleted) {
        this.common = common;
        this.seen = seen;
        this.local = local;
        this.occupied = occupied;
        this.isDeleted = isDeleted;
    }

    /** Windows does not tell apart small and capital letters. */
    static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    static List<Step> of(Map<String, Known> common, Map<String, Known> seen, Map<String, Known> local,
            Set<String> occupied, Predicate<String> isDeleted) {
        PackPlan plan = new PackPlan(common, seen, local, occupied, isDeleted);
        seen.forEach((key, known) -> {
            if (!local.containsKey(key) && !occupied.contains(key)) {
                plan.missing(key, known);
            }
        });
        local.forEach((key, pack) -> {
            if (!occupied.contains(key) && !plan.claimed.contains(key)) {
                plan.present(key, pack);
            }
        });
        common.forEach((key, pack) -> {
            if (!local.containsKey(key) && !seen.containsKey(key) && !occupied.contains(key)
                    && !plan.claimed.contains(key)) {
                plan.steps.add(new Step(Kind.GIVE, key));
            }
        });
        return plan.steps;
    }

    /** One that the folder had. */
    private void missing(String key, Known known) {
        Known shared = common.get(key);
        if (shared == null) {
            steps.add(new Step(Kind.FORGET, key));
        } else if (!shared.isSame(known)) {
            steps.add(new Step(Kind.GIVE, key));
        } else {
            String renamed = local.entrySet().stream()
                    .filter(entry -> entry.getValue().isSame(known) && isFree(entry.getKey(), common)
                            && !seen.containsKey(entry.getKey()) && !occupied.contains(entry.getKey()))
                    .map(Map.Entry::getKey).findFirst().orElse(null);
            if (renamed == null) {
                steps.add(new Step(Kind.DELETE_COMMON, key));
            } else {
                claimed.add(renamed);
                steps.add(new Step(Kind.RENAME_COMMON, key, local.get(renamed).name()));
            }
        }
    }

    private boolean isFree(String key, Map<String, Known> packs) {
        return !packs.containsKey(key) && !claimed.contains(key);
    }

    private void present(String key, Known pack) {
        Known known = seen.get(key);
        Known shared = common.get(key);
        if (pack.isSame(shared)) {
            if (!pack.equals(known)) {
                steps.add(new Step(Kind.SETTLE, key));
            }
            return;
        }
        String same = common.entrySet().stream().filter(entry -> entry.getValue().isSame(pack))
                .map(Map.Entry::getKey).findFirst().orElse(null);
        boolean canTakeTheName = same != null && isFree(same, local) && !occupied.contains(same);
        if (shared == null) {
            if (canTakeTheName) {
                rename(key, common.get(same).name());
            } else if (pack.isSame(known) && (same != null || isDeleted.test(pack.hash()))) {
                steps.add(new Step(Kind.DELETE_LOCAL, key));
            } else if (same == null && brought.add(pack.hash())) {
                steps.add(new Step(Kind.BRING, key));
            }
            // Otherwise it is a copy of another one in the same folder.
        } else if (pack.isSame(known) && (same != null || isDeleted.test(pack.hash()))) {
            steps.add(new Step(Kind.REPLACE, key));
        } else if (shared.isSame(known)) {
            if (same != null) {
                // The user has put another one that is already shared, so this name is no longer for the one it had.
                steps.add(new Step(Kind.DELETE_COMMON, key));
            } else if (brought.add(pack.hash())) {
                steps.add(new Step(Kind.UPDATE, key));
            }
        } else if (canTakeTheName) {
            rename(key, common.get(same).name());
        } else {
            rename(key, freeName(pack.name()));
        }
    }

    private void rename(String key, String to) {
        claimed.add(key(to));
        steps.add(new Step(Kind.RENAME_LOCAL, key, to));
    }

    private String freeName(String name) {
        String base = name.substring(0, name.length() - ".zip".length());
        for (int i = 2; ; i++) {
            String free = base + " (" + i + ").zip";
            String key = key(free);
            if (isFree(key, common) && !local.containsKey(key) && !seen.containsKey(key) && !occupied.contains(key)) {
                return free;
            }
        }
    }
}
