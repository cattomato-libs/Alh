package com.github.catomat0.aoploghelper.mdc.autoconfigure;

import com.github.catomat0.aoploghelper.logging.mask.SensitiveMasker;
import com.github.catomat0.aoploghelper.mdc.AlhAccessDeniedListener;
import com.github.catomat0.aoploghelper.mdc.AlhMdcFilter;
import com.github.catomat0.aoploghelper.mdc.AlhMdcProperties;
import com.github.catomat0.aoploghelper.mdc.AlhUserIdMdcFilter;
import com.github.catomat0.aoploghelper.mdc.AlhUserIdResolver;
import com.github.catomat0.aoploghelper.mdc.SecurityContextUserIdResolver;
import jakarta.servlet.Filter;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.security.authorization.AuthorizationEventPublisher;
import org.springframework.security.authorization.SpringAuthorizationEventPublisher;
import org.springframework.security.core.context.SecurityContextHolder;

@AutoConfiguration
@ConditionalOnClass(Filter.class)
@ConditionalOnProperty(prefix = "alh.mdc", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AlhMdcProperties.class)
public class AlhMdcAutoConfiguration {

    /** Declared before the fallback resolver below so that it wins when Spring Security is present. */
    @Configuration(proxyBeanMethods = false)
    @ConditionalOnClass(SecurityContextHolder.class)
    static class SecurityConfiguration {

        private static final int DEFAULT_SECURITY_FILTER_ORDER = -100;

        @Bean
        @ConditionalOnMissingBean(AlhUserIdResolver.class)
        AlhUserIdResolver alhSecurityUserIdResolver(SensitiveMasker masker) {
            return new SecurityContextUserIdResolver(masker);
        }

        @Bean
        @ConditionalOnMissingBean(name = "alhUserIdMdcFilterRegistration")
        FilterRegistrationBean<AlhUserIdMdcFilter> alhUserIdMdcFilterRegistration(
                AlhMdcFilter mdcFilter, Environment environment) {
            FilterRegistrationBean<AlhUserIdMdcFilter> registration =
                    new FilterRegistrationBean<>(new AlhUserIdMdcFilter(mdcFilter));
            registration.setOrder(environment.getProperty(
                    "spring.security.filter.order", Integer.class, DEFAULT_SECURITY_FILTER_ORDER) + 1);
            registration.addUrlPatterns("/*");
            registration.setName("alhUserIdMdcFilter");
            return registration;
        }

        /** Spring Security publishes no denied events unless this bean exists. */
        @Bean
        @ConditionalOnMissingBean
        AuthorizationEventPublisher alhAuthorizationEventPublisher(ApplicationEventPublisher publisher) {
            return new SpringAuthorizationEventPublisher(publisher);
        }

        @Bean
        @ConditionalOnMissingBean
        AlhAccessDeniedListener alhAccessDeniedListener(AlhMdcFilter mdcFilter) {
            return new AlhAccessDeniedListener(mdcFilter);
        }
    }

    @Bean
    @ConditionalOnMissingBean
    public AlhUserIdResolver alhUserIdResolver() {
        return request -> "anonymous";
    }

    @Bean
    @ConditionalOnMissingBean
    public AlhMdcFilter alhMdcFilter(AlhMdcProperties properties, AlhUserIdResolver resolver) {
        return new AlhMdcFilter(properties, resolver);
    }

    @Bean
    @ConditionalOnMissingBean(name = "alhMdcFilterRegistration")
    public FilterRegistrationBean<AlhMdcFilter> alhMdcFilterRegistration(AlhMdcFilter filter) {
        FilterRegistrationBean<AlhMdcFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.addUrlPatterns("/*");
        registration.setName("alhMdcFilter");
        return registration;
    }
}
