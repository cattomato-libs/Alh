package com.github.catomat0.aoploghelper.logging.autoconfigure;

import com.github.catomat0.aoploghelper.logging.AlhLoggingProperties;
import com.github.catomat0.aoploghelper.logging.mask.SensitiveMasker;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;

/**
 * The masker is shared by AOP logging and webhook alerts, so it stays available when only one
 * of them is enabled.
 */
@AutoConfiguration
@EnableConfigurationProperties(AlhLoggingProperties.class)
public class AlhMaskingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public SensitiveMasker alhSensitiveMasker(AlhLoggingProperties properties) {
        return new SensitiveMasker(properties.getMaskKeywords(), properties.isMaskPii());
    }
}
