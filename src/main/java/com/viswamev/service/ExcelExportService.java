package com.viswamev.service;

import com.viswamev.model.BikeSale;
import com.viswamev.model.BikeStock;
import com.viswamev.repository.BikeSaleRepository;
import com.viswamev.repository.BikeStockRepository;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;

@Service
@RequiredArgsConstructor
public class ExcelExportService {

    private final BikeStockRepository stockRepo;
    private final BikeSaleRepository saleRepo;

    private static final DateTimeFormatter DT_FMT = DateTimeFormatter.ofPattern("dd-MMM-yyyy hh:mm a");

    public byte[] generateDateRangeExcel(LocalDate fromDate, LocalDate toDate) throws Exception {
        LocalDate start = fromDate != null ? fromDate : LocalDate.of(2020, 1, 1);
        LocalDate end = toDate != null ? toDate : LocalDate.now();
        LocalDateTime startDt = start.atStartOfDay();
        LocalDateTime endDt = end.atTime(LocalTime.MAX);

        List<BikeStock> filteredStocks = stockRepo.findAllByOrderByStockInDateDesc().stream()
                .filter(s -> isWithin(s.getStockInDate(), startDt, endDt) || isWithin(s.getStockOutDate(), startDt, endDt))
                .toList();

        List<BikeSale> filteredSales = saleRepo.findAllByOrderBySaleDateDesc().stream()
                .filter(s -> isWithin(s.getSaleDate(), startDt, endDt))
                .toList();

        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {

            CellStyle titleStyle = wb.createCellStyle();
            Font titleFont = wb.createFont();
            titleFont.setBold(true);
            titleFont.setFontHeightInPoints((short) 14);
            titleStyle.setFont(titleFont);

            CellStyle headerStyle = wb.createCellStyle();
            Font headerFont = wb.createFont();
            headerFont.setBold(true);
            headerFont.setColor(IndexedColors.WHITE.getIndex());
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.DARK_GREEN.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle boldStyle = wb.createCellStyle();
            Font boldFont = wb.createFont();
            boldFont.setBold(true);
            boldStyle.setFont(boldFont);

            CellStyle currencyStyle = wb.createCellStyle();
            DataFormat df = wb.createDataFormat();
            currencyStyle.setDataFormat(df.getFormat("₹#,##0.00"));

            CellStyle boldCurrencyStyle = wb.createCellStyle();
            boldCurrencyStyle.cloneStyleFrom(currencyStyle);
            boldCurrencyStyle.setFont(boldFont);

            // SHEET 1: SUMMARY & FINANCIALS
            Sheet sumSheet = wb.createSheet("1. Summary & Financials");
            Row r0 = sumSheet.createRow(0);
            Cell c0 = r0.createCell(0);
            c0.setCellValue("VISWAM EV BIKES — SHOWROOM REPORT (" + start + " to " + end + ")");
            c0.setCellStyle(titleStyle);

            long stockInCount = filteredStocks.stream().filter(s -> isWithin(s.getStockInDate(), startDt, endDt)).count();
            long returnedCount = filteredStocks.stream()
                    .filter(s -> "RETURNED_TO_SHOWROOM".equals(s.getStatus()) && isWithin(s.getStockOutDate(), startDt, endDt))
                    .count();
            long soldCount = filteredSales.size();

            double totalSalesValue = filteredSales.stream()
                    .mapToDouble(s -> (s.getSellingPrice() != null && s.getSellingPrice() > 0) ? s.getSellingPrice() : s.getTotalAmount())
                    .sum();
            double totalCash = filteredSales.stream().mapToDouble(BikeSale::getCashAmount).sum();
            double totalOnline = filteredSales.stream().mapToDouble(BikeSale::getOnlineAmount).sum();
            double totalEmiDown = filteredSales.stream()
                    .filter(s -> "EMI".equals(s.getPaymentMode()))
                    .mapToDouble(BikeSale::getAmountKeptByUs)
                    .sum();
            double totalKeptByUs = filteredSales.stream().mapToDouble(BikeSale::getAmountKeptByUs).sum();
            double totalRemainingShowroom = filteredSales.stream().mapToDouble(BikeSale::getRemainingShowroomAmount).sum();

            Object[][] summaryRows = {
                    {"Report Period", start + " to " + end, false},
                    {"Bikes Received (Stock-In)", stockInCount, false},
                    {"Bikes Sold", soldCount, false},
                    {"Bikes Returned to Showroom", returnedCount, false},
                    {"Total Selling Price Value", totalSalesValue, true},
                    {"Cash Collected", totalCash, true},
                    {"Online Collected", totalOnline, true},
                    {"EMI Down Payments Collected", totalEmiDown, true},
                    {"TOTAL AMOUNT KEPT BY US", totalKeptByUs, true},
                    {"REMAINING TO PAY SHOWROOM", totalRemainingShowroom, true}
            };

            int rowIdx = 2;
            Row sumHeader = sumSheet.createRow(rowIdx++);
            createStyledCell(sumHeader, 0, "Metric / Particular", headerStyle);
            createStyledCell(sumHeader, 1, "Value / Amount", headerStyle);

            for (Object[] item : summaryRows) {
                Row row = sumSheet.createRow(rowIdx++);
                Cell labelCell = row.createCell(0);
                labelCell.setCellValue(item[0].toString());
                if (item[0].toString().startsWith("TOTAL") || item[0].toString().startsWith("REMAINING")) {
                    labelCell.setCellStyle(boldStyle);
                }

                Cell valCell = row.createCell(1);
                boolean isMoney = (Boolean) item[2];
                if (isMoney) {
                    valCell.setCellValue((Double) item[1]);
                    valCell.setCellStyle(item[0].toString().startsWith("TOTAL") || item[0].toString().startsWith("REMAINING")
                            ? boldCurrencyStyle : currencyStyle);
                } else if (item[1] instanceof Number num) {
                    valCell.setCellValue(num.longValue());
                } else {
                    valCell.setCellValue(item[1].toString());
                }
            }
            sumSheet.autoSizeColumn(0);
            sumSheet.autoSizeColumn(1);

            // SHEET 2: STOCK & RETURNS
            Sheet stockSheet = wb.createSheet("2. Stock & Returns");
            String[] stockCols = {
                    "Chassis Number", "Brand", "Model", "Color", "On-Road Price",
                    "Current Status", "Added By", "Stock-In Date", "Return Date", "Return Reason"
            };
            Row sh = stockSheet.createRow(0);
            for (int i = 0; i < stockCols.length; i++) {
                createStyledCell(sh, i, stockCols[i], headerStyle);
            }

            int sIdx = 1;
            for (BikeStock st : filteredStocks) {
                Row r = stockSheet.createRow(sIdx++);
                r.createCell(0).setCellValue(nvl(st.getChassisNumber()));
                r.createCell(1).setCellValue(nvl(st.getBrand()));
                r.createCell(2).setCellValue(nvl(st.getModelName()));
                r.createCell(3).setCellValue(nvl(st.getColor()));

                Cell priceCell = r.createCell(4);
                priceCell.setCellValue(st.getOnRoadPrice() != null ? st.getOnRoadPrice() : 0.0);
                priceCell.setCellStyle(currencyStyle);

                r.createCell(5).setCellValue(nvl(st.getStatus()));
                r.createCell(6).setCellValue(nvl(st.getAddedBy()));
                r.createCell(7).setCellValue(st.getStockInDate() != null ? st.getStockInDate().format(DT_FMT) : "-");
                r.createCell(8).setCellValue(st.getStockOutDate() != null ? st.getStockOutDate().format(DT_FMT) : "-");
                r.createCell(9).setCellValue(nvl(st.getReturnReason()));
            }
            for (int i = 0; i < stockCols.length; i++) stockSheet.autoSizeColumn(i);

            // SHEET 3: SALES LEDGER
            Sheet saleSheet = wb.createSheet("3. Sales Ledger");
            String[] saleCols = {
                    "Sale Date", "Chassis Number", "Brand & Model", "Customer Name", "Phone", "Address",
                    "Payment Mode", "On-Road Price", "Selling Price", "Cash Paid", "Online Paid", "EMI Down Payment",
                    "Kept By Us", "Remaining To Showroom", "EMI / Finance Notes", "Sold By"
            };
            Row slh = saleSheet.createRow(0);
            for (int i = 0; i < saleCols.length; i++) {
                createStyledCell(slh, i, saleCols[i], headerStyle);
            }

            int slIdx = 1;
            for (BikeSale sl : filteredSales) {
                Row r = saleSheet.createRow(slIdx++);
                double emiDp = "EMI".equals(sl.getPaymentMode()) ? sl.getAmountKeptByUs() : 0.0;
                double onRoad = sl.getOnRoadPrice() != null ? sl.getOnRoadPrice() : 0.0;
                double actualSelling = (sl.getSellingPrice() != null && sl.getSellingPrice() > 0) ? sl.getSellingPrice() : sl.getTotalAmount();

                r.createCell(0).setCellValue(sl.getSaleDate() != null ? sl.getSaleDate().format(DT_FMT) : "-");
                r.createCell(1).setCellValue(nvl(sl.getChassisNumber()));
                r.createCell(2).setCellValue(nvl(sl.getBikeBrand()) + " " + nvl(sl.getBikeModel()));
                r.createCell(3).setCellValue(nvl(sl.getCustomerName()));
                r.createCell(4).setCellValue(nvl(sl.getCustomerPhone()));
                r.createCell(5).setCellValue(nvl(sl.getCustomerAddress()));
                r.createCell(6).setCellValue(nvl(sl.getPaymentMode()));

                setMoneyCell(r, 7, onRoad, currencyStyle);
                setMoneyCell(r, 8, actualSelling, boldCurrencyStyle);
                setMoneyCell(r, 9, sl.getCashAmount(), currencyStyle);
                setMoneyCell(r, 10, sl.getOnlineAmount(), currencyStyle);
                setMoneyCell(r, 11, emiDp, currencyStyle);
                setMoneyCell(r, 12, sl.getAmountKeptByUs(), boldCurrencyStyle);
                setMoneyCell(r, 13, sl.getRemainingShowroomAmount(), currencyStyle);

                r.createCell(14).setCellValue(nvl(sl.getEmiDetails()));
                r.createCell(15).setCellValue(nvl(sl.getSoldBy()));
            }

            if (!filteredSales.isEmpty()) {
                Row totRow = saleSheet.createRow(slIdx + 1);
                createStyledCell(totRow, 7, "TOTALS:", boldStyle);
                setMoneyCell(totRow, 8, totalSalesValue, boldCurrencyStyle);
                setMoneyCell(totRow, 9, totalCash, boldCurrencyStyle);
                setMoneyCell(totRow, 10, totalOnline, boldCurrencyStyle);
                setMoneyCell(totRow, 11, totalEmiDown, boldCurrencyStyle);
                setMoneyCell(totRow, 12, totalKeptByUs, boldCurrencyStyle);
                setMoneyCell(totRow, 13, totalRemainingShowroom, boldCurrencyStyle);
            }

            for (int i = 0; i < saleCols.length; i++) saleSheet.autoSizeColumn(i);

            wb.write(out);
            return out.toByteArray();
        }
    }

    private boolean isWithin(LocalDateTime dt, LocalDateTime start, LocalDateTime end) {
        return dt != null && !dt.isBefore(start) && !dt.isAfter(end);
    }

    private void createStyledCell(Row row, int col, String text, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(text);
        cell.setCellStyle(style);
    }

    private void setMoneyCell(Row row, int col, double val, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(val);
        cell.setCellStyle(style);
    }

    private String nvl(String s) {
        return s != null ? s : "-";
    }
}