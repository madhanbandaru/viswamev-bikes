package com.viswamev.config;

import com.viswamev.model.AppUser;
import com.viswamev.repository.AppUserRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

@Configuration
public class SecurityConfig {

    @Value("${ADMIN_EMAIL:viswamevbikes@gmail.com}")
    private String defaultAdminEmail;

    @Bean
    public SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        http
                .csrf(csrf -> csrf.disable())
                .securityContext(sc -> sc
                        .securityContextRepository(new HttpSessionSecurityContextRepository())
                )
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/", "/index.html", "/api/health", "/api/auth/send-otp", "/api/auth/verify-otp", "/api/auth/me").permitAll()
                        // Admin-only management, export & stock returns
                        .requestMatchers("/api/users/**", "/api/export/excel", "/api/stock/*/return").hasRole("ADMIN")
                        // Allow both Admin & Employee to mark bikes as sold
                        .requestMatchers("/api/stock/*/sell", "/api/bikes/*/sell").hasAnyRole("ADMIN", "EMPLOYEE")
                        // Restrict adding, editing, or deleting stock to ADMIN only
                        .requestMatchers("/api/users/**", "/api/export/excel", "/api/stock/*/return", "/api/stock/*/revert-sale", "/api/bikes/*/revert-sale").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/stock/**", "/api/bikes/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/stock/**", "/api/bikes/**").hasRole("ADMIN")
                        // All other /api/** GET requests (view stock, track IMEI, stats) accessible by both
                        .requestMatchers("/api/**").hasAnyRole("ADMIN", "EMPLOYEE")
                        .anyRequest().permitAll()
                )
                .logout(logout -> logout
                        .logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((req, res, auth) -> res.setStatus(200))
                );
        return http.build();
    }

    @Bean
    public CommandLineRunner seedDefaultAdmin(AppUserRepository userRepo) {
        return args -> {
            String email = defaultAdminEmail.trim().toLowerCase();
            if (!userRepo.existsByEmail(email)) {
                AppUser admin = new AppUser();
                admin.setEmail(email);
                admin.setFullName("Viswam Showroom Admin");
                admin.setRole("ADMIN");
                admin.setActive(true);
                userRepo.save(admin);
            }
        };
    }
}