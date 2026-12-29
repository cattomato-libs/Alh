package com.github.catomat0.aoploghelper.mdc;

import com.github.catomat0.aoploghelper.logging.mask.SensitiveMasker;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.UUID;

/** Default resolver when Spring Security is present: the name of the authenticated user. */
public class SecurityContextUserIdResolver implements AlhUserIdResolver {

    private final SensitiveMasker masker;

    public SecurityContextUserIdResolver(SensitiveMasker masker) {
        this.masker = masker;
    }

    @Override
    public String resolve(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || auth instanceof AnonymousAuthenticationToken) {
            return null;
        }
        Object principal = auth.getPrincipal();
        String name = auth.getName();
        boolean plainId = principal instanceof CharSequence || principal instanceof Number || principal instanceof UUID;
        // For an unknown principal type getName() is its toString(), which may dump every field.
        if (name == null || (!plainId && name.equals(String.valueOf(principal)))) {
            return null;
        }
        // Many apps log in with the email address; numeric ids are left alone.
        return name.indexOf('@') >= 0 ? masker.sanitizeForLog(name) : name;
    }
}
