package com.itmzh.backend.document;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class PdfParserTests {
    @TempDir Path directory;
    private final DocumentSettings settings = new DocumentSettings();
    private final PdfParser parser = new PdfParser(settings,org.mockito.Mockito.mock(OcrService.class),new OcrSettings());

    @Test
    void threeTextPdfsKeepOriginalPageNumbersAndSkipBlankPages() throws Exception {
        String[][] samples = {
                {"Dependency injection supplies dependencies through constructors.", "", "Spring manages components as beans."},
                {"PostgreSQL stores relational data.", "", "The pgvector extension supports vector similarity search."},
                {"The Moon orbits Earth.", "", "Mars is a planet in the solar system."}
        };
        String[] names = {"java-notes.pdf", "postgres-notes.pdf", "astronomy-notes.pdf"};
        for (int i = 0; i < samples.length; i++) {
            Path file = directory.resolve(names[i]);
            byte[] pdf = PdfFixtures.pdf(samples[i]); Files.write(file, pdf);
            var parsed = parser.parse(file);
            assertEquals(3, parsed.pageCount());
            assertEquals(List.of(1, 3), parsed.pages().stream().map(DocumentData.PageText::pageNumber).toList());
            assertTrue(parsed.pages().getFirst().text().contains(samples[i][0]));
            String export = System.getProperty("studyhub.fixtureDirectory");
            if (export != null) { Files.createDirectories(Path.of(export)); Files.write(Path.of(export).resolve(names[i]), pdf); }
        }
    }

    @Test
    void blankScanHasExplicitNoTextError() throws Exception {
        Path file = directory.resolve("scan.pdf"); Files.write(file, PdfFixtures.pdf(""));
        assertEquals("NO_EXTRACTABLE_TEXT", assertThrows(DocumentError.class, () -> parser.parse(file)).code());
    }
    @Test
    void damagedAndEncryptedPdfsAreRejected() throws Exception {
        Path file = directory.resolve("bad.pdf"); Files.writeString(file, "%PDF-broken");
        assertEquals("INVALID_PDF", assertThrows(DocumentError.class, () -> parser.parse(file)).code());
        Files.write(file, PdfFixtures.encrypted());
        assertEquals("ENCRYPTED_PDF", assertThrows(DocumentError.class, () -> parser.validate(file)).code());
    }
    @Test
    void limitsPagesAndExtractedCharacters() throws Exception {
        Path file = directory.resolve("large.pdf"); Files.write(file, PdfFixtures.pdf("hello", "world"));
        settings.setMaxPages(1);
        assertEquals("PDF_PAGE_LIMIT", assertThrows(DocumentError.class, () -> parser.parse(file)).code());
        settings.setMaxPages(10); settings.setMaxCharacters(2);
        assertEquals("PDF_TEXT_TOO_LARGE", assertThrows(DocumentError.class, () -> parser.parse(file)).code());
    }
}
