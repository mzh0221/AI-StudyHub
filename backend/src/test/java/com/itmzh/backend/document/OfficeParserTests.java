package com.itmzh.backend.document;
import org.junit.jupiter.api.*;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.api.io.TempDir;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import java.nio.file.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class OfficeParserTests {
    @TempDir Path directory;
    final DocumentSettings settings=new DocumentSettings();
    final OfficeParser office=new OfficeParser(settings);
    @ParameterizedTest @EnumSource(value=DocumentFormat.class,names={"DOC","DOCX","PPT","PPTX"})
    void extractsRealTextAndKeepsBlankLocations(DocumentFormat format)throws Exception{
        Path path=directory.resolve("notes."+format.extension());Files.write(path,OfficeFixtures.create(format));
        office.validate(path,format);var result=office.parse(path,format);
        assertTrue(result.pageCount()>=3);assertEquals(2,result.pages().size());
        assertEquals(1,result.pages().get(0).pageNumber());assertEquals(3,result.pages().get(1).pageNumber());
        assertTrue(result.pages().get(0).text().contains("构造方法"));assertTrue(result.pages().get(1).text().contains("生命周期"));
        if(format==DocumentFormat.PPTX)assertTrue(result.pages().get(1).text().contains("保留引用"));
    }
    @Test void rejectsDamagedAndWrongOfficeContainer()throws Exception{
        Path path=directory.resolve("bad.docx");Files.writeString(path,"not a zip");assertEquals("INVALID_OFFICE",assertThrows(DocumentError.class,()->office.parse(path,DocumentFormat.DOCX)).code());
        Path word=directory.resolve("word.pptx");Files.write(word,OfficeFixtures.create(DocumentFormat.DOCX));assertThrows(DocumentError.class,()->office.parse(word,DocumentFormat.PPTX));
    }
    @Test void emptyWordIsValidatedButCannotBeIndexed()throws Exception{
        Path path=directory.resolve("empty.docx");try(var doc=new XWPFDocument();var out=Files.newOutputStream(path)){doc.createParagraph();doc.write(out);}
        office.validate(path,DocumentFormat.DOCX);assertEquals("NO_EXTRACTABLE_TEXT",assertThrows(DocumentError.class,()->office.parse(path,DocumentFormat.DOCX)).code());
    }
    @Test void enforcesTextAndLocationBudgets()throws Exception{
        Path path=directory.resolve("notes.docx");Files.write(path,OfficeFixtures.create(DocumentFormat.DOCX));
        settings.setMaxCharacters(5);assertEquals("DOCUMENT_TEXT_TOO_LARGE",assertThrows(DocumentError.class,()->office.parse(path,DocumentFormat.DOCX)).code());
        settings.setMaxCharacters(2000000);settings.setMaxWordBlocks(2);assertEquals("OFFICE_LOCATION_LIMIT",assertThrows(DocumentError.class,()->office.parse(path,DocumentFormat.DOCX)).code());
        Path slides=directory.resolve("slides.ppt");Files.write(slides,OfficeFixtures.create(DocumentFormat.PPT));settings.setMaxPages(2);
        assertEquals("OFFICE_LOCATION_LIMIT",assertThrows(DocumentError.class,()->office.parse(slides,DocumentFormat.PPT)).code());
    }
    @Test void boundsArchiveEntriesBeforeOpeningOfficeXml()throws Exception{
        Path path=directory.resolve("too-many.docx");try(var zip=new ZipOutputStream(Files.newOutputStream(path))){for(int i=0;i<4097;i++){zip.putNextEntry(new ZipEntry("entry"+i));zip.closeEntry();}}
        assertEquals("OFFICE_ARCHIVE_LIMIT",assertThrows(DocumentError.class,()->office.parse(path,DocumentFormat.DOCX)).code());
    }
}
