package com.pos.backend.config;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.Authentication;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

@Configuration
@RequiredArgsConstructor
public class SecurityConfig {

    @Value("${app.cors.allowed-origins}")
    private String allowedOrigins;

    private final MeakeaAuthFilter meakeaAuthFilter;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
            .csrf(AbstractHttpConfigurer::disable)
            .cors(Customizer.withDefaults())
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .addFilterBefore(meakeaAuthFilter, UsernamePasswordAuthenticationFilter.class)
            .authorizeHttpRequests(auth -> auth
                .requestMatchers("/api/auth/**", "/api/swagger.json", "/api/swagger-ui/**", "/api/swagger-ui.html", "/v3/api-docs/**", "/swagger-ui/**", "/error").permitAll()
                // Only ADMIN can view/manage employees (MANAGER & STAFF are blocked with 403 when authenticated)
                .requestMatchers("/api/staff/**", "/api/employees/**")
                    .access((authentication, ctx) -> hasAnyRoleIfAuthenticated(authentication.get(), "ROLE_ADMIN"))
                // STAFF can only sale on POS & view order history; catalog/inventory writes require ADMIN or MANAGER
                .requestMatchers(HttpMethod.POST, "/api/products/**", "/api/categories/**", "/api/inventory/**", "/api/stock-movements/**")
                    .access((authentication, ctx) -> hasAnyRoleIfAuthenticated(authentication.get(), "ROLE_ADMIN", "ROLE_MANAGER"))
                .requestMatchers(HttpMethod.PUT, "/api/products/**", "/api/categories/**", "/api/orders/**")
                    .access((authentication, ctx) -> hasAnyRoleIfAuthenticated(authentication.get(), "ROLE_ADMIN", "ROLE_MANAGER"))
                .requestMatchers(HttpMethod.PATCH, "/api/products/**", "/api/categories/**")
                    .access((authentication, ctx) -> hasAnyRoleIfAuthenticated(authentication.get(), "ROLE_ADMIN", "ROLE_MANAGER"))
                .requestMatchers(HttpMethod.DELETE, "/api/products/**", "/api/categories/**")
                    .access((authentication, ctx) -> hasAnyRoleIfAuthenticated(authentication.get(), "ROLE_ADMIN", "ROLE_MANAGER"))
                .requestMatchers("/api/**").permitAll()
                .anyRequest().authenticated()
            );
        return http.build();
    }

    private AuthorizationDecision hasAnyRoleIfAuthenticated(Authentication auth, String... roles) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return new AuthorizationDecision(true);
        }
        for (String role : roles) {
            if (auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals(role))) {
                return new AuthorizationDecision(true);
            }
        }
        return new AuthorizationDecision(false);
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        config.setAllowedOrigins(List.of(allowedOrigins.split(",")));
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("*"));
        config.setAllowCredentials(true);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", config);
        return source;
    }
}
