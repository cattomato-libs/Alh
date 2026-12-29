package com.example.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.github.catomat0.aoploghelper.alert.AlertEvent;
import com.github.catomat0.aoploghelper.alert.webhook.WebhookClient;
import com.github.catomat0.aoploghelper.autoconfigure.AlhAutoConfiguration;
import com.github.catomat0.aoploghelper.logging.AlhLoggingAspect;
import com.github.catomat0.aoploghelper.logging.annotation.LogExecution;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;

/** Runs the starter the way a consumer application does, and reads what really reaches Logback. */
class AlhAutoConfigurationTest {

    private static final String JWT = "eyJhbGciOiJIUzI1NiJ9.eyJzdWIiOiI0MiJ9.c2lnbmF0dXJl";

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger aspectLogger = (Logger) LoggerFactory.getLogger(AlhLoggingAspect.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AlhAutoConfiguration.class))
            .withBean(TokenService.class);

    @BeforeEach
    void attach() {
        logs.start();
        aspectLogger.addAppender(logs);
    }

    @AfterEach
    void detach() {
        aspectLogger.detachAppender(logs);
    }

    static class TokenService {

        public void save(String userId, String refreshToken) {
        }

        public void raw(String userId, String value) {
        }

        @LogExecution
        public void forced(String userId, String signupToken) {
        }
    }

    private String line() {
        assertThat(logs.list).isNotEmpty();
        return logs.list.get(0).getFormattedMessage();
    }

    @Test
    void argumentsAreNotLoggedByDefault() {
        runner.run(context -> {
            context.getBean(TokenService.class).save("42", "opaque-value");
            assertThat(line()).startsWith("[TokenService] save - ");
        });
    }

    @Test
    void secretParameterIsMaskedByName() {
        runner.withPropertyValues("alh.logging.log-args=true").run(context -> {
            context.getBean(TokenService.class).save("42", "opaque-value");
            assertThat(line()).startsWith("[TokenService] save([42, ***]) - ");
        });
    }

    @Test
    void jwtIsMaskedEvenWhenParameterNameIsHarmless() {
        runner.withPropertyValues("alh.logging.log-args=true").run(context -> {
            context.getBean(TokenService.class).raw("42", JWT);
            assertThat(line()).startsWith("[TokenService] raw([42, ***]) - ");
        });
    }

    @Test
    void logExecutionStillLogsMaskedArguments() {
        runner.withPropertyValues("alh.logging.pointcut=execution(* none..*.*(..))").run(context -> {
            context.getBean(TokenService.class).forced("42", "opaque-value");
            assertThat(line()).startsWith("[TokenService] forced([42, ***]) - ");
        });
    }

    @Test
    void methodMatchedByPointcutAndAnnotationIsLoggedOnce() {
        runner.run(context -> {
            context.getBean(TokenService.class).forced("42", "opaque-value");
            assertThat(logs.list).hasSize(1);
        });
    }

    @Test
    void alertsAreMaskedEvenWhenAopLoggingIsOff() {
        List<AlertEvent> sent = new CopyOnWriteArrayList<>();
        runner.withBean(WebhookClient.class, () -> sent::add)
                .withPropertyValues("alh.logging.enabled=false", "alh.logging.mask-keywords=pin",
                        "alh.alert.enabled=true", "alh.alert.webhook-url=https://hooks.invalid/x")
                .run(context -> {
                    LoggerFactory.getLogger("com.example.app.Any").error("pin=1234 jwt {}", JWT);
                    await().atMost(2, TimeUnit.SECONDS).until(() -> !sent.isEmpty());
                    assertThat(sent.get(0).message()).isEqualTo("pin=*** jwt ***");
                });
    }
}
