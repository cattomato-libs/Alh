package com.example.security;

import com.github.catomat0.aoploghelper.autoconfigure.AlhAutoConfiguration;
import com.github.catomat0.aoploghelper.mdc.AlhUserIdResolver;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Real server and real filter order: what a log line written in a controller would carry as userId. */
class UserIdMdcTest {

    @Configuration
    @EnableAutoConfiguration
    @Import(UserIdController.class)
    static class App {

        @Bean
        SecurityFilterChain chain(HttpSecurity http) throws Exception {
            return http
                    .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                    .addFilterBefore(new HeaderLogin(), UsernamePasswordAuthenticationFilter.class)
                    .build();
        }
    }

    @Configuration
    static class CustomResolver {
        @Bean
        AlhUserIdResolver resolver() {
            return request -> {
                var auth = SecurityContextHolder.getContext().getAuthentication();
                return auth == null ? null : "custom-" + auth.getName();
            };
        }
    }

    @RestController
    static class UserIdController {
        @GetMapping("/user-id")
        String userId() {
            return MDC.get("userId") + " " + (MDC.get("requestId") != null);
        }
    }

    record Member(String id, String password) {
    }

    /** Stands in for a JWT filter. */
    static class HeaderLogin extends OncePerRequestFilter {
        @Override
        protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
                throws ServletException, IOException {
            String type = request.getHeader("X-Type");
            if (type != null) {
                String id = request.getHeader("X-Id");
                Object principal = switch (type) {
                    case "long" -> Long.valueOf(id);
                    case "user-details" -> new User(id, "pw", List.of());
                    case "record" -> new Member(id, "hunter2");
                    default -> id;
                };
                SecurityContextHolder.getContext().setAuthentication(
                        new UsernamePasswordAuthenticationToken(principal, null, List.of()));
            }
            chain.doFilter(request, response);
        }
    }

    private static ConfigurableApplicationContext start(Class<?>... sources) {
        return new SpringApplicationBuilder(sources).run("--server.port=0", "--spring.main.banner-mode=off");
    }

    private static String get(ConfigurableApplicationContext app, String type, String id) throws Exception {
        int port = ((ServletWebServerApplicationContext) app).getWebServer().getPort();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/user-id"));
        if (type != null) request.header("X-Type", type).header("X-Id", id);
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.ofString()).body();
    }

    @Test
    void recordsTheAuthenticatedUser() throws Exception {
        try (var app = start(App.class)) {
            assertThat(get(app, "string", "42")).isEqualTo("42 true");
            assertThat(get(app, "long", "43")).isEqualTo("43 true");
            assertThat(get(app, "user-details", "neo")).isEqualTo("neo true");
            assertThat(get(app, "string", "1234567890123456")).isEqualTo("1234567890123456 true");
            assertThat(get(app, null, null)).isEqualTo("anonymous true");
        }
    }

    @Test
    void doesNotLeakPersonalDataThroughTheUserId() throws Exception {
        try (var app = start(App.class)) {
            assertThat(get(app, "user-details", "alice@example.com")).isEqualTo("a***@***.com true");
            assertThat(get(app, "record", "42")).isEqualTo("anonymous true");
        }
    }

    @Test
    void startsWithoutSpringSecurity() {
        new WebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AlhAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader("org.springframework.security"))
                .run(context -> {
                    assertThat(context).hasNotFailed().hasSingleBean(AlhUserIdResolver.class);
                    assertThat(context.getBean(AlhUserIdResolver.class).resolve(null)).isEqualTo("anonymous");
                });
    }

    @Test
    void customResolverWins() throws Exception {
        try (var app = start(App.class, CustomResolver.class)) {
            assertThat(get(app, "string", "42")).isEqualTo("custom-42 true");
        }
    }
}
