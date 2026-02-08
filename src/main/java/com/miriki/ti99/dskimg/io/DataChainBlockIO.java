package com.miriki.ti99.dskimg.io;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import com.miriki.ti99.dskimg.domain.DiskFormat;
import com.miriki.ti99.dskimg.domain.Ti99Image;
import com.miriki.ti99.dskimg.domain.constants.FdrConstants;

/**
 * Reads the HFDC Data Chain Pointer (DCP) block stored inside a File Descriptor Record (FDR).
 *
 * A DCP block begins at byte offset 28 inside the FDR and contains up to 76 entries.
 * Each entry is 3 bytes, representing a 24-bit cluster number in big-endian order.
 *
 * A value of 0 marks the end of the chain.
 */
public final class DataChainBlockIO {

    private DataChainBlockIO() {}

    // ============================================================
    //  PUBLIC API – READ CLUSTER CHAIN
    // ============================================================

    /**
     * Reads the HFDC cluster chain from the DCP block inside the FDR sector.
     *
     * @param image            the TI-99 disk image
     * @param fdrSectorNumber  sector number of the FDR
     * @return list of cluster numbers (empty if no chain exists)
     */
    public static List<Integer> readClusterChain(Ti99Image image, int fdrSectorNumber) {
        Objects.requireNonNull(image, "image must not be null");

        if (fdrSectorNumber < 0 || fdrSectorNumber >= image.getTotalSectors()) {
            throw new IndexOutOfBoundsException("Invalid FDR sector: " + fdrSectorNumber);
        }

        byte[] raw = image.getSector(fdrSectorNumber).getBytes();
        List<Integer> chain = new ArrayList<>();

        for (int i = 0; i < FdrConstants.DCP_ENTRY_COUNT; i++) {
            int cluster = readClusterEntry(raw, i);

            if (cluster == 0) {
                break;
            }

            chain.add(cluster);
        }

        return chain;
    }

    private static byte[] encodeHfdcDcp(int startSector, int length) {
        int last = startSector + length - 1;

        int n0 = startSector & 0xFFF;   // 12 Bit Start
        int m0 = last        & 0xFFF;   // 12 Bit Ende

        byte b0 = (byte)(n0 & 0xFF);               // N1N2
        byte b1 = (byte)(((n0 >> 8) & 0x0F)        // N3
                       | ((m0 << 4) & 0xF0));      // M1
        byte b2 = (byte)((m0 >> 4) & 0xFF);        // M3M2

        return new byte[]{ b0, b1, b2 };
    }

    public static void writeClusterChain(
            Ti99Image image,
            int fdrSector,
            List<Integer> clusters)
    {
        Objects.requireNonNull(image, "image must not be null");
        Objects.requireNonNull(clusters, "clusters must not be null");

        Sector fdr = image.getSector(fdrSector);
        byte[] raw = fdr.getBytes();

        int pos = FdrConstants.FDR_DCP_OFFSET;

        // Clusterliste sortieren
        List<Integer> sorted = new ArrayList<>(clusters);
        sorted.sort(Integer::compareTo);

        DiskFormat fmt = image.getFormat();
        int spc = fmt.getSectorsPerCluster();
        int firstData = fmt.getFirstDataSector();

        int i = 0;
        while (i < sorted.size()) {

            int startCluster = sorted.get(i);

            // *** WICHTIG: Cluster → physischer Sektor ***
            int startSector = firstData + startCluster * spc;

            int length = spc;
            int j = i + 1;

            // contiguous Cluster zusammenfassen
            while (j < sorted.size() &&
                   sorted.get(j) == sorted.get(j - 1) + 1) {
                length += spc;
                j++;
            }

            // HFDC‑DCP‑Eintrag erzeugen
            byte[] dcp = encodeHfdcDcp(startSector, length);

            raw[pos++] = dcp[0];
            raw[pos++] = dcp[1];
            raw[pos++] = dcp[2];

            i = j;
        }

        // Terminator
        raw[pos++] = 0;
        raw[pos++] = 0;
        raw[pos++] = 0;

        // zurückschreiben
        for (int k = 0; k < raw.length; k++) {
            fdr.set(k, raw[k]);
        }
        fdr.flush();
    }

    // ============================================================
    //  INTERNAL HELPERS
    // ============================================================

    /**
     * Reads a single 3-byte DCP entry and returns the 24-bit cluster number.
     * HFDC uses big-endian order: b0 = high byte.
     */
    private static int readClusterEntry(byte[] raw, int index) {
        int base = FdrConstants.FDR_DCP_OFFSET + index * FdrConstants.DCP_ENTRY_SIZE;

        int b0 = raw[base]     & 0xFF;
        int b1 = raw[base + 1] & 0xFF;
        int b2 = raw[base + 2] & 0xFF;

        return (b0 << 16) | (b1 << 8) | b2;
    }
}
