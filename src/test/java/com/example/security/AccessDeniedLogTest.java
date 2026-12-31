package com.example.security;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.AppenderBase;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;

/** Real server: which user a rejected request is logged under. */
class AccessDeniedLogTest {

    private static final org.slf4j.Logger appLog = LoggerFactory.getLogger("app.denied-handler");

    @Configuration
    @EnableAutoConfiguration
    @EnableMethodSecurity
    @Import(Api.class)
    static class App {

        @Bean
        SecurityFilterChain chain(HttpSecurity http) throws Exception {
            return http
                    .authorizeHttpRequests(a -> a
                            .requestMatchers("/admin").hasRole("ADMIN")
                            .requestMatchers("/method", "/leftover", "/error").permitAll()
                            .anyRequest().authenticated())
                    .exceptionHandling(e -> e
                            .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                            .accessDeniedHandler((request, response, denied) -> {
                                appLog.info("handler");
                                response.sendError(HttpServletResponse.SC_FORBIDDEN);
                            }))
                    .addFilterBefore(new UserIdMdcTest.HeaderLogin(), UsernamePasswordAuthenticationFilter.class)
                    .build();
        }
    }

    @RestController
    static class Api {
        @GetMapping("/admin")
        String admin() {
            return "admin";
        }

        @GetMapping("/method")
        @PreAuthorize("hasRole('ADMIN')")
        public String method() {
            return "method";
        }

        @GetMapping("/leftover")
        public String leftover() {
            return MDC.get("userId");
        }
    }

    private final List<ILoggingEvent> events = new CopyOnWriteArrayList<>();
    private final AppenderBase<ILoggingEvent> appender = new AppenderBase<>() {
        @Override
        protected void append(ILoggingEvent event) {
            event.getMDCPropertyMap();
            events.add(event);
        }
    };
    private final Logger root = (Logger) LoggerFactory.getLogger(Logger.ROOT_LOGGER_NAME);
    private ConfigurableApplicationContext app;

    @BeforeEach
    void start() {
        // One worker thread, so anything left in the MDC would show up in the next request.
        app = new SpringApplicationBuilder(App.class).run("--server.port=0", "--spring.main.banner-mode=off",
                "--server.tomcat.threads.max=1", "--server.tomcat.threads.min-spare=1");
        appender.setContext(root.getLoggerContext());
        appender.start();
        root.addAppender(appender);
    }

    @AfterEach
    void stop() {
        root.detachAppender(appender);
        app.close();
    }

    private HttpResponse<String> get(String path, String type, String id) throws Exception {
        int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + path));
        if (type != null) request.header("X-Type", type).header("X-Id", id);
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString());
    }

    private List<ILoggingEvent> denials() {
        return events.stream().filter(e -> e.getFormattedMessage().startsWith("Access denied")).toList();
    }

    private void assertSingleDenial(String userId, String uri) {
        assertThat(denials()).singleElement().satisfies(e -> {
            assertThat(e.getLevel()).isEqualTo(Level.WARN);
            assertThat(e.getFormattedMessage()).contains("ip=127.0.0.1");
            assertThat(e.getMDCPropertyMap()).containsEntry("userId", userId).containsEntry("uri", uri);
        });
    }

    @Test
    void urlRuleDenialCarriesTheUser() throws Exception {
        assertThat(get("/admin", "string", "42").statusCode()).isEqualTo(403);

        assertSingleDenial("42", "/admin");
        assertThat(events).filteredOn(e -> e.getLoggerName().equals("app.denied-handler")).singleElement()
                .satisfies(e -> assertThat(e.getMDCPropertyMap()).containsEntry("userId", "42"));
    }

    @Test
    void methodRuleDenialCarriesTheUser() throws Exception {
        assertThat(get("/method", "string", "42").statusCode()).isEqualTo(403);

        assertSingleDenial("42", "/method");
    }

    @Test
    void emailIsMasked() throws Exception {
        assertThat(get("/admin", "user-details", "alice@example.com").statusCode()).isEqualTo(403);

        assertSingleDenial("a***@***.com", "/admin");
    }

    @Test
    void requestsWithoutLoginAreNotLogged() throws Exception {
        assertThat(get("/admin", null, null).statusCode()).isEqualTo(401);
        assertThat(get("/method", null, null).statusCode()).isEqualTo(401);
        assertThat(get("/wp-login.php", null, null).statusCode()).isEqualTo(401);

        assertThat(denials()).isEmpty();
    }

    @Test
    void theUserDoesNotLeakIntoTheNextRequest() throws Exception {
        get("/admin", "string", "42");

        assertThat(get("/leftover", null, null).body()).isEqualTo("anonymous");
    }
}
