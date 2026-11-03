package com.itmzh.backend.document;

import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static com.itmzh.backend.document.DocumentData.*;

class TextChunkerTests {
    @Test
    void overlapAndOffsetsPreserveUnicodeAndPageProvenance() {
        var settings = new DocumentSettings(); settings.setChunkSize(5); settings.setOverlap(2);
        var chunks = new TextChunker(settings).split(List.of(new PageText(3, "甲乙😀丙丁戊己庚辛壬"), new PageText(5, "下一页")));
        assertEquals(4, chunks.size());
        assertEquals("甲乙😀丙丁", chunks.get(0).content());
        assertEquals("丙丁戊己庚", chunks.get(1).content());
        assertEquals(3, chunks.get(1).startOffset());
        assertEquals(8, chunks.get(1).endOffset());
        assertEquals(5, chunks.getLast().pageNumber());
        assertEquals(3, chunks.getLast().chunkIndex());
    }
    @Test
    void invalidOverlapAndTooManyChunksAreRejected() {
        var settings = new DocumentSettings(); settings.setChunkSize(3); settings.setOverlap(3);
        var chunker = new TextChunker(settings);
        assertThrows(IllegalStateException.class, () -> chunker.split(List.of(new PageText(1, "abcdef"))));
        settings.setOverlap(0); settings.setMaxChunks(1);
        assertEquals("TOO_MANY_CHUNKS", assertThrows(DocumentError.class,
                () -> chunker.split(List.of(new PageText(1, "abcdef")))).code());
    }
}
