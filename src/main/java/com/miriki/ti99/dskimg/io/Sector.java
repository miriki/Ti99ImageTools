package com.miriki.ti99.dskimg.io;

import java.util.Objects;

import com.miriki.ti99.blockdev.api.BlockDevice;
import com.miriki.ti99.blockdev.api.BlockDeviceException;
import com.miriki.ti99.dskimg.domain.constants.DiskLayoutConstants;

/**
 * Represents a 256-byte sector backed by a BlockDevice.
 *
 * NEW:
 *  - Sector knows its BlockDevice
 *  - Sector knows its index
 *  - Sector writes changes back via flush()
 */
public final class Sector {

    private final BlockDevice device;
    private final int index;
    private final byte[] data;

    public Sector(BlockDevice device, int index, byte[] sectorBytes) {
        this.device = Objects.requireNonNull(device, "device must not be null");
        this.index = index;

        Objects.requireNonNull(sectorBytes, "sectorBytes must not be null");
        if (sectorBytes.length != DiskLayoutConstants.SECTOR_SIZE) {
            throw new IllegalArgumentException(
                    "Sector must be exactly " + DiskLayoutConstants.SECTOR_SIZE + " bytes"
            );
        }

        this.data = sectorBytes;
    }

    // ============================================================
    // READ ACCESS
    // ============================================================

    public byte[] getBytes() {
        return data; // NO COPY — this is intentional and required
    }

    public byte get(int offset) {
        checkOffset(offset);
        return data[offset];
    }

    public int getSize() {
        return DiskLayoutConstants.SECTOR_SIZE;
    }

    // ============================================================
    // WRITE ACCESS
    // ============================================================

    public void set(int offset, byte value) {
        checkOffset(offset);
        data[offset] = value;
    }

    public void setData(byte[] newData) {
        Objects.requireNonNull(newData);
        if (newData.length != DiskLayoutConstants.SECTOR_SIZE) {
            throw new IllegalArgumentException(
                    "Sector data must be exactly " + DiskLayoutConstants.SECTOR_SIZE + " bytes"
            );
        }
        System.arraycopy(newData, 0, data, 0, data.length);
    }

    /**
     * Writes the modified sector back to the BlockDevice.
     */
    public void flush() {
        try {
            device.writeSector(index, data);
        } catch (BlockDeviceException e) {
            throw new RuntimeException("Failed to write sector " + index, e);
        }
    }

    // ============================================================
    // INTERNAL HELPERS
    // ============================================================

    private void checkOffset(int offset) {
        if (offset < 0 || offset >= DiskLayoutConstants.SECTOR_SIZE) {
            throw new IndexOutOfBoundsException("Sector byte index " + offset);
        }
    }
}
