package com.rolelens.api.job.utilities;

import com.rolelens.api.support.TestPdfs;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CvTextStripperTest {

    private static final int NO_LIMIT = Integer.MAX_VALUE;

    private static String read(byte[] pdf, PDFTextStripper stripper) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return stripper.getText(document);
        }
    }

    @Test
    void givesOneLineOfTheTextPerLineOfThePage() throws IOException {
        byte[] pdf = TestPdfs.withLines("Skills: Python, Django,", "Docker, Redis");

        assertThat(read(pdf, new CvTextStripper(NO_LIMIT)).lines())
                .containsExactly("Skills: Python, Django,", "Docker, Redis");
    }

    @Test
    void keepsTwoLinesApartWhenTheFontAnnouncesTallLetters() throws IOException {
        byte[] pdf = TestPdfs.withTallLetters("Skills: Python, Django,", "Docker, Redis");

        assertThat(read(pdf, new CvTextStripper(NO_LIMIT)).lines())
                .containsExactly("Skills: Python, Django,", "Docker, Redis");
        // Without that, this test would prove nothing: PDFBox alone puts the two lines together.
        assertThat(read(pdf, new PDFTextStripper()).lines()).hasSize(1);
    }

    @Test
    void readsATextThatIsExactlyAsLongAsTheLimit() throws IOException {
        byte[] pdf = TestPdfs.withLines("12345", "67890");

        assertThat(read(pdf, new CvTextStripper(10)).lines()).containsExactly("12345", "67890");
    }

    @Test
    void stopsAtTheFirstLetterOverTheLimit() {
        byte[] pdf = TestPdfs.withLines("12345", "67890", "!");

        assertThatThrownBy(() -> read(pdf, new CvTextStripper(10)))
                .isInstanceOf(CvTextStripper.TooMuchTextException.class);
    }
}
