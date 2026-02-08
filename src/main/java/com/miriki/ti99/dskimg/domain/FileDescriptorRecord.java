package com.miriki.ti99.dskimg.domain;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.List;

import com.miriki.ti99.dskimg.domain.constants.DiskLayoutConstants;
import com.miriki.ti99.dskimg.domain.enums.HfdcEncoding;
import com.miriki.ti99.dskimg.domain.enums.HfdcFileKind;
import com.miriki.ti99.dskimg.domain.enums.RecordFormat;

/**
 * Represents a TI-99 HFDC / Level-3 File Descriptor Record (FDR).
 *
 * This class models the exact on-disk layout of the FDR (bytes 0x00–0x1B),
 * plus additional convenience fields computed by higher-level components.
 */
public final class FileDescriptorRecord {

    // ============================================================
    //  HFDC / LEVEL-3 FDR FIELDS (EXACT ON-DISK LAYOUT)
    // ============================================================

    private String fileName = "";
    private int extendedRecordLength = 0;
    private int fileStatus = 0;
    private int recordsPerSector = 0;
    private int totalSectorsAllocated = 0;
    private int eofOffset = 0;
    private int logicalRecordLength = 0;
    private int level3RecordsUsed = 0;
    private long creationTimestamp = 0;
    private long updateTimestamp = 0;

    // ============================================================
    //  CONVENIENCE FIELDS
    // ============================================================

    /** DCP blocks (unexpanded). */
    private List<DataChainPointer> dcpList = new ArrayList<>();

    /** Expanded list of all sectors belonging to the file. */
    private List<Integer> dataChain = new ArrayList<>();

    private int usedSectors = 0;
    private int usedClusters = 0;

    private int firstSector = 0;
    private int lastSector = 0;
    private int nextFdr = 0;

    // ============================================================
    //  BASIC STATE
    // ============================================================

    public boolean isEmpty() {
        return fileName == null || fileName.isBlank();
    }

    // ============================================================
    //  GETTERS – EXACT FDR FIELDS
    // ============================================================

    public String getFileName() { return fileName; }
    public int getExtendedRecordLength() { return extendedRecordLength; }
    public int getFileStatus() { return fileStatus; }
    public int getRecordsPerSector() { return recordsPerSector; }
    public int getTotalSectorsAllocated() { return totalSectorsAllocated; }
    public int getEofOffset() { return eofOffset; }
    public int getLogicalRecordLength() { return logicalRecordLength; }
    public int getLevel3RecordsUsed() { return level3RecordsUsed; }
    public long getCreationTimestamp() { return creationTimestamp; }
    public long getUpdateTimestamp() { return updateTimestamp; }

    // ============================================================
    //  GETTERS – CONVENIENCE FIELDS
    // ============================================================

    public List<DataChainPointer> getDataChainPointers() {
        return Collections.unmodifiableList(dcpList);
    }

    public List<Integer> getDataChain() {
        return Collections.unmodifiableList(dataChain);
    }

    public int getUsedSectors() { return usedSectors; }
    public int getUsedClusters() { return usedClusters; }
    public int getFirstSector() { return firstSector; }
    public int getLastSector() { return lastSector; }
    public int getNextFdr() { return nextFdr; }

    /*
    public int getFileSizeInBytes() {
        if (usedSectors <= 0) return 0;
        int bytesPerSector = logicalRecordLength * recordsPerSector;
        return (usedSectors - 1) * bytesPerSector + eofOffset * logicalRecordLength;
    }
    */
    public int getFileSizeInBytes() {
        if (totalSectorsAllocated <= 0) return 0;
        return (totalSectorsAllocated - 1) * DiskLayoutConstants.SECTOR_SIZE + eofOffset;
    }

    // ============================================================
    //  STATUS BYTE HANDLING
    // ============================================================

    public FdrStatus getStatus() {
        return FdrStatus.fromByte(fileStatus);
    }

    public void setStatus(FdrStatus status) {
        this.fileStatus = status.toByte();
    }

    // HFDC-spezifische Sicht

    public HfdcFileKind getKind() {
        return getStatus().getKind();
    }

    public HfdcEncoding getEncoding() {
        return getStatus().getEncoding();
    }

    public RecordFormat getRecordFormat() {
        return getStatus().getFormat();
    }

    public EnumSet<FileAttribute> getAttributes() {
        return getStatus().getAttributes();
    }

    public boolean isProtected() { return getAttributes().contains(FileAttribute.PROTECTED); }
    public boolean isBackup()    { return getAttributes().contains(FileAttribute.BACKUP); }
    public boolean isEmulated()  { return getAttributes().contains(FileAttribute.EMULATED); }

    // ============================================================
    //  FRAGMENTATION
    // ============================================================

    /**
     * HFDC definition:
     * A file is fragmented if it has more than one DCP block.
     */
    public boolean isFragmented() {
        return dcpList.size() > 1;
    }

    // ============================================================
    //  SETTERS – EXACT FDR FIELDS
    // ============================================================

    public void setFileName(String v) { fileName = (v == null ? "" : v); }
    public void setExtendedRecordLength(int v) { extendedRecordLength = v & 0xFFFF; }
    public void setFileStatus(int v) { fileStatus = v & 0xFF; }
    public void setRecordsPerSector(int v) { recordsPerSector = v & 0xFF; }
    public void setTotalSectorsAllocated(int v) { totalSectorsAllocated = v & 0xFFFF; }
    public void setEofOffset(int v) { eofOffset = v & 0xFF; }
    public void setLogicalRecordLength(int v) { logicalRecordLength = v & 0xFF; }
    public void setLevel3RecordsUsed(int v) { level3RecordsUsed = v & 0xFFFF; }
    public void setCreationTimestamp(long v) { creationTimestamp = v; }
    public void setUpdateTimestamp(long v) { updateTimestamp = v; }

    // ============================================================
    //  SETTERS – CONVENIENCE FIELDS
    // ============================================================

    public void setDataChainPointers(List<DataChainPointer> list) {
        this.dcpList = new ArrayList<>(list);
    }

    public void setDataChain(List<Integer> chain) {
        this.dataChain = new ArrayList<>(chain);
    }

    public void setUsedSectors(int v) { usedSectors = v & 0xFFFF; }
    public void setUsedClusters(int v) { usedClusters = v & 0xFFFF; }
    public void setFirstSector(int v) { firstSector = v & 0xFFFF; }
    public void setLastSector(int v) { lastSector = v & 0xFFFF; }
    public void setNextFdr(int v) { nextFdr = v & 0xFFFF; }

    // ============================================================
    //  FLUENT MODIFIERS
    // ============================================================

    public FileDescriptorRecord withDataChainPointers(List<DataChainPointer> v) { setDataChainPointers(v); return this; }
    public FileDescriptorRecord withDataChain(List<Integer> v) { setDataChain(v); return this; }
    public FileDescriptorRecord withUsedSectors(int v) { setUsedSectors(v); return this; }
    public FileDescriptorRecord withUsedClusters(int v) { setUsedClusters(v); return this; }
    public FileDescriptorRecord withRecordLength(int v) { setLogicalRecordLength(v); return this; }
}
