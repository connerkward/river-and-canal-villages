package io.github.connerkward.canaltowns.abridged;

import com.google.gson.JsonElement;
import com.google.gson.JsonParser;
import com.mojang.serialization.JsonOps;
import io.github.connerkward.canaltowns.CanalTowns;
import net.minecraft.core.HolderLookup;
import net.minecraft.resources.RegistryOps;
import net.minecraft.resources.ResourceLocation;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.FileSystem;
import java.nio.file.FileSystems;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

/**
 * The bridge styles, read from {@code data/tradewind_canal_villages/abridged_bridge_config/**​.json} in this mod.
 *
 * <p>Upstream keeps them in a data-pack registry ({@code abridged:bridge_config}). The port tried the same through
 * {@code DataPackRegistryEvent.NewRegistry}: the registry registered, but it loaded zero entries under this loader - every
 * chunk logged {@code configs=0} with no parse error, with the JSON present at both the plain and the {@code worldgen/}
 * path (checked 2026-12-09). Rather than ship a registry that silently never fills, the same files are read off the mod
 * jar and decoded against the server's registry access, once per server. The JSON format is untouched, so the files stay
 * a namespace rewrite of upstream's.</p>
 */
public final class AbridgedConfigs {
    private AbridgedConfigs() {}

    static final String DIR = "data/tradewind_canal_villages/abridged_bridge_config";

    private static volatile Map<ResourceLocation, AbridgedBridgeConfig> cache;

    /** Every style in the jar, keyed {@code tradewind_canal_villages:<dir>/<name>}. */
    public static Map<ResourceLocation, AbridgedBridgeConfig> all(HolderLookup.Provider registries) {
        Map<ResourceLocation, AbridgedBridgeConfig> m = cache;
        if (m != null) return m;
        synchronized (AbridgedConfigs.class) {
            if (cache == null) cache = load(registries);
            return cache;
        }
    }

    /** Drop the cache; the codecs decode against a registry access that belongs to one server. */
    public static void invalidate() {
        cache = null;
    }

    private static Map<ResourceLocation, AbridgedBridgeConfig> load(HolderLookup.Provider registries) {
        Map<ResourceLocation, AbridgedBridgeConfig> out = new LinkedHashMap<>();
        RegistryOps<JsonElement> ops = RegistryOps.create(JsonOps.INSTANCE, registries);
        Map<String, byte[]> files;
        try {
            files = readAll();
        } catch (Exception e) {
            CanalTowns.LOG.error("abridged: cannot open {} in the mod jar", DIR, e);
            return out;
        }
        for (Map.Entry<String, byte[]> e : files.entrySet()) {
            ResourceLocation key = ResourceLocation.fromNamespaceAndPath(CanalTowns.MODID, e.getKey());
            try {
                JsonElement json = JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8));
                AbridgedBridgeConfig.CODEC.parse(ops, json)
                        .resultOrPartial(err -> CanalTowns.LOG.error("abridged: {} failed to parse: {}", key, err))
                        .ifPresent(cfg -> out.put(key, cfg));
            } catch (Exception ex) {
                CanalTowns.LOG.error("abridged: cannot read {}", key, ex);
            }
        }
        CanalTowns.LOG.info("abridged: loaded {} bridge styles from {}: {}", out.size(), DIR, out.keySet());
        return out;
    }

    /** The config files as {@code dir/name -> bytes}, whether the mod runs from a jar or a classes directory. */
    private static Map<String, byte[]> readAll() throws Exception {
        URI uri = AbridgedConfigs.class.getProtectionDomain().getCodeSource().getLocation().toURI();
        Path source = Path.of(uri);
        if (Files.isDirectory(source)) return collect(source.resolve(DIR));
        try (FileSystem jar = FileSystems.newFileSystem(uri, Map.of())) {
            return collect(jar.getPath("/" + DIR));
        }
    }

    private static Map<String, byte[]> collect(Path dir) throws Exception {
        Map<String, byte[]> out = new LinkedHashMap<>();
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> walk = Files.walk(dir)) {
            for (Path p : walk.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                String rel = p.toString().replace('\\', '/');
                String id = rel.substring(rel.indexOf(DIR + "/") + DIR.length() + 1, rel.length() - ".json".length());
                out.put(id, Files.readAllBytes(p));
            }
        }
        return out;
    }
}
