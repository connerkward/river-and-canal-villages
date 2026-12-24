package io.github.connerkward.canaltowns;

import io.github.connerkward.tradewindlib.VetoSettings;
import java.util.List;
import java.util.Set;
import java.util.regex.Pattern;

/** Feeds Tradewind Lib's start veto from this mod's config (tradewind_canal_villages-common.toml; the keys keep their names). */
final class CanalVetoSettings implements VetoSettings {
    public int keepAreaBuffer() { return CanalTowns.KEEP_AREA_BUFFER.get(); }
    public Pattern keepExceptPattern() { return CanalTowns.keepExceptPattern(); }
    public boolean majorSpacingEnabled() { return CanalTowns.MAJOR_ON.get(); }
    public List<? extends String> majorStructureSpacing() { return CanalTowns.MAJOR_LIST.get(); }
    public int majorSpacingChunks() { return CanalTowns.MAJOR_SURFACE_CHUNKS.get(); }
    public int majorSpacingUndergroundChunks() { return CanalTowns.MAJOR_UNDERGROUND_CHUNKS.get(); }
    public Set<String> oceanAdjacentIds() { return CanalTowns.oceanAdjacentIds(); }
    public boolean noFloatOnWater() { return CanalTowns.NO_FLOAT_ON_WATER.get(); }
    public Pattern floatAllowPattern() { return CanalTowns.floatAllowPattern(); }
    public Pattern siteCheckPattern() { return CanalTowns.siteCheckPattern(); }
    public Pattern siteFlatPattern() { return CanalTowns.siteFlatPattern(); }
    public int siteMaxRelief() { return CanalTowns.SITE_MAX_RELIEF.get(); }
    public int siteFlatMaxRelief() { return CanalTowns.SITE_FLAT_RELIEF.get(); }
    public double siteMaxWetShare() { return CanalTowns.SITE_MAX_WET.get(); }
    public int keepWaterBuffer() { return CanalTowns.KEEP_WATER_BUFFER.get(); }
    public boolean lostCityVeto() { return CanalTowns.LOST_CITY_VETO.get(); }
    public Pattern surfaceWaterPattern() { return CanalTowns.surfaceWaterPattern(); }
    public double surfaceWaterMaxShare() { return CanalTowns.SURFACE_WATER_MAX.get(); }
    public boolean terrainFitEnabled() { return CanalTowns.TERRAIN_FIT_ON.get(); }
    public int terrainFitTolerance() { return CanalTowns.TERRAIN_FIT_TOLERANCE.get(); }
    public double terrainFitMaxHang() { return CanalTowns.TERRAIN_FIT_MAX_HANG.get(); }
    public int terrainFitMaxSink() { return CanalTowns.TERRAIN_FIT_MAX_SINK.get(); }
    public int terrainFitMaxShift() { return CanalTowns.TERRAIN_FIT_MAX_SHIFT.get(); }
    public Pattern terrainFitExemptPattern() { return CanalTowns.terrainFitExemptPattern(); }
}
