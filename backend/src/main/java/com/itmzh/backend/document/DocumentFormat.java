package com.itmzh.backend.document;

import org.springframework.http.HttpStatus;
import java.util.Locale;

public enum DocumentFormat {
    PDF("pdf", "application/pdf"),
    DOC("doc", "application/msword"),
    DOCX("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document"),
    PPT("ppt", "application/vnd.ms-powerpoint"),
    PPTX("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation"),
    MD("md", "text/markdown");

    private final String extension;
    private final String mediaType;
    DocumentFormat(String extension,String mediaType){this.extension=extension;this.mediaType=mediaType;}
    public String extension(){return extension;}
    public String mediaType(){return mediaType;}
    public boolean word(){return this==DOC||this==DOCX;}
    public boolean zipped(){return this==DOCX||this==PPTX;}
    public String locationLabel(int number){return word()||this==MD?"正文块 "+number:this==PDF?"第 "+number+" 页":"幻灯片 "+number;}
    public boolean accepts(String type){
        if(this==MD){
            if(type==null||type.isBlank())return true;
            String base=type.split(";",2)[0].strip().toLowerCase(Locale.ROOT);
            return java.util.Set.of("text/markdown","text/x-markdown","text/plain","application/octet-stream").contains(base);
        }
        return type!=null&&(mediaType.equalsIgnoreCase(type)||"application/octet-stream".equalsIgnoreCase(type)||(zipped()&&"application/zip".equalsIgnoreCase(type)));}
    public static DocumentFormat fromFilename(String filename){
        String lower=filename.toLowerCase(Locale.ROOT);
        for(var format:values())if(lower.endsWith("."+format.extension))return format;
        throw new DocumentError(HttpStatus.UNSUPPORTED_MEDIA_TYPE,"UNSUPPORTED_DOCUMENT","支持 PDF、Word（doc/docx）、PowerPoint（ppt/pptx）和 Markdown（md）文件");
    }
}
