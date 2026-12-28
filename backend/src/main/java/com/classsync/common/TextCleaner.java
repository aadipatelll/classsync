package com.classsync.common;

import java.util.regex.Pattern;

public final class TextCleaner {

    private static final Pattern CONTROL_CHARS = Pattern.compile("\\p{Cntrl}");

    private TextCleaner() {}

    /** Trims and drops control characters. PostgreSQL rejects the NUL character in text columns. */
    public static String clean(String value) {
        return value == null ? null : CONTROL_CHARS.matcher(value).replaceAll("").strip();
    }
}
