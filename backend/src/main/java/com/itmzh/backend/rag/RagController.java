package com.itmzh.backend.rag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.*;
import org.springframework.http.MediaType;
import org.springframework.http.codec.ServerSentEvent;
import reactor.core.publisher.Flux;
import reactor.core.scheduler.Schedulers;
import java.util.*;
import static com.itmzh.backend.rag.RagData.*;
@RestController
@RequestMapping("/api")
public class RagController {
    private final RagService rag;
    public RagController(RagService rag) {this.rag=rag;}
    @PostMapping("/rag") public Answer answer(@Valid @RequestBody Request request) {return rag.answer(request);}
    @PostMapping("/quiz") public QuizAnswer quiz(@Valid @RequestBody Request request) {return rag.quiz(request);}
    @PostMapping(value="/rag/stream",produces="text/event-stream;charset=UTF-8")
    public Flux<ServerSentEvent<Object>> stream(@Valid @RequestBody Request request) {
        return Flux.defer(()->{
            var citations=rag.retrieve(request); var answer=new StringBuilder();
            return Flux.concat(Flux.just(event("sources",citations)),rag.tokens(request,citations)
                .map(token->{answer.append(token);return event("token",token);}),
                Flux.defer(()->Flux.just(event("done",Map.of("refused",citations.isEmpty() || RagService.isRefusal(answer.toString()) || !RagService.validCitations(answer.toString(),citations),
                    "answer", citations.isEmpty() || RagService.isRefusal(answer.toString()) || !RagService.validCitations(answer.toString(),citations)?RagService.REFUSAL:answer.toString())))));
        }).subscribeOn(Schedulers.boundedElastic()).onErrorResume(e->Flux.just(event("error",Map.of("message","问答失败，请稍后重试"))));
    }
    private ServerSentEvent<Object> event(String type,Object data) {return ServerSentEvent.builder(data).event(type).build();}
}
