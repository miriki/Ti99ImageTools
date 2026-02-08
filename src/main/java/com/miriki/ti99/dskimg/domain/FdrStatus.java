package com.miriki.ti99.dskimg.domain;

import java.util.EnumSet;

import com.miriki.ti99.dskimg.domain.enums.HfdcEncoding;
import com.miriki.ti99.dskimg.domain.enums.HfdcFileKind;
import com.miriki.ti99.dskimg.domain.enums.RecordFormat;

public final class FdrStatus {

    private static final int BIT_PROGRAM = 0b00000001;
    private static final int BIT_BINARY  = 0b00000010;
    private static final int BIT_PROTECT = 0b00001000;
    private static final int BIT_BACKUP  = 0b00010000;
    private static final int BIT_EMULATE = 0b00100000;
    private static final int BIT_VAR     = 0b10000000;

    private final HfdcFileKind kind;
    private final HfdcEncoding encoding;
    private final RecordFormat format;
    private final EnumSet<FileAttribute> attributes;

    public FdrStatus(HfdcFileKind kind,
                     HfdcEncoding encoding,
                     RecordFormat format,
                     EnumSet<FileAttribute> attributes) {
        this.kind = kind;
        this.encoding = encoding;
        this.format = format;
        this.attributes = EnumSet.copyOf(attributes);
    }

    public HfdcFileKind getKind() {
        return kind;
    }

    public HfdcEncoding getEncoding() {
        return encoding;
    }

    public RecordFormat getFormat() {
        return format;
    }

    public EnumSet<FileAttribute> getAttributes() {
        return EnumSet.copyOf(attributes);
    }

    public static FdrStatus fromByte(int status) {

        HfdcFileKind kind =
                (status & BIT_PROGRAM) != 0 ? HfdcFileKind.PROGRAM : HfdcFileKind.DATA;

        HfdcEncoding encoding =
                (status & BIT_BINARY) != 0 ? HfdcEncoding.INT : HfdcEncoding.DIS;

        RecordFormat format =
                (status & BIT_VAR) != 0 ? RecordFormat.VAR : RecordFormat.FIX;

        EnumSet<FileAttribute> attrs = EnumSet.noneOf(FileAttribute.class);
        if ((status & BIT_PROTECT) != 0) attrs.add(FileAttribute.PROTECTED);
        if ((status & BIT_BACKUP)  != 0) attrs.add(FileAttribute.BACKUP);
        if ((status & BIT_EMULATE) != 0) attrs.add(FileAttribute.EMULATED);

        return new FdrStatus(kind, encoding, format, attrs);
    }

    public int toByte() {
        int b = 0;
        if (kind == HfdcFileKind.PROGRAM) b |= BIT_PROGRAM;
        if (encoding == HfdcEncoding.INT) b |= BIT_BINARY;
        if (format == RecordFormat.VAR) b |= BIT_VAR;
        for (FileAttribute a : attributes) b |= a.mask;
        return b;
    }
}
