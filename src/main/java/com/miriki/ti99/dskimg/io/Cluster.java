package com.miriki.ti99.dskimg.io;

import java.util.Objects;

import com.miriki.ti99.dskimg.domain.DiskFormat;
import com.miriki.ti99.dskimg.domain.Ti99Image;

/**
 * Represents a logical cluster.
 *
 * OLD: Cluster held a reference to the full image byte[].
 * NEW: Cluster delegates sector access to Ti99Image, which uses BlockDevice.
 */
public final class Cluster {

    private final DiskFormat format;
    private final Ti99Image image;     // NEW: replaces imageBytes[]
    private final int clusterIndex;

    // ============================================================
    //  CONSTRUCTOR
    // ============================================================

    /**
     * OLD: Cluster(DiskFormat, byte[] imageBytes, int clusterIndex)
     */
    // public Cluster(DiskFormat format, byte[] imageBytes, int clusterIndex) {
    //     this.format = Objects.requireNonNull(format);
    //     this.imageBytes = Objects.requireNonNull(imageBytes);
    //     ...
    // }

    /**
     * NEW: Cluster now receives Ti99Image instead of raw byte[].
     */
    public Cluster(DiskFormat format, Ti99Image image, int clusterIndex) {
        this.format = Objects.requireNonNull(format, "format must not be null");
        this.image = Objects.requireNonNull(image, "image must not be null");

        int max = format.getClusterCount();
        if (clusterIndex < 0 || clusterIndex >= max) {
            throw new IndexOutOfBoundsException(
                    "clusterIndex " + clusterIndex + " out of range 0.." + (max - 1)
            );
        }

        this.clusterIndex = clusterIndex;
    }

    // ============================================================
    //  BASIC PROPERTIES
    // ============================================================

    public int getIndex() {
        return clusterIndex;
    }

    public int getFirstSectorIndex() {
        return format.clusterToSector(clusterIndex);
    }

    public int getTotalSectors() {
        return format.getSectorsPerCluster();
    }

    // ============================================================
    //  SECTOR ACCESS
    // ============================================================

    /**
     * OLD: returned new Sector(imageBytes, sectorIndex)
     * NEW: uses Ti99Image.getSector(), which uses BlockDevice
     */
    public Sector getSector(int offsetInCluster) {
        int total = getTotalSectors();

        if (offsetInCluster < 0 || offsetInCluster >= total) {
            throw new IndexOutOfBoundsException(
                    "Offset " + offsetInCluster + " out of bounds for cluster size " + total
            );
        }

        int sectorIndex = getFirstSectorIndex() + offsetInCluster;
        return image.getSector(sectorIndex);   // NEW
    }
}
