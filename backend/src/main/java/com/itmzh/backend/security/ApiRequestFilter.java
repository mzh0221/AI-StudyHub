package com.itmzh.backend.security;
import jakarta.servlet.*;
import jakarta.servlet.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.http.server.PathContainer;
import org.springframework.web.util.ServletRequestPathUtils;
import org.springframework.web.util.pattern.PathPattern;
import org.springframework.web.util.pattern.PathPatternParser;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
@Component
public class ApiRequestFilter extends OncePerRequestFilter {
    private static final PathPattern API = PathPatternParser.defaultInstance.parse("/api/**");
    private static final PathPattern HEALTH = PathPatternParser.defaultInstance.parse("/api/health");
    private final ConcurrentHashMap<String,Window> windows=new ConcurrentHashMap<>();
    private record Window(long minute,int count) {}
    @Override protected void doFilterInternal(HttpServletRequest req,HttpServletResponse res,FilterChain chain) throws ServletException,IOException {
        res.setHeader("X-Content-Type-Options","nosniff"); res.setHeader("Cache-Control","no-store");
        // Use MVC's parsed path semantics: context path, decoding and matrix parameters.
        PathContainer path;
        try { path=ServletRequestPathUtils.parseAndCache(req).pathWithinApplication(); }
        catch(IllegalArgumentException e) {fail(res,400,"INVALID_PATH","请求路径不合法");return;}
        if(!API.matches(path) || HEALTH.matches(path)) {chain.doFilter(req,res);return;}
        long minute=System.currentTimeMillis()/60000;
        if(windows.size()>10000) windows.entrySet().removeIf(e->e.getValue().minute()<minute);
        var window=windows.compute(req.getRemoteAddr(),(k,w)-> w==null || w.minute()!=minute?new Window(minute,1):new Window(minute,w.count()+1));
        if(window.count()>120) {res.setHeader("Retry-After","60");fail(res,429,"RATE_LIMIT","请求过于频繁，请稍后重试");return;}
        chain.doFilter(req,res);
    }
    private void fail(HttpServletResponse res,int status,String code,String message) throws IOException {
        res.setStatus(status);res.setContentType("application/json;charset=UTF-8");
        res.getWriter().write("{\"code\":\""+code+"\",\"message\":\""+message+"\"}");
    }
}
