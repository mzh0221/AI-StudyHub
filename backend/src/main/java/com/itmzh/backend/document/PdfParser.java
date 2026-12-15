package com.itmzh.backend.document;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.encryption.InvalidPasswordException;
import org.apache.pdfbox.text.PDFTextStripper;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;
import org.apache.pdfbox.pdmodel.PDResources;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.pdmodel.graphics.form.PDFormXObject;

import static com.itmzh.backend.document.DocumentData.*;

@Component
public class PdfParser {
    private final DocumentSettings settings;
    private final OcrService ocr;
    private final OcrSettings ocrSettings;
    public PdfParser(DocumentSettings settings,OcrService ocr,OcrSettings ocrSettings) {
        this.settings=settings;this.ocr=ocr;this.ocrSettings=ocrSettings;
    }

    public void validate(Path path) {
        try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
            check(pdf);
        } catch (InvalidPasswordException exception) {
            throw error("ENCRYPTED_PDF", "暂不支持加密 PDF");
        } catch (IOException exception) {
            throw error("INVALID_PDF", "PDF 文件损坏或无法读取");
        }
    }

    public ParsedDocument parse(Path path) {
        try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
            check(pdf);
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            var pages = new ArrayList<PageText>();
            int total = 0,ocrPages=0;
            long deadline=System.nanoTime()+java.util.concurrent.TimeUnit.SECONDS.toNanos(ocrSettings.getDocumentTimeoutSeconds());
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdf).replace("\r\n", "\n").replace('\r', '\n')
                        .replace("\u0000", "");
                if(text.isBlank() && ocrSettings.isEnabled() && hasImages(pdf.getPage(page-1).getResources(),new HashSet<>())) {
                    if(++ocrPages>ocrSettings.getMaxPages())throw error("OCR_PAGE_LIMIT","需识别的图片页过多，请拆分 PDF 后重试");
                    text=ocr.recognize(pdf,page-1,deadline);
                }
                total += text.codePointCount(0, text.length());
                if (total > settings.getMaxCharacters()) {
                    throw error("PDF_TEXT_TOO_LARGE", "PDF 提取文本超过处理上限");
                }
                if (!text.isBlank()) pages.add(new PageText(page, text));
            }
            if (pages.isEmpty()) throw error("NO_EXTRACTABLE_TEXT", "PDF 未提取或识别出文字，请确认页面清晰且包含文字");
            return new ParsedDocument(pdf.getNumberOfPages(), java.util.List.copyOf(pages));
        } catch (InvalidPasswordException exception) {
            throw error("ENCRYPTED_PDF", "暂不支持加密 PDF");
        } catch (IOException exception) {
            throw error("INVALID_PDF", "PDF 文件损坏或无法读取");
        }
    }

    private boolean hasImages(PDResources resources,Set<org.apache.pdfbox.cos.COSDictionary> visited) throws IOException {
        if(resources==null || !visited.add(resources.getCOSObject()))return false;
        for(var name:resources.getXObjectNames()) {
            var object=resources.getXObject(name);
            if(object instanceof PDImageXObject)return true;
            if(object instanceof PDFormXObject form && hasImages(form.getResources(),visited))return true;
        }
        return false;
    }

    private void check(PDDocument pdf) {
        if (pdf.isEncrypted()) throw error("ENCRYPTED_PDF", "暂不支持加密 PDF");
        if (pdf.getNumberOfPages() < 1 || pdf.getNumberOfPages() > settings.getMaxPages()) {
            throw error("PDF_PAGE_LIMIT", "PDF 页数不在允许范围内");
        }
    }
    private DocumentError error(String code, String message) {
        return new DocumentError(HttpStatus.UNPROCESSABLE_CONTENT, code, message);
    }
}
