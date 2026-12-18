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
                        // ADMIN ONLY: users, excel, summary, sales list view, stock add/return/edit/delete
                        .requestMatchers("/api/users/**", "/api/export/excel", "/api/summary").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/sales", "/api/sales/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/stock", "/api/stock/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/stock/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/stock/**").hasRole("ADMIN")
                        // BOTH ADMIN & EMPLOYEE: Record a new sale, view available stock for dropdown, track IMEI
                        .requestMatchers(HttpMethod.POST, "/api/sales").hasAnyRole("ADMIN", "EMPLOYEE")
                        .requestMatchers(HttpMethod.GET, "/api/stock", "/api/track/**").hasAnyRole("ADMIN", "EMPLOYEE")
                        .requestMatchers("/api/**").hasAnyRole("ADMIN", "EMPLOYEE")
                        .requestMatchers(HttpMethod.GET, "/api/spare-parts").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/spare-parts").hasAnyRole("ADMIN", "EMPLOYEE")
                        .requestMatchers("/api/showroom/deposits", "/api/showroom/deposits/**").hasRole("ADMIN")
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