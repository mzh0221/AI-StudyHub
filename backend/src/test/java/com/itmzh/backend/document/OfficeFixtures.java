package com.itmzh.backend.document;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import java.io.*;

public final class OfficeFixtures {
    private OfficeFixtures(){}
    public static byte[] create(DocumentFormat format)throws IOException {
        var out=new ByteArrayOutputStream();
        switch(format){
            case DOCX -> {try(var doc=new XWPFDocument()){
                doc.createParagraph().createRun().setText("依赖注入通过构造方法传入依赖。😀");
                doc.createParagraph();
                var table=doc.createTable(1,2);table.getRow(0).getCell(0).setText("Spring容器");table.getRow(0).getCell(1).setText("管理Bean生命周期。");
                doc.write(out);
            }}
            case DOC -> {try(var source=OfficeFixtures.class.getResourceAsStream("/office/empty.doc");var doc=new HWPFDocument(source)){
                doc.getRange().insertBefore("依赖注入通过构造方法传入依赖。\r\rSpring容器管理Bean生命周期。\r");doc.write(out);
            }}
            case PPTX -> {try(var slides=new XMLSlideShow()){
                slides.createSlide().createTextBox().setText("依赖注入通过构造方法传入依赖。😀");slides.createSlide();
                var slide=slides.createSlide();slide.createGroup().createTextBox().setText("Spring容器管理Bean生命周期。");
                var table=slide.createTable(1,2);table.getCell(0,0).setText("表格");table.getCell(0,1).setText("保留引用。");slides.write(out);
            }}
            case PPT -> {try(var slides=new HSLFSlideShow()){
                slides.createSlide().createTextBox().setText("依赖注入通过构造方法传入依赖。");slides.createSlide();
                slides.createSlide().createTextBox().setText("Spring容器管理Bean生命周期。");slides.write(out);
            }}
            default -> throw new IllegalArgumentException();
        }
        return out.toByteArray();
    }
}
