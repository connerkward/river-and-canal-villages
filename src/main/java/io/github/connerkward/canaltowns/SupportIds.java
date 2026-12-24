// Conner Ward via Sonnet 5.5 2026
package io.github.connerkward.canaltowns;

import java.util.List;

/** Default settlementSupportIds pattern; kept out of CanalTowns so a unit test can read it without booting the game registries. */
final class SupportIds {
    static final List<String> DEFAULT = List.of("^(?!.*(grave|outpost)).*(village|tradewind_canal_villages:|tradewind_cliff_villages:|tidal|seafarer)");
    private SupportIds() {}
}
