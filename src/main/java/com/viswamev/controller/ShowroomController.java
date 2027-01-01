package com.viswamev.controller;

import com.viswamev.model.BikeStock;
import com.viswamev.repository.BikeSaleRepository;
import com.viswamev.repository.BikeStockRepository;
import com.viswamev.repository.ShowroomCreditDepositRepository;
import com.viswamev.repository.SparePartSaleRepository;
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
    private final SparePartSaleRepository sparePartRepo;
    private final ShowroomCreditDepositRepository depositRepo;

    @GetMapping("/health")
    public Map<String, Object> health() {
        return Map.of(
                "status", "UP",
                "brand", "Viswam EV Bikes",
                "summary", showroomService.getDashboardSummary()
        );
    }

    @GetMapping("/money-flow")
    public List<ShowroomService.MoneyFlowItem> moneyFlowHistory() {
        return showroomService.getMoneyFlowHistory();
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
    public List<BikeStock> allStock(Authentication auth) {
        List<BikeStock> list = stockRepo.findAllByOrderByStockInDateDesc();
        boolean isAdmin = auth != null && auth.getAuthorities().stream()
                .anyMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));

        if (!isAdmin) {
            // Hide onRoadPrice from EMPLOYEE role
            list.forEach(b -> b.setOnRoadPrice(null));
        }
        return list;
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

    @PutMapping("/stock/{id}")
    public ResponseEntity<?> updateStock(@PathVariable Long id, @RequestBody BikeStock bike) {
        try {
            return ResponseEntity.ok(showroomService.updateStock(id, bike));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/stock/{chassisNumber}/return")
    public ResponseEntity<?> returnToShowroom(@PathVariable String chassisNumber, @RequestBody(required = false) Map<String, String> body) {
        try {
            String reason = body != null ? body.get("reason") : "";
            return ResponseEntity.ok(showroomService.returnBikeToShowroom(chassisNumber, reason));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PostMapping("/stock/{chassisNumber}/revoke-return")
    public ResponseEntity<?> revokeReturnToShowroom(@PathVariable String chassisNumber) {
        try {
            return ResponseEntity.ok(showroomService.revokeReturnToShowroom(chassisNumber));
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

    @PutMapping("/sales/{id}")
    public ResponseEntity<?> updateSale(@PathVariable Long id, @RequestBody Map<String, Object> payload) {
        try {
            return ResponseEntity.ok(showroomService.updateSale(id, payload));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @GetMapping("/track/{query}")
    public ResponseEntity<?> trackChassisOrPhone(@PathVariable String query) {
        try {
            return ResponseEntity.ok(showroomService.trackByQuery(query));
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

    // --- SPARE PARTS SALES ---
    @GetMapping("/spare-parts")
    public List<com.viswamev.model.SparePartSale> allSpareParts() {
        return sparePartRepo.findAllByOrderBySaleDateDesc();
    }

    @PostMapping("/spare-parts")
    public ResponseEntity<?> recordSpareParts(@RequestBody Map<String, Object> payload, Authentication auth) {
        try {
            com.viswamev.model.SparePartSale sp = new com.viswamev.model.SparePartSale();
            sp.setChassisNumber(String.valueOf(payload.getOrDefault("chassisNumber", "")).trim());
            sp.setCustomerName(String.valueOf(payload.getOrDefault("customerName", "")).trim());
            sp.setCustomerPhone(String.valueOf(payload.getOrDefault("customerPhone", "")).trim());
            sp.setPartsSummary(String.valueOf(payload.getOrDefault("partsSummary", "")).trim());

            double total = Double.parseDouble(String.valueOf(payload.getOrDefault("totalAmount", "0")));
            String mode = String.valueOf(payload.getOrDefault("paymentMode", "CASH")).trim().toUpperCase();
            double cashAmt = 0.0;
            double onlineAmt = 0.0;

            if ("CASH".equals(mode)) {
                cashAmt = total;
            } else if ("ONLINE".equals(mode)) {
                onlineAmt = total;
            } else if ("CASH_ONLINE".equals(mode)) {
                cashAmt = Double.parseDouble(String.valueOf(payload.getOrDefault("cashAmount", "0")));
                onlineAmt = Double.parseDouble(String.valueOf(payload.getOrDefault("onlineAmount", "0")));
                if (Math.abs((cashAmt + onlineAmt) - total) > 0.5) {
                    return ResponseEntity.badRequest().body(Map.of(
                            "error", "Cash (₹" + cashAmt + ") + Online (₹" + onlineAmt + ") must equal Total (₹" + total + ")"
                    ));
                }
            }

            sp.setTotalAmount(total);
            sp.setPaymentMode(mode);
            sp.setCashAmount(cashAmt);
            sp.setOnlineAmount(onlineAmt);
            sp.setSoldBy(auth != null ? auth.getName() : "system");
            sp.setSaleDate(java.time.LocalDateTime.now());

            return ResponseEntity.ok(sparePartRepo.save(sp));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    @PutMapping("/spare-parts/{id}")
    public ResponseEntity<?> updateSpareParts(@PathVariable Long id, @RequestBody Map<String, Object> payload) {
        try {
            com.viswamev.model.SparePartSale sp = sparePartRepo.findById(id)
                    .orElseThrow(() -> new IllegalArgumentException("Spare parts record not found with ID: " + id));

            sp.setChassisNumber(String.valueOf(payload.getOrDefault("chassisNumber", "")).trim());
            sp.setCustomerName(String.valueOf(payload.getOrDefault("customerName", "")).trim());
            sp.setCustomerPhone(String.valueOf(payload.getOrDefault("customerPhone", "")).trim());
            sp.setPartsSummary(String.valueOf(payload.getOrDefault("partsSummary", "")).trim());

            double total = Double.parseDouble(String.valueOf(payload.getOrDefault("totalAmount", "0")));
            if (total < 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Total amount cannot be negative"));
            }

            String mode = String.valueOf(payload.getOrDefault("paymentMode", "CASH")).trim().toUpperCase();
            double cashAmt = 0.0;
            double onlineAmt = 0.0;

            if ("CASH".equals(mode)) {
                cashAmt = total;
            } else if ("ONLINE".equals(mode)) {
                onlineAmt = total;
            } else if ("CASH_ONLINE".equals(mode)) {
                cashAmt = Double.parseDouble(String.valueOf(payload.getOrDefault("cashAmount", "0")));
                onlineAmt = Double.parseDouble(String.valueOf(payload.getOrDefault("onlineAmount", "0")));
                if (Math.abs((cashAmt + onlineAmt) - total) > 0.5) {
                    return ResponseEntity.badRequest().body(Map.of(
                            "error", "Cash (₹" + cashAmt + ") + Online (₹" + onlineAmt + ") must equal Total (₹" + total + ")"
                    ));
                }
            } else {
                return ResponseEntity.badRequest().body(Map.of("error", "Invalid payment mode"));
            }

            sp.setTotalAmount(total);
            sp.setPaymentMode(mode);
            sp.setCashAmount(cashAmt);
            sp.setOnlineAmount(onlineAmt);

            return ResponseEntity.ok(sparePartRepo.save(sp));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }

    // --- SHOWROOM MONEY DEPOSITS (ADMIN ONLY - CREDIT / DEBIT) ---
    @GetMapping("/showroom/deposits")
    public List<com.viswamev.model.ShowroomCreditDeposit> allDeposits() {
        return depositRepo.findAllByOrderByDepositDateDesc();
    }

    @PostMapping("/showroom/deposits")
    public ResponseEntity<?> addShowroomDeposit(@RequestBody Map<String, Object> payload, Authentication auth) {
        try {
            double rawAmount = Double.parseDouble(String.valueOf(payload.getOrDefault("amount", "0")));
            if (rawAmount <= 0) {
                return ResponseEntity.badRequest().body(Map.of("error", "Amount must be greater than ₹0"));
            }

            String type = String.valueOf(payload.getOrDefault("transactionType", "CREDIT")).trim().toUpperCase();
            if (!"CREDIT".equals(type) && !"DEBIT".equals(type)) {
                return ResponseEntity.badRequest().body(Map.of("error", "Transaction type must be CREDIT or DEBIT"));
            }

            double finalAmount = "DEBIT".equals(type) ? -rawAmount : rawAmount;

            com.viswamev.model.ShowroomCreditDeposit d = new com.viswamev.model.ShowroomCreditDeposit();
            d.setAmount(finalAmount);
            d.setPaymentMode(String.valueOf(payload.getOrDefault("paymentMode", "BANK_TRANSFER")).trim().toUpperCase());
            d.setNotes(String.valueOf(payload.getOrDefault("notes", "")).trim());
            d.setAddedBy(auth != null ? auth.getName() : "admin");
            d.setDepositDate(java.time.LocalDateTime.now());
            return ResponseEntity.ok(depositRepo.save(d));
        } catch (Exception e) {
            return ResponseEntity.badRequest().body(Map.of("error", e.getMessage()));
        }
    }
}