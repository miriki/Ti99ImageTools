package com.miriki.ti99.dskimg.domain;

import com.miriki.ti99.blockdev.api.DiskGeometry;

public final class DiskImageInfo {

    private final DiskGeometry geometry;
    private final DiskFormat format;
    private final String sourcePath;

    public DiskImageInfo(DiskGeometry geometry, DiskFormat format, String sourcePath) {
        this.geometry = geometry;
        this.format = format;
        this.sourcePath = sourcePath;
    }

    public DiskGeometry getGeometry() {
        return geometry;
    }

    public DiskFormat getFormat() {
        return format;
    }

    public String getSourcePath() {
        return sourcePath;
    }

    public String describe() {
        StringBuilder sb = new StringBuilder();

        sb.append("Disk Image Info:\n");
        sb.append("  Source: ").append(sourcePath).append("\n\n");

        sb.append("  Geometry:\n");
        sb.append("    Tracks per side : ").append(geometry.getTracksPerHead()).append("\n");
        sb.append("    Sides           : ").append(geometry.getHeadsPerDisk()).append("\n");
        sb.append("    Sectors/track   : ").append(geometry.getSectorsPerTrack()).append("\n");
        sb.append("    Sector size     : ").append(geometry.getSectorSize()).append("\n");
        sb.append("    Total sectors   : ").append(geometry.getTotalSectors()).append("\n");
        sb.append("    Size (bytes)    : ").append(geometry.getTotalSectors() * geometry.getSectorSize()).append("\n\n");

        sb.append(format.describe());

        return sb.toString();
    }
}
