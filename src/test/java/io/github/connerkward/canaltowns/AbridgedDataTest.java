package io.github.connerkward.canaltowns;

import org.junit.jupiter.api.Test;

import java.io.File;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Guards the ported Abridged data: every template and processor id named by a bridge config must exist as a file, and the
 * placement numbers that make the bridge land where upstream's did must not drift.
 *
 * <p>The ids live in JSON read by a data-pack registry, so a namespace typo would only surface as a missing structure at
 * worldgen with a log line; this test fails the build instead.</p>
 */
class AbridgedDataTest {
    static final File DATA = new File("src/main/resources/data/tradewind_canal_villages");
    static final Pattern ID = Pattern.compile("\"(tradewind_canal_villages:abridged/[^\"]*)\"");

    @Test void everyTemplateAndProcessorIdResolves() throws Exception {
        File configs = new File(DATA, "abridged_bridge_config");
        assertTrue(configs.isDirectory(), "bridge configs missing at " + configs.getAbsolutePath());
        Set<String> ids = new LinkedHashSet<>();
        int files = 0;
        for (File f : list(configs)) {
            if (!f.getName().endsWith(".json")) continue;
            files++;
            Matcher m = ID.matcher(Files.readString(f.toPath()));
            while (m.find()) ids.add(m.group(1));
        }
        assertTrue(files >= 10, "expected the full set of ported bridge configs, found " + files);
        assertFalse(ids.isEmpty());
        for (String id : ids) {
            String path = id.substring("tradewind_canal_villages:abridged/".length());
            File template = new File(DATA, "structure/abridged/" + path + ".nbt");
            File processor = new File(DATA, "worldgen/processor_list/abridged/" + path + ".json");
            assertTrue(template.isFile() || processor.isFile(),
                    id + " resolves to neither " + template.getPath() + " nor " + processor.getPath());
        }
    }

    @Test void beardBaseTemplateExists() {
        assertTrue(new File(DATA, "structure/abridged/beard_base.nbt").isFile(),
                "the beard stratum template the piece places must ship");
    }

    @Test void placementParityNumbersUnchanged() throws Exception {
        String set = Files.readString(new File(DATA, "worldgen/structure_set/abridged_bridges.json").toPath());
        assertTrue(set.contains("\"salt\": 930457394"), "structure-set salt must match Abridged 2.0.2");
        assertTrue(set.contains("\"spacing\": 4"), "structure-set spacing must match Abridged 2.0.2");
        assertTrue(set.contains("\"separation\": 2"), "structure-set separation must match Abridged 2.0.2");
        assertTrue(set.contains("tradewind_canal_villages:abridged_bridge"));
        String structure = Files.readString(new File(DATA, "worldgen/structure/abridged_bridge.json").toPath());
        assertTrue(structure.contains("\"type\": \"tradewind_canal_villages:abridged_bridge\""));
        assertTrue(structure.contains("\"max_chunk_radius\": 4"), "max_chunk_radius must match Abridged 2.0.2");
        assertTrue(structure.contains("#tradewind_canal_villages:abridged/has_bridges"));
    }

    @Test void everyChestTablePaysThroughTheCurrencySeam() throws Exception {
        for (File f : list(new File(DATA, "loot_table/abridged/chests"))) {
            if (!f.getName().endsWith(".json")) continue;
            String text = Files.readString(f.toPath());
            assertTrue(text.contains("\"tradewind:as_currency\""), f.getName() + " must pay money through tradewind:as_currency");
            assertFalse(text.contains("\"minecraft:emerald\"") && !text.contains("as_currency"),
                    f.getName() + " pays emeralds without the currency function");
        }
    }

    /** Every file under {@code dir}, recursively (the bridge configs sit in one folder per style family). */
    static List<File> list(File dir) {
        List<File> out = new ArrayList<>();
        File[] here = dir.listFiles();
        if (here == null) return out;
        for (File f : here) {
            if (f.isDirectory()) out.addAll(list(f)); else out.add(f);
        }
        return out;
    }
}
