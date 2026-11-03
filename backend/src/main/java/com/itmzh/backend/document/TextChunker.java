package com.itmzh.backend.document;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import java.util.ArrayList;
import java.util.List;
import static com.itmzh.backend.document.DocumentData.*;

@Component
public class TextChunker {
    private final DocumentSettings settings;
    public TextChunker(DocumentSettings settings) { this.settings = settings; }

    public List<ChunkDraft> split(List<PageText> pages) {
        int size = settings.getChunkSize();
        int overlap = settings.getOverlap();
        if (size < 1 || overlap < 0 || overlap >= size) {
            throw new IllegalStateException("chunk-size 必须大于 overlap 且 overlap 不能为负");
        }
        var chunks = new ArrayList<ChunkDraft>();
        for (PageText page : pages) {
            int[] points = page.text().codePoints().toArray();
            for (int start = 0; start < points.length;) {
                int end = Math.min(start + size, points.length);
                String content = new String(points, start, end - start);
                if (!content.isBlank()) {
                    chunks.add(new ChunkDraft(chunks.size(), page.pageNumber(), start, end, content));
                    if (chunks.size() > settings.getMaxChunks()) {
                        throw new DocumentError(HttpStatus.UNPROCESSABLE_CONTENT, "TOO_MANY_CHUNKS", "PDF 文本片段数量超过上限");
                    }
                }
                if (end == points.length) break;
                start = end - overlap;
            }
        }
        return List.copyOf(chunks);
    }
}
