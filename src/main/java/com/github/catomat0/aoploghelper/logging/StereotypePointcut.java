package com.github.catomat0.aoploghelper.logging;

import org.springframework.aop.support.StaticMethodMatcherPointcut;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/**
 * Matches {@code @Service} and {@code @Controller} beans whatever their class name, including
 * annotations built on them such as {@code @RestController}.
 */
public class StereotypePointcut extends StaticMethodMatcherPointcut {

    /** Oah token services take raw tokens / OAuth codes as plain String arguments. */
    private static final String OAH_PACKAGE = "com.github.catomat0.oauthhelper.";

    public StereotypePointcut() {
        setClassFilter(StereotypePointcut::matchesClass);
    }

    private static boolean matchesClass(Class<?> type) {
        // A final class cannot be proxied; matching it would stop the application from starting.
        return !Modifier.isFinal(type.getModifiers())
                && !type.getName().startsWith(OAH_PACKAGE)
                && (AnnotatedElementUtils.hasAnnotation(type, Controller.class)
                || AnnotatedElementUtils.hasAnnotation(type, Service.class));
    }

    @Override
    public boolean matches(Method method, Class<?> targetClass) {
        return method.getDeclaringClass() != Object.class;
    }
}
