package com.viswamev.service;

import com.viswamev.model.AppUser;
import com.viswamev.repository.AppUserRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpSession;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
public class AuthService {

    public record UserSummary(Long id, String email, String fullName, String role, boolean active) {}
    private record OtpEntry(String code, Instant expiresAt) {}

    private final AppUserRepository userRepo;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .followRedirects(HttpClient.Redirect.ALWAYS)
            .connectTimeout(Duration.ofSeconds(10))
            .build();

    private final Map<String, OtpEntry> otpStore = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    @Value("${GOOGLE_MAIL_WEBHOOK:}")
    private String googleMailWebhook;

    @Value("${GOOGLE_MAIL_SECRET:VISWAM_EV_SECRET_2026}")
    private String googleMailSecret;

    public void sendOtp(String rawEmail) {
        String email = rawEmail != null ? rawEmail.trim().toLowerCase() : "";
        if (email.isEmpty()) {
            throw new IllegalArgumentException("Please enter your email address");
        }

        AppUser user = userRepo.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("This email is not registered. Contact Admin."));

        if (!user.isActive()) {
            throw new IllegalStateException("Your account is disabled. Contact Admin.");
        }

        String otp = String.format("%06d", random.nextInt(1_000_000));
        otpStore.put(email, new OtpEntry(otp, Instant.now().plusSeconds(300)));

        System.out.println("=========================================");
        System.out.println("OTP for " + email + " : " + otp);
        System.out.println("=========================================");

        if (googleMailWebhook == null || googleMailWebhook.isBlank()) {
            return;
        }

        try {
            String subject = "Viswam EV Bikes — Login OTP: " + otp;
            String bodyText = "Hello " + user.getFullName() + ",\n\n"
                    + "Your login OTP for Viswam EV Bikes Showroom is: " + otp + "\n"
                    + "Valid for 5 minutes.\n\nRole: " + user.getRole();

            String jsonPayload = String.format(
                    "{\"secret\":\"%s\",\"to\":\"%s\",\"subject\":\"%s\",\"body\":\"%s\"}",
                    escapeJson(googleMailSecret),
                    escapeJson(email),
                    escapeJson(subject),
                    escapeJson(bodyText)
            );

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(googleMailWebhook.trim()))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(jsonPayload))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() >= 400) {
                throw new RuntimeException("Google Mail error: " + response.body());
            }
        } catch (Exception e) {
            throw new RuntimeException("Failed to send OTP email: " + e.getMessage());
        }
    }

    private String escapeJson(String value) {
        if (value == null) return "";
        return value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\n", "\\n")
                .replace("\r", "");
    }

    public Map<String, Object> verifyOtpAndLogin(String rawEmail, String rawOtp, HttpServletRequest request) {
        String email = rawEmail != null ? rawEmail.trim().toLowerCase() : "";
        String otp = rawOtp != null ? rawOtp.trim() : "";

        OtpEntry entry = otpStore.get(email);
        if (entry == null || Instant.now().isAfter(entry.expiresAt())) {
            otpStore.remove(email);
            throw new IllegalArgumentException("OTP expired or not requested. Please request a new OTP.");
        }
        if (!entry.code().equals(otp)) {
            throw new IllegalArgumentException("Invalid OTP. Please check and try again.");
        }

        AppUser user = userRepo.findByEmail(email)
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        if (!user.isActive()) {
            throw new IllegalStateException("Account disabled");
        }

        otpStore.remove(email);

        Authentication auth = new UsernamePasswordAuthenticationToken(
                user.getEmail(),
                null,
                List.of(new SimpleGrantedAuthority("ROLE_" + user.getRole().toUpperCase()))
        );

        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);

        HttpSession session = request.getSession(true);
        session.setMaxInactiveInterval(86400); // 24 hours (24 * 60 * 60 seconds)
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);

        return Map.of(
                "email", user.getEmail(),
                "fullName", user.getFullName(),
                "role", user.getRole()
        );
    }

    public Map<String, Object> getCurrentUser(Authentication auth) {
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return null;
        }
        AppUser user = userRepo.findByEmail(auth.getName())
                .orElseThrow(() -> new IllegalArgumentException("User not found"));

        return Map.of(
                "authenticated", true,
                "email", user.getEmail(),
                "fullName", user.getFullName(),
                "role", user.getRole()
        );
    }

    public List<UserSummary> getAllUsers() {
        return userRepo.findAll().stream()
                .map(u -> new UserSummary(u.getId(), u.getEmail(), u.getFullName(), u.getRole(), u.isActive()))
                .toList();
    }

    public String createUser(Map<String, String> body) {
        String email = body.getOrDefault("email", "").trim().toLowerCase();
        String fullName = body.getOrDefault("fullName", "").trim();
        String role = body.getOrDefault("role", "EMPLOYEE").trim().toUpperCase();

        if (email.isEmpty() || !email.contains("@") || fullName.isEmpty()) {
            throw new IllegalArgumentException("Valid Email and Full Name are required");
        }
        if (userRepo.existsByEmail(email)) {
            throw new IllegalArgumentException("Email already registered: " + email);
        }
        if (!"ADMIN".equals(role) && !"EMPLOYEE".equals(role)) {
            role = "EMPLOYEE";
        }

        AppUser user = new AppUser();
        user.setEmail(email);
        user.setFullName(fullName);
        user.setRole(role);
        user.setActive(true);
        userRepo.save(user);

        return role + " account added for " + fullName + " (" + email + ")";
    }

    public boolean toggleUserStatus(Long id, String currentAdminEmail) {
        AppUser user = userRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("User not found with ID: " + id));

        if (user.getEmail().equalsIgnoreCase(currentAdminEmail)) {
            throw new IllegalStateException("You cannot disable your own logged-in Admin account!");
        }
        user.setActive(!user.isActive());
        userRepo.save(user);
        return user.isActive();
    }
}