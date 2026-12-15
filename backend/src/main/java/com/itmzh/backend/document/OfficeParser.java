package com.itmzh.backend.document;

import org.apache.poi.EncryptedDocumentException;
import org.apache.poi.hwpf.HWPFDocument;
import org.apache.poi.hslf.usermodel.HSLFSlideShow;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xwpf.usermodel.*;
import org.apache.poi.sl.usermodel.*;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;
import static com.itmzh.backend.document.DocumentData.*;

@Component
public class OfficeParser {
    private static final long MAX_EXPANDED_BYTES=64L*1024*1024;
    private final DocumentSettings settings;
    public OfficeParser(DocumentSettings settings){this.settings=settings;}

    public void validate(Path path,DocumentFormat format){read(path,format);}
    public ParsedDocument parse(Path path,DocumentFormat format){
        var parsed=read(path,format);
        if(parsed.pages().isEmpty())throw error("NO_EXTRACTABLE_TEXT","未提取到 Office 正文文字；纯图片资料可导出为 PDF 后进行图片识别");
        return parsed;
    }
    private ParsedDocument read(Path path,DocumentFormat format){
        if(format.zipped())checkArchive(path);
        try(var input=Files.newInputStream(path)){
            var text=new TextCollector(format.word()?settings.getMaxWordBlocks():settings.getMaxPages());
            if(format==DocumentFormat.DOCX){
                try(var doc=new XWPFDocument(input)){
                    if(!doc.getPackagePart().getContentType().equals("application/vnd.openxmlformats-officedocument.wordprocessingml.document.main+xml"))throw error("DOCUMENT_TYPE_MISMATCH","文档内容与扩展名不一致");
                    for(var element:doc.getBodyElements())text.add(blockText(element,0));
                }
            }else if(format==DocumentFormat.DOC){
                try(var doc=new HWPFDocument(input)){
                    var range=doc.getRange();
                    for(int i=0;i<range.numParagraphs();i++)text.add(range.getParagraph(i).text().replace('\u0007','\t'));
                }
            }else{
                try(SlideShow<?,?> slides=format==DocumentFormat.PPTX?new XMLSlideShow(input):new HSLFSlideShow(input)){
                    if(slides instanceof XMLSlideShow xml&&!xml.getPackagePart().getContentType().equals("application/vnd.openxmlformats-officedocument.presentationml.presentation.main+xml"))throw error("DOCUMENT_TYPE_MISMATCH","文档内容与扩展名不一致");
                    if(slides.getSlides().size()>settings.getMaxPages())throw error("OFFICE_LOCATION_LIMIT","幻灯片数量超过处理上限");
                    for(var slide:slides.getSlides()){
                        var builder=new StringBuilder();
                        for(var shape:slide.getShapes())appendShape(builder,shape,0);
                        text.add(builder.toString());
                    }
                }
            }
            return new ParsedDocument(text.count,List.copyOf(text.pages));
        }catch(DocumentError e){throw e;}
        catch(EncryptedDocumentException e){throw error("ENCRYPTED_OFFICE","暂不支持加密或密码保护的 Office 文件");}
        catch(IOException|RuntimeException e){throw error("INVALID_OFFICE","Office 文件损坏、加密或格式不匹配，无法读取");}
    }
    private String blockText(IBodyElement element,int depth){
        if(depth>8)throw error("OFFICE_NESTING_LIMIT","文档表格嵌套过深");
        if(element instanceof XWPFParagraph paragraph)return paragraph.getText();
        if(element instanceof XWPFTable table){
            var result=new StringBuilder();
            for(var row:table.getRows()){
                for(var cell:row.getTableCells()){
                    for(var child:cell.getBodyElements())append(result,blockText(child,depth+1));
                    append(result,"\t");
                }
                append(result,"\n");
            }
            return result.toString();
        }
        return "";
    }
    private void appendShape(StringBuilder result,Shape<?,?> shape,int depth){
        if(depth>16)throw error("OFFICE_NESTING_LIMIT","幻灯片组合嵌套过深");
        if(shape instanceof TextShape<?,?> text)append(result,text.getText()+"\n");
        else if(shape instanceof TableShape<?,?> table){
            for(int row=0;row<table.getNumberOfRows();row++){
                for(int col=0;col<table.getNumberOfColumns();col++){
                    var cell=table.getCell(row,col);if(cell!=null)append(result,cell.getText()+"\t");
                }
                append(result,"\n");
            }
        }else if(shape instanceof GroupShape<?,?> group)for(var child:group.getShapes())appendShape(result,child,depth+1);
    }
    private void append(StringBuilder result,String value){
        if((long)result.length()+value.length()>2L*settings.getMaxCharacters())throw error("DOCUMENT_TEXT_TOO_LARGE","文档提取文本超过处理上限");
        result.append(value);
    }
    private final class TextCollector {
        final List<PageText> pages=new ArrayList<>();final int limit;int count,total;
        TextCollector(int limit){this.limit=limit;}
        void add(String value){
            if(++count>limit)throw error("OFFICE_LOCATION_LIMIT","文档正文块或幻灯片数量超过处理上限");
            String clean=value.replace("\r\n","\n").replace('\r','\n').replace("\u0000","");
            total+=clean.codePointCount(0,clean.length());
            if(total>settings.getMaxCharacters())throw error("DOCUMENT_TEXT_TOO_LARGE","文档提取文本超过处理上限");
            if(!clean.isBlank())pages.add(new PageText(count,clean));
        }
    }
    // Read actual expanded bytes too: central-directory size fields alone are insufficient.
    private void checkArchive(Path path){
        try(var zip=new ZipFile(path.toFile())){
            var entries=zip.entries();long total=0;int count=0;byte[] buffer=new byte[8192];
            while(entries.hasMoreElements()){
                var entry=entries.nextElement();if(++count>4096||entry.getSize()>MAX_EXPANDED_BYTES)throw error("OFFICE_ARCHIVE_LIMIT","Office 压缩包内容超过处理上限");
                if(entry.isDirectory())continue;
                try(var stream=zip.getInputStream(entry)){for(int n;(n=stream.read(buffer))!=-1;){total+=n;if(total>MAX_EXPANDED_BYTES)throw error("OFFICE_ARCHIVE_LIMIT","Office 解压内容超过处理上限");}}
            }
        }catch(DocumentError e){throw e;}catch(IOException e){throw error("INVALID_OFFICE","Office 压缩结构损坏，无法读取");}
    }
    private DocumentError error(String code,String message){return new DocumentError(HttpStatus.UNPROCESSABLE_CONTENT,code,message);}
}
