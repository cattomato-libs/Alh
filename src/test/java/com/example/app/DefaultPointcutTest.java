package com.example.app;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.github.catomat0.aoploghelper.autoconfigure.AlhAutoConfiguration;
import com.github.catomat0.aoploghelper.logging.AlhLoggingAspect;
import com.github.catomat0.aoploghelper.logging.annotation.NoLog;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.aop.AopAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.stereotype.Component;
import org.springframework.stereotype.Controller;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Which beans are logged without any configuration. None of the names contain the usual suffixes. */
class DefaultPointcutTest {

    @RestController
    static class OrderApi {
        public void call() {
        }

        @NoLog
        public void quiet() {
        }
    }

    @Controller
    static class OrderPage {
        public void call() {
        }
    }

    interface PlaceOrder {
        void call();
    }

    @Service
    static class PlaceOrderUseCase implements PlaceOrder {
        @Override
        public void call() {
        }
    }

    @Service
    static final class FinalUseCase {
        public void call() {
        }
    }

    @Component
    static class OrderMapper {
        public void call() {
        }
    }

    private final ListAppender<ILoggingEvent> logs = new ListAppender<>();
    private final Logger aspectLogger = (Logger) LoggerFactory.getLogger(AlhLoggingAspect.class);

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(AopAutoConfiguration.class, AlhAutoConfiguration.class))
            .withUserConfiguration(OrderApi.class, OrderPage.class, PlaceOrderUseCase.class,
                    FinalUseCase.class, OrderMapper.class);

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
    void stereotypesAreLoggedWhateverTheClassName() {
        runner.run(context -> {
            context.getBean(OrderApi.class).call();
            context.getBean(OrderPage.class).call();
            context.getBean(PlaceOrderUseCase.class).call();
            assertThat(lines()).containsExactly(
                    "[OrderApi] call", "[OrderPage] call", "[PlaceOrderUseCase] call");
        });
    }

    @Test
    void otherBeansAndExcludedMethodsAreNotLogged() {
        runner.run(context -> {
            context.getBean(OrderMapper.class).call();
            context.getBean(OrderApi.class).quiet();
            context.getBean(OrderApi.class).toString();
            assertThat(lines()).isEmpty();
        });
    }

    @Test
    void finalClassDoesNotBreakStartup() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            context.getBean(FinalUseCase.class).call();
            assertThat(lines()).isEmpty();
        });
    }

    @Test
    void customPointcutReplacesTheDefaultCompletely() {
        runner.withPropertyValues("alh.logging.pointcut=execution(* com.example.app..*Mapper.*(..))").run(context -> {
            context.getBean(OrderApi.class).call();
            context.getBean(OrderMapper.class).call();
            assertThat(lines()).containsExactly("[OrderMapper] call");
        });
    }
}
