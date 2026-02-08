package com.miriki.ti99.dskimg.domain.io;

import java.util.Arrays;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.miriki.ti99.dskimg.domain.*;
import com.miriki.ti99.dskimg.domain.constants.DiskLayoutConstants;
import com.miriki.ti99.dskimg.domain.constants.VolumeConstants;
import com.miriki.ti99.dskimg.io.*;

/**
 * Initializes a new TI-99 disk image according to its DiskFormat.
 *
 * Steps:
 *   1. Clear all sectors (0x00)
 *   2. Initialize AllocationBitmap (mark VIB + FDI + FDR zone as used)
 *   3. Write VIB (Volume Information Block)
 *   4. Write empty FDI (File Descriptor Index)
 *   5. Write empty FDR zone (all FDR sectors = 0x00)
 */
public final class ImageFormatter {

    private static final Logger log = LoggerFactory.getLogger(ImageFormatter.class);
	
    // private static final byte ERASED = DiskLayoutConstants.ERASED_BYTE;

    private ImageFormatter() {
        // Utility class – no instances
    }

    // ============================================================
    //  PUBLIC API
    // ============================================================

    /**
     * Formats the given image according to its DiskFormat.
     */
    public static void initialize(Ti99Image image, String volumeName) {

        DiskFormat fmt = image.getFormat();
        int totalSectors = fmt.getTotalSectors();

        // 1. Clear all sectors
        clearAllSectors(image, totalSectors);

        // 2. Initialize ABM (mark system sectors)
        AllocationBitmap abm = initializeAllocationBitmap(fmt);

        // 3. Write VIB
        writeVib(image, fmt, abm, volumeName);

        // 4. Write empty FDI
        writeEmptyFdi(image, fmt);

        // 5. Write empty FDR zone
        writeEmptyFdrZone(image, fmt);
    }

    // ============================================================
    //  STEP 1 – CLEAR ALL SECTORS
    // ============================================================

    private static void clearAllSectors(Ti99Image image, int totalSectors) {
        byte[] empty = new byte[DiskLayoutConstants.SECTOR_SIZE];
        Arrays.fill(empty, (byte) DiskLayoutConstants.ERASED_BYTE);

        for (int sec = 0; sec < totalSectors; sec++) {
        	Sector s = image.getSector(sec);
        	s.setData(empty);
        	s.flush();
        }
    }

    // ============================================================
    //  STEP 2 – INITIALIZE ALLOCATION BITMAP
    // ============================================================

    private static AllocationBitmap initializeAllocationBitmap(DiskFormat fmt) {

        int total = fmt.getTotalSectors();
        AllocationBitmap abm = new AllocationBitmap(total);

        // System sectors
        abm.allocate(fmt.getVibSector()); // VIB (usually 0)
        abm.allocate(fmt.getFdiSector()); // FDI (usually 1)

        // FDR zone (directory zone)
        // int first = fmt.getFirstFdrSector();
        // int count = fmt.getFdrSectorCount();
        /*
        // FDR zone is reserved but NOT allocated
		// Do NOT mark FDR sectors as used here.
        for (int i = 0; i < count; i++) {
            abm.allocate(first + i);
        }
        */

        return abm;
    }

    // ============================================================
    //  STEP 3 – WRITE VIB
    // ============================================================

    private static void writeVib(Ti99Image image, DiskFormat fmt, AllocationBitmap abm, String volumeName) {

    	// log.debug( "writeVib( image='{}', fmt='{}', abm='{}' )", image.toString(), fmt.toString(), abm.toString() );
    	
    	log.trace( "  volume:             '{}'", volumeName );
    	log.trace( "  getTotalSectors:    '{}'", fmt.getTotalSectors() );
    	log.trace( "  getSectorsPerTrack: '{}'", fmt.getSectorsPerTrack() );
    	log.trace( "  getTracksPerSide:   '{}'", fmt.getTracksPerSide() );
    	log.trace( "  getSides:           '{}'", fmt.getSides() );
    	log.trace( "  getDensity.ordinal: '{}'", fmt.getDensity().getCode() );
    	log.trace( "  id:                 '{}'", VolumeConstants.DEFAULT_DISK_ID );
    	log.trace( "  create:             '{}'", 0 );
    	log.trace( "  update:             '{}'", 0 );
    	log.trace( "  backup:             '{}'", 0 );
    	log.trace( "  abm:                '{}'", abm.toBytes() );
    	
        VolumeInformationBlock vib = new VolumeInformationBlock(
        		volumeName, // default name
                fmt.getTotalSectors(),
                fmt.getSectorsPerTrack(),
                fmt.getTracksPerSide(),
                fmt.getSides(),
                fmt.getDensity().getCode(),
                VolumeConstants.DEFAULT_DISK_ID,     // disk type
                "", 0,                               // creation timestamp
                "", 0,                               // update timestamp
                "", 0,                               // backup timestamp
                abm
        );

        Sector vibSector = image.getSector(fmt.getVibSector());
        VolumeInformationBlockIO.writeTo(vibSector, vib);
        vibSector.flush();
    }

    // ============================================================
    //  STEP 4 – WRITE EMPTY FDI
    // ============================================================

    private static void writeEmptyFdi(Ti99Image image, DiskFormat fmt) {

        // FDI is a 256-byte sector containing up to 127 2-byte pointers
        byte[] empty = new byte[DiskLayoutConstants.SECTOR_SIZE];
        Arrays.fill(empty, (byte) DiskLayoutConstants.ZERO_BYTE);
        FileDescriptorIndex fdi = new FileDescriptorIndex(empty);

        Sector fdiSector = image.getSector(fmt.getFdiSector());
        FileDescriptorIndexIO.writeTo(fdiSector, fdi);
        fdiSector.flush();
    }

    // ============================================================
    //  STEP 5 – WRITE EMPTY FDR ZONE
    // ============================================================

    private static void writeEmptyFdrZone(Ti99Image image, DiskFormat fmt) {

        int first = fmt.getFirstFdrSector();
        int count = fmt.getFdrSectorCount();

        byte[] empty = new byte[DiskLayoutConstants.SECTOR_SIZE];
        Arrays.fill(empty, (byte) DiskLayoutConstants.ZERO_BYTE);

        for (int i = 0; i < count; i++) {
            Sector sector = image.getSector(first + i);
            sector.setData(empty);
            sector.flush();
        }
    }
}
