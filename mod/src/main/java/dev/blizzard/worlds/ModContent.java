package dev.blizzard.worlds;

import java.util.HashSet;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;

/** What the mods add to the worlds: without it, a world loses blocks, objects or whole dimensions. */
final class ModContent {
    private ModContent() {
    }

    /** The namespaces of the content in use, with the name of the mod that adds it. Those of data packs are not here. */
    static Map<String, String> of(MinecraftServer server) {
        Set<String> namespaces = new HashSet<>();
        add(namespaces, BuiltInRegistries.BLOCK);
        add(namespaces, BuiltInRegistries.ITEM);
        add(namespaces, server.registryAccess().lookupOrThrow(Registries.BIOME));
        add(namespaces, server.registryAccess().lookupOrThrow(Registries.STRUCTURE));
        add(namespaces, server.registryAccess().lookupOrThrow(Registries.LEVEL_STEM));
        namespaces.remove(Identifier.DEFAULT_NAMESPACE);
        Map<String, String> content = new TreeMap<>();
        for (String namespace : namespaces) {
            mod(namespace).ifPresent(mod -> content.put(namespace, mod.getMetadata().getName()));
        }
        return content;
    }

    private static void add(Set<String> namespaces, Registry<?> registry) {
        for (Identifier key : registry.keySet()) {
            namespaces.add(key.getNamespace());
        }
    }

    /**
     * Whether the content that a mod added is also here. Other mods often have files for that namespace too, to be
     * compatible with it, so those say nothing.
     */
    static boolean isHere(String namespace, String mod) {
        return FabricLoader.getInstance().isModLoaded(namespace) || has(BuiltInRegistries.BLOCK, namespace)
                || has(BuiltInRegistries.ITEM, namespace) || FabricLoader.getInstance().getAllMods().stream()
                        .anyMatch(loaded -> loaded.getMetadata().getName().equals(mod));
    }

    private static boolean has(Registry<?> registry, String namespace) {
        return registry.keySet().stream().anyMatch(key -> key.getNamespace().equals(namespace));
    }

    /** The mod that adds some content, if it is loaded. Its id is not always the namespace. */
    private static Optional<ModContainer> mod(String namespace) {
        FabricLoader loader = FabricLoader.getInstance();
        return loader.getModContainer(namespace).or(() -> loader.getAllMods().stream()
                .filter(mod -> mod.findPath("assets/" + namespace).isPresent()
                        || mod.findPath("data/" + namespace).isPresent())
                .findFirst());
    }
}
