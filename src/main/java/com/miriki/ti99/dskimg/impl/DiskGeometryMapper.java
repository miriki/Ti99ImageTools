package com.miriki.ti99.dskimg.impl;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.miriki.ti99.blockdev.api.DiskGeometry;
import com.miriki.ti99.blockdev.api.DiskGeometryPresets;
import com.miriki.ti99.dskimg.domain.DiskFormatPreset;

public final class DiskGeometryMapper {

    private static final Map<DiskFormatPreset, DiskGeometry> MAP = Map.of(
        DiskFormatPreset.TI_SSSD,    DiskGeometryPresets.SSSD40(),
        DiskFormatPreset.TI_DSSD,    DiskGeometryPresets.DSSD40(),
        DiskFormatPreset.TI_DSDD,    DiskGeometryPresets.DSDD40(),
        DiskFormatPreset.TI_DSSD_80, DiskGeometryPresets.DSSD80(),
        DiskFormatPreset.TI_DSDD_80, DiskGeometryPresets.DSDD80()
    );

    private static final List<DiskGeometry> ALL_GEOMETRIES = List.of(
    	    // 40‑Track SD/DD
    	    DiskGeometryPresets.SSSD40(),
    	    DiskGeometryPresets.DSSD40(),
    	    DiskGeometryPresets.SSDD40(),
    	    DiskGeometryPresets.DSDD40(),

    	    // 80‑Track SD/DD
    	    DiskGeometryPresets.SSSD80(),
    	    DiskGeometryPresets.DSSD80(),
    	    DiskGeometryPresets.SSDD80(),
    	    DiskGeometryPresets.DSDD80(),

    	    // Ultra‑Density 40
    	    DiskGeometryPresets.SSUD40(),
    	    DiskGeometryPresets.DSUD40(),

    	    // Ultra‑Density 80
    	    DiskGeometryPresets.SSUD80(),
    	    DiskGeometryPresets.DSUD80(),

    	    // Hard‑Disk (optional)
    	    DiskGeometryPresets.ST251MFM(),
    	    DiskGeometryPresets.ST251RLL()
    	);

    private DiskGeometryMapper() {}

    public static DiskGeometry toGeometry(DiskFormatPreset preset) {
        DiskGeometry geom = MAP.get(preset);
        if (geom == null) {
            throw new IllegalArgumentException("No geometry mapping for preset: " + preset);
        }
        return geom;
    }
    
    public static DiskFormatPreset fromGeometry(DiskGeometry geom) {
        return MAP.entrySet().stream()
                .filter(e -> e.getValue().equals(geom))
                .map(Map.Entry::getKey)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No DiskFormatPreset matches geometry: " + geom
                ));
    }

    public static Optional<DiskGeometry> detectAnyGeometry(long sizeBytes) {
        return ALL_GEOMETRIES.stream()
                .filter(g -> (long) g.getTotalSectors() * g.getSectorSize() == sizeBytes)
                .findFirst();
    }

    public static Optional<String> detectAnyGeometryName(long sizeBytes) {
        return ALL_GEOMETRIES.stream()
                .filter(g -> (long) g.getTotalSectors() * g.getSectorSize() == sizeBytes)
                .map(DiskGeometry::toString) // oder eigener Name
                .findFirst();
    }
    
}
