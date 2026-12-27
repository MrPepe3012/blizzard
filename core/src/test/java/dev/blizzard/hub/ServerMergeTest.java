package dev.blizzard.hub;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

class ServerMergeTest {
    /** Servers such as "a", with that address, or "a=Name". */
    private static List<Server> servers(String text) {
        return Stream.of(text.split(" ")).filter(server -> !server.isEmpty()).map(server -> {
            String[] parts = server.split("=");
            return new Server(parts[parts.length - 1], parts[0], null, null);
        }).toList();
    }

    private static String text(List<Server> servers) {
        return servers.stream()
                .map(server -> server.name().equals(server.address()) ? server.address()
                        : server.address() + "=" + server.name())
                .collect(Collectors.joining(" "));
    }

    private static void check(String expected, String last, String local, String common) {
        assertEquals(expected, text(ServerMerge.merge(servers(last), servers(local), servers(common))),
                last + " | " + local + " | " + common);
    }

    @Test
    void table() {
        check("a b", "a b", "a b", "a b");
        // Added here, there and in both.
        check("a b x", "a b", "a b x", "a b");
        check("a b x", "a b", "a b", "a b x");
        check("a x y", "a", "a x", "a y");
        check("a x=Común", "a", "a x=Mío", "a x=Común");
        // Deleted here, there and in both.
        check("a", "a b", "a", "a b");
        check("a", "a b", "a b", "a");
        check("a", "a b", "a", "a");
        check("", "a", "", "a");
        // Edited here, there and in both.
        check("a=Nuevo b", "a b", "a=Nuevo b", "a b");
        check("a=Nuevo b", "a b", "a b", "a=Nuevo b");
        check("a=Mío b", "a b", "a=Mío b", "a=Otro b");
        // Edited in one place and deleted in the other.
        check("a=Nuevo b", "a b", "a=Nuevo b", "b");
        check("a=Nuevo b", "a b", "b", "a=Nuevo b");
        // Another address, in the same place.
        check("a x c", "a b c", "a x c", "a b c");
        check("a x c", "a b c", "a b c", "a x c");
        // The same address twice.
        check("a=1 a=2", "a=1 a=2", "a=1 a=2", "a=1 a=2");
        check("a=2", "a=1 a=2", "a=2", "a=1 a=2");
        check("a=1 a=2", "a=1", "a=1 a=2", "a=1");
        // The first time of a folder.
        check("a b c d", "", "c d", "a b");
        check("a b c", "", "b c", "a b");
        check("a=Común", "", "a=Mío", "a=Común");
    }

    @Test
    void theSameAddressInOtherWords() {
        check("Play.Example.com:25565=a b", "", "play.example.com=a b", "Play.Example.com:25565=a");
        assertEquals(1, ServerMerge.merge(List.of(), List.of(new Server("a", " a.example ", null, null)),
                List.of(new Server("a", "A.example", null, null))).size());
        assertEquals(2, ServerMerge.merge(List.of(), servers("a:25566"), servers("a")).size());
    }

    @Test
    void mergesEachField() {
        Server last = new Server("a", "a", null, "old");
        Server renamed = new Server("b", "a", null, "old");
        Server accepted = new Server("a", "a", true, "new");
        assertEquals(List.of(new Server("b", "a", true, "new")),
                ServerMerge.merge(List.of(last), List.of(renamed), List.of(accepted)));
        assertEquals(List.of(new Server("b", "a", true, "new")),
                ServerMerge.merge(List.of(last), List.of(accepted), List.of(renamed)));
        // Asking again is a change; having no icon yet is not.
        assertEquals(List.of(new Server("a", "a", null, "new")), ServerMerge.merge(List.of(accepted),
                List.of(new Server("a", "a", null, null)), List.of(accepted)));
    }

    @Test
    void keepsTheOrder() {
        check("c a b", "a b c", "c a b", "a b c");
        check("c a b", "a b c", "a b c", "c a b");
        check("b a c", "a b c", "b a c", "c b a");
        check("c a x b", "a b c", "c a b", "a x b c");
        check("a x b y", "a b", "a x b", "a b y");
        check("x a b", "a b", "x a b", "a b");
        check("x a b", "a b", "a b", "x a b");
    }

    @Test
    void isTheSameTheSecondTime() {
        Random random = new Random(7);
        for (int i = 0; i < 10_000; i++) {
            List<Server> last = random(random);
            List<Server> local = random(random);
            List<Server> common = random(random);
            List<Server> merged = ServerMerge.merge(last, local, common);
            String round = text(last) + " | " + text(local) + " | " + text(common);
            assertEquals(merged, ServerMerge.merge(merged, merged, merged), round);
            // The folder has not received it yet.
            assertEquals(merged, ServerMerge.merge(local, local, merged), round);
            for (List<Server> side : List.of(local, common)) {
                for (Server server : side) {
                    assertTrue(contains(merged, server) || contains(last, server), round);
                }
            }
        }
    }

    private static boolean contains(List<Server> servers, Server wanted) {
        return servers.stream().anyMatch(server -> server.address().equals(wanted.address()));
    }

    private static List<Server> random(Random random) {
        List<String> addresses = new ArrayList<>(List.of("a", "b", "c", "d", "e", "a"));
        Collections.shuffle(addresses, random);
        return addresses.subList(0, random.nextInt(addresses.size() + 1)).stream()
                .map(address -> new Server(random.nextInt(3) == 0 ? "otro" : address, address, null, null)).toList();
    }
}
