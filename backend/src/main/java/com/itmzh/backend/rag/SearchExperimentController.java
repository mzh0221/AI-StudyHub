package com.itmzh.backend.rag;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
import com.itmzh.backend.document.DocumentData.*;
@RestController
public class SearchExperimentController {
    private final RerankService service;
    public SearchExperimentController(RerankService service){this.service=service;}
    @PostMapping("/api/search/rerank") public RerankService.RerankResponse rerank(@Valid @RequestBody SearchRequest request){return service.search(request);}
}
