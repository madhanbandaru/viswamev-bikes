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
                        // ADMIN ONLY: users, excel, summary, money-flow, deposits, sales list/edit, spare-parts list/edit, stock add/return/revoke-return/edit/delete, track
                        .requestMatchers("/api/users/**", "/api/export/excel", "/api/summary", "/api/money-flow").hasRole("ADMIN")
                        .requestMatchers("/api/showroom/deposits", "/api/showroom/deposits/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.GET, "/api/sales", "/api/sales/**", "/api/spare-parts", "/api/track/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.PUT, "/api/stock/**", "/api/sales/**", "/api/spare-parts/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.POST, "/api/stock", "/api/stock/**").hasRole("ADMIN")
                        .requestMatchers(HttpMethod.DELETE, "/api/stock/**").hasRole("ADMIN")
                        // ADMIN & EMPLOYEE: view stock dropdown & record sales/spare-parts
                        .requestMatchers(HttpMethod.GET, "/api/stock").hasAnyRole("ADMIN", "EMPLOYEE")
                        .requestMatchers(HttpMethod.POST, "/api/sales", "/api/spare-parts").hasAnyRole("ADMIN", "EMPLOYEE")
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