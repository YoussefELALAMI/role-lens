package com.rolelens.api.job.utilities;

import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.pdfbox.text.TextPosition;

import java.io.IOException;

/**
 * Takes the text out of a PDF, one line of the page per line.
 * <p>
 * PDFBox tells two lines apart by the height of their letters, and some fonts announce letters taller than
 * the space between two lines. The two lines then come out as one, with their words stuck together:
 * "Django,Docker".
 */
public class CvTextStripper extends PDFTextStripper {

    /** Compared with the size of the font. Capital letters are about this tall in the usual fonts. */
    private static final float TALLEST_LETTER = 0.75f;

    private final int maxLength;
    private int length;

    /** @param maxLength how many letters to take at most, spaces included */
    public CvTextStripper(int maxLength) {
        this.maxLength = maxLength;
    }

    @Override
    protected float computeFontHeight(PDFont font) throws IOException {
        return Math.min(super.computeFontHeight(font), TALLEST_LETTER);
    }

    /**
     * Stops at the first letter over the limit. A PDF is compressed: a file of 1 MB can hold 600 MB of text, which
     * would fill the memory before anyone could look at its length.
     */
    @Override
    protected void processTextPosition(TextPosition letter) {
        length += letter.getUnicode().length();
        if (length > maxLength) {
            throw new TooMuchTextException();
        }
        super.processTextPosition(letter);
    }

    /** The PDF has more letters than the limit. */
    public static class TooMuchTextException extends RuntimeException {
    }
}
