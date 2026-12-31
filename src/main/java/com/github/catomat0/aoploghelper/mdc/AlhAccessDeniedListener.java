package com.github.catomat0.aoploghelper.mdc;

import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.context.event.EventListener;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authorization.event.AuthorizationDeniedEvent;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Logs which logged-in user was denied access.
 * <p>
 * A denied request never reaches {@link AlhUserIdMdcFilter}, so the user id is put into the
 * {@link MDC} here. Requests without a login are skipped: nobody is known, and scanners would
 * flood the log.
 */
public class AlhAccessDeniedListener {

    private static final Logger log = LoggerFactory.getLogger(AlhAccessDeniedListener.class);

    private final AlhMdcFilter mdcFilter;

    public AlhAccessDeniedListener(AlhMdcFilter mdcFilter) {
        this.mdcFilter = mdcFilter;
    }

    @EventListener
    public void onDenied(AuthorizationDeniedEvent<?> event) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return;
        }
        HttpServletRequest request = currentRequest(event);
        // No key means AlhMdcFilter is not around this call (e.g. an error dispatch) to remove it again.
        if (request == null || MDC.get(AlhMdcKeys.USER_ID) == null) {
            return;
        }
        if (AlhMdcFilter.ANONYMOUS.equals(MDC.get(AlhMdcKeys.USER_ID))) {
            mdcFilter.putUserId(request);
        }
        log.warn("Access denied ip={}", request.getRemoteAddr());
    }

    /** URL rules carry the request; method rules carry the method invocation. */
    private static HttpServletRequest currentRequest(AuthorizationDeniedEvent<?> event) {
        if (event.getSource() instanceof HttpServletRequest request) {
            return request;
        }
        return RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes
                ? attributes.getRequest() : null;
    }
}
