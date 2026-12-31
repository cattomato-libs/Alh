package com.example.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.github.catomat0.aoploghelper.autoconfigure.AlhAutoConfiguration;
import com.github.catomat0.aoploghelper.logging.AlhLoggingAspect;
import com.github.catomat0.aoploghelper.logging.annotation.LogExecution;
import com.github.catomat0.aoploghelper.logging.annotation.NoLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Service;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** {@code @LogExecution} on a class or on single methods, with and without automatic logging. */
class AnnotationLoggingTest {

    @LogExecution
    @Component
    static class PaymentClient {
        public void pay(String orderId) {
        }

        @LogExecution(logArgs = false)
        public void refund(String orderId) {
        }

        @NoLog
        public void ping() {
        }
    }

    @Component
    static class OrderMapper {
        @LogExecution
        public void convert() {
        }

        public void other() {
        }
    }

    @Service
    static class OrderService {
        @LogExecution
        public void place() {
        }

        public void find() {
        }
    }

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger aspectLogger = (Logger) LoggerFactory.getLogger(AlhLoggingAspect.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AopAutoConfiguration.class, AlhAutoConfiguration.class))
            .withUserConfiguration(PaymentClient.class, OrderMapper.class, OrderService.class);

    @BeforeEach
    void attach() {
        logs.start();
        aspectLogger.addAppender(logs);
    }

    @AfterEach
    void detach() {
        aspectLogger.detachAppender(logs);
    }

    private List<String> lines() {
        return logs.list.stream().map(e -> e.getFormattedMessage().replaceAll(" - .*", "")).toList();
    }

    @Test
    void onAClassLogsEveryMethodAndTheMethodCanOverride() {
        runner.run(context -> {
            PaymentClient client = context.getBean(PaymentClient.class);
            client.pay("o-1");
            client.refund("o-1");
            client.ping();
            assertThat(lines()).containsExactly("[PaymentClient] pay([o-1])", "[PaymentClient] refund");
        });
    }

    @Test
    void onAMethodLogsOnlyThatMethod() {
        runner.run(context -> {
            context.getBean(OrderMapper.class).convert();
            context.getBean(OrderMapper.class).other();
            assertThat(lines()).containsExactly("[OrderMapper] convert([])");
        });
    }

    @Test
    void autoOffLogsOnlyAnnotatedCode() {
        runner.withPropertyValues("alh.logging.auto=false").run(context -> {
            context.getBean(OrderService.class).place();
            context.getBean(OrderService.class).find();
            context.getBean(PaymentClient.class).refund("o-1");
            assertThat(lines()).containsExactly("[OrderService] place([])", "[PaymentClient] refund");
        });
    }

    @Test
    void autoOffAlsoIgnoresACustomPointcut() {
        runner.withPropertyValues("alh.logging.auto=false",
                "alh.logging.pointcut=execution(* com.example.app..*Service.*(..))").run(context -> {
            context.getBean(OrderService.class).find();
            assertThat(lines()).isEmpty();
        });
    }
}
