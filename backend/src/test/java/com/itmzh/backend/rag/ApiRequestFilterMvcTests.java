package com.itmzh.backend.rag;
import com.itmzh.backend.security.ApiRequestFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.*;
import java.net.URI;
import java.util.Map;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
class ApiRequestFilterMvcTests {
    private MockMvc mvc;
    @BeforeEach void setup(){mvc=MockMvcBuilders.standaloneSetup(new Endpoints()).addFilters(new ApiRequestFilter()).build();}
    @RestController static class Endpoints {
        @GetMapping("/api/documents") Map<String,String> documents(){return Map.of("status","OK");}
        @GetMapping("/api/health") Map<String,String> health(){return Map.of("status","UP");}
    }
    @Test void normalMatrixAndEncodedPathsAreAccessibleWithoutCredentials() throws Exception {
        for(String path:new String[]{"/api/documents","/api;x/documents","/api;x=1/documents;v=2","/%61pi/documents","/api/%64ocuments"})
            mvc.perform(get(URI.create(path))).andExpect(status().isOk()).andExpect(jsonPath("$.status").value("OK"));
    }
    @Test void applicationContextAndHealthNeedNoCredentials() throws Exception {
        mvc.perform(get("/studyhub/api;x/documents").contextPath("/studyhub")).andExpect(status().isOk());
        mvc.perform(get("/api;x/health;v=1")).andExpect(status().isOk());
    }
    @Test void matrixPathsCannotBypassTheRetainedRateLimit() throws Exception {
        for(int i=0;i<120;i++)mvc.perform(get("/api;x/documents")).andExpect(status().isOk());
        mvc.perform(get("/api/documents")).andExpect(status().isTooManyRequests()).andExpect(jsonPath("$.code").value("RATE_LIMIT"));
    }
}
