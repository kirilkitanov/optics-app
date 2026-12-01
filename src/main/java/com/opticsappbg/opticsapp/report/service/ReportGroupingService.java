package com.opticsappbg.opticsapp.report.service;

import com.opticsappbg.opticsapp.report.model.ReportGrouping;
import com.opticsappbg.opticsapp.web.dto.report.ReportRow;
import com.opticsappbg.opticsapp.web.dto.report.ReportTotals;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.TemporalAdjusters;
import java.time.temporal.WeekFields;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class ReportGroupingService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private static final DateTimeFormatter DAY_FORMAT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter WEEK_FORMAT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter MONTH_FORMAT =
            DateTimeFormatter.ofPattern("MM.yyyy");

    public List<ReportRow> group(List<ReportRow> rows, ReportGrouping grouping) {
        if (rows == null || rows.isEmpty()
                || grouping == null || grouping == ReportGrouping.NONE) {
            return rows == null ? new ArrayList<>() : rows;
        }

        Map<String, List<ReportRow>> grouped = new LinkedHashMap<>();
        for (ReportRow row : rows) {
            grouped.computeIfAbsent(getGroupKey(row, grouping), ignored -> new ArrayList<>())
                    .add(row);
        }

        List<ReportRow> result = new ArrayList<>();
        for (List<ReportRow> groupRows : grouped.values()) {
            ReportRow first = groupRows.get(0);
            ReportRow groupRow = new ReportRow();

            groupRow.setGroupLabel(getGroupLabel(first, grouping));
            groupRow.setTotals(calculateTotals(groupRows));
            groupRow.setChildren(new ArrayList<>(groupRows));
            Long groupProductId = first.getProductId();
            if (groupProductId != null && groupRows.stream()
                    .allMatch(row -> groupProductId.equals(row.getProductId()))) {
                groupRow.setProductId(groupProductId);
                groupRow.setNote(first.getNote());
            }
            setCommonUser(groupRow, groupRows);

            if (grouping == ReportGrouping.DOCUMENT) {
                groupRow.setDate(first.getDate());
                groupRow.setDocumentId(first.getDocumentId());
                groupRow.setDocumentNumber(first.getDocumentNumber());
                groupRow.setDocumentType(first.getDocumentType());
                groupRow.setCustomerId(first.getCustomerId());
                groupRow.setCustomerName(first.getCustomerName());
                groupRow.setSupplierName(first.getSupplierName());
            } else if (grouping == ReportGrouping.CUSTOMER) {
                groupRow.setCustomerId(first.getCustomerId());
                groupRow.setCustomerName(first.getCustomerName());
            } else if (grouping == ReportGrouping.SUPPLIER) {
                groupRow.setSupplierName(first.getSupplierName());
            }

            result.add(groupRow);
        }

        return result;
    }

    private void setCommonUser(ReportRow groupRow, List<ReportRow> groupRows) {
        if (groupRows == null || groupRows.isEmpty()) {
            return;
        }

        Long commonUserId = groupRows.get(0).getUserId();
        if (commonUserId == null) {
            return;
        }

        String commonUsername = null;
        for (ReportRow row : groupRows) {
            if (row.getUserId() == null || !commonUserId.equals(row.getUserId())) {
                return;
            }
            if (!hasValue(commonUsername) && hasValue(row.getUsername())) {
                commonUsername = row.getUsername();
            }
        }

        groupRow.setUserId(commonUserId);
        groupRow.setUsername(commonUsername);
    }

    private String getGroupKey(ReportRow row, ReportGrouping grouping) {
        return switch (grouping) {
            case DOCUMENT -> value(row.getDocumentId());
            case DAY -> row.getDate() == null ? "UNKNOWN"
                    : row.getDate().toLocalDate().toString();
            case WEEK -> row.getDate() == null ? "UNKNOWN" : weekKey(row);
            case MONTH -> row.getDate() == null ? "UNKNOWN"
                    : YearMonth.from(row.getDate()).toString();
            case YEAR -> row.getDate() == null ? "UNKNOWN"
                    : String.valueOf(row.getDate().getYear());
            case PRODUCT -> productGroupKey(row);
            case CATEGORY -> hasValue(row.getCategoryName()) ? value(row.getCategoryName()) : "NO_CATEGORY";
            case CUSTOMER -> row.getCustomerId() == null ? "NO_CUSTOMER" : value(row.getCustomerId());
            case SUPPLIER -> hasValue(row.getSupplierName()) ? value(row.getSupplierName()) : "NO_SUPPLIER";
            case USER -> row.getUserId() != null ? value(row.getUserId()) : "NO_USER";
            case NONE -> "";
        };
    }

    private String getGroupLabel(ReportRow row, ReportGrouping grouping) {
        return switch (grouping) {
            case DOCUMENT -> value(row.getDocumentType()).isBlank()
                    ? value(row.getDocumentNumber())
                    : value(row.getDocumentType()) + " № " + value(row.getDocumentNumber());
            case DAY -> row.getDate() == null ? "Без дата"
                    : row.getDate().format(DAY_FORMAT);
            case WEEK -> row.getDate() == null ? "Без дата" : weekLabel(row);
            case MONTH -> row.getDate() == null ? "Без дата"
                    : row.getDate().format(MONTH_FORMAT);
            case YEAR -> row.getDate() == null ? "Без дата"
                    : String.valueOf(row.getDate().getYear());
            case PRODUCT -> productGroupLabel(row);
            case CATEGORY -> hasValue(row.getCategoryName()) ? value(row.getCategoryName()) : "Без категория";
            case CUSTOMER -> hasValue(row.getCustomerName()) ? value(row.getCustomerName()) : "Без клиент";
            case SUPPLIER -> hasValue(row.getSupplierName()) ? value(row.getSupplierName()) : "Без доставчик";
            case USER -> hasValue(row.getUsername()) ? value(row.getUsername()) : "Без потребител";
            case NONE -> "";
        };
    }


    private String productGroupKey(ReportRow row) {
        return String.join("|",
                normalizeKey(row.getCategoryName()),
                isOpticalProduct(row) ? normalizeSphere(row.getSph()) : "",
                isOpticalProduct(row) ? normalizeOptionalPower(row.getCyl()) : "",
                isOpticalProduct(row) ? normalizeOptionalPower(row.getAddPower()) : "",
                isOpticalProduct(row) ? normalizeOptionalPower(row.getPrism()) : "");
    }

    private String productGroupLabel(ReportRow row) {
        String category = hasValue(row.getCategoryName())
                ? value(row.getCategoryName()) : "Без категория";
        String label = category;

        if (isOpticalProduct(row)) {
            label += " | S" + displaySphere(row.getSph());
            if (hasNonZeroValue(row.getCyl())) {
                label += " C" + displayDecimal(row.getCyl());
            }
            if (hasNonZeroValue(row.getAddPower())) {
                label += " A" + displayDecimal(row.getAddPower());
            }
            if (hasNonZeroValue(row.getPrism())) {
                label += " P" + displayDecimal(row.getPrism());
            }
        }
        return label;
    }

    private boolean isOpticalProduct(ReportRow row) {
        return "Стъкла".equals(row.getCategoryName())
                || "Контактна леща".equals(row.getCategoryName());
    }

    private String normalizeKey(String value) {
        return value == null ? "" : value.trim().toLowerCase(java.util.Locale.ROOT);
    }

    private String normalizeSphere(BigDecimal value) {
        return (value == null ? ZERO : value).stripTrailingZeros().toPlainString();
    }

    private String normalizeOptionalPower(BigDecimal value) {
        return value == null || value.compareTo(ZERO) == 0
                ? "0" : value.stripTrailingZeros().toPlainString();
    }

    private boolean hasNonZeroValue(BigDecimal value) {
        return value != null && value.compareTo(ZERO) != 0;
    }

    private String displaySphere(BigDecimal value) {
        return (value == null ? ZERO : value).setScale(2, java.math.RoundingMode.HALF_UP).toPlainString();
    }

    private String displayDecimal(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    private String weekKey(ReportRow row) {
        WeekFields iso = WeekFields.ISO;
        return row.getDate().get(iso.weekBasedYear()) + "-W"
                + String.format("%02d", row.getDate().get(iso.weekOfWeekBasedYear()));
    }

    private String weekLabel(ReportRow row) {
        java.time.LocalDate start = row.getDate().toLocalDate()
                .with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY));
        java.time.LocalDate end = start.plusDays(6);
        return "Седмица " + weekKey(row).substring(6)
                + " (" + start.format(WEEK_FORMAT)
                + " – " + end.format(WEEK_FORMAT) + ")";
    }

    private ReportTotals calculateTotals(List<ReportRow> rows) {
        ReportTotals totals = new ReportTotals();
        for (ReportRow row : rows) {
            totals.setQuantity(add(totals.getQuantity(), row.getQuantity()));
            totals.setPurchaseCount(add(totals.getPurchaseCount(), row.getPurchaseCount()));
            totals.setSalesAmount(add(totals.getSalesAmount(), row.getSalesAmount()));
            totals.setDeliveryAmount(add(totals.getDeliveryAmount(), row.getDeliveryAmount()));
            totals.setPurchaseValue(add(totals.getPurchaseValue(), row.getPurchaseValue()));
            totals.setProfit(add(totals.getProfit(), row.getProfit()));
            totals.setReceivedAmount(add(totals.getReceivedAmount(), row.getReceivedAmount()));
            totals.setPaidAmount(add(totals.getPaidAmount(), row.getPaidAmount()));
            totals.setRefundedAmount(add(totals.getRefundedAmount(), row.getRefundedAmount()));
            totals.setNetAmount(add(totals.getNetAmount(), row.getNetAmount()));
            totals.setCashAmount(add(totals.getCashAmount(), row.getCashAmount()));
            totals.setBankAmount(add(totals.getBankAmount(), row.getBankAmount()));
            totals.setIncreaseQuantity(add(totals.getIncreaseQuantity(), row.getIncreaseQuantity()));
            totals.setDecreaseQuantity(add(totals.getDecreaseQuantity(), row.getDecreaseQuantity()));
            totals.setNetDifference(add(totals.getNetDifference(), row.getNetDifference()));
            totals.setDifferencePurchaseValue(add(
                    totals.getDifferencePurchaseValue(), row.getDifferencePurchaseValue()));
            totals.setDifferenceSellingValue(add(
                    totals.getDifferenceSellingValue(), row.getDifferenceSellingValue()));
        }
        return totals;
    }

    private Long add(Long first, Long second) {
        if (first == null && second == null) return null;
        return (first == null ? 0L : first) + (second == null ? 0L : second);
    }

    private BigDecimal add(BigDecimal first, BigDecimal second) {
        if (first == null && second == null) return null;
        return (first == null ? ZERO : first).add(second == null ? ZERO : second);
    }

    private boolean hasValue(String value) {
        return value != null && !value.isBlank();
    }

    private String value(Object value) {
        return value == null ? "" : value.toString();
    }
}
