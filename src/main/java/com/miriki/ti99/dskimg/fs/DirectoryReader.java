package com.miriki.ti99.dskimg.fs;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

import com.miriki.ti99.dskimg.domain.*;
import com.miriki.ti99.dskimg.domain.enums.HfdcEncoding;
import com.miriki.ti99.dskimg.domain.enums.HfdcFileKind;
import com.miriki.ti99.dskimg.domain.enums.RecordFormat;
import com.miriki.ti99.dskimg.dto.HfdcDirectoryEntry;
import com.miriki.ti99.dskimg.fs.format.RecordFormatFormatter;
import com.miriki.ti99.dskimg.fs.format.RecordLengthFormatter;

public final class DirectoryReader {

    private DirectoryReader() {}

    public static List<HfdcDirectoryEntry> read(Ti99FileSystem fs) {
        Objects.requireNonNull(fs, "filesystem must not be null");
        fs.validate();

        List<HfdcDirectoryEntry> result = new ArrayList<>();

        for (FileDescriptorRecord fdr : fs.getFiles()) {

            FdrStatus status = fdr.getStatus();

            HfdcFileKind kind = status.getKind();
            HfdcEncoding encoding = status.getEncoding();
            RecordFormat recordFormat = status.getFormat();
            RecordLength recordLength = RecordLength.fromFdr(fdr);

            // HFDC type description
            String typeDescription =
                    kind.name() + " / " +
                    recordFormat.name() + " / " +
                    (encoding == HfdcEncoding.INT ? "BINARY" : "ASCII");

            String formatDescription =
                    RecordFormatFormatter.describe(recordFormat);

            String lengthDescription =
                    RecordLengthFormatter.describe(recordLength);

            result.add(new HfdcDirectoryEntry(
                    fdr.getFileName(),
                    fs.getSectorForFile(fdr.getFileName()),
                    fdr.getTotalSectorsAllocated(),
                    fdr.getFileSizeInBytes(),
                    typeDescription,
                    formatDescription,
                    lengthDescription,
                    status.getAttributes().contains(FileAttribute.PROTECTED),
                    fdr.isFragmented(),
                    fdr.getCreationTimestamp(),
                    fdr.getUpdateTimestamp()
            ));
        }

        result.sort(Comparator.comparing(HfdcDirectoryEntry::fileName,
                String.CASE_INSENSITIVE_ORDER));

        return result;
    }
}
