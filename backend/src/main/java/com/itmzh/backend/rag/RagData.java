package com.itmzh.backend.rag;
import jakarta.validation.constraints.*;
import java.util.*;
import com.itmzh.backend.document.DocumentData.SearchHit;
public final class RagData {
    private RagData() {}
    public record Request(@NotBlank @Size(max=2000) String message,
        @Size(max=100) List<@NotNull UUID> documentIds, @Min(1) @Max(10) Integer topK) {}
    public record Citation(String id, SearchHit source) {}
    public static final class CitationIds {
        private final java.util.concurrent.atomic.AtomicInteger next=new java.util.concurrent.atomic.AtomicInteger();
        public String next() {return "S"+next.incrementAndGet();}
    }
    public record Answer(String answer, List<Citation> citations, boolean refused, long durationMs, Integer inputTokens, Integer outputTokens) {
        public Answer(String answer,List<Citation> citations,boolean refused,long durationMs) {this(answer,citations,refused,durationMs,null,null);}
    }
    public record Question(@NotBlank String question, @NotNull @Size(min=4,max=4) List<@NotBlank String> options,
        @Min(0) @Max(3) int answerIndex, @NotBlank String explanation, @NotBlank String citationId) {}
    public record Quiz(@NotNull @Size(min=1,max=5) List<@NotNull @jakarta.validation.Valid Question> questions) {}
    public record QuizAnswer(Quiz quiz, List<Citation> citations) {}
}
