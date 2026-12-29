package com.github.catomat0.aoploghelper.mdc;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Strategy for extracting the current user id to populate {@link AlhMdcKeys#USER_ID}.
 * <p>
 * With Spring Security on the classpath the default is {@link SecurityContextUserIdResolver}, otherwise
 * every request is {@code "anonymous"}. Provide a {@code @Bean AlhUserIdResolver} to override it.
 * <p>
 * Called when the request arrives and, while the result is still {@code "anonymous"}, once more after
 * Spring Security has authenticated it. Return {@code null} when the user is unknown.
 */
@FunctionalInterface
public interface AlhUserIdResolver {

    String resolve(HttpServletRequest request);
}
