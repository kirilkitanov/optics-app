package com.opticsappbg.opticsapp.report.service;

import com.opticsappbg.opticsapp.report.model.ReportGrouping;
import com.opticsappbg.opticsapp.report.model.ReportSource;
import com.opticsappbg.opticsapp.web.dto.report.ReportFilter;
import com.opticsappbg.opticsapp.web.dto.report.ReportResult;
import com.opticsappbg.opticsapp.web.dto.report.ReportRow;
import com.opticsappbg.opticsapp.web.dto.report.ReportSection;
import com.opticsappbg.opticsapp.web.dto.report.ReportTotals;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

@Service
public class ReportExcelExportService {

    private static final DateTimeFormatter DATE_FORMAT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm");

    public byte[] export(ReportResult result, boolean canViewPurchaseValues) throws IOException {
        try (Workbook workbook = new XSSFWorkbook();
             ByteArrayOutputStream output = new ByteArrayOutputStream()) {

            CellStyle headerStyle = workbook.createCellStyle();
            Font headerFont = workbook.createFont();
            headerFont.setBold(true);
            headerStyle.setFont(headerFont);
            headerStyle.setFillForegroundColor(IndexedColors.GREY_25_PERCENT.getIndex());
            headerStyle.setFillPattern(FillPatternType.SOLID_FOREGROUND);

            CellStyle totalStyle = workbook.createCellStyle();
            Font totalFont = workbook.createFont();
            totalFont.setBold(true);
            totalStyle.setFont(totalFont);

            ReportFilter filter = result.getFilter();
            for (ReportSection section : result.getSections()) {
                createSectionSheet(workbook, section, filter, canViewPurchaseValues, headerStyle, totalStyle);
            }

            if (result.getSections().isEmpty()) {
                workbook.createSheet("Справка");
            }

            workbook.write(output);
            return output.toByteArray();
        }
    }

    private void createSectionSheet(
            Workbook workbook,
            ReportSection section,
            ReportFilter filter,
            boolean canViewPurchaseValues,
            CellStyle headerStyle,
            CellStyle totalStyle
    ) {
        List<Column> columns = columns(section, filter, canViewPurchaseValues);
        Sheet sheet = workbook.createSheet(safeSheetName(section.getTitle(), workbook.getNumberOfSheets()));

        Row header = sheet.createRow(0);
        for (int i = 0; i < columns.size(); i++) {
            Cell cell = header.createCell(i);
            cell.setCellValue(columns.get(i).title());
            cell.setCellStyle(headerStyle);
        }

        int rowIndex = 1;
        for (ReportRow reportRow : section.getRows()) {
            Row row = sheet.createRow(rowIndex);
            for (int i = 0; i < columns.size(); i++) {
                Object value = i == 0 ? rowIndex : columns.get(i).value().apply(reportRow);
                writeValue(row.createCell(i), value);
            }
            rowIndex++;
        }

        if (!section.getRows().isEmpty() && section.getTotals() != null) {
            Row totalRow = sheet.createRow(rowIndex);
            totalRow.createCell(0).setCellValue("Общо");
            totalRow.getCell(0).setCellStyle(totalStyle);
            for (int i = 1; i < columns.size(); i++) {
                Cell cell = totalRow.createCell(i);
                writeValue(cell, columns.get(i).total().apply(section.getTotals()));
                cell.setCellStyle(totalStyle);
            }
        }

        for (int i = 0; i < columns.size(); i++) {
            sheet.autoSizeColumn(i);
            if (sheet.getColumnWidth(i) > 18000) {
                sheet.setColumnWidth(i, 18000);
            }
        }
        sheet.createFreezePane(0, 1);
        if (rowIndex > 1) {
            sheet.setAutoFilter(new CellRangeAddress(0, rowIndex - 1, 0, columns.size() - 1));
        }
    }

    private List<Column> columns(
            ReportSection section,
            ReportFilter filter,
            boolean canViewPurchaseValues
    ) {
        List<Column> c = new ArrayList<>();
        ReportSource source = section.getSource();
        boolean grouped = filter != null && filter.getPrimaryGrouping() != null
                && filter.getPrimaryGrouping() != ReportGrouping.NONE;

        if (source == ReportSource.CUSTOMER_PAYMENTS || source == ReportSource.SUPPLIER_PAYMENTS) {
            if (grouped) {
                add(c, "№");
                add(c, "Група", ReportRow::getGroupLabel);
                add(c, "Брой плащания", r -> r.getChildren() == null ? 0 : r.getChildren().size());
                add(c, "В брой", r -> groupTotal(r, ReportTotals::getCashAmount));
                add(c, "По банка", r -> groupTotal(r, ReportTotals::getBankAmount));
                add(c, source == ReportSource.CUSTOMER_PAYMENTS ? "Получено общо" : "Платено общо",
                        r -> groupTotal(r, ReportTotals::getNetAmount));
                add(c, "Потребител", ReportRow::getUsername);
            } else {
                add(c, "№");
                add(c, "Дата", r -> date(r.getDate()));
                add(c, source == ReportSource.CUSTOMER_PAYMENTS ? "Клиент" : "Доставчик",
                        source == ReportSource.CUSTOMER_PAYMENTS ? ReportRow::getCustomerName : ReportRow::getSupplierName);
                add(c, "Документ №", ReportRow::getDocumentNumber);
                add(c, "Тип", ReportRow::getDocumentType);
                add(c, "Метод", r -> r.getPaymentMethod() == null ? null : r.getPaymentMethod().getDisplayName());
                add(c, "Сума", ReportRow::getNetAmount);
                add(c, "Потребител", ReportRow::getUsername);
            }
            return c;
        }

        if (source == ReportSource.BALANCES) {
            add(c, "№");
            add(c, section.getTitle() != null && section.getTitle().contains("клиенти") ? "Клиент" : "Доставчик",
                    section.getTitle() != null && section.getTitle().contains("клиенти")
                            ? ReportRow::getCustomerName : ReportRow::getSupplierName);
            add(c, "Стойност на документите", ReportRow::getDocumentAmount, ReportTotals::getDocumentAmount);
            add(c, "Нетно платено", ReportRow::getNetAmount, ReportTotals::getNetAmount);
            add(c, "Салдо", ReportRow::getOutstandingAmount, ReportTotals::getOutstandingAmount);
            add(c, "Статус", ReportRow::getPaymentStatus);
            return c;
        }

        if (source == ReportSource.STOCKTAKES) {
            if (grouped) {
                add(c, "№");
                add(c, "Група", ReportRow::getGroupLabel);
                add(c, "Увеличение", r -> groupTotal(r, ReportTotals::getIncreaseQuantity), ReportTotals::getIncreaseQuantity);
                add(c, "Намаление", r -> groupTotal(r, ReportTotals::getDecreaseQuantity), ReportTotals::getDecreaseQuantity);
                add(c, "Нетна разлика", r -> groupTotal(r, ReportTotals::getNetDifference), ReportTotals::getNetDifference);
                if (canViewPurchaseValues) {
                    add(c, "Доставна стойност на наличността", r -> groupTotal(r, ReportTotals::getPurchaseValue), ReportTotals::getPurchaseValue);
                }
                add(c, "Стойност по цена на дребно на наличността", r -> groupTotal(r, ReportTotals::getSalesAmount), ReportTotals::getSalesAmount);
                if (canViewPurchaseValues) {
                    add(c, "Доставна стойност на разликата", r -> groupTotal(r, ReportTotals::getDifferencePurchaseValue), ReportTotals::getDifferencePurchaseValue);
                }
                add(c, "Стойност по цена на дребно на разликата", r -> groupTotal(r, ReportTotals::getDifferenceSellingValue), ReportTotals::getDifferenceSellingValue);
                add(c, "Потребител", ReportRow::getUsername);
            } else {
                add(c, "№");
                add(c, "Дата", r -> date(r.getDate()));
                add(c, "Операция №", r -> (r.getDocumentType() == null ? "" : r.getDocumentType())
                        + " № " + (r.getDocumentNumber() == null ? "" : r.getDocumentNumber()));
                add(c, "Продукт", ReportRow::getProductName);
                add(c, "Наличност преди", ReportRow::getCurrentQuantity);
                add(c, "Наличност след", ReportRow::getQuantity);
                add(c, "Разлика", ReportRow::getNetDifference);
                if (canViewPurchaseValues) add(c, "Доставна цена", ReportRow::getStocktakePurchasePrice);
                add(c, "Цена на дребно", ReportRow::getStocktakeRetailPrice);
                if (canViewPurchaseValues) add(c, "Доставна стойност на наличността", ReportRow::getPurchaseValue);
                add(c, "Стойност по цена на дребно на наличността", ReportRow::getSalesAmount);
                if (canViewPurchaseValues) add(c, "Доставна стойност на разликата", ReportRow::getDifferencePurchaseValue);
                add(c, "Стойност по цена на дребно на разликата", ReportRow::getDifferenceSellingValue);
                add(c, "Причина", ReportRow::getReason);
                add(c, "Потребител", ReportRow::getUsername);
            }
            return c;
        }

        if (grouped) {
            ReportGrouping grouping = filter.getPrimaryGrouping();
            add(c, "№");
            if (grouping == ReportGrouping.DOCUMENT) {
                add(c, "Дата", r -> date(r.getDate()));
            }
            if (grouping == ReportGrouping.DOCUMENT || grouping == ReportGrouping.CUSTOMER) {
                add(c, source == ReportSource.SALES ? "Клиент" : "Доставчик",
                        source == ReportSource.SALES ? ReportRow::getCustomerName : ReportRow::getSupplierName);
            }
            if (grouping == ReportGrouping.DOCUMENT) {
                add(c, "Документ №", ReportRow::getDocumentNumber);
                add(c, "Тип", ReportRow::getDocumentType);
            } else if (grouping != ReportGrouping.CUSTOMER) {
                add(c, "Група", ReportRow::getGroupLabel);
            }
            if (grouping == ReportGrouping.PRODUCT && filter.getProductIds() != null
                    && !filter.getProductIds().isEmpty()) {
                add(c, "Бележка", r -> r.getProductId() == null ? "—" : r.getNote());
            }
            add(c, "Бройки", r -> groupTotal(r, ReportTotals::getQuantity), ReportTotals::getQuantity);
            if (canViewPurchaseValues && source == ReportSource.SALES) {
                add(c, "Печалба", r -> groupTotal(r, ReportTotals::getProfit), ReportTotals::getProfit);
            }
            if (grouping == ReportGrouping.DOCUMENT) {
                add(c, "Плащания", ReportRow::getPaymentsSummary);
                add(c, "Метод", ReportRow::getPaymentMethodsSummary);
            }
            if (grouping == ReportGrouping.DOCUMENT || grouping == ReportGrouping.CUSTOMER) {
                add(c, "Стойност на документите", ReportRow::getDocumentAmount, ReportTotals::getDocumentAmount);
                add(c, "Нетно платено", ReportRow::getNetAmount, ReportTotals::getNetAmount);
                add(c, "Остатък", ReportRow::getOutstandingAmount, ReportTotals::getOutstandingAmount);
                add(c, "Статус", ReportRow::getPaymentStatus, ReportTotals::getPaymentStatus);
            }
            add(c, "Потребител", ReportRow::getUsername);
            return c;
        }

        add(c, "№");
        add(c, "Дата", r -> date(r.getDate()));
        add(c, source == ReportSource.SALES ? "Клиент" : "Доставчик",
                source == ReportSource.SALES ? ReportRow::getCustomerName : ReportRow::getSupplierName);
        add(c, "Документ №", ReportRow::getDocumentNumber);
        add(c, "Тип", ReportRow::getDocumentType);
        add(c, "Продукт", ReportRow::getProductName);
        add(c, "Бележка", ReportRow::getNote);
        add(c, "S / C / A / P", r -> opticalValues(r));
        if (source == ReportSource.SALES) add(c, "Текуща цена на дребно", ReportRow::getCurrentRetailPrice);
        if (canViewPurchaseValues) add(c, "Текуща доставна цена", ReportRow::getCurrentPurchasePrice);
        add(c, "Текуща наличност", ReportRow::getCurrentQuantity);
        add(c, source == ReportSource.SALES ? "Брой в продажбата" : "Брой в доставката", ReportRow::getQuantity);
        if (source == ReportSource.SALES) add(c, "Отстъпка", ReportRow::getDiscountPercentage);
        if (source == ReportSource.SALES || canViewPurchaseValues) {
            add(c, source == ReportSource.SALES ? "Цена на дребно" : "Доставна цена",
                    source == ReportSource.SALES ? ReportRow::getSalePriceAtSale : ReportRow::getPurchasePriceAtSale);
            add(c, "Стойност на реда", source == ReportSource.SALES ? ReportRow::getSalesAmount : ReportRow::getDeliveryAmount);
        }
        if (canViewPurchaseValues && source == ReportSource.SALES) {
            add(c, "Доставна цена при продажба", ReportRow::getPurchasePriceAtSale);
            add(c, "Печалба", ReportRow::getProfit);
        }
        add(c, "Потребител", ReportRow::getUsername);
        return c;
    }

    private Object groupTotal(ReportRow row, Function<ReportTotals, Object> getter) {
        return row.getTotals() == null ? null : getter.apply(row.getTotals());
    }

    private String opticalValues(ReportRow row) {
        if (!"Стъкла".equals(row.getCategoryName())
                && !"Контактни лещи".equals(row.getCategoryName())) {
            return "—";
        }
        return "S" + value(row.getSph()) + " C" + value(row.getCyl())
                + " A" + value(row.getAddPower()) + " P" + value(row.getPrism());
    }

    private String value(Object value) {
        return value == null ? "—" : value.toString();
    }

    private String date(java.time.LocalDateTime date) {
        return date == null ? null : DATE_FORMAT.format(date);
    }

    private void add(List<Column> columns, String title) {
        columns.add(new Column(title, r -> null, t -> null));
    }

    private void add(List<Column> columns, String title, Function<ReportRow, Object> value) {
        columns.add(new Column(title, value, t -> null));
    }

    private void add(
            List<Column> columns,
            String title,
            Function<ReportRow, Object> value,
            Function<ReportTotals, Object> total
    ) {
        columns.add(new Column(title, value, total));
    }

    private void writeValue(Cell cell, Object value) {
        if (value == null) return;
        if (value instanceof Number number) {
            cell.setCellValue(number.doubleValue());
        } else {
            cell.setCellValue(value.toString());
        }
    }

    private String safeSheetName(String title, int index) {
        String name = title == null || title.isBlank() ? "Справка " + (index + 1) : title;
        name = name.replaceAll("[\\\\/?*\\[\\]:]", " ").trim();
        if (name.length() > 31) name = name.substring(0, 31);
        return name.isBlank() ? "Справка " + (index + 1) : name;
    }

    private record Column(String title, Function<ReportRow, Object> value,
                          Function<ReportTotals, Object> total) {}
}
