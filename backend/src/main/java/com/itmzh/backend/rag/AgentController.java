package com.itmzh.backend.rag;
import org.springframework.web.bind.annotation.*;
import jakarta.validation.Valid;
@RestController
public class AgentController {
    private final AgentService service;
    public AgentController(AgentService service) {this.service=service;}
    @GetMapping(value="/api/agent/runs/{id}",produces="application/json")
    public String history(@PathVariable java.util.UUID id){return service.history(id);}
    @PostMapping("/api/agent") public AgentService.Result run(@Valid @RequestBody AgentService.AgentRequest request) {return service.run(request);}
}
