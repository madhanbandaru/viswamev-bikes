package com.viswamev.service;

import com.viswamev.model.BikeSale;
import com.viswamev.model.BikeStock;
import com.viswamev.model.SparePartSale;
import com.viswamev.repository.BikeSaleRepository;
import com.viswamev.repository.BikeStockRepository;
import com.viswamev.repository.ShowroomCreditDepositRepository;
import com.viswamev.repository.SparePartSaleRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class ShowroomService {

    private final BikeStockRepository stockRepo;
    private final BikeSaleRepository saleRepo;
    private final ShowroomCreditDepositRepository depositRepo;
    private final SparePartSaleRepository sparePartRepo;

    public BikeStock addStockIn(BikeStock bike) {
        String cleanChassis = bike.getChassisNumber() != null ? bike.getChassisNumber().trim() : "";
        if (cleanChassis.isEmpty()) {
            throw new IllegalArgumentException("Chassis Number is required!");
        }
        if (stockRepo.existsByChassisNumber(cleanChassis)) {
            throw new IllegalArgumentException("Chassis Number already exists in Viswam EV Bikes: " + cleanChassis);
        }
        bike.setChassisNumber(cleanChassis);
        bike.setStatus("IN_STOCK");
        bike.setStockInDate(LocalDateTime.now());
        bike.setStockOutDate(null);
        bike.setReturnReason(null);
        return stockRepo.save(bike);
    }


    @Transactional
    public BikeStock updateStock(Long id, BikeStock updated) {
        BikeStock existing = stockRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Stock record not found with ID: " + id));

        String oldChassis = existing.getChassisNumber();
        String newChassis = updated.getChassisNumber() != null ? updated.getChassisNumber().trim() : "";
        if (newChassis.isEmpty()) {
            throw new IllegalArgumentException("Chassis Number is required!");
        }
        if (!oldChassis.equals(newChassis) && stockRepo.existsByChassisNumber(newChassis)) {
            throw new IllegalArgumentException("Chassis Number already exists: " + newChassis);
        }

        existing.setChassisNumber(newChassis);
        existing.setBrand(updated.getBrand() != null ? updated.getBrand().trim() : existing.getBrand());
        existing.setModelName(updated.getModelName() != null ? updated.getModelName().trim() : existing.getModelName());
        existing.setColor(updated.getColor() != null ? updated.getColor().trim() : "");
        existing.setOnRoadPrice(updated.getOnRoadPrice());
        if (updated.getPurchaseSource() != null && !updated.getPurchaseSource().isBlank()) {
            existing.setPurchaseSource(updated.getPurchaseSource());
        }

        BikeStock saved = stockRepo.save(existing);

        // If this bike was already sold, keep BikeSale synced with updated bike info
        saleRepo.findByChassisNumber(oldChassis).ifPresent(sale -> {
            sale.setChassisNumber(newChassis);
            sale.setBikeBrand(saved.getBrand());
            sale.setBikeModel(saved.getModelName());
            sale.setBikeColor(saved.getColor());
            sale.setOnRoadPrice(saved.getOnRoadPrice());
            saleRepo.save(sale);
        });

        return saved;
    }

    @Transactional
    public BikeStock returnBikeToShowroom(String chassisNumber, String reason) {
        String cleanChassis = chassisNumber.trim();
        BikeStock stock = stockRepo.findByChassisNumber(cleanChassis)
                .orElseThrow(() -> new IllegalArgumentException("Bike not found with Chassis Number: " + cleanChassis));

        if (!"IN_STOCK".equalsIgnoreCase(stock.getStatus())) {
            throw new IllegalStateException("Only IN_STOCK bikes can be returned to showroom. Current status: " + stock.getStatus());
        }

        stock.setStatus("RETURNED_TO_SHOWROOM");
        stock.setStockOutDate(LocalDateTime.now());
        stock.setReturnReason(reason != null && !reason.isBlank() ? reason.trim() : "Back to Showroom");
        return stockRepo.save(stock);
    }

    @Transactional
    public BikeStock revokeReturnToShowroom(String chassisNumber) {
        String cleanChassis = chassisNumber.trim();
        BikeStock stock = stockRepo.findByChassisNumber(cleanChassis)
                .orElseThrow(() -> new IllegalArgumentException("Bike not found with Chassis Number: " + cleanChassis));

        if (!"RETURNED_TO_SHOWROOM".equalsIgnoreCase(stock.getStatus())) {
            throw new IllegalStateException("Only RETURNED_TO_SHOWROOM bikes can be revoked back to stock. Current status: " + stock.getStatus());
        }

        stock.setStatus("IN_STOCK");
        stock.setStockOutDate(null);
        stock.setReturnReason(null);
        return stockRepo.save(stock);
    }

    @Transactional
    public BikeSale recordBikeSale(Map<String, Object> payload) {
        String cleanChassis = payload.get("chassisNumber").toString().trim();
        BikeStock stock = stockRepo.findByChassisNumber(cleanChassis)
                .orElseThrow(() -> new IllegalArgumentException("Bike not found with Chassis Number: " + cleanChassis));

        if (!"IN_STOCK".equalsIgnoreCase(stock.getStatus())) {
            throw new IllegalStateException("Bike with Chassis Number " + cleanChassis + " is not available for sale (Status: " + stock.getStatus() + ")");
        }

        String customerName = payload.get("customerName").toString().trim();
        String customerPhone = payload.get("customerPhone").toString().trim();
        String customerAddress = payload.getOrDefault("customerAddress", "").toString().trim();
        String mode = payload.get("paymentMode").toString().trim().toUpperCase();
        String soldBy = payload.getOrDefault("soldBy", "system").toString();

        double sellingPrice = parseDouble(payload.get("sellingPrice"));
        if (sellingPrice <= 0) {
            throw new IllegalArgumentException("Please enter a valid Selling Price greater than ₹0");
        }

        double onRoad = stock.getOnRoadPrice() != null ? stock.getOnRoadPrice() : 0.0;
        if (sellingPrice < onRoad) {
            throw new IllegalArgumentException("Selling Price must be greater than or equal to the On-Road Price.");
        }

        double total = sellingPrice;
        double cashAmt = 0.0;
        double onlineAmt = 0.0;
        double keptByUs = 0.0;
        double remainingShowroom = 0.0;
        String emiDetails = "";

        switch (mode) {
            case "EMI" -> {
                double downPayment = parseDouble(payload.get("downPayment"));
                if (downPayment < 0 || downPayment > total) {
                    throw new IllegalArgumentException("Down payment must be between ₹0 and Selling Price (₹" + total + ")");
                }
                keptByUs = downPayment;
                remainingShowroom = total - downPayment;
                emiDetails = payload.getOrDefault("emiDetails", "Remaining turns to showroom").toString().trim();
            }
            case "ONLINE" -> {
                onlineAmt = total;
                keptByUs = total;
                remainingShowroom = 0.0;
            }
            case "CASH" -> {
                cashAmt = total;
                keptByUs = total;
                remainingShowroom = 0.0;
            }
            case "CASH_ONLINE" -> {
                cashAmt = parseDouble(payload.get("cashAmount"));
                onlineAmt = parseDouble(payload.get("onlineAmount"));
                if (Math.abs((cashAmt + onlineAmt) - total) > 0.5) {
                    throw new IllegalArgumentException("Cash (₹" + cashAmt + ") + Online (₹" + onlineAmt + ") must equal Selling Price (₹" + total + ")");
                }
                keptByUs = total;
                remainingShowroom = 0.0;
            }
            default -> throw new IllegalArgumentException("Invalid payment mode. Use EMI, ONLINE, CASH, or CASH_ONLINE.");
        }

        stock.setStatus("SOLD");
        stock.setStockOutDate(LocalDateTime.now());
        stockRepo.save(stock);

        BikeSale sale = new BikeSale();
        sale.setChassisNumber(cleanChassis);
        sale.setBikeBrand(stock.getBrand());
        sale.setBikeModel(stock.getModelName());
        sale.setBikeColor(stock.getColor());
        sale.setCustomerName(customerName);
        sale.setCustomerPhone(customerPhone);
        sale.setCustomerAddress(customerAddress);
        sale.setOnRoadPrice(onRoad);
        sale.setSellingPrice(sellingPrice);
        sale.setTotalAmount(sellingPrice);
        sale.setPaymentMode(mode);
        sale.setCashAmount(cashAmt);
        sale.setOnlineAmount(onlineAmt);
        sale.setAmountKeptByUs(keptByUs);
        sale.setRemainingShowroomAmount(remainingShowroom);
        sale.setEmiDetails(emiDetails);
        sale.setSoldBy(soldBy);
        sale.setSaleDate(LocalDateTime.now());

        return saleRepo.save(sale);
    }

    @Transactional
    public BikeSale updateSale(Long id, Map<String, Object> payload) {
        BikeSale sale = saleRepo.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Sale record not found with ID: " + id));

        String customerName = payload.get("customerName").toString().trim();
        String customerPhone = payload.get("customerPhone").toString().trim();
        String customerAddress = payload.getOrDefault("customerAddress", "").toString().trim();
        String mode = payload.get("paymentMode").toString().trim().toUpperCase();

        double sellingPrice = parseDouble(payload.get("sellingPrice"));
        if (sellingPrice <= 0) {
            throw new IllegalArgumentException("Please enter a valid Selling Price greater than ₹0");
        }

        double cashAmt = 0.0;
        double onlineAmt = 0.0;
        double keptByUs = 0.0;
        double remainingShowroom = 0.0;
        String emiDetails = "";

        switch (mode) {
            case "EMI" -> {
                double downPayment = parseDouble(payload.get("downPayment"));
                if (downPayment < 0 || downPayment > sellingPrice) {
                    throw new IllegalArgumentException("Down payment must be between ₹0 and Selling Price (₹" + sellingPrice + ")");
                }
                keptByUs = downPayment;
                remainingShowroom = sellingPrice - downPayment;
                emiDetails = payload.getOrDefault("emiDetails", "").toString().trim();
            }
            case "ONLINE" -> {
                onlineAmt = sellingPrice;
                keptByUs = sellingPrice;
            }
            case "CASH" -> {
                cashAmt = sellingPrice;
                keptByUs = sellingPrice;
            }
            case "CASH_ONLINE" -> {
                cashAmt = parseDouble(payload.get("cashAmount"));
                onlineAmt = parseDouble(payload.get("onlineAmount"));
                if (Math.abs((cashAmt + onlineAmt) - sellingPrice) > 0.5) {
                    throw new IllegalArgumentException("Cash (₹" + cashAmt + ") + Online (₹" + onlineAmt + ") must equal Selling Price (₹" + sellingPrice + ")");
                }
                keptByUs = sellingPrice;
            }
            default -> throw new IllegalArgumentException("Invalid payment mode. Use EMI, ONLINE, CASH, or CASH_ONLINE.");
        }

        sale.setCustomerName(customerName);
        sale.setCustomerPhone(customerPhone);
        sale.setCustomerAddress(customerAddress);
        sale.setSellingPrice(sellingPrice);
        sale.setTotalAmount(sellingPrice);
        sale.setPaymentMode(mode);
        sale.setCashAmount(cashAmt);
        sale.setOnlineAmount(onlineAmt);
        sale.setAmountKeptByUs(keptByUs);
        sale.setRemainingShowroomAmount(remainingShowroom);
        sale.setEmiDetails(emiDetails);

        return saleRepo.save(sale);
    }

    private double parseDouble(Object val) {
        if (val == null || val.toString().isBlank()) return 0.0;
        return Double.parseDouble(val.toString());
    }

    public Map<String, Object> trackByQuery(String rawQuery) {
        String q = rawQuery != null ? rawQuery.trim() : "";
        if (q.isEmpty()) {
            throw new IllegalArgumentException("Please enter a Chassis Number or Customer Phone Number");
        }

        Map<String, Object> result = new HashMap<>();

        // 1. Check if it matches a Bike Chassis Number directly
        var stockOpt = stockRepo.findByChassisNumber(q);
        if (stockOpt.isPresent()) {
            BikeStock stock = stockOpt.get();
            result.put("stock", stock);
            saleRepo.findByChassisNumber(q).ifPresent(sale -> result.put("sale", sale));
            result.put("spareParts", sparePartRepo.findByChassisNumberOrderBySaleDateDesc(q));
            return result;
        }

        // 2. Otherwise search by Customer Phone Number
        List<BikeSale> salesByPhone = saleRepo.findByCustomerPhoneOrderBySaleDateDesc(q);
        List<SparePartSale> sparesByPhone = sparePartRepo.findByCustomerPhoneOrderBySaleDateDesc(q);

        if (salesByPhone.isEmpty() && sparesByPhone.isEmpty()) {
            throw new IllegalArgumentException("No bike, sale, or spare parts record found for: " + q);
        }

        result.put("sales", salesByPhone);
        result.put("spareParts", sparesByPhone);
        return result;
    }

    public Map<String, Object> getDashboardSummary() {
        List<BikeStock> allStock = stockRepo.findAllByOrderByStockInDateDesc();
        List<BikeSale> allSales = saleRepo.findAllByOrderBySaleDateDesc();

        long inStockCount = allStock.stream().filter(b -> "IN_STOCK".equals(b.getStatus())).count();
        long returnedCount = allStock.stream().filter(b -> "RETURNED_TO_SHOWROOM".equals(b.getStatus())).count();
        long soldCount = allSales.size();

        double totalReturnedAmount = allStock.stream()
                .filter(b -> "RETURNED_TO_SHOWROOM".equals(b.getStatus()))
                .mapToDouble(b -> b.getOnRoadPrice() != null ? b.getOnRoadPrice() : 0.0)
                .sum();

        double totalCash = allSales.stream().mapToDouble(BikeSale::getCashAmount).sum();
        double totalOnline = allSales.stream().mapToDouble(BikeSale::getOnlineAmount).sum();
        double totalEmiDownPayment = allSales.stream()
                .filter(s -> "EMI".equals(s.getPaymentMode()))
                .mapToDouble(BikeSale::getAmountKeptByUs)
                .sum();
        double totalKeptByUs = allSales.stream().mapToDouble(BikeSale::getAmountKeptByUs).sum();
        double totalRemainingToShowroom = allSales.stream().mapToDouble(BikeSale::getRemainingShowroomAmount).sum();

        double totalBikeProfit = allSales.stream()
                .mapToDouble(s -> {
                    double sell = (s.getSellingPrice() != null && s.getSellingPrice() > 0) ? s.getSellingPrice() : s.getTotalAmount();
                    double onRoad = s.getOnRoadPrice() != null ? s.getOnRoadPrice() : 0.0;
                    return sell - onRoad;
                })
                .sum();

        double totalAdminDeposits = depositRepo.findAll().stream()
                .mapToDouble(d -> d.getAmount() != null ? d.getAmount() : 0.0)
                .sum();

        double totalUsedFromShowroom = allStock.stream()
                .filter(b -> "SHOWROOM_MONEY".equalsIgnoreCase(b.getPurchaseSource()))
                .mapToDouble(b -> b.getOnRoadPrice() != null ? b.getOnRoadPrice() : 0.0)
                .sum();

        double totalShowroomCredits = (totalReturnedAmount + totalRemainingToShowroom + totalAdminDeposits) - totalUsedFromShowroom;

        List<SparePartSale> allSpareParts = sparePartRepo.findAll();
        double totalSparePartsSales = allSpareParts.stream().mapToDouble(SparePartSale::getTotalAmount).sum();
        double totalSparePartsCash = allSpareParts.stream().mapToDouble(SparePartSale::getCashAmount).sum();
        double totalSparePartsOnline = allSpareParts.stream().mapToDouble(SparePartSale::getOnlineAmount).sum();

        Map<String, Object> summary = new HashMap<>();
        summary.put("totalBikesReceived", allStock.size());
        summary.put("sparePartsCount", allSpareParts.size());
        summary.put("totalSparePartsSales", totalSparePartsSales);
        summary.put("totalSparePartsCash", totalSparePartsCash);
        summary.put("totalSparePartsOnline", totalSparePartsOnline);
        summary.put("inStockCount", inStockCount);
        summary.put("returnedCount", returnedCount);
        summary.put("soldCount", soldCount);
        summary.put("totalReturnedAmount", totalReturnedAmount);
        summary.put("totalShowroomCredits", totalShowroomCredits);
        summary.put("totalCash", totalCash);
        summary.put("totalOnline", totalOnline);
        summary.put("totalEmiDownPayment", totalEmiDownPayment);
        summary.put("totalKeptByUs", totalKeptByUs);
        summary.put("totalRemainingToShowroom", totalRemainingToShowroom);
        summary.put("totalAdminDeposits", totalAdminDeposits);
        summary.put("totalUsedFromShowroom", totalUsedFromShowroom);
        summary.put("totalBikeProfit", totalBikeProfit);
        return summary;
    }

    public record MoneyFlowItem(
            LocalDateTime date,
            String category,
            String direction,
            double amount,
            Double profit,
            String mode,
            String details,
            String by
    ) {}

    public List<MoneyFlowItem> getMoneyFlowHistory() {
        List<MoneyFlowItem> history = new java.util.ArrayList<>();

        // 1. Bike Sales -> Kept By Us & EMI Remaining to Showroom
        for (BikeSale s : saleRepo.findAll()) {
            double sell = (s.getSellingPrice() != null && s.getSellingPrice() > 0) ? s.getSellingPrice() : s.getTotalAmount();
            double onRoad = s.getOnRoadPrice() != null ? s.getOnRoadPrice() : 0.0;
            double profit = sell - onRoad;

            if (s.getAmountKeptByUs() > 0) {
                String payBreakdown = "EMI".equalsIgnoreCase(s.getPaymentMode())
                        ? " (EMI Down Payment: ₹" + s.getAmountKeptByUs() + ")"
                        : " (Cash: ₹" + s.getCashAmount() + ", Online: ₹" + s.getOnlineAmount() + ")";

                history.add(new MoneyFlowItem(
                        s.getSaleDate(),
                        "KEPT_BY_US",
                        "IN",
                        s.getAmountKeptByUs(),
                        profit,
                        s.getPaymentMode(),
                        "Bike Sale: " + s.getBikeBrand() + " " + s.getBikeModel()
                                + " (Chassis: " + s.getChassisNumber() + ") — " + s.getCustomerName()
                                + payBreakdown,
                        s.getSoldBy()
                ));
            }
            if (s.getRemainingShowroomAmount() > 0) {
                Double emiProfit = (s.getAmountKeptByUs() <= 0) ? profit : null;
                history.add(new MoneyFlowItem(
                        s.getSaleDate(),
                        "SHOWROOM_BALANCE",
                        "IN",
                        s.getRemainingShowroomAmount(),
                        emiProfit,
                        "EMI",
                        "EMI Remaining to Showroom: " + s.getBikeBrand() + " " + s.getBikeModel()
                                + " (Chassis: " + s.getChassisNumber() + ") — " + s.getCustomerName(),
                        s.getSoldBy()
                ));
            }
        }

        // 2. Spare Parts Sales
        for (SparePartSale sp : sparePartRepo.findAll()) {
            String bikeInfo = (sp.getChassisNumber() != null && !sp.getChassisNumber().isBlank())
                    ? sp.getChassisNumber() : "Outside Bike";
            history.add(new MoneyFlowItem(
                    sp.getSaleDate(),
                    "SPARE_PARTS",
                    "IN",
                    sp.getTotalAmount(),
                    null,
                    sp.getPaymentMode(),
                    "Spare Parts: " + sp.getPartsSummary() + " (" + bikeInfo + ") — " + sp.getCustomerName()
                            + " (Cash: ₹" + sp.getCashAmount() + ", Online: ₹" + sp.getOnlineAmount() + ")",
                    sp.getSoldBy()
            ));
        }

        // 3. Showroom Admin Deposits (+ or -)
        for (var d : depositRepo.findAll()) {
            double amt = d.getAmount() != null ? d.getAmount() : 0.0;
            String noteText = (d.getNotes() != null && !d.getNotes().isBlank()) ? ": " + d.getNotes() : "";
            history.add(new MoneyFlowItem(
                    d.getDepositDate(),
                    "SHOWROOM_BALANCE",
                    amt >= 0 ? "IN" : "OUT",
                    Math.abs(amt),
                    null,
                    d.getPaymentMode(),
                    (amt >= 0 ? "Admin Deposit to Showroom" : "Showroom Balance Deduction") + noteText,
                    d.getAddedBy()
            ));
        }

        // 4. Stock-In using Showroom Credits (OUT) & Returns to Showroom (IN)
        for (BikeStock b : stockRepo.findAll()) {
            double price = b.getOnRoadPrice() != null ? b.getOnRoadPrice() : 0.0;
            if ("SHOWROOM_MONEY".equalsIgnoreCase(b.getPurchaseSource())) {
                history.add(new MoneyFlowItem(
                        b.getStockInDate(),
                        "SHOWROOM_BALANCE",
                        "OUT",
                        price,
                        null,
                        "SHOWROOM_CREDITS",
                        "Stock Purchased using Showroom Credits: " + b.getBrand() + " " + b.getModelName()
                                + " (Chassis: " + b.getChassisNumber() + ")",
                        b.getAddedBy()
                ));
            }
            if ("RETURNED_TO_SHOWROOM".equalsIgnoreCase(b.getStatus())) {
                String reasonText = b.getReturnReason() != null ? " — " + b.getReturnReason() : "";
                history.add(new MoneyFlowItem(
                        b.getStockOutDate() != null ? b.getStockOutDate() : b.getStockInDate(),
                        "SHOWROOM_BALANCE",
                        "IN",
                        price,
                        null,
                        "RETURN",
                        "Bike Returned to Showroom: " + b.getBrand() + " " + b.getModelName()
                                + " (Chassis: " + b.getChassisNumber() + ")" + reasonText,
                        b.getAddedBy()
                ));
            }
        }

        // Sort strictly by Date Descending (Latest First)
        history.sort((a, b) -> {
            if (a.date() == null && b.date() == null) return 0;
            if (a.date() == null) return 1;
            if (b.date() == null) return -1;
            return b.date().compareTo(a.date());
        });

        return history;
    }
}