package io.testloom.ingest;

import io.testloom.common.BadRequestException;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xwpf.extractor.XWPFWordExtractor;
import org.apache.poi.xwpf.usermodel.XWPFDocument;

/** Turns an uploaded test basis document into plain text. */
public final class TextExtractor {

    private TextExtractor() {
    }

    public static String extract(String filename, byte[] bytes) {
        String name = filename.toLowerCase(Locale.ROOT);
        String text;
        try {
            if (name.endsWith(".pdf")) {
                try (var doc = Loader.loadPDF(bytes)) {
                    text = new PDFTextStripper().getText(doc);
                }
                if (text.isBlank()) {
                    throw new BadRequestException("This PDF has no selectable text. Run OCR on it first.");
                }
            } else if (name.endsWith(".docx")) {
                try (var doc = new XWPFDocument(new ByteArrayInputStream(bytes)); var ex = new XWPFWordExtractor(doc)) {
                    text = ex.getText();
                }
            } else if (name.endsWith(".md") || name.endsWith(".txt")) {
                text = new String(bytes, StandardCharsets.UTF_8);
            } else {
                throw new BadRequestException(filename + " is not a PDF, Word, Markdown or text file.");
            }
        } catch (IOException e) {
            throw new BadRequestException(filename + " could not be read. Check that the file is not damaged or password protected.");
        }
        text = text.replace("\r\n", "\n").replace('\r', '\n').strip();
        if (text.isEmpty()) {
            throw new BadRequestException(filename + " has no text in it.");
        }
        return text;
    }
}
