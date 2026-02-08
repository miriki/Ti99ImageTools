package com.miriki.ti99.dskimg.impl;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

import com.miriki.ti99.blockdev.api.BlockDevice;
import com.miriki.ti99.blockdev.api.BlockDeviceException;
import com.miriki.ti99.blockdev.api.BlockDeviceFactory;
import com.miriki.ti99.blockdev.api.DiskGeometry;

import com.miriki.ti99.dskimg.Ti99DiskImage;
import com.miriki.ti99.dskimg.dto.*;
import com.miriki.ti99.dskimg.fs.FileWriter;
import com.miriki.ti99.dskimg.io.FileDescriptorIndexIO;
import com.miriki.ti99.dskimg.io.FileDescriptorRecordIO;
import com.miriki.ti99.dskimg.io.VolumeInformationBlockIO;
import com.miriki.ti99.dskimg.domain.*;
import com.miriki.ti99.dskimg.domain.constants.VolumeConstants;
import com.miriki.ti99.dskimg.domain.enums.HfdcEncoding;
import com.miriki.ti99.dskimg.domain.enums.HfdcFileKind;
import com.miriki.ti99.dskimg.domain.enums.RecordFormat;
import com.miriki.ti99.dskimg.domain.fscheck.FilesystemCheckResult;
import com.miriki.ti99.dskimg.domain.fscheck.FilesystemRepairReport;
import com.miriki.ti99.dskimg.domain.io.ImageFormatter;
import com.miriki.ti99.dskimg.domain.io.Ti99FileIO;

public class Ti99DiskImageImpl implements Ti99DiskImage {

    private Path sourcePath;
    private DiskFormatPreset formatPreset;
    private DiskFormat format;

    private BlockDevice blockDevice;
    private Ti99Image domainImage;

    @Override
    public DiskFormat getFormat() {
        return format;
    }

    @Override
    public DiskFormatPreset getFormatPreset() {
        return formatPreset;
    }

    public Ti99Image getDomainImage() {
        return domainImage;
    }

    // ============================================================
    // ======================= CONSTRUCTORS ========================
    // ============================================================

    public Ti99DiskImageImpl(Path path) {
        loadFromDisk(path);
    }

    public Ti99DiskImageImpl(DiskFormatPreset preset) {
        createEmptyImage(preset);
    }

    public Ti99DiskImageImpl(Ti99Image image) {
        this.domainImage = Objects.requireNonNull(image);
        this.format = image.getFormat();
        this.formatPreset = null;
    }

    // ============================================================
    // ===================== INTERNAL HELPERS ======================
    // ============================================================

    private void loadFromDisk(Path path) {
        try {
            byte[] raw = Files.readAllBytes(path);

            DiskFormatPreset preset = null;
            try {
                preset = DiskFormat.detectFormat(raw);
            } catch (Exception ignore) {}

            DiskGeometry geom;

            if (preset != null) {
                this.formatPreset = preset;
                this.format = preset.getFormat();
                geom = DiskGeometryMapper.toGeometry(preset);
            } else {
                Optional<DiskGeometry> geomOpt =
                        DiskGeometryMapper.detectAnyGeometry(raw.length);

                if (geomOpt.isEmpty()) {
                    throw new IllegalArgumentException("Unknown disk geometry for file: " + path);
                }

                geom = geomOpt.get();
                this.formatPreset = null;
                this.format = DiskFormat.generic(geom);
            }

            this.blockDevice = BlockDeviceFactory.openRawImage(path.toString(), geom);
            this.domainImage = new Ti99Image(format, blockDevice);
            this.sourcePath = path;

        } catch (IOException | BlockDeviceException e) {
            throw new RuntimeException("Failed to read disk image: " + path, e);
        }
    }

    public static Ti99FileSystem loadFileSystem(Ti99Image image) {
        Objects.requireNonNull(image);

        DiskFormat format = image.getFormat();

        VolumeInformationBlock vib =
                VolumeInformationBlockIO.readFrom(image.getSector(format.getVibSector()));

        AllocationBitmap abm = vib.getAbm();

        FileDescriptorIndex fdi =
                FileDescriptorIndexIO.readFrom(image.getSector(format.getFdiSector()));

        Ti99FileSystem fs = new Ti99FileSystem(image);
        fs.setVib(vib);
        fs.setAbm(abm);
        fs.setFdi(fdi);

        for (int sector : fdi.getFdrSectors()) {
            if (sector == 0) continue;

            FileDescriptorRecord fdr =
                    FileDescriptorRecordIO.readFrom(image.getSector(sector));

            fdr.setFirstSector(sector); // ⭐ MUSS REIN ⭐
            
            if (!fdr.isEmpty() && !fdr.getFileName().isBlank()) {
                fs.addFile(fdr);
            }
        }

        return fs;
    }

    private void createEmptyImage(DiskFormatPreset preset) {
        Objects.requireNonNull(preset);

        this.formatPreset = preset;
        this.format = preset.getFormat();

        try {
            DiskGeometry geom = DiskGeometryMapper.toGeometry(preset);

            this.blockDevice = BlockDeviceFactory.openRawImage(null, geom);
            this.domainImage = new Ti99Image(format, blockDevice);

            ImageFormatter.initialize(domainImage,VolumeConstants.DEFAULT_VOLUME_NAME);

            this.sourcePath = null;

        } catch (BlockDeviceException e) {
            throw new RuntimeException("Failed to create empty image", e);
        }
    }

    public static void saveFileSystem(Ti99Image image, Ti99FileSystem fs) {

        DiskFormat format = image.getFormat();

        // 1. VIB zurückschreiben
        VolumeInformationBlockIO.writeTo(
                image.getSector(format.getVibSector()),
                fs.getVib()
        );

        // 2. ABM zurückschreiben
        /*
        AllocationBitmapIO.writeTo(
                image.getSector(format.getAbmSector()),
                fs.getAbm()
        );
        */

        // 3. FDI zurückschreiben
        FileDescriptorIndexIO.writeTo(
                image.getSector(format.getFdiSector()),
                fs.getFdi()
        );

        // 4. FDRs zurückschreiben
        List<FileDescriptorRecord> files = fs.getFiles();
        int[] sectors = fs.getFdi().getFdrSectors();

        for (int i = 0; i < files.size(); i++) {
            int sector = sectors[i];
            if (sector > 0) {
                FileDescriptorRecordIO.writeTo(
                        image.getSector(sector),
                        files.get(i)
                );
            }
        }
    }

    // ============================================================
    // =============== 1. DISK IMAGE LIFECYCLE =====================
    // ============================================================

    @Override
    public void format(DiskFormatPreset preset) {
        createEmptyImage(preset);
    }

    @Override
    public void setVolumeName(String name) {
        Objects.requireNonNull(name);

        Ti99FileSystem fs = loadFileSystem(domainImage);
        fs.getVib().setVolumeName(name);

        VolumeInformationBlockIO.writeTo(
                domainImage.getSector(format.getVibSector()),
                fs.getVib()
        );
    }

    @Override
    public void save(Path target) {
        Objects.requireNonNull(target);

        try {
            byte[] raw = blockDevice.readAll();
            Files.write(target, raw);
            this.sourcePath = target;
        } catch (IOException | BlockDeviceException e) {
            throw new RuntimeException("Failed to save disk image: " + target, e);
        }
    }

    @Override
    public void save() {
        if (sourcePath == null) {
            throw new IllegalStateException("No source path defined. Use save(Path) instead.");
        }
        save(sourcePath);
    }

    // ============================================================
    // ================== 2. FILE OPERATIONS =======================
    // ============================================================

    @Override
    public void writeFile(String name,
                          byte[] data,
                          HfdcFileKind kind,
                          HfdcEncoding encoding,
                          RecordFormat format,
                          int recordLength) {

        Objects.requireNonNull(name);
        Objects.requireNonNull(data);
        Objects.requireNonNull(kind);
        Objects.requireNonNull(encoding);
        Objects.requireNonNull(format);

        Ti99FileSystem fs = loadFileSystem(domainImage);

        Ti99File file = new Ti99File();
        file.setFileName(name);
        file.setKind(kind);
        file.setEncoding(encoding);
        file.setFormat(format);
        file.setRecordLength(recordLength);
        file.setContent(data);      // <-- Packing passiert jetzt HIER automatisch

        file.pack();
        FileWriter.createFile(fs, file);
    }

    @Override
    public void writeFile(String name,
                          Path hostFile,
                          HfdcFileKind kind,
                          HfdcEncoding encoding,
                          RecordFormat format,
                          int recordLength) throws IOException {

        byte[] data = Files.readAllBytes(hostFile);
        writeFile(name, data, kind, encoding, format, recordLength);
    }

    @Override
    public void writeTiFile(byte[] tifilesData) {
        throw new UnsupportedOperationException(
                "TI-FILES import is handled by the FIAD module. " +
                "Use FiadService.importTiFile(...) instead."
        );
    }

    @Override
    public void writeTiFile(Path hostFile) {
        throw new UnsupportedOperationException(
                "TI-FILES import is handled by the FIAD module. " +
                "Use FiadService.importTiFile(...) instead."
        );
    }

    @Override
    public byte[] readFile(String name) throws IOException {
        Objects.requireNonNull(name);

        Ti99FileSystem fs = loadFileSystem(domainImage);

        FileDescriptorRecord fdr = fs.getFiles().stream()
                .filter(f -> name.equalsIgnoreCase(f.getFileName()))
                .findFirst()
                .orElse(null);

        if (fdr == null) {
            throw new IOException("File not found: " + name);
        }

        Ti99File file = Ti99FileIO.readFile(fs, fdr);

        return file.getContent();
    }

    @Override
    public byte[] readTiFile(String name) throws IOException {
        Ti99FileSystem fs = loadFileSystem(domainImage);

        FileDescriptorRecord fdr = fs.getFiles().stream()
                .filter(f -> name.equalsIgnoreCase(f.getFileName()))
                .findFirst()
                .orElseThrow(() -> new IOException("File not found: " + name));

        Ti99File file = Ti99FileIO.readFile(fs, fdr);

        return file.getContent();
    }

    @Override
    public void exportFile(String name, Path target) throws IOException {
        byte[] data = readFile(name);
        Files.write(target, data);
    }

    @Override
    public void exportTiFile(String name, Path target) throws IOException {
        byte[] data = readTiFile(name);
        Files.write(target, data);
    }

    @Override
    public void renameFile(String oldName, String newName) {
        Objects.requireNonNull(oldName);
        Objects.requireNonNull(newName);

        Ti99FileSystem fs = loadFileSystem(domainImage);
        FileWriter.renameFile(fs, oldName, newName);
    }

    @Override
    public void deleteFile(String name, boolean safeDelete) {
        Objects.requireNonNull(name);

        Ti99FileSystem fs = loadFileSystem(domainImage);
        FileWriter.deleteFile(fs, name);
    }

    // ============================================================
    // ==================== 3. DISK ANALYSIS ========================
    // ============================================================

    @Override
    public List<Ti99FileDTO> listFiles() {
        Ti99FileSystem fs = loadFileSystem(domainImage);

        return Ti99FileIO.readDirectory(fs).stream()
                .map(Ti99FileMapper::toDTO)
                .toList();
    }

    @Override
    public boolean exists(String name) {
        Objects.requireNonNull(name);
        return listFiles().stream()
                .anyMatch(f -> name.equalsIgnoreCase(f.getFileName()));
    }

    @Override
    public VolumeInformationBlockDTO getVib() { return null; }

    @Override
    public AllocationBitmapDTO getAbm() { return null; }

    @Override
    public List<FileDescriptorRecordDTO> getAllFdrs() { return List.of(); }

    // ============================================================
    // =========== 4. FILESYSTEM CHECK & REPAIR ====================
    // ============================================================

    @Override
    public FilesystemCheckResult check() { return null; }

    @Override
    public FilesystemRepairReport repair() { return null; }
}
