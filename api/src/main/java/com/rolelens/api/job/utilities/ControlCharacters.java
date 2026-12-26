package com.rolelens.api.job.utilities;

import java.util.regex.Pattern;

public final class ControlCharacters {

    private static final Pattern CONTROL_CHARACTERS =
            Pattern.compile("[\\x00-\\x08\\x0B\\x0C\\x0E-\\x1F\\x7F]");

    private ControlCharacters() {
    }

    /**
     * Drops control characters, keeping tabs and line breaks. Icon fonts (FontAwesome phone,
     * LinkedIn and GitHub icons on a CV) can come out of PDFBox as NUL (0x00), which Postgres
     * refuses in a text column, so the upload failed with a 500. A pasted ad can hold one too.
     */
    public static String remove(String text) {
        if (text == null) {
            return null;
        }
        return CONTROL_CHARACTERS.matcher(text).replaceAll("");
    }
}
