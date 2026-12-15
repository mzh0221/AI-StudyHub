package com.itmzh.backend.document;

import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.junit.jupiter.api.condition.DisabledOnOs;
import org.junit.jupiter.api.condition.OS;
import java.nio.file.*;
import java.time.Duration;
import java.util.concurrent.TimeUnit;
import static org.junit.jupiter.api.Assertions.*;

@DisabledOnOs(OS.WINDOWS)
class OcrServiceTests {
    @TempDir Path directory;
    OcrSettings settings=new OcrSettings();
    @BeforeEach void setup() throws Exception {
        Path data=Files.createDirectory(directory.resolve("models"));
        Files.writeString(data.resolve("eng.traineddata"),"test fixture");
        settings.setLanguages("eng");settings.setTessdataDirectory(data.toString());
    }
    private Path command(String body) throws Exception {
        Path command=directory.resolve("ocr command with spaces");
        Files.writeString(command,"#!/bin/sh\n"+body);assertTrue(command.toFile().setExecutable(true));
        settings.setCommand(command.toString());return command;
    }
    private PDDocument pdf() {var pdf=new PDDocument();pdf.addPage(new PDPage(new PDRectangle(200,200)));return pdf;}
    @Test void argumentsAreNotShellInterpolatedAndTemporaryFilesAreRemoved() throws Exception {
        Path marker=directory.resolve("input-path");
        command("printf '%s' \"$1\" > '"+marker+"'\nprintf '中文 OCR result' > \"$2.txt\"\n");
        try(var pdf=pdf()) {
            assertEquals("中文 OCR result",new OcrService(settings).recognize(pdf,0,System.nanoTime()+TimeUnit.SECONDS.toNanos(10)));
        }
        Path temporary=Path.of(Files.readString(marker)).getParent();assertFalse(Files.exists(temporary));
    }
    @Test void missingExecutableHasAnActionableError() {
        settings.setCommand(directory.resolve("not-installed").toString());
        try(var pdf=pdf()) {
            assertEquals("OCR_UNAVAILABLE",assertThrows(DocumentError.class,()->new OcrService(settings).recognize(pdf,0,Long.MAX_VALUE)).code());
        }catch(java.io.IOException e){throw new RuntimeException(e);}
    }
    @Test void missingLanguageDoesNotInvokeCommand() throws Exception {
        Files.delete(Path.of(settings.getTessdataDirectory()).resolve("eng.traineddata"));
        settings.setCommand("not-installed");
        try(var pdf=pdf()) {assertEquals("OCR_UNAVAILABLE",assertThrows(DocumentError.class,()->new OcrService(settings).recognize(pdf,0,Long.MAX_VALUE)).code());}
    }
    @Test void killsTimedOutChildAndCleansItsFiles() throws Exception {
        Path marker=directory.resolve("input-path");
        command("printf '%s' \"$1\" > '"+marker+"'\nexec sleep 30\n");settings.setPageTimeoutSeconds(1);
        try(var pdf=pdf()) {
            assertTimeout(Duration.ofSeconds(8),()->assertEquals("OCR_TIMEOUT",assertThrows(DocumentError.class,()->new OcrService(settings).recognize(pdf,0,Long.MAX_VALUE)).code()));
        }
        assertFalse(Files.exists(Path.of(Files.readString(marker)).getParent()));
    }
    @Test void handlesProcessFailureAndCapsOutputSize() throws Exception {
        command("printf 'failed' >&2\nexit 1\n");
        try(var pdf=pdf()) {assertEquals("OCR_FAILED",assertThrows(DocumentError.class,()->new OcrService(settings).recognize(pdf,0,Long.MAX_VALUE)).code());}
        command("printf 'too much output' > \"$2.txt\"\n");settings.setMaxOutputBytes(3);
        try(var pdf=pdf()) {assertEquals("OCR_TEXT_TOO_LARGE",assertThrows(DocumentError.class,()->new OcrService(settings).recognize(pdf,0,Long.MAX_VALUE)).code());}
    }
    @Test void rejectsOversizedRasterAndExpiredDocumentBudgetBeforeRendering() throws Exception {
        settings.setMaxPixels(1);
        try(var pdf=pdf()) {assertEquals("OCR_IMAGE_TOO_LARGE",assertThrows(DocumentError.class,()->new OcrService(settings).recognize(pdf,0,Long.MAX_VALUE)).code());}
        settings.setMaxPixels(12_000_000);
        try(var pdf=pdf()) {assertEquals("OCR_TIMEOUT",assertThrows(DocumentError.class,()->new OcrService(settings).recognize(pdf,0,System.nanoTime()-1)).code());}
    }
}
