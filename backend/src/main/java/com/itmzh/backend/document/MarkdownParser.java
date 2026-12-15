package com.itmzh.backend.document;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import static com.itmzh.backend.document.DocumentData.*;

@Component
public class MarkdownParser {
    private static final Pattern FENCE=Pattern.compile("^ {0,3}(`{3,}|~{3,})(.*)$");
    private final DocumentSettings settings;
    public MarkdownParser(DocumentSettings settings){this.settings=settings;}
    public void validate(byte[] bytes){read(bytes);}
    public ParsedDocument parse(Path path){
        try(var input=Files.newInputStream(path)){
            var parsed=read(input.readNBytes(Math.toIntExact(settings.getMaxBytes()+1)));
            if(parsed.pages().isEmpty())throw error("NO_EXTRACTABLE_TEXT","Markdown 文件没有可读取的正文，请检查文件内容");
            return parsed;
        }catch(IOException e){throw error("MARKDOWN_READ_FAILED","Markdown 文件无法读取，请重新上传");}
    }
    private ParsedDocument read(byte[] bytes){
        if(bytes.length>settings.getMaxBytes())throw new DocumentError(HttpStatus.CONTENT_TOO_LARGE,"FILE_TOO_LARGE","文件超过大小限制");
        String text;
        try{text=StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
            .onUnmappableCharacter(CodingErrorAction.REPORT).decode(ByteBuffer.wrap(bytes)).toString();}
        catch(CharacterCodingException e){throw error("INVALID_MARKDOWN_ENCODING","请将 Markdown 文件保存为 UTF-8 编码后上传");}
        if(text.startsWith("\uFEFF"))text=text.substring(1);
        text=text.replace("\r\n","\n").replace('\r','\n');
        if(text.startsWith("%PDF-")||text.codePoints().anyMatch(c->Character.isISOControl(c)&&c!='\n'&&c!='\t'))
            throw new DocumentError(HttpStatus.UNSUPPORTED_MEDIA_TYPE,"DOCUMENT_TYPE_MISMATCH","Markdown 需要是文本文件，请勿将二进制文件改名为 .md");
        if(text.codePointCount(0,text.length())>settings.getMaxCharacters())throw error("DOCUMENT_TEXT_TOO_LARGE","文档提取文本超过处理上限");
        var blocks=new ArrayList<PageText>();var current=new StringBuilder();
        char fence=0;int fenceLength=0;
        for(String line:text.split("\n",-1)){
            var match=FENCE.matcher(line);
            if(match.matches()){
                String marker=match.group(1),tail=match.group(2);
                if(fence==0&&(marker.charAt(0)!='`'||!tail.contains("`"))){fence=marker.charAt(0);fenceLength=marker.length();}
                else if(fence!=0&&marker.charAt(0)==fence&&marker.length()>=fenceLength&&tail.isBlank())fence=0;
            }
            if(line.isBlank()&&fence==0){add(blocks,current);continue;}
            if(!current.isEmpty())current.append('\n');current.append(line);
        }
        add(blocks,current);
        return new ParsedDocument(blocks.size(),List.copyOf(blocks));
    }
    private void add(List<PageText> blocks,StringBuilder current){
        if(!current.toString().isBlank()){
            if(blocks.size()>=settings.getMaxChunks())throw error("TOO_MANY_CHUNKS","Markdown 正文块数量超过上限，请拆分后上传");
            blocks.add(new PageText(blocks.size()+1,current.toString()));
        }
        current.setLength(0);
    }
    private DocumentError error(String code,String message){return new DocumentError(HttpStatus.UNPROCESSABLE_CONTENT,code,message);}
}
