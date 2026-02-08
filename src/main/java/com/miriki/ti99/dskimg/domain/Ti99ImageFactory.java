package com.miriki.ti99.dskimg.domain;

import java.util.Objects;

import com.miriki.ti99.blockdev.api.BlockDevice;
import com.miriki.ti99.blockdev.api.BlockDeviceException;
import com.miriki.ti99.blockdev.api.BlockDeviceFactory;
import com.miriki.ti99.blockdev.api.DiskGeometry;
import com.miriki.ti99.dskimg.domain.io.ImageFormatter;
import com.miriki.ti99.dskimg.impl.DiskGeometryMapper;
import com.miriki.ti99.dskimg.io.VolumeInformationBlockIO;

/**
 * High-level factory for creating new, empty TI-99 disk images.
 *
 * Responsibilities:
 *   - determine preset from DiskFormat
 *   - create BlockDevice
 *   - instantiate Ti99Image
 *   - run low-level formatting (ImageFormatter)
 *   - apply volume metadata (volume name)
 */
public final class Ti99ImageFactory {

    private Ti99ImageFactory() {
        // utility class – no instances
    }

    // ============================================================
    //  PUBLIC API
    // ============================================================

    /**
     * Creates a new, empty TI-99 disk image using the given DiskFormat.
     * The image is fully formatted (VIB, ABM, FDI) and ready for use.
     *
     * @param format     disk geometry and layout
     * @param volumeName optional volume name (null or blank = default)
     */
    public static Ti99Image createEmptyImage(DiskFormat format, String volumeName) {

        Objects.requireNonNull(format, "format must not be null");

        // ------------------------------------------------------------
        // 1. Find matching preset for this DiskFormat
        // ------------------------------------------------------------
        DiskFormatPreset preset = DiskFormatPreset.allPresets().stream()
                .filter(p -> p.getFormat().equals(format))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException(
                        "No DiskFormatPreset matches the given DiskFormat: " + format
                ));

        // ------------------------------------------------------------
        // 2. Determine physical geometry
        // ------------------------------------------------------------
        DiskGeometry geom = DiskGeometryMapper.toGeometry(preset);

        try {
            // ------------------------------------------------------------
            // 3. Create BlockDevice
            // ------------------------------------------------------------
            BlockDevice dev = BlockDeviceFactory.openRawImage(null, geom);

            // ------------------------------------------------------------
            // 4. Create image wrapper
            // ------------------------------------------------------------
            Ti99Image image = new Ti99Image(format, dev);

            // ------------------------------------------------------------
            // 5. Low-level formatting (clear sectors, write VIB, ABM, FDI)
            // ------------------------------------------------------------
            ImageFormatter.initialize(image,volumeName);

            // ------------------------------------------------------------
            // 6. Apply volume name (optional)
            // ------------------------------------------------------------
            if (volumeName != null && !volumeName.isBlank()) {

                String normalizedName = volumeName.trim();

                var vibSector = image.getSector(format.getVibSector());
                var vib = VolumeInformationBlockIO.readFrom(vibSector);

                vib.setVolumeName(normalizedName);

                VolumeInformationBlockIO.writeTo(vibSector, vib);
            }

            return image;

        } catch (BlockDeviceException e) {
            throw new RuntimeException("Failed to create empty image", e);
        }
    }

}
