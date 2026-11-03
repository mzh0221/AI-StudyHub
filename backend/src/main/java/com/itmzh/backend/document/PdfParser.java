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

import static com.itmzh.backend.document.DocumentData.*;

@Component
public class PdfParser {
    private final DocumentSettings settings;
    public PdfParser(DocumentSettings settings) { this.settings = settings; }

    public void validate(Path path) {
        try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
            check(pdf);
        } catch (InvalidPasswordException exception) {
            throw error("ENCRYPTED_PDF", "暂不支持加密 PDF");
        } catch (IOException exception) {
            throw error("INVALID_PDF", "PDF 文件损坏或无法读取");
        }
    }

    public ParsedPdf parse(Path path) {
        try (PDDocument pdf = Loader.loadPDF(path.toFile())) {
            check(pdf);
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true);
            var pages = new ArrayList<PageText>();
            int total = 0;
            for (int page = 1; page <= pdf.getNumberOfPages(); page++) {
                stripper.setStartPage(page);
                stripper.setEndPage(page);
                String text = stripper.getText(pdf).replace("\r\n", "\n").replace('\r', '\n')
                        .replace("\u0000", "");
                total += text.codePointCount(0, text.length());
                if (total > settings.getMaxCharacters()) {
                    throw error("PDF_TEXT_TOO_LARGE", "PDF 提取文本超过处理上限");
                }
                if (!text.isBlank()) pages.add(new PageText(page, text));
            }
            if (pages.isEmpty()) throw error("NO_EXTRACTABLE_TEXT", "PDF 没有可提取文本，扫描件需要 OCR，当前尚未支持");
            return new ParsedPdf(pdf.getNumberOfPages(), java.util.List.copyOf(pages));
        } catch (InvalidPasswordException exception) {
            throw error("ENCRYPTED_PDF", "暂不支持加密 PDF");
        } catch (IOException exception) {
            throw error("INVALID_PDF", "PDF 文件损坏或无法读取");
        }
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
