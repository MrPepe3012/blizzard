package dev.blizzard.worlds;

/** Added to the summary of each world of the list. */
public interface SummaryUser {
    /** Who is using it, if it is shared and someone is, or null. It may be empty. */
    String blizzard$user();
}
