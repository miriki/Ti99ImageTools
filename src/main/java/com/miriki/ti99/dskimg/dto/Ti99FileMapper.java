package com.miriki.ti99.dskimg.dto;

import com.miriki.ti99.dskimg.domain.Ti99File;
import com.miriki.ti99.dskimg.domain.enums.HfdcEncoding;

public final class Ti99FileMapper {

    private Ti99FileMapper() {}

    public static Ti99FileDTO toDTO(Ti99File file) {

        // HFDC type description
        String typeDescription =
                file.getKind().name() + "/" +
                file.getFormat().name() + "/" +
                (file.getEncoding() == HfdcEncoding.INT ? "BINARY" : "ASCII");

        return new Ti99FileDTO(
                file.getFileName(),
                typeDescription,
                file.getRecordLength(),
                file.getContent(),
                file.getFlags(),
                file.getRecordsPerSector(),
                file.getTimestamp()
        );
    }
}
