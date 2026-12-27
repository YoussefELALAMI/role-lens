package com.rolelens.api.job.utilities;

import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.text.PDFTextStripper;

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

    @Override
    protected float computeFontHeight(PDFont font) throws IOException {
        return Math.min(super.computeFontHeight(font), TALLEST_LETTER);
    }
}
