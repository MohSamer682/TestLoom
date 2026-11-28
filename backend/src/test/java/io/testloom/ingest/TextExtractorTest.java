package io.testloom.ingest;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.testloom.common.BadRequestException;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.junit.jupiter.api.Test;

class TextExtractorTest {

    @Test
    void readsTextAndMarkdown() {
        assertEquals("# Leave\nEmployees submit requests.", TextExtractor.extract("srs.md", "# Leave\r\nEmployees submit requests.".getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void readsWordDocuments() throws Exception {
        var out = new ByteArrayOutputStream();
        try (var doc = new XWPFDocument()) {
            doc.createParagraph().createRun().setText("REQ: A manager approves leave within 2 days.");
            doc.write(out);
        }
        assertTrue(TextExtractor.extract("srs.docx", out.toByteArray()).contains("A manager approves leave within 2 days."));
    }

    @Test
    void readsPdfsWithATextLayer() throws Exception {
        assertTrue(TextExtractor.extract("srs.pdf", pdf("Leave balance cannot go below zero.")).contains("Leave balance cannot go below zero."));
    }

    @Test
    void refusesScannedPdfs() throws Exception {
        var e = assertThrows(BadRequestException.class, () -> TextExtractor.extract("scan.pdf", pdf(null)));
        assertEquals("This PDF has no selectable text. Run OCR on it first.", e.getMessage());
    }

    @Test
    void refusesOtherFileTypes() {
        var e = assertThrows(BadRequestException.class, () -> TextExtractor.extract("photo.png", new byte[] {1, 2}));
        assertEquals("photo.png is not a PDF, Word, Markdown or text file.", e.getMessage());
    }

    static byte[] pdf(String text) throws Exception {
        try (var doc = new PDDocument()) {
            var page = new PDPage();
            doc.addPage(page);
            if (text != null) {
                try (var cs = new PDPageContentStream(doc, page)) {
                    cs.beginText();
                    cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                    cs.newLineAtOffset(72, 700);
                    cs.showText(text);
                    cs.endText();
                }
            }
            var out = new ByteArrayOutputStream();
            doc.save(out);
            return out.toByteArray();
        }
    }
}
