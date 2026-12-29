package com.github.catomat0.aoploghelper.mdc;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.MDC;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Resolves the user id again once Spring Security has authenticated the request.
 * <p>
 * {@link AlhMdcFilter} runs first so that every log line carries a request id, but at that point
 * nobody is authenticated yet. It also removes the key when the request ends.
 */
public class AlhUserIdMdcFilter extends OncePerRequestFilter {

    private final AlhMdcFilter mdcFilter;

    public AlhUserIdMdcFilter(AlhMdcFilter mdcFilter) {
        this.mdcFilter = mdcFilter;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (AlhMdcFilter.ANONYMOUS.equals(MDC.get(AlhMdcKeys.USER_ID))) {
            mdcFilter.putUserId(request);
        }
        filterChain.doFilter(request, response);
    }
}
