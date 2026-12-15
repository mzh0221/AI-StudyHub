package com.itmzh.backend.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.*;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.http.HttpStatus;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class OcrParserTests {
    @TempDir Path directory;
    DocumentSettings documents=new DocumentSettings();OcrSettings settings=new OcrSettings();
    OcrService ocr=mock(OcrService.class);
    PdfParser parser=new PdfParser(documents,ocr,settings);
    static void imagePage(PDDocument pdf,PDPage page) throws Exception {
        var image=new BufferedImage(1000,250,BufferedImage.TYPE_INT_RGB);
        var graphics=image.createGraphics();graphics.setColor(Color.WHITE);graphics.fillRect(0,0,1000,250);
        graphics.setColor(Color.BLACK);graphics.setFont(new Font("SansSerif",Font.PLAIN,50));graphics.drawString("Moon orbits Earth",50,130);graphics.dispose();
        try(var content=new PDPageContentStream(pdf,page)) {
            content.drawImage(LosslessFactory.createFromImage(pdf,image),40,500,500,125);
        }finally{image.flush();}
    }
    private Path mixed() throws Exception {
        Path file=directory.resolve("mixed.pdf");
        try(PDDocument pdf=Loader.loadPDF(PdfFixtures.pdf("native text","","","last page"))) {
            imagePage(pdf,pdf.getPage(2));pdf.save(file.toFile());
        }
        return file;
    }
    @Test void onlyImagePagesUseOcrAndKeepOriginalPageNumbers() throws Exception {
        when(ocr.recognize(any(),eq(2),anyLong())).thenReturn("月球围绕地球运行");
        var result=parser.parse(mixed());
        assertEquals(4,result.pageCount());assertEquals(List.of(1,3,4),result.pages().stream().map(DocumentData.PageText::pageNumber).toList());
        assertTrue(result.pages().getFirst().text().contains("native text"));assertEquals("月球围绕地球运行",result.pages().get(1).text());
        verify(ocr,times(1)).recognize(any(),eq(2),anyLong());
    }
    @Test void blankOcrOutputDoesNotInventPageText() throws Exception {
        when(ocr.recognize(any(),eq(2),anyLong())).thenReturn("   ");
        assertEquals(List.of(1,4),parser.parse(mixed()).pages().stream().map(DocumentData.PageText::pageNumber).toList());
    }
    @Test void disabledOcrKeepsTextExtractionUsable() throws Exception {
        settings.setEnabled(false);
        assertEquals(List.of(1,4),parser.parse(mixed()).pages().stream().map(DocumentData.PageText::pageNumber).toList());
        verifyNoInteractions(ocr);
    }
    @Test void ocrFailureIsNotSilentlyReplacedWithPartialSuccess() throws Exception {
        when(ocr.recognize(any(),eq(2),anyLong())).thenThrow(new DocumentError(HttpStatus.GATEWAY_TIMEOUT,"OCR_TIMEOUT","timeout"));
        assertEquals("OCR_TIMEOUT",assertThrows(DocumentError.class,()->parser.parse(mixed())).code());
    }
    @Test void recognizedTextIsCoveredByTheExistingCharacterLimit() throws Exception {
        documents.setMaxCharacters(20);when(ocr.recognize(any(),eq(2),anyLong())).thenReturn("好".repeat(50));
        assertEquals("PDF_TEXT_TOO_LARGE",assertThrows(DocumentError.class,()->parser.parse(mixed())).code());
    }
    @Test void boundsTheNumberOfOcrPages() throws Exception {
        Path file=directory.resolve("scans.pdf");
        try(var pdf=new PDDocument()) {
            for(int i=0;i<2;i++){var page=new PDPage();pdf.addPage(page);imagePage(pdf,page);}pdf.save(file.toFile());
        }
        settings.setMaxPages(1);when(ocr.recognize(any(),anyInt(),anyLong())).thenReturn("recognized");
        assertEquals("OCR_PAGE_LIMIT",assertThrows(DocumentError.class,()->parser.parse(file)).code());
        verify(ocr,times(1)).recognize(any(),anyInt(),anyLong());
    }
}
