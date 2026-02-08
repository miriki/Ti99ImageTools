package com.miriki.ti99.dskimg.domain;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;

import com.miriki.ti99.blockdev.api.BlockDevice;          // NEW
import com.miriki.ti99.blockdev.api.BlockDeviceException; // NEW
import com.miriki.ti99.blockdev.api.BlockDeviceFactory;
import com.miriki.ti99.blockdev.api.DiskGeometry;
// import com.miriki.ti99.dskimg.domain.DiskGeometry;
import com.miriki.ti99.blockdev.memory.MemoryImage;
import com.miriki.ti99.dskimg.domain.io.ImageFormatter;
// import com.miriki.ti99.dskimg.domain.constants.DiskLayoutConstants;
import com.miriki.ti99.dskimg.io.Cluster;
import com.miriki.ti99.dskimg.io.Sector;

/**
 * Represents a full TI‑99 disk image.
 *
 * OLD: stored raw byte[] data internally
 * NEW: delegates all physical access to BlockDevice
 */
public final class Ti99Image {

    /** TI convention: erased sectors are filled with 0xE5. */
    // private static final byte ERASED = (byte) 0xE5;

    /** System sectors: VIB (0) + FDI (1). */
    private static final int SYSTEM_SECTORS = 2;

    // ============================================================
    // OLD FIELDS (REMOVED)
    // ============================================================

    // /** Raw disk data (size = totalSectors * 256). */
    // private final byte[] data;
    // // Removed because physical storage is now handled by BlockDevice.

    // ============================================================
    // NEW FIELD
    // ============================================================

    /** Physical block device backing this image. */
    private final BlockDevice blockDevice;   // NEW

    /** Total number of sectors in this image. */
    private final int totalSectors;

    /** Allocation state: true = used, false = free. */
    private final boolean[] sectorUsed;

    /** Disk format describing geometry and layout. */
    private final DiskFormat format;

    // ============================================================
    //  CONSTRUCTORS
    // ============================================================

    /**
     * OLD: created an empty byte[] and filled it with 0xE5.
     * NEW: delegates to BlockDevice, which already contains empty sectors.
     */
    // public Ti99Image(DiskFormat format) {
    //     this.format = Objects.requireNonNull(format);
    //     this.totalSectors = format.getTotalSectors();
    //     this.data = new byte[totalSectors * DiskLayoutConstants.SECTOR_SIZE];
    //     this.sectorUsed = new boolean[totalSectors];
    //     initializeEmptyImage();
    // }

    /**
     * NEW constructor: uses a BlockDevice instead of raw byte[].
     */
    public Ti99Image(DiskFormat format, BlockDevice blockDevice) {
        this.format = Objects.requireNonNull(format);
        this.blockDevice = Objects.requireNonNull(blockDevice);
        this.totalSectors = format.getTotalSectors();
        this.sectorUsed = new boolean[totalSectors];

        initializeUsedSectorsFromFormat();
    }

    /**
     * OLD: constructed from raw byte[].
     * NEW: replaced by BlockDevice‑based constructor.
     */
    // public Ti99Image(DiskFormat format, byte[] data) {
    //     this.format = Objects.requireNonNull(format);
    //     this.data = Objects.requireNonNull(data);
    //     this.totalSectors = format.getTotalSectors();
    //     this.sectorUsed = new boolean[totalSectors];
    //     initializeUsedSectorsFromFormat();
    // }

    // ============================================================
    //  INITIALIZATION HELPERS
    // ============================================================

    public static Ti99Image createEmpty(DiskFormatPreset preset, String volumeName) {
        DiskFormat format = preset.getFormat();
        DiskGeometry geom = DiskGeometryFactory.fromPreset(preset);

        BlockDevice dev = BlockDeviceFactory.openMemoryImage(geom);
        Ti99Image image = new Ti99Image(format, dev);

        ImageFormatter.initialize(image, volumeName);
        return image;
    }

    public static Ti99Image loadFromFile(File file) throws IOException, BlockDeviceException {

        byte[] raw = Files.readAllBytes(file.toPath());

        // 1. Format erkennen
        DiskFormatPreset preset = DiskFormat.detectFormat(raw);

        // 2. Format erzeugen
        DiskFormat format = preset.getFormat();

        // 3. Geometrie aus dem Format holen
        DiskGeometry geometry = DiskGeometryFactory.fromPreset(preset);

        // 4. BlockDevice erzeugen
        MemoryImage mem = new MemoryImage(geometry);

        int sectorSize = geometry.getSectorSize();
        int totalSectors = geometry.getTotalSectors();

        // 5. Sektoren kopieren
        for (int sector = 0; sector < totalSectors; sector++) {
            int offset = sector * sectorSize;
            byte[] buffer = Arrays.copyOfRange(raw, offset, offset + sectorSize);
            mem.writeSector(sector, buffer);
        }

        // 6. Image erzeugen
        return new Ti99Image(format, mem);
    }
    
    public byte[] toBytes() {
        // return blockDevice.readAll();
        try {
            return blockDevice.readAll();
        } catch (BlockDeviceException e) {
            throw new RuntimeException("Failed to read full image", e);
        }
    }

    public void save(Path path) throws IOException {
        // Files.write(path, blockDevice.readAll());
        try {
            Files.write(path, blockDevice.readAll());
        } catch (BlockDeviceException e) {
            throw new RuntimeException("Failed to save image", e);
        }
    }

    /**
     * Initializes sectorUsed[] for an existing image.
     * TODO: reconstruct from VIB + FDI.
     */
    private void initializeUsedSectorsFromFormat() {
        for (int i = 0; i < SYSTEM_SECTORS; i++) {
            sectorUsed[i] = true;
        }
    }

    // ============================================================
    //  BASIC ACCESSORS
    // ============================================================

    public int getTotalSectors() {
        return totalSectors;
    }

    public DiskFormat getFormat() {
        return format;
    }

    /**
     * OLD: returned internal byte[].
     * NEW: returns full image from BlockDevice.
     */
    // public byte[] getRawData() {
    //     return data;
    // }

    public byte[] getRawData() {
        try {
            return blockDevice.readAll();
        } catch (BlockDeviceException e) {
            throw new RuntimeException("Failed to read full image", e);
        }
    }

    public AllocationBitmap getAllocationBitmap() throws BlockDeviceException {

        BlockDevice dev = this.blockDevice;
        DiskFormat fmt = this.format;

        // 1. VIB lesen (Sektor 0)
        byte[] vib = dev.readSector(0);

        // 2. ABM extrahieren: 200 Bytes ab Offset 0x30
        byte[] abmBytes = Arrays.copyOfRange(vib, 0x30, 0x30 + 200);

        // 3. Bitmap erzeugen – alle Sektoren inkl. 0 und 1
        return AllocationBitmap.fromBytes(abmBytes, fmt.getTotalSectors());
    }

    // ============================================================
    //  SECTOR / CLUSTER ACCESS
    // ============================================================

    /**
     * OLD: returned a Sector wrapper around the internal byte[].
     */
    // public Sector getSector(int index) {
    //     checkSectorIndex(index);
    //     return new Sector(data, index);
    // }

    /**
     * NEW: reads sector from BlockDevice.
     */
    public Sector getSector(int index) {
        checkSectorIndex(index);
        try {
            byte[] raw = blockDevice.readSector(index);
            return new Sector(blockDevice, index, raw);
        } catch (BlockDeviceException e) {
            throw new RuntimeException("Failed to read sector " + index, e);
        }
    }

    /**
     * OLD: Cluster used raw byte[].
     */
    // public Cluster getCluster(int index) {
    //     checkClusterIndex(index);
    //     return new Cluster(format, data, index);
    // }

    /**
     * NEW: Cluster must now fetch sectors via BlockDevice.
     */
    public Cluster getCluster(int index) {
        checkClusterIndex(index);
        return new Cluster(format, this, index); // Cluster must call getSector()
    }

    // ============================================================
    //  DIRECTORY ENTRY CREATION (FDI)
    // ============================================================

    /**
     * OLD: wrote directly into data[].
     * NEW: writes via BlockDevice.
     */
    public void addDirectoryEntry(String name, int fdrSector) {

        for (int dirSec = 1; dirSec <= 2; dirSec++) {
            Sector s = getSector(dirSec);
            byte[] raw = s.getBytes();

            for (int i = 0; i < 8; i++) {
                int off = i * 2;

                if (raw[off] == 0x00 && raw[off + 1] == 0x00) {
                    raw[off]     = (byte) ((fdrSector >> 8) & 0xFF);
                    raw[off + 1] = (byte) (fdrSector & 0xFF);

                    try {
                        blockDevice.writeSector(dirSec, raw);
                    } catch (BlockDeviceException e) {
                        throw new RuntimeException("Failed to update FDI sector", e);
                    }
                    return;
                }
            }
        }

        throw new IllegalStateException("No free directory entry in FDI");
    }

    public FileDescriptorRecord getFDR(int sector) {
        try {
            byte[] raw = blockDevice.readSector(sector);

            FileDescriptorRecord fdr = new FileDescriptorRecord();

            // ------------------------------------------------------------
            // Header (0x00–0x1B)
            // ------------------------------------------------------------
            fdr.setFileName(new String(Arrays.copyOfRange(raw, 0x00, 0x0A)).trim());
            fdr.setExtendedRecordLength(((raw[0x0A] & 0xFF) << 8) | (raw[0x0B] & 0xFF));
            fdr.setFileStatus(raw[0x0C] & 0xFF);
            fdr.setRecordsPerSector(raw[0x0D] & 0xFF);
            fdr.setTotalSectorsAllocated(((raw[0x0E] & 0xFF) << 8) | (raw[0x0F] & 0xFF));
            fdr.setEofOffset(raw[0x10] & 0xFF);
            fdr.setLogicalRecordLength(raw[0x11] & 0xFF);
            fdr.setLevel3RecordsUsed(((raw[0x12] & 0xFF) << 8) | (raw[0x13] & 0xFF));

            fdr.setCreationTimestamp(
                ((raw[0x14] & 0xFFL) << 24) |
                ((raw[0x15] & 0xFFL) << 16) |
                ((raw[0x16] & 0xFFL) << 8) |
                (raw[0x17] & 0xFFL)
            );

            fdr.setUpdateTimestamp(
                ((raw[0x18] & 0xFFL) << 24) |
                ((raw[0x19] & 0xFFL) << 16) |
                ((raw[0x1A] & 0xFFL) << 8) |
                (raw[0x1B] & 0xFFL)
            );

            // ------------------------------------------------------------
            // DCP-Liste (0x1C–0xFF)
            // ------------------------------------------------------------
            List<DataChainPointer> dcpList = new ArrayList<>();

            for (int i = 0x1C; i + 2 < raw.length; i += 3) {
                byte[] dcpRaw = Arrays.copyOfRange(raw, i, i + 3);
                DataChainPointer dcp = new DataChainPointer(dcpRaw);

                if (!dcp.isEmpty()) {
                    dcpList.add(dcp);
                }
            }

            fdr.setDataChainPointers(dcpList);

            // ------------------------------------------------------------
            // Expandierte Sektorkette (für Größe & Visualisierung)
            // ------------------------------------------------------------
            List<Integer> expanded = new ArrayList<>();

            for (DataChainPointer dcp : dcpList) {
                int first = dcp.getFirstSector();
                int last  = dcp.getLastSector();

                for (int s = first; s <= last; s++) {
                    expanded.add(s);
                }
            }

            fdr.setDataChain(expanded);

            // ------------------------------------------------------------
            // Convenience-Felder
            // ------------------------------------------------------------
            if (!expanded.isEmpty()) {
                fdr.setFirstSector(expanded.get(0));
                fdr.setLastSector(expanded.get(expanded.size() - 1));
            }

            fdr.setUsedSectors(expanded.size());
            fdr.setUsedClusters(
                dcpList.stream().mapToInt(DataChainPointer::clusterCount).sum()
            );

            return fdr;

        } catch (Exception e) {
            throw new RuntimeException("Failed to read FDR at sector " + sector, e);
        }
    }
    
    public FileDirectoryInformation getFileDirectoryInformation() {
        try {
            byte[] raw = blockDevice.readSector(1); // klassisch: FDI liegt in Sektor 1
            FileDescriptorIndex fdi = new FileDescriptorIndex(raw);
            return new FileDirectoryInformation(
                Arrays.stream(fdi.getFdrSectors())
                      .boxed()
                      .toList()
            );
        } catch (Exception e) {
            throw new RuntimeException("Failed to read FDI", e);
        }
    }

    public Directory getDirectory() {

        FileDirectoryInformation fdi = getFileDirectoryInformation();
        List<Integer> fdrSectors = fdi.getFdrSectors();

        List<DirectoryEntry> list = new ArrayList<>();

        for (int fdrSector : fdrSectors) {
            if (fdrSector == 0) continue;

            FileDescriptorRecord fdr = getFDR(fdrSector);
            if (!fdr.isEmpty()) {
                list.add(new DirectoryEntry(fdr.getFileName(), fdrSector));
            }
        }

        return new Directory(list);
    }

    // ============================================================
    //  INTERNAL VALIDATION
    // ============================================================

    private void checkSectorIndex(int index) {
        if (index < 0 || index >= totalSectors) {
            throw new IndexOutOfBoundsException("Sector " + index);
        }
    }

    private void checkClusterIndex(int index) {
        if (index < 0 || index >= format.getClusterCount()) {
            throw new IndexOutOfBoundsException("Cluster " + index);
        }
    }
}
