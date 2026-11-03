package com.itmzh.backend.document;

import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.encryption.*;
import java.io.ByteArrayOutputStream;
import java.io.IOException;

public final class PdfFixtures {
    private PdfFixtures() { }
    public static byte[] pdf(String... pages) throws IOException {
        try (PDDocument document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            for (String text : pages) {
                PDPage page = new PDPage(); document.addPage(page);
                if (text != null && !text.isBlank()) {
                    try (var stream = new PDPageContentStream(document, page)) {
                        stream.beginText();
                        stream.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 12);
                        stream.setLeading(15);
                        stream.newLineAtOffset(50, 750);
                        for (String line : text.split("\n")) { stream.showText(line); stream.newLine(); }
                        stream.endText();
                    }
                }
            }
            document.save(output); return output.toByteArray();
        }
    }
    public static byte[] encrypted() throws IOException {
        try (PDDocument document = new PDDocument(); var output = new ByteArrayOutputStream()) {
            document.addPage(new PDPage());
            var policy = new StandardProtectionPolicy("owner-secret", "user-secret", new AccessPermission());
            policy.setEncryptionKeyLength(128); document.protect(policy);
            document.save(output); return output.toByteArray();
        }
    }
}
