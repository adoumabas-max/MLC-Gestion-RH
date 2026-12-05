package cm.mlc.rh.config;

import cm.mlc.rh.security.JwtAuthFilter;
import cm.mlc.rh.security.AccountAccess;
import cm.mlc.rh.security.JwtTokenProvider;
import org.springframework.context.annotation.*;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

/**
 * Deux chaînes de sécurité :
 *  - API /api/**  : sans état, authentification JWT (Bearer).
 *  - Web (reste)  : session Spring Security, formulaire de login, CSRF actif.
 */
@Configuration
@EnableMethodSecurity   // active @PreAuthorize (principe du moindre privilège)
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() { return new BCryptPasswordEncoder(); }

    @Bean @Order(1)
    SecurityFilterChain apiChain(HttpSecurity http, JwtTokenProvider provider, AccountAccess access) throws Exception {
        http.securityMatcher("/api/**")
            .csrf(c -> c.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a
                .requestMatchers("/api/v1/auth/login").permitAll()
                .anyRequest().authenticated())
            // API sans état : une requête non authentifiée doit renvoyer 401 (et non 403 par défaut).
            .exceptionHandling(e -> e.authenticationEntryPoint(
                (req, res, ex) -> res.sendError(jakarta.servlet.http.HttpServletResponse.SC_UNAUTHORIZED)))
            .addFilterBefore(new JwtAuthFilter(provider, access), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    @Bean @Order(2)
    SecurityFilterChain webChain(HttpSecurity http, AccountAccess access) throws Exception {
        http.authorizeHttpRequests(a -> a
                .requestMatchers("/login", "/css/**", "/static/**", "/favicon.ico").permitAll()
                .anyRequest().access((authentication, context) -> new AuthorizationDecision(
                        access.sessionValide(authentication.get()))))
            .formLogin(f -> f.loginPage("/login").defaultSuccessUrl("/", true).permitAll())
            .logout(l -> l.logoutSuccessUrl("/login?deconnecte").permitAll())
            // En-têtes de sécurité (défense en profondeur) : anti-clickjacking,
            // anti-sniffing MIME, et HSTS pour forcer HTTPS côté navigateur.
            .headers(h -> h
                .frameOptions(f -> f.sameOrigin())
                .contentTypeOptions(c -> {})
                .httpStrictTransportSecurity(s -> s
                    .includeSubDomains(true)
                    .maxAgeInSeconds(31_536_000))
                .referrerPolicy(r -> r.policy(
                    org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN)));
        return http.build();
    }
}
