package com.github.catomat0.aoploghelper.logging.autoconfigure;

import com.github.catomat0.aoploghelper.logging.AlhLoggingAspect;
import com.github.catomat0.aoploghelper.logging.AlhLoggingProperties;
import com.github.catomat0.aoploghelper.logging.StereotypePointcut;
import com.github.catomat0.aoploghelper.logging.annotation.LogExecution;
import com.github.catomat0.aoploghelper.logging.mask.SensitiveMasker;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.aop.aspectj.AspectJExpressionPointcut;
import org.springframework.aop.Pointcut;
import org.springframework.aop.aspectj.AspectJExpressionPointcut;
import org.springframework.aop.support.ComposablePointcut;
import org.springframework.aop.support.DefaultPointcutAdvisor;
import org.springframework.aop.support.annotation.AnnotationMatchingPointcut;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.EnableAspectJAutoProxy;
import org.springframework.core.Ordered;

@AutoConfiguration(after = AlhMaskingAutoConfiguration.class)
@ConditionalOnClass(Aspect.class)
@ConditionalOnProperty(prefix = "alh.logging", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties(AlhLoggingProperties.class)
@EnableAspectJAutoProxy
public class AlhLoggingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public AlhLoggingAspect alhLoggingAspect(AlhLoggingProperties properties, SensitiveMasker masker) {
        return new AlhLoggingAspect(properties, masker);
    }

    /**
     * Logs every bean method matching {@code alh.logging.pointcut} (by default also every
     * {@code @Service} and {@code @Controller} bean), plus everything annotated with
     * {@link LogExecution} on the method or on the class. One advisor covers both, so a method
     * matched twice is still logged once. With {@code alh.logging.auto=false} only the annotation counts.
     */
    @Bean
    public DefaultPointcutAdvisor alhLoggingAdvisor(
            AlhLoggingProperties properties, AlhLoggingAspect interceptor, BeanFactory beanFactory) {
        ComposablePointcut pointcut = new ComposablePointcut(
                (Pointcut) AnnotationMatchingPointcut.forMethodAnnotation(LogExecution.class))
                .union((Pointcut) AnnotationMatchingPointcut.forClassAnnotation(LogExecution.class));
        if (properties.isAuto()) {
            AspectJExpressionPointcut expression = new AspectJExpressionPointcut();
            expression.setBeanFactory(beanFactory);
            expression.setExpression(properties.getPointcut());
            pointcut.union((Pointcut) expression);
            if (AlhLoggingProperties.DEFAULT_POINTCUT.equals(properties.getPointcut())) {
                pointcut.union((Pointcut) new StereotypePointcut());
            }
        }

        DefaultPointcutAdvisor advisor = new DefaultPointcutAdvisor(pointcut, interceptor);
        advisor.setOrder(Ordered.LOWEST_PRECEDENCE - 100);
        return advisor;
    }
}
