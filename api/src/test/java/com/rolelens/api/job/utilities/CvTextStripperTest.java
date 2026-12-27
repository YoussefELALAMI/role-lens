package com.rolelens.api.job.utilities;

import com.rolelens.api.support.TestPdfs;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

class CvTextStripperTest {

    private static String read(byte[] pdf, PDFTextStripper stripper) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return stripper.getText(document);
        }
    }

    @Test
    void givesOneLineOfTheTextPerLineOfThePage() throws IOException {
        byte[] pdf = TestPdfs.withLines("Skills: Python, Django,", "Docker, Redis");

        assertThat(read(pdf, new CvTextStripper()).lines()).containsExactly("Skills: Python, Django,", "Docker, Redis");
    }

    @Test
    void keepsTwoLinesApartWhenTheFontAnnouncesTallLetters() throws IOException {
        byte[] pdf = TestPdfs.withTallLetters("Skills: Python, Django,", "Docker, Redis");

        assertThat(read(pdf, new CvTextStripper()).lines()).containsExactly("Skills: Python, Django,", "Docker, Redis");
        // Without that, this test would prove nothing: PDFBox alone puts the two lines together.
        assertThat(read(pdf, new PDFTextStripper()).lines()).hasSize(1);
    }
}
