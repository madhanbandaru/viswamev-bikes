package com.viswamev.controller;

import com.viswamev.model.BikeStock;
import com.viswamev.model.ExtraFitting;
import com.viswamev.repository.BikeSaleRepository;
import com.viswamev.repository.BikeStockRepository;
import com.viswamev.repository.ExtraFittingRepository;
import com.viswamev.service.AuthService;
import com.viswamev.service.ExcelExportService;
import com.viswamev.service.ShowroomService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import jakarta.servlet.http.HttpServletRequest;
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
    private final ExtraFittingRepository fittingRepo;

    @GetMapping("/fittings")
    public List<ExtraFitting> getAllFittings() {
        return fittingRepo.findAllByOrderByCreatedDateDesc();
    }

    @PostMapping("/stock")
    public ResponseEntity<?> addStock(@RequestBody BikeStock bike, Authentication auth) {
        try {
            boolean isAdmin = auth != null && auth.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            if (!isAdmin) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Only Admin can add new bike stock."));
            }

            if (bike.getImeiNumber() == null || bike.getImeiNumber().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "IMEI / Chassis Number is required."));
            }
            if (bike.getBrand() == null || bike.getBrand().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Brand is required."));
            }
            if (bike.getModelName() == null || bike.getModelName().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Model Name is required."));
            }
            if (bike.getColor() == null || bike.getColor().isBlank()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Color is required."));
            }
            if (bike.getOnRoadPrice() < 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Price cannot be negative."));
            }

            String cleanImei = bike.getImeiNumber().trim();
            if (stockRepo.findByImeiNumber(cleanImei).isPresent()) {
                return ResponseEntity.badRequest().body(Map.of("error", "Bike with IMEI " + cleanImei + " already exists!"));
            }

            bike.setImeiNumber(cleanImei);
            bike.setBrand(bike.getBrand().trim());
            bike.setModelName(bike.getModelName().trim());
            bike.setColor(bike.getColor().trim());
            bike.setExtraCashPaid(Math.max(0, bike.getExtraCashPaid()));
            bike.setStatus("IN_STOCK");
            bike.setStockInDate(java.time.LocalDateTime.now());
            bike.setAddedBy(auth.getName());

            return ResponseEntity.ok(stockRepo.save(bike));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Failed to add stock"));
        }
    }

    @PostMapping("/stock/{idOrImei}/return")
    public ResponseEntity<?> returnBikeToShowroom(
            @PathVariable String idOrImei,
            @RequestBody(required = false) Map<String, String> body,
            Authentication auth) {
        try {
            boolean isAdmin = auth != null && auth.getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().equals("ROLE_ADMIN"));
            if (!isAdmin) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(Map.of("error", "Only Admin can return stock."));
            }

            BikeStock bike = null;
            if (idOrImei.matches("\\d+")) {
                bike = stockRepo.findById(Long.parseLong(idOrImei)).orElse(null);
            }
            if (bike == null) {
                bike = stockRepo.findByImeiNumber(idOrImei.trim()).orElse(null);
            }
            if (bike == null) {
                return ResponseEntity.badRequest().body(Map.of("error", "Bike not found: " + idOrImei));
            }

            if (!"IN_STOCK".equals(bike.getStatus())) {
                return ResponseEntity.badRequest().body(Map.of("error", "Only IN_STOCK bikes can be returned."));
            }

            bike.setStatus("RETURNED");
            stockRepo.save(bike);
            return ResponseEntity.ok(Map.of("message", "Bike returned to showroom successfully!", "bike", bike));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage() != null ? e.getMessage() : "Return failed"));
        }
    }



    @PostMapping("/fittings")
    @SuppressWarnings("unchecked")
    public ResponseEntity<?> saveExtraFittings(@RequestBody Map<String, Object> body, Authentication auth) {
        String imei = String.valueOf(body.getOrDefault("imeiNumber", "")).trim();
        String custName = String.valueOf(body.getOrDefault("customerName", "")).trim();
        String custPhone = String.valueOf(body.getOrDefault("customerPhone", "")).trim();

        if (imei.isEmpty() || custName.isEmpty() || custPhone.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "IMEI, Customer Name, and Phone are required."));
        }

        Object rawItems = body.get("items");
        if (!(rawItems instanceof List<?> items) || items.isEmpty()) {
            return ResponseEntity.badRequest().body(Map.of("error", "Please add at least one product."));
        }

        StringBuilder summary = new StringBuilder();
        double calculatedTotal = 0;

        for (Object obj : items) {
            if (obj instanceof Map<?, ?> item) {
                String pName = String.valueOf(item.get("productName") != null ? item.get("productName") : "").trim();
                double pPrice = Double.parseDouble(String.valueOf(item.get("price") != null ? item.get("price") : 0));
                if (!pName.isEmpty()) {
                    if (!summary.isEmpty()) summary.append(", ");
                    summary.append(pName).append(": ₹").append(String.format("%,.0f", pPrice));
                    calculatedTotal += pPrice;
                }
            }
        }

        ExtraFitting fitting = new ExtraFitting();
        fitting.setImeiNumber(imei);
        fitting.setCustomerName(custName);
        fitting.setCustomerPhone(custPhone);
        fitting.setItemsSummary(summary.toString());
        fitting.setTotalAmount(calculatedTotal);
        fitting.setAddedBy(auth != null ? auth.getName() : "Unknown");
        fitting.setCreatedDate(java.time.LocalDateTime.now());

        fittingRepo.save(fitting);
        return ResponseEntity.ok(Map.of("message", "Extra fittings saved successfully!", "totalAmount", calculatedTotal));
    }


    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "brand", "Viswam EV Bikes",
                "summary", showroomService.getDashboardSummary()
        );
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return showroomService.getDashboardSummary();
    }

    @GetMapping("/stock")
    public List<BikeStock> allStock() {
        return stockRepo.findAllByOrderByStockInDateDesc();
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
            Map<String, Object> result = new java.util.HashMap<>(showroomService.trackByImei(imei));
            result.put("fittings", fittingRepo.findByImeiNumberOrderByCreatedDateDesc(imei.trim()));
            return ResponseEntity.ok(result);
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