package com.miriki.ti99.dskimg.domain;

import com.miriki.ti99.blockdev.api.DiskGeometry;
import com.miriki.ti99.dskimg.domain.constants.DiskLayoutConstants;

public final class DiskGeometryFactory {

    public static DiskGeometry fromPreset(DiskFormatPreset preset) {

        DiskFormat f = preset.getFormat();

        int tracks = f.getTracksPerSide();
        int heads  = f.getSides();
        int spt    = f.getSectorsPerTrack();
        int bps    = DiskLayoutConstants.SECTOR_SIZE;

        return new DiskGeometry(tracks, heads, spt, bps);
    }
}
