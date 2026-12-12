package com.pos.backend.config;

import com.pos.backend.entity.Employee;
import com.pos.backend.repository.EmployeeRepository;
import com.pos.backend.service.JwtService;
import com.pos.backend.service.MeakeaAuthService;
import com.pos.backend.service.RbacService;
import io.jsonwebtoken.Claims;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.server.ResponseStatusException;

@Component
@RequiredArgsConstructor
public class MeakeaAuthFilter extends OncePerRequestFilter {

    private final MeakeaAuthService meakeaAuthService;
    private final JwtService jwtService;
    private final RbacService rbacService;
    private final EmployeeRepository employeeRepository;
    private final MeakeaProperties meakeaProperties;

    @Override
    protected void doFilterInternal(
        HttpServletRequest request,
        HttpServletResponse response,
        FilterChain filterChain
    ) throws ServletException, IOException {
        String verifiedHeader = request.getHeader("X-Meakea-Verified");
        String meakeaUserId = request.getHeader("X-Meakea-User-Id");
        String meakeaEmail = request.getHeader("X-Meakea-Email");
        String meakeaUsername = request.getHeader("X-Meakea-Username");
        String meakeaClientRole = request.getHeader("X-Meakea-Client-Role");

        boolean hasMeakeaHeaders =
            verifiedHeader != null || meakeaUserId != null || meakeaClientRole != null;

        try {
            if (hasMeakeaHeaders) {
                try {
                    boolean verified = "true".equalsIgnoreCase(verifiedHeader);
                    Employee user = meakeaAuthService.mapMeakeaUser(
                        verified,
                        meakeaUserId,
                        meakeaEmail,
                        meakeaUsername,
                        meakeaClientRole
                    );
                    setAuthentication(user);
                } catch (ResponseStatusException ex) {
                    writeError(response, ex.getStatusCode().value(),
                        ex.getReason() != null ? ex.getReason() : "Blocked: Valid MEAKEA user required");
                    return;
                }
            } else {
                String authHeader = request.getHeader("Authorization");
                if (authHeader != null && authHeader.startsWith("Bearer ")) {
                    String token = authHeader.substring(7).trim();
                    try {
                        Claims claims = jwtService.parseToken(token);
                        Long empId = Long.parseLong(claims.getSubject());
                        Employee user = employeeRepository.findById(empId).orElse(null);
                        if (user != null && Boolean.TRUE.equals(user.getActive())) {
                            setAuthentication(user);
                        }
                    } catch (Exception ignored) {
                        // Invalid/expired token leaves SecurityContext unauthenticated
                    }
                }
            }

            String path = request.getRequestURI();
            if (meakeaProperties.enforceAuth()
                && path.startsWith("/api/")
                && !path.startsWith("/api/auth/")
                && !path.equals("/api/swagger.json")
                && !path.startsWith("/api/swagger-ui")
                && SecurityContextHolder.getContext().getAuthentication() == null) {
                writeError(response, HttpServletResponse.SC_UNAUTHORIZED, "Authentication required");
                return;
            }

            filterChain.doFilter(request, response);
        } finally {
            ShopContext.clear();
        }
    }

    private void setAuthentication(Employee user) {
        ShopContext.setShopId(user.getShopId());
        String normalizedRole = rbacService.normalizeRole(user.getRole());
        var authorities = List.of(new SimpleGrantedAuthority("ROLE_" + normalizedRole));
        var auth = new UsernamePasswordAuthenticationToken(user, null, authorities);
        SecurityContextHolder.getContext().setAuthentication(auth);
    }

    private void writeError(HttpServletResponse response, int status, String message) throws IOException {
        response.setStatus(status);
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.getWriter().write("{\"error\":\"" + message.replace("\"", "\\\"") + "\"}");
    }
}
