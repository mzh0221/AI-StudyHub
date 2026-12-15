package com.itmzh.backend.document;

import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import static org.junit.jupiter.api.Assertions.*;

class MarkdownParserTests {
    @TempDir Path directory;
    final DocumentSettings settings=new DocumentSettings();
    final MarkdownParser parser=new MarkdownParser(settings);
    Path file(String text)throws Exception{Path path=directory.resolve("notes.md");Files.writeString(path,text);return path;}
    @Test void readsBomChineseAndCrLfWhileKeepingFencedCodeTogether()throws Exception{
        var parsed=parser.parse(file("\uFEFF# 依赖注入\r\n\r\n中文😀正文\r\n\r\n```java\r\nfirst();\r\n\r\nsecond();\r\n```\r\n\r\n- 列表甲\r\n- 列表乙\r\n"));
        assertEquals(4,parsed.pageCount());assertEquals("# 依赖注入",parsed.pages().getFirst().text());
        assertEquals("中文😀正文",parsed.pages().get(1).text());
        assertEquals("```java\nfirst();\n\nsecond();\n```",parsed.pages().get(2).text());
        assertEquals(4,parsed.pages().get(3).pageNumber());assertEquals("- 列表甲\n- 列表乙",parsed.pages().get(3).text());
    }
    @Test void keepsUnclosedAndTildeFencesAsLiteralTextAndDoesNotFetchLinks()throws Exception{
        String text="~~~text\n开头\n\n```\n末尾\n\n[外链](https://example.invalid/private)\n<script>alert(1)</script>";
        var parsed=parser.parse(file(text));assertEquals(1,parsed.pageCount());assertEquals(text,parsed.pages().getFirst().text());
    }
    @Test void rejectsNonUtf8ControlsAndBinaryFilesRenamedToMarkdown()throws Exception{
        var encoding=assertThrows(DocumentError.class,()->parser.validate(new byte[]{(byte)0xC3,0x28}));assertEquals("INVALID_MARKDOWN_ENCODING",encoding.code());
        for(byte[] bytes:new byte[][]{"hello\u0000world".getBytes(StandardCharsets.UTF_8),"%PDF-1.4\nfile".getBytes(StandardCharsets.UTF_8),new byte[]{'P','K',3,4}})
            assertEquals("DOCUMENT_TYPE_MISMATCH",assertThrows(DocumentError.class,()->parser.validate(bytes)).code());
    }
    @Test void enforcesBytesCodepointsAndBlockBudgets()throws Exception{
        settings.setMaxBytes(5);assertEquals("FILE_TOO_LARGE",assertThrows(DocumentError.class,()->parser.parse(file("abcdef"))).code());
        settings.setMaxBytes(10485760);settings.setMaxCharacters(2);assertEquals("DOCUMENT_TEXT_TOO_LARGE",assertThrows(DocumentError.class,()->parser.parse(file("中文😀"))).code());
        settings.setMaxCharacters(2000000);settings.setMaxChunks(1);assertEquals("TOO_MANY_CHUNKS",assertThrows(DocumentError.class,()->parser.parse(file("one\n\ntwo"))).code());
    }
    @Test void blankContentCanBeUploadedButCannotBeIndexed()throws Exception{
        parser.validate(" \n\t\n".getBytes(StandardCharsets.UTF_8));assertEquals("NO_EXTRACTABLE_TEXT",assertThrows(DocumentError.class,()->parser.parse(file(" \n\t\n"))).code());
        for(String type:new String[]{"text/markdown","text/x-markdown","text/plain","application/octet-stream","text/markdown; charset=UTF-8","",null})assertTrue(DocumentFormat.MD.accepts(type));
        assertFalse(DocumentFormat.MD.accepts("application/pdf"));assertEquals(DocumentFormat.MD,DocumentFormat.fromFilename("中文.MD"));assertEquals("正文块 3",DocumentFormat.MD.locationLabel(3));
    }
}
