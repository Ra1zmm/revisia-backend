package com.revisia.auth;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;

import jakarta.servlet.DispatcherType;

@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    public SecurityConfig(JwtAuthFilter jwtAuthFilter) {
        this.jwtAuthFilter = jwtAuthFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .csrf(csrf -> csrf.disable()) // API stateless avec Bearer token : pas de cookie de session
            .cors(cors -> cors.disable()) // CORS géré une seule fois par gateway-service
            .sessionManagement(sm -> sm.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .httpBasic(b -> b.disable())
            .formLogin(f -> f.disable())
            .authorizeHttpRequests(auth -> auth
                // les dispatchs ASYNC (fin d'un flux SSE) et ERROR réutilisent une requête déjà autorisée
                .dispatcherTypeMatchers(DispatcherType.ASYNC, DispatcherType.ERROR).permitAll()
                .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/auth/login", "/auth/register").permitAll()
                // interface GraphiQL seulement ; l'endpoint /graphql exige un jeton
                .requestMatchers(HttpMethod.GET, "/graphiql", "/graphiql/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/courses").hasRole(User.ENSEIGNANT)
                .requestMatchers("/courses/**").hasRole(User.ENSEIGNANT)
                .requestMatchers(HttpMethod.POST, "/quizzes/generate").hasRole(User.ENSEIGNANT)
                .requestMatchers(HttpMethod.PUT, "/quizzes/**").hasRole(User.ENSEIGNANT)
                .requestMatchers(HttpMethod.DELETE, "/quizzes/**").hasRole(User.ENSEIGNANT)
                .requestMatchers("/quizzes/teacher/**").hasRole(User.ENSEIGNANT)
                .requestMatchers(HttpMethod.POST, "/attempts").hasRole(User.ETUDIANT)
                .anyRequest().authenticated())
            .exceptionHandling(ex -> ex
                .authenticationEntryPoint((req, res, e) -> writeError(res, 401, "Authentification requise (jeton JWT manquant, invalide ou expiré)"))
                .accessDeniedHandler((req, res, e) -> writeError(res, 403, "Accès refusé : rôle insuffisant")))
            .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    private static void writeError(jakarta.servlet.http.HttpServletResponse res, int status, String message)
            throws java.io.IOException {
        res.setStatus(status);
        res.setContentType(MediaType.APPLICATION_JSON_VALUE);
        res.setCharacterEncoding("UTF-8");
        res.getWriter().write("{\"status\":" + status + ",\"message\":\"" + message + "\"}");
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

}
