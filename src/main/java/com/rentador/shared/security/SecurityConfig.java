package com.rentador.shared.security;

import com.rentador.shared.security.jwt.JwtAuthenticationFilter;
import com.rentador.shared.security.jwt.JwtProperties;
import com.rentador.shared.security.jwt.JwtService;
import java.util.List;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.authentication.configuration.AuthenticationConfiguration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.www.BasicAuthenticationFilter;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.http.HttpStatus;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@EnableConfigurationProperties({JwtProperties.class, CorsProperties.class})
@EnableMethodSecurity
public class SecurityConfig {

    /**
     * CORS for browser clients (customer + admin SPAs). Allowed origins are sourced from the
     * {@code rentador.cors.allowed-origins} property so they stay environment-scoped; the base
     * config ships an empty list (no cross-origin) and the dev profile supplies localhost origins.
     */
    @Bean
    public CorsConfigurationSource corsConfigurationSource(CorsProperties properties) {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(properties.allowedOrigins());
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(
            List.of(HttpHeaders.CONTENT_TYPE, HttpHeaders.AUTHORIZATION, "X-XSRF-TOKEN"));
        config.setExposedHeaders(List.of(HttpHeaders.SET_COOKIE));
        // Required for the admin session cookie + XSRF token round-trip.
        config.setAllowCredentials(true);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        // BCrypt cost factor 12 per BACKEND.md §5.1.
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    public AuthenticationManager authenticationManager(AuthenticationConfiguration config)
        throws Exception {
        return config.getAuthenticationManager();
    }

    /** Inbound provider webhooks: no Spring auth, signatures verified in controllers. */
    @Bean
    @Order(1)
    public SecurityFilterChain webhookChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/api/webhooks/**")
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth.anyRequest().permitAll());
        return http.build();
    }

    /** Customer API: stateless JWT bearer authentication. */
    @Bean
    @Order(2)
    public SecurityFilterChain customerChain(HttpSecurity http, JwtService jwtService)
        throws Exception {
        http.securityMatcher("/api/customer/**", "/jwks.json")
            .cors(Customizer.withDefaults())
            .csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(
                auth ->
                    auth.requestMatchers("/jwks.json", "/api/customer/auth/**")
                        .permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/customer/zones")
                        .permitAll()
                        .anyRequest()
                        .hasRole(Role.CUSTOMER.name()))
            .exceptionHandling(
                e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
            .addFilterBefore(
                new JwtAuthenticationFilter(jwtService),
                UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** Admin API: session-cookie authentication with CSRF protection. */
    @Bean
    @Order(3)
    public SecurityFilterChain adminChain(HttpSecurity http, Environment environment)
        throws Exception {
        http.securityMatcher("/api/admin/**")
            .cors(Customizer.withDefaults())
            .csrf(
                csrf ->
                    csrf.csrfTokenRepository(csrfTokenRepository(environment))
                        .csrfTokenRequestHandler(new SpaCsrfTokenRequestHandler()))
            .addFilterAfter(new CsrfCookieFilter(), BasicAuthenticationFilter.class)
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.IF_REQUIRED))
            .authorizeHttpRequests(
                auth ->
                    auth.requestMatchers("/api/admin/auth/login")
                        .permitAll()
                        .anyRequest()
                        .authenticated());
        return http.build();
    }

    /**
     * CSRF token cookie repository for the admin chain. The token cookie is intentionally readable
     * by JS ({@code withHttpOnlyFalse}) so the SPA can echo it in the {@code X-XSRF-TOKEN} header.
     *
     * <p>In prod the SPA is cross-site over HTTPS, so the cookie must carry {@code SameSite=None}
     * (which the browser only honours together with {@code Secure}). These flags are gated to the
     * prod profile: dev runs on plain http://localhost where a {@code SameSite=None; Secure} cookie
     * would be dropped by the browser, breaking dev admin login (and any customer CSRF flow), so dev
     * keeps the default cookie attributes unchanged.
     */
    private static CookieCsrfTokenRepository csrfTokenRepository(Environment environment) {
        CookieCsrfTokenRepository repository = CookieCsrfTokenRepository.withHttpOnlyFalse();
        if (environment.acceptsProfiles(Profiles.of("prod"))) {
            repository.setCookieCustomizer(
                cookie -> cookie.secure(true).sameSite("None"));
        }
        return repository;
    }

    /** Everything else: docs, health, public zone lookups. */
    @Bean
    @Order(4)
    public SecurityFilterChain publicChain(HttpSecurity http) throws Exception {
        http.csrf(csrf -> csrf.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(
                auth ->
                    auth.requestMatchers(
                            "/v3/api-docs/**",
                            "/v3/api-docs.yaml",
                            "/swagger-ui/**",
                            "/swagger-ui.html",
                            "/actuator/health",
                            "/actuator/health/**",
                            "/actuator/info",
                            "/api/zones/**",
                            "/error")
                        .permitAll()
                        .anyRequest()
                        .denyAll());
        return http.build();
    }
}
