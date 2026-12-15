package com.itmzh.backend.rag;
import com.itmzh.backend.security.ApiRequestFilter;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.*;
import static org.junit.jupiter.api.Assertions.*;
class ApiRequestFilterTests {
    @Test void apiRequestsDoNotRequireCredentials() throws Exception {
        var filter=new ApiRequestFilter();var req=new MockHttpServletRequest("GET","/api/documents");
        var res=new MockHttpServletResponse();
        filter.doFilter(req,res,(a,b)->((jakarta.servlet.http.HttpServletResponse)b).setStatus(204));
        assertEquals(204,res.getStatus());assertEquals("nosniff",res.getHeader("X-Content-Type-Options"));
        assertEquals("no-store",res.getHeader("Cache-Control"));
    }
    @Test void healthDoesNotConsumeApiRateLimitButApiRequestsAreStillLimited() throws Exception {
        var filter=new ApiRequestFilter();MockHttpServletResponse res;
        for(int i=0;i<121;i++) {
            res=new MockHttpServletResponse();filter.doFilter(new MockHttpServletRequest("GET","/api/health"),res,(a,b)->{});
            assertEquals(200,res.getStatus());
        }
        for(int i=0;i<121;i++) {
            res=new MockHttpServletResponse();filter.doFilter(new MockHttpServletRequest("GET","/api/documents"),res,(a,b)->{});
            assertEquals(i<120?200:429,res.getStatus());
            if(i==120)assertEquals("60",res.getHeader("Retry-After"));
        }
    }
}
