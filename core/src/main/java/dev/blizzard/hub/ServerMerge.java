package dev.blizzard.hub;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;

/** Joins the changes to the list of a folder with those to the common one since the folder had it. */
final class ServerMerge {
    /** A server may be twice in a list, with different names. */
    record Id(String key, int number) {
    }

    private ServerMerge() {
    }

    static Map<Id, Server> byId(List<Server> servers) {
        Map<String, Integer> times = new HashMap<>();
        Map<Id, Server> byId = new LinkedHashMap<>();
        for (Server server : servers) {
            byId.put(new Id(server.key(), times.merge(server.key(), 1, Integer::sum)), server);
        }
        return byId;
    }

    /** {@code last} is what is known that the folder had. What is there and is missing in one side was deleted. */
    static List<Server> merge(List<Server> last, List<Server> local, List<Server> common) {
        Map<Id, Server> lasts = byId(last);
        Map<Id, Server> locals = byId(local);
        Map<Id, Server> commons = byId(common);

        // A new order in the folder is the latest one.
        boolean sorted = !order(locals, lasts).equals(order(lasts, locals));
        Map<Id, Server> first = sorted ? locals : commons;
        Map<Id, Server> second = sorted ? commons : locals;
        List<Id> ids = new ArrayList<>();
        for (Id id : first.keySet()) {
            if (stays(lasts.get(id), locals.get(id), commons.get(id))) {
                ids.add(id);
            }
        }
        // The first time, everything that comes goes to the end.
        int place = last.isEmpty() ? ids.size() : 0;
        for (Id id : second.keySet()) {
            int known = ids.indexOf(id);
            if (known >= 0) {
                place = known + 1;
            } else if (stays(lasts.get(id), locals.get(id), commons.get(id))) {
                ids.add(place++, id);
            }
        }
        return ids.stream().map(id -> merge(lasts.get(id), locals.get(id), commons.get(id))).toList();
    }

    private static List<Id> order(Map<Id, Server> servers, Map<Id, Server> others) {
        return servers.keySet().stream().filter(others::containsKey).toList();
    }

    private static boolean stays(Server last, Server local, Server common) {
        if (local != null && common != null || last == null) {
            return true;
        }
        Server left = local != null ? local : common;
        return !left.name().equals(last.name()) || !left.address().equals(last.address())
                || !Objects.equals(left.acceptsPack(), last.acceptsPack());
    }

    private static Server merge(Server last, Server local, Server common) {
        if (local == null || common == null) {
            return local == null ? common : local;
        }
        String icon = local.icon() != null && (last == null ? common.icon() == null : !local.icon().equals(last.icon()))
                ? local.icon() : common.icon();
        return new Server(latest(last, local, common, Server::name), latest(last, local, common, Server::address),
                latest(last, local, common, Server::acceptsPack), icon);
    }

    private static <T> T latest(Server last, Server local, Server common, Function<Server, T> field) {
        return last != null && !Objects.equals(field.apply(local), field.apply(last)) ? field.apply(local)
                : field.apply(common);
    }
}
