
package com.cloudstorage;

import com.cloudstorage.config.RateLimitFilter;
import org.springframework.beans.factory.annotation.Qualifier;
import io.jsonwebtoken.*;
import io.jsonwebtoken.security.Keys;

import jakarta.servlet.*;
import jakarta.servlet.http.*;

import org.springframework.beans.factory.annotation.*;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.*;
import org.springframework.core.Ordered;
import org.springframework.security.authentication.*;
import org.springframework.security.config.annotation.web.builders.*;
import org.springframework.security.config.annotation.web.configuration.*;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.*;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.*;
import org.springframework.security.web.authentication.*;
import org.springframework.stereotype.*;
import org.springframework.web.cors.*;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.filter.CorsFilter;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import javax.crypto.SecretKey;


// ================= JWT SERVICE =================

@Service
class JwtService {

    @Value("${app.jwt-secret}")
    String secret;

    @Value("${app.jwt-expiration-ms}")
    long ttl;

    String issue(User u) {
        return Jwts.builder()
                .subject(u.id.toString())
                .claim("email", u.email)
                .issuedAt(new Date())
                .expiration(new Date(System.currentTimeMillis() + ttl))
                .signWith(key())
                .compact();
    }

    UUID parse(String token) {
        return UUID.fromString(
                Jwts.parser()
                        .verifyWith(key())
                        .build()
                        .parseSignedClaims(token)
                        .getPayload()
                        .getSubject()
        );
    }

    SecretKey key() {
        byte[] b = secret.getBytes(StandardCharsets.UTF_8);

        if (b.length < 32) {
            throw new IllegalStateException(
                    "JWT_SECRET must contain at least 32 UTF-8 bytes"
            );
        }

        return Keys.hmacShaKeyFor(b);
    }
}


// ================= JWT FILTER =================

@Component
class JwtFilter extends OncePerRequestFilter {

    final JwtService jwt;
    final UserRepository users;
    final RevokedTokenRepository revoked;

    JwtFilter(
            JwtService j,
            UserRepository u,
            RevokedTokenRepository r
    ) {
        jwt = j;
        users = u;
        revoked = r;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return "OPTIONS".equalsIgnoreCase(request.getMethod());
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest r,
            HttpServletResponse s,
            FilterChain c
    ) throws ServletException, IOException {

        String h = r.getHeader("Authorization");

        if (h != null && h.startsWith("Bearer ")) {
            try {
                String token = h.substring(7);

                if (revoked.existsByTokenHash(hash(token))) {
                    c.doFilter(r, s);
                    return;
                }

                User u = users.findById(jwt.parse(token)).orElse(null);

                if (u != null) {
                    SecurityContextHolder.getContext().setAuthentication(
                            new UsernamePasswordAuthenticationToken(
                                    u,
                                    null,
                                    List.of(
                                            new SimpleGrantedAuthority("ROLE_OWNER")
                                    )
                            )
                    );
                }

            } catch (JwtException | IllegalArgumentException ignored) {
                // Invalid token will not authenticate the request.
            }
        }

        c.doFilter(r, s);
    }

    private String hash(String token) {
        try {
            var md = java.security.MessageDigest.getInstance("SHA-256");

            return java.util.HexFormat.of().formatHex(
                    md.digest(token.getBytes(StandardCharsets.UTF_8))
            );

        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }
}


// ================= GOOGLE OAUTH HANDLER =================

@Component
class GoogleSuccessHandler extends SimpleUrlAuthenticationSuccessHandler {

    final UserRepository users;
    final JwtService jwt;

    @Value("${app.frontend-url}")
    String frontend;

    GoogleSuccessHandler(UserRepository u, JwtService j) {
        users = u;
        jwt = j;
    }

    @Override
    public void onAuthenticationSuccess(
            HttpServletRequest r,
            HttpServletResponse s,
            Authentication a
    ) throws IOException {

        org.springframework.security.oauth2.core.user.OAuth2User o =
                (org.springframework.security.oauth2.core.user.OAuth2User)
                        a.getPrincipal();

        String email = o.getAttribute("email");
        String sub = o.getAttribute("sub");

        User u = users.findByEmailIgnoreCase(email)
                .orElseGet(User::new);

        u.email = email;
        u.displayName = Optional.ofNullable(
                o.<String>getAttribute("name")
        ).orElse(email);

        u.googleSubject = sub;

        users.save(u);

        getRedirectStrategy().sendRedirect(
                r,
                s,
                frontend + "/login#token=" + jwt.issue(u)
        );
    }
}


// ================= SECURITY CONFIG =================

@Configuration
@EnableWebSecurity
class SecurityConfig {

    final JwtFilter jwt;
    final RateLimitFilter limit;
    final GoogleSuccessHandler google;
    final String googleClientId;

    SecurityConfig(
            JwtFilter j,
            RateLimitFilter l,
            GoogleSuccessHandler g,
            @Value("${spring.security.oauth2.client.registration.google.client-id:}")
            String clientId
    ) {
        jwt = j;
        limit = l;
        google = g;
        googleClientId = clientId;
    }


    // Disable duplicate servlet registration of RateLimitFilter

    @Bean
    FilterRegistrationBean<RateLimitFilter> rateLimitFilterRegistration(
            RateLimitFilter filter
    ) {
        FilterRegistrationBean<RateLimitFilter> registration =
                new FilterRegistrationBean<>(filter);

        registration.setEnabled(false);
        return registration;
    }


    // Disable duplicate servlet registration of JwtFilter

    @Bean
    FilterRegistrationBean<JwtFilter> jwtFilterRegistration(
            JwtFilter filter
    ) {
        FilterRegistrationBean<JwtFilter> registration =
                new FilterRegistrationBean<>(filter);

        registration.setEnabled(false);
        return registration;
    }


    // ================= CORS FILTER =================

    @Bean
FilterRegistrationBean<CorsFilter> corsFilterRegistration(
        @Qualifier("corsConfigurationSource")
        CorsConfigurationSource source
) {
    CorsFilter filter = new CorsFilter(source);

    FilterRegistrationBean<CorsFilter> registration =
            new FilterRegistrationBean<>(filter);

    registration.setOrder(Ordered.HIGHEST_PRECEDENCE);

    return registration;
}


    // ================= SECURITY FILTER CHAIN =================

    @Bean
    SecurityFilterChain chain(HttpSecurity h) throws Exception {

        h
                .csrf(c -> c.disable())

                .sessionManagement(s ->
                        s.sessionCreationPolicy(
                                SessionCreationPolicy.IF_REQUIRED
                        )
                )

                .authorizeHttpRequests(a -> a
                        .requestMatchers(
                                org.springframework.http.HttpMethod.OPTIONS,
                                "/**"
                        ).permitAll()

                        .requestMatchers(
                                "/api/auth/**",
                                "/auth/**",
                                "/api/public/**",
                                "/oauth2/**",
                                "/login/**",
                                "/error",
                                "/swagger-ui/**",
                                "/swagger-ui.html",
                                "/v3/api-docs/**"
                        ).permitAll()

                        .anyRequest().authenticated()
                );

        if (!googleClientId.isBlank()) {
            h.oauth2Login(o -> o.successHandler(google));
        }

        return h
                .addFilterBefore(
                        limit,
                        UsernamePasswordAuthenticationFilter.class
                )
                .addFilterBefore(
                        jwt,
                        UsernamePasswordAuthenticationFilter.class
                )
                .build();
    }


    // ================= CORS CONFIGURATION =================

    @Bean
    CorsConfigurationSource corsConfigurationSource() {

        CorsConfiguration c = new CorsConfiguration();

      c.setAllowedOrigins(List.of(
        "https://cloud-vault-eosin-seven.vercel.app",
        "https://cloud-vault-gq9tj7m4z-prathameshnevase158-debugs-projects.vercel.app",
        "http://localhost:3000",
        "http://localhost:5173",
        "http://127.0.0.1:5173"
));
        c.setAllowedMethods(List.of(
                "GET",
                "POST",
                "PUT",
                "PATCH",
                "DELETE",
                "OPTIONS"
        ));

        c.setAllowedHeaders(List.of("*"));

        c.setExposedHeaders(List.of(
                "Authorization",
                "Content-Disposition",
                "Content-Type"
        ));

        c.setAllowCredentials(true);
        c.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source =
                new UrlBasedCorsConfigurationSource();

        source.registerCorsConfiguration("/**", c);

        return source;
    }


    // ================= SWAGGER JWT AUTHENTICATION =================

    @Bean
    io.swagger.v3.oas.models.OpenAPI customOpenAPI() {

        return new io.swagger.v3.oas.models.OpenAPI()
                .components(
                        new io.swagger.v3.oas.models.Components()
                                .addSecuritySchemes(
                                        "bearerAuth",
                                        new io.swagger.v3.oas.models.security.SecurityScheme()
                                                .type(
                                                        io.swagger.v3.oas.models.security.SecurityScheme.Type.HTTP
                                                )
                                                .scheme("bearer")
                                                .bearerFormat("JWT")
                                )
                )
                .addSecurityItem(
                        new io.swagger.v3.oas.models.security.SecurityRequirement()
                                .addList("bearerAuth")
                );
    }


    // ================= PASSWORD ENCODER =================

    @Bean
    PasswordEncoder encoder() {
        return new BCryptPasswordEncoder();
    }
}
