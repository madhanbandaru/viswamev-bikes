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
        String cleanImei = bike.getImeiNumber() != null ? bike.getImeiNumber().trim() : "";
        if (cleanImei.isEmpty()) {
            throw new IllegalArgumentException("IMEI Number is required!");
        }
        if (stockRepo.existsByImeiNumber(cleanImei)) {
            throw new IllegalArgumentException("IMEI Number already exists in Viswam EV Bikes: " + cleanImei);
        }
        bike.setImeiNumber(cleanImei);
        bike.setStatus("IN_STOCK");
        bike.setStockInDate(LocalDateTime.now());
        bike.setStockOutDate(null);
        bike.setReturnReason(null);
        return stockRepo.save(bike);
    }

    @Transactional
    public BikeStock returnBikeToShowroom(String imeiNumber, String reason) {
        String cleanImei = imeiNumber.trim();
        BikeStock stock = stockRepo.findByImeiNumber(cleanImei)
                .orElseThrow(() -> new IllegalArgumentException("Bike not found with IMEI: " + cleanImei));

        if (!"IN_STOCK".equalsIgnoreCase(stock.getStatus())) {
            throw new IllegalStateException("Only IN_STOCK bikes can be returned to showroom. Current status: " + stock.getStatus());
        }

        stock.setStatus("RETURNED_TO_SHOWROOM");
        stock.setStockOutDate(LocalDateTime.now());
        stock.setReturnReason(reason != null && !reason.isBlank() ? reason.trim() : "Back to Showroom");
        return stockRepo.save(stock);
    }

    @Transactional
    public BikeSale recordBikeSale(Map<String, Object> payload) {
        String cleanImei = payload.get("imeiNumber").toString().trim();
        BikeStock stock = stockRepo.findByImeiNumber(cleanImei)
                .orElseThrow(() -> new IllegalArgumentException("Bike not found with IMEI: " + cleanImei));

        if (!"IN_STOCK".equalsIgnoreCase(stock.getStatus())) {
            throw new IllegalStateException("Bike with IMEI " + cleanImei + " is not available for sale (Status: " + stock.getStatus() + ")");
        }

        String customerName = payload.get("customerName").toString().trim();
        String customerPhone = payload.get("customerPhone").toString().trim();
        String customerAddress = payload.getOrDefault("customerAddress", "").toString().trim();
        String mode = payload.get("paymentMode").toString().trim().toUpperCase();
        String soldBy = payload.getOrDefault("soldBy", "system").toString();

        // Strictly use Selling Price for all sale calculations (ignore On-Road Price)
        double sellingPrice = parseDouble(payload.get("sellingPrice"));
        if (sellingPrice <= 0) {
            throw new IllegalArgumentException("Please enter a valid Selling Price greater than ₹0");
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
        sale.setImeiNumber(cleanImei);
        sale.setBikeBrand(stock.getBrand());
        sale.setBikeModel(stock.getModelName());
        sale.setBikeColor(stock.getColor());
        sale.setCustomerName(customerName);
        sale.setCustomerPhone(customerPhone);
        sale.setCustomerAddress(customerAddress);
        sale.setOnRoadPrice(stock.getOnRoadPrice() != null ? stock.getOnRoadPrice() : 0.0);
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

    private double parseDouble(Object val) {
        if (val == null || val.toString().isBlank()) return 0.0;
        return Double.parseDouble(val.toString());
    }

    public Map<String, Object> trackByQuery(String rawQuery) {
        String q = rawQuery != null ? rawQuery.trim() : "";
        if (q.isEmpty()) {
            throw new IllegalArgumentException("Please enter an IMEI Number or Customer Phone Number");
        }

        Map<String, Object> result = new HashMap<>();

        // 1. Check if it matches a Bike IMEI directly
        var stockOpt = stockRepo.findByImeiNumber(q);
        if (stockOpt.isPresent()) {
            BikeStock stock = stockOpt.get();
            result.put("stock", stock);
            saleRepo.findByImeiNumber(q).ifPresent(sale -> result.put("sale", sale));
            result.put("spareParts", sparePartRepo.findByImeiNumberOrderBySaleDateDesc(q));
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
        return summary;
    }
}