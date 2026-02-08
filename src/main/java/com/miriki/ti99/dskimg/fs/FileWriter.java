package com.miriki.ti99.dskimg.fs;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import com.miriki.ti99.dskimg.domain.*;
import com.miriki.ti99.dskimg.domain.constants.DiskLayoutConstants;
import com.miriki.ti99.dskimg.domain.constants.FdrConstants;
import com.miriki.ti99.dskimg.io.*;

public final class FileWriter {

    private static final Logger log = LoggerFactory.getLogger(FileWriter.class);
    // private static final int SECTOR_SIZE = DiskLayoutConstants.SECTOR_SIZE;

    private FileWriter() {}

    // ============================================================
    //  PUBLIC API – CREATE FILE
    // ============================================================

    public static VolumeInformationBlock createFile(
            Ti99FileSystem fs,
            Ti99File file) {

        Objects.requireNonNull(fs);
        Objects.requireNonNull(file);

        fs.validate();

        Ti99Image image = fs.getImage();
        DiskFormat format = image.getFormat();
        VolumeInformationBlock vib = fs.getVib();
        AllocationBitmap abm = fs.getAbm();

        byte[] data = file.getPackedContent();

        log.debug("Creating file '{}' ({} bytes)", file.getFileName(), data.length);

        // ------------------------------------------------------------
        // 1) Determine required clusters
        // ------------------------------------------------------------
        int clusterSize = format.getSectorsPerCluster() * DiskLayoutConstants.SECTOR_SIZE;
        int neededClusters = Math.max(1, (data.length + clusterSize - 1) / clusterSize);

        // ------------------------------------------------------------
        // 2) Allocate clusters
        // ------------------------------------------------------------
        List<Integer> clusters = ClusterService.allocateClusters(fs, neededClusters);

        // ------------------------------------------------------------
        // 3) Write file data into clusters
        // ------------------------------------------------------------
        ClusterService.writeDataToClusters(fs, clusters, data);

        // ------------------------------------------------------------
        // 4) Allocate FDR sector via FDI
        // ------------------------------------------------------------
        int fdrSector = allocateFdrSector(image, format);

        // ------------------------------------------------------------
        // 5) Build FDR (JETZT MIT DATA CHAIN!)
        // ------------------------------------------------------------
        FileDescriptorRecord fdr = buildFdr(file, clusters, format);
        log.debug("Allocated FDR sector: {}", fdrSector);

        // ------------------------------------------------------------
        // 6) Write FDR (inkl. DCP)
        // ------------------------------------------------------------
        Sector fdrSec = image.getSector(fdrSector);
        FileDescriptorRecordIO.writeTo(fdrSec, fdr);
        abm.setUsed(fdrSector,true);
        fdrSec.flush();

        // ------------------------------------------------------------
        // 7) REMOVE LEVEL‑3 / DataChainBlockIO
        // ------------------------------------------------------------
        // ❌ DataChainBlockIO.writeClusterChain(image, fdrSector, clusters);

        // ------------------------------------------------------------
        // 8) Update FDI
        // ------------------------------------------------------------
        updateFdi(image, format, file.getFileName(), fdrSector);

        FileDescriptorIndex newFdi =
                FileDescriptorIndexIO.readFrom(image.getSector(format.getFdiSector()));
        fs.setFdi(newFdi);

        // Add FDR to filesystem model
        fs.addFile(fdr);

        // ------------------------------------------------------------
        // 9) Update VIB
        // ------------------------------------------------------------
        VolumeInformationBlock updatedVib = updateVibWithNewAbm(vib, abm);
        Sector vibSector = image.getSector(format.getVibSector());
        VolumeInformationBlockIO.writeTo(vibSector, updatedVib);
        vibSector.flush();
        fs.setVib(updatedVib);

        log.info("File created: {}", file.getFileName());

        return updatedVib;
    }

    public static void renameFile(
            Ti99FileSystem fs,
            String oldName,
            String newName) {

        Objects.requireNonNull(fs);
        Objects.requireNonNull(oldName);
        Objects.requireNonNull(newName);

        fs.validate();

        Ti99Image image = fs.getImage();
        DiskFormat format = image.getFormat();

        // 1) Find FDR
        FileDescriptorRecord fdr = fs.getFileByName(oldName);
        if (fdr == null) {
            throw new IllegalStateException("File not found: " + oldName);
        }

        // 2) Determine FDR sector
        int fdrSector = fs.getSectorForFile(oldName);
        if (fdrSector <= 0) {
            throw new IllegalStateException("FDI entry missing for: " + oldName);
        }

        // 3) Update FDR on disk
        Sector fdrSec = image.getSector(fdrSector);
        fdr.setFileName(newName);
        FileDescriptorRecordIO.writeTo(fdrSec, fdr);

        // 4) Update FDI
        renameInFdi(image, format, oldName, newName);

        // Reload updated FDI
        FileDescriptorIndex newFdi =
                FileDescriptorIndexIO.readFrom(image.getSector(format.getFdiSector()));
        fs.setFdi(newFdi);

        // 5) Update FS model
        fs.renameFile(oldName, newName);
    }
    
    private static void renameInFdi(Ti99Image image, DiskFormat format, String oldName, String newName) {
        Sector fdiSector = image.getSector(format.getFdiSector());
        FdiDirectoryIO dir = FdiDirectoryIO.readFrom(fdiSector, image);
        dir.rename(oldName.toUpperCase(), newName.toUpperCase());
        dir.writeTo(fdiSector);
        fdiSector.flush();
    }

    // ============================================================
    //  PUBLIC API – DELETE FILE
    // ============================================================

    public static VolumeInformationBlock deleteFile(
            Ti99FileSystem fs,
            String fileName) {

        Objects.requireNonNull(fs);
        Objects.requireNonNull(fileName);

        fs.validate();

        Ti99Image image = fs.getImage();
        DiskFormat format = image.getFormat();
        AllocationBitmap abm = fs.getAbm();
        VolumeInformationBlock vib = fs.getVib();

        FileDescriptorRecord fdr = fs.getFileByName(fileName);
        if (fdr == null) {
            throw new IllegalStateException("File not found: " + fileName);
        }

        int fdrSector = fs.getSectorForFile(fileName);
        if (fdrSector <= 0) {
            throw new IllegalStateException("FDI entry missing for: " + fileName);
        }

        // ------------------------------------------------------------
        // FREE SECTORS FROM FDR-DCP (NICHT aus DataChainBlockIO!)
        // ------------------------------------------------------------
        List<Integer> chain = fdr.getDataChain();
        for (int s : chain) {
            abm.freeCluster(format, s);
        }

        // Free FDR sector
        abm.free(fdrSector);

        clearSector(image.getSector(fdrSector));

        // Update FDI
        removeFromFdi(image, format, fileName);

        FileDescriptorIndex newFdi =
                FileDescriptorIndexIO.readFrom(image.getSector(format.getFdiSector()));
        fs.setFdi(newFdi);

        fs.removeFileByName(fileName);

        VolumeInformationBlock updatedVib = updateVibWithNewAbm(vib, abm);
        VolumeInformationBlockIO.writeTo(image.getSector(format.getVibSector()), updatedVib);
        fs.setVib(updatedVib);

        log.info("File deleted: {}", fileName);

        return updatedVib;
    }

    // ============================================================
    //  INTERNAL – FDR BUILDING
    // ============================================================

    private static int computeL3ForVar(byte[] raw) {

        // final int SECTOR_SIZE = 256;

        int lastSectorStart = (raw.length / DiskLayoutConstants.SECTOR_SIZE) * DiskLayoutConstants.SECTOR_SIZE;

        int pos = 0;
        int l3 = 0;

        while (pos < raw.length) {

            int len = Byte.toUnsignedInt(raw[pos]);
            int start = pos;
            int end = pos + 1 + len;

            // kaputter Record → abbrechen
            if (end > raw.length) {
                break;
            }

            // TIImageTool: nur Records, deren Längenbyte im letzten Sektor liegt
            if (start >= lastSectorStart) {
                l3++;
            }

            pos = end;

            // WICHTIG: wenn pos == raw.length → STOP
            if (pos == raw.length) {
                break;
            }
            
        }

        l3 = Math.max(0, l3 - 1);
        return l3;
    }

    private static FileDescriptorRecord buildFdr(
            Ti99File file,
            List<Integer> clusters,
            DiskFormat format) {

        FileDescriptorRecord fdr = new FileDescriptorRecord();

        byte[] raw  = file.getContent();         // echter Datenstrom

        // ------------------------------------------------------------
        // 1) Dateiname & Status
        // ------------------------------------------------------------
        fdr.setFileName(file.getFileName());
        fdr.setFileStatus(file.toFdrStatusByte());

        // ------------------------------------------------------------
        // 2) Record-Parameter (RecordLength, RecordsPerSector, EOF-Offset)
        // ------------------------------------------------------------
        int recordLength = file.getRecordLength();

        if (file.isProgram()) {
            // PROGRAM: keine Records, nur Byte-Stream
            fdr.setLogicalRecordLength(0);
            fdr.setRecordsPerSector(0);
            fdr.setEofOffset(raw.length % DiskLayoutConstants.SECTOR_SIZE);
        }
        else if (file.isFixed()) {
            // FIX: RecordsPerSector = 256 / RL, EOF-Offset immer 0
            fdr.setLogicalRecordLength(recordLength);
            fdr.setRecordsPerSector(DiskLayoutConstants.SECTOR_SIZE / recordLength);
            fdr.setEofOffset(0);
        }
        else if (file.isVariable()) {
            // VAR: 1 Record pro Sektor, EOF-Offset = Rest im letzten Sektor
            fdr.setLogicalRecordLength(recordLength);
            fdr.setRecordsPerSector(0);
            fdr.setEofOffset(raw.length % DiskLayoutConstants.SECTOR_SIZE);
        }

        // ------------------------------------------------------------
        // 2a) L3 – Anzahl logischer Datensätze (aus RAW!)
        // ------------------------------------------------------------
        int l3 = 0;

        if (file.isProgram()) {
            l3 = 0;
        }
        else if (file.isFixed()) {
            if (recordLength > 0) {
                l3 = raw.length / recordLength;
            }
        }
        else if (file.isVariable()) {
        	l3 = computeL3ForVar( raw );
        }

        fdr.setLevel3RecordsUsed(l3);

        // ------------------------------------------------------------
        // 3) Zeitstempel
        // ------------------------------------------------------------
        int timestamp = encodeFilDateTime(LocalDateTime.now());
        fdr.setCreationTimestamp(timestamp);
        fdr.setUpdateTimestamp(timestamp);

        // ------------------------------------------------------------
        // 4) Cluster → Sektorkette
        // ------------------------------------------------------------
        int sectorsPerCluster = format.getSectorsPerCluster();
        int firstDataSector   = FdrConstants.FIRST_DATA_SECTOR_SSSD;

        List<Integer> sectorChain = new ArrayList<>();

        for (int cluster : clusters) {
            int firstSector = firstDataSector + cluster * sectorsPerCluster;
            for (int i = 0; i < sectorsPerCluster; i++) {
                sectorChain.add(firstSector + i);
            }
        }

        // ------------------------------------------------------------
        // 5) Headerwerte
        // ------------------------------------------------------------
        int totalSectors = sectorChain.size();

        fdr.setTotalSectorsAllocated(totalSectors);
        fdr.setUsedSectors(totalSectors);
        fdr.setUsedClusters(clusters.size());
        fdr.setNextFdr(0);

        // ------------------------------------------------------------
        // 6) DCP-Kette in den FDR
        // ------------------------------------------------------------
        fdr.setDataChain(sectorChain);
        fdr.setFirstSector(sectorChain.get(0));
        fdr.setLastSector(sectorChain.get(sectorChain.size() - 1));

        // System.out.println("DEBUG-FDR: VAR RpS = " + fdr.getRecordsPerSector());
        return fdr;
    }

    // ============================================================
    //  REST UNVERÄNDERT
    // ============================================================

    private static int allocateFdrSector(Ti99Image image, DiskFormat format) {
        Sector fdiSector = image.getSector(format.getFdiSector());
        FdiDirectoryIO dir = FdiDirectoryIO.readFrom(fdiSector, image);

        List<FdiDirectoryIO.DirectoryEntry> entries = dir.getEntries();

        int first = format.getFirstFdrSector();
        int last  = format.getLastFdrSector();

        for (int s = first; s <= last; s++) {
            int sector = s;
            boolean used = entries.stream().anyMatch(e -> e.fdrSector() == sector);
            if (!used) {
                return sector;
            }
        }

        throw new IllegalStateException("No free FDR sector available");
    }

    private static void clearSector(Sector sector) {
        for (int i = 0; i < DiskLayoutConstants.SECTOR_SIZE; i++) {
            sector.set(i, (byte) 0x00);
        }
    }

    private static int encodeFilDateTime(LocalDateTime dt) {
        int year = dt.getYear();
        int month = dt.getMonthValue();
        int day = dt.getDayOfMonth();
        int hour = dt.getHour();
        int minute = dt.getMinute();
        int second = dt.getSecond() / 2;

        int nSecond = ((year - 1900) << 9) | (month << 5) | day;
        int nFirst = (hour << 11) | (minute << 5) | second;

        return (nFirst << 16) | (nSecond & 0xFFFF);
    }

    private static VolumeInformationBlock updateVibWithNewAbm(
            VolumeInformationBlock oldVib,
            AllocationBitmap abm) {

        return new VolumeInformationBlock(
                oldVib.getVolumeName(),
                oldVib.getTotalSectors(),
                oldVib.getSectorsPerTrack(),
                oldVib.getTracksPerSide(),
                oldVib.getSides(),
                oldVib.getDensity(),
                oldVib.getSignature(),
                oldVib.getDir1Name(),
                oldVib.getDir1Pointer(),
                oldVib.getDir2Name(),
                oldVib.getDir2Pointer(),
                oldVib.getDir3Name(),
                oldVib.getDir3Pointer(),
                abm
        );
    }

    private static void updateFdi(Ti99Image image, DiskFormat format, String name, int fdrSector) {
        Sector fdiSector = image.getSector(format.getFdiSector());
        FdiDirectoryIO dir = FdiDirectoryIO.readFrom(fdiSector, image);
        dir.add(name.toUpperCase(), fdrSector);
        dir.writeTo(fdiSector);
        fdiSector.flush();
    }

    private static void removeFromFdi(Ti99Image image, DiskFormat format, String name) {
        Sector fdiSector = image.getSector(format.getFdiSector());
        FdiDirectoryIO dir = FdiDirectoryIO.readFrom(fdiSector, image);
        dir.remove(name.toUpperCase());
        dir.writeTo(fdiSector);
        fdiSector.flush();
    }
    
}
