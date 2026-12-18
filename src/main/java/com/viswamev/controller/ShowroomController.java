package com.viswamev.controller;

import com.viswamev.model.BikeStock;
import com.viswamev.repository.BikeSaleRepository;
import com.viswamev.repository.BikeStockRepository;
import com.viswamev.service.AuthService;
import com.viswamev.service.ExcelExportService;
import com.viswamev.service.ShowroomService;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ShowroomController {

    private final ShowroomService showroomService;
    private final BikeStockRepository stockRepo;
    private final BikeSaleRepository saleRepo;
    private final AuthService authService;
    private final ExcelExportService excelService;

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "brand", "Viswam EV Bikes",
                "summary", showroomService.getDashboardSummary()
        );
    }

    @GetMapping("/auth/me")
    public ResponseEntity<?> me(Authentication auth) {
        Map<String, Object> user = authService.getCurrentUser(auth);
        if (user == null) {
            return ResponseEntity.status(401).body(Map.of("authenticated", false));
        }
        return ResponseEntity.ok(user);
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return showroomService.getDashboardSummary();
    }

    @GetMapping("/stock")
    public List<BikeStock> allStock() {
        return stockRepo.findAllByOrderByStockInDateDesc();
    }

    @PostMapping("/stock")
    public ResponseEntity<?> addStock(@RequestBody BikeStock bike, Authentication auth) {
        try {
            bike.setAddedBy(auth != null ? auth.getName() : "system");
            return ResponseEntity.ok(showroomService.addStockIn(bike));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/stock/{imei}/return")
    public ResponseEntity<?> returnToShowroom(@PathVariable String imei, @RequestBody(required = false) Map<String, String> body) {
        try {
            String reason = body != null ? body.get("reason") : "";
            return ResponseEntity.ok(showroomService.returnBikeToShowroom(imei, reason));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/sales")
    public List<?> allSales() {
        return saleRepo.findAllByOrderBySaleDateDesc();
    }

    @PostMapping("/sales")
    public ResponseEntity<?> recordSale(@RequestBody Map<String, Object> payload, Authentication auth) {
        try {
            payload.put("soldBy", auth != null ? auth.getName() : "system");
            return ResponseEntity.ok(showroomService.recordBikeSale(payload));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/track/{imei}")
    public ResponseEntity<?> trackImei(@PathVariable String imei) {
        try {
            return ResponseEntity.ok(showroomService.trackByImei(imei));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/auth/send-otp")
    public ResponseEntity<?> sendOtp(@RequestBody Map<String, String> body) {
        try {
            authService.sendOtp(body.get("email"));
            return ResponseEntity.ok(Map.of("message", "OTP sent to your registered email"));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/auth/verify-otp")
    public ResponseEntity<?> verifyOtp(@RequestBody Map<String, String> body, HttpServletRequest request) {
        try {
            return ResponseEntity.ok(authService.verifyOtpAndLogin(body.get("email"), body.get("otp"), request));
        } catch (Exception e) {
            return ResponseEntity.status(401).body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/export/excel")
    public ResponseEntity<byte[]> exportExcel(
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to
    ) throws Exception {
        LocalDate start = (from != null) ? from : LocalDate.now().withDayOfMonth(1);
        LocalDate end = (to != null) ? to : LocalDate.now();
        byte[] bytes = excelService.generateDateRangeExcel(start, end);
        String filename = "Viswam_EV_Report_" + start + "_to_" + end + ".xlsx";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + filename + "\"")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(bytes);
    }

    // --- STAFF & USER MANAGEMENT (ADMIN ONLY) ---

    @GetMapping("/users")
    public List<AuthService.UserSummary> listUsers() {
        return authService.getAllUsers();
    }

    @PostMapping("/users")
    public ResponseEntity<?> createUser(@RequestBody Map<String, String> body) {
        try {
            String msg = authService.createUser(body);
            return ResponseEntity.ok(Map.of("message", msg));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/users/{id}/toggle")
    public ResponseEntity<?> toggleUser(@PathVariable Long id, Authentication auth) {
        try {
            boolean active = authService.toggleUserStatus(id, auth.getName());
            return ResponseEntity.ok(Map.of("active", active));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}