package com.opticsappbg.opticsapp.report.service;

import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.model.StockAdjustment;
import com.opticsappbg.opticsapp.product.repository.StockAdjustmentRepository;
import com.opticsappbg.opticsapp.report.model.ReportMetric;
import com.opticsappbg.opticsapp.report.model.ReportSource;
import com.opticsappbg.opticsapp.stocktake.model.Stocktake;
import com.opticsappbg.opticsapp.stocktake.model.StocktakeItem;
import com.opticsappbg.opticsapp.stocktake.repository.StocktakeRepository;
import com.opticsappbg.opticsapp.web.dto.report.ReportFilter;
import com.opticsappbg.opticsapp.web.dto.report.ReportRow;
import com.opticsappbg.opticsapp.web.dto.report.ReportSection;
import com.opticsappbg.opticsapp.web.dto.report.ReportTotals;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class StocktakeReportService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final StocktakeRepository stocktakeRepository;
    private final StockAdjustmentRepository stockAdjustmentRepository;
    private final ReportGroupingService groupingService;
    private final ReportSortingService sortingService;

    public ReportSection generate(ReportFilter filter, boolean canViewPurchaseValues) {
        ReportSection section = new ReportSection();
        section.setSource(ReportSource.STOCKTAKES);
        section.setTitle("Ревизии и складови корекции");
        section.setColumns(canViewPurchaseValues
                ? List.of(ReportMetric.INCREASE_QUANTITY, ReportMetric.DECREASE_QUANTITY,
                    ReportMetric.NET_DIFFERENCE, ReportMetric.DIFFERENCE_PURCHASE_VALUE,
                    ReportMetric.DIFFERENCE_SELLING_VALUE)
                : List.of(ReportMetric.INCREASE_QUANTITY, ReportMetric.DECREASE_QUANTITY,
                    ReportMetric.NET_DIFFERENCE, ReportMetric.DIFFERENCE_SELLING_VALUE));

        List<ReportRow> rows = new ArrayList<>();
        ReportTotals totals = new ReportTotals();

        for (Stocktake stocktake : stocktakeRepository.findAllByOrderByCreatedOnDesc()) {
            if (!matchesDate(stocktake.getCreatedOn(), filter)
                    || !matchesUser(stocktake.getCreatedBy() == null ? null : stocktake.getCreatedBy().getId(), filter)) {
                continue;
            }

            for (StocktakeItem item : stocktake.getItems()) {
                if (item.getCountedQuantity() == null || !matchesProduct(item.getProduct(), filter)) {
                    continue;
                }

                long difference = (long) item.getCountedQuantity() - item.getInitialQuantity();
                ReportRow row = new ReportRow();
                row.setDate(stocktake.getCreatedOn());
                row.setDocumentId(stocktake.getId());
                row.setDocumentNumber(String.valueOf(stocktake.getId()));
                row.setDocumentType("Ревизия");
                setProduct(row, item.getProduct());
                row.setCurrentQuantity(item.getInitialQuantity() == null ? 0L : item.getInitialQuantity().longValue());
                row.setQuantity(item.getCountedQuantity().longValue());
                row.setNetDifference((long) difference);
                row.setIncreaseQuantity((long) Math.max(difference, 0L));
                row.setDecreaseQuantity((long) Math.max(-difference, 0L));
                row.setStocktakePurchasePrice(canViewPurchaseValues ? item.getPurchasePriceAtStocktake() : null);
                row.setStocktakeRetailPrice(item.getRetailPriceAtStocktake());
                row.setPurchaseValue(canViewPurchaseValues
                        ? multiply(item.getPurchasePriceAtStocktake(), item.getCountedQuantity()) : null);
                row.setSalesAmount(multiply(item.getRetailPriceAtStocktake(), item.getCountedQuantity()));
                row.setDifferencePurchaseValue(canViewPurchaseValues
                        ? multiply(item.getPurchasePriceAtStocktake(), difference) : null);
                row.setDifferenceSellingValue(multiply(item.getRetailPriceAtStocktake(), difference));
                row.setUsername(resolveUserDisplayName(stocktake.getCreatedBy()));
                row.setUserId(stocktake.getCreatedBy() == null ? null : stocktake.getCreatedBy().getId());
                addTotals(totals, row, canViewPurchaseValues);
                rows.add(row);
            }
        }

        for (StockAdjustment adjustment : stockAdjustmentRepository.findAllByOrderByCreatedOnDesc()) {
            if (!matchesDate(adjustment.getCreatedOn(), filter)
                    || !matchesUser(adjustment.getPerformedBy() == null ? null : adjustment.getPerformedBy().getId(), filter)
                    || !matchesProduct(adjustment.getProduct(), filter)) {
                continue;
            }

            long difference = adjustment.getDifference() == null ? 0L : adjustment.getDifference().longValue();
            ReportRow row = new ReportRow();
            row.setDate(adjustment.getCreatedOn());
            row.setDocumentId(-adjustment.getId());
            row.setDocumentNumber(String.valueOf(adjustment.getId()));
            row.setDocumentType("Складова корекция");
            row.setReason(adjustment.getReason());
            setProduct(row, adjustment.getProduct());
            row.setCurrentQuantity(adjustment.getPreviousQuantity() == null ? 0L : adjustment.getPreviousQuantity().longValue());
            row.setQuantity(adjustment.getNewQuantity() == null ? 0L : adjustment.getNewQuantity().longValue());
            row.setNetDifference((long) difference);
            row.setIncreaseQuantity((long) Math.max(difference, 0));
            row.setDecreaseQuantity((long) Math.max(-difference, 0));
            row.setStocktakePurchasePrice(canViewPurchaseValues ? adjustment.getPurchasePriceAtAdjustment() : null);
            row.setStocktakeRetailPrice(adjustment.getRetailPriceAtAdjustment());
            row.setPurchaseValue(canViewPurchaseValues
                    ? multiply(adjustment.getPurchasePriceAtAdjustment(), row.getQuantity()) : null);
            row.setSalesAmount(multiply(adjustment.getRetailPriceAtAdjustment(), row.getQuantity()));
            row.setDifferencePurchaseValue(canViewPurchaseValues
                    ? multiply(adjustment.getPurchasePriceAtAdjustment(), difference) : null);
            row.setDifferenceSellingValue(multiply(adjustment.getRetailPriceAtAdjustment(), difference));
            row.setUsername(resolveUserDisplayName(adjustment.getPerformedBy()));
            row.setUserId(adjustment.getPerformedBy() == null ? null : adjustment.getPerformedBy().getId());
            addTotals(totals, row, canViewPurchaseValues);
            rows.add(row);
        }

        boolean missingPurchasePrice = canViewPurchaseValues
                && rows.stream().anyMatch(row -> row.getStocktakePurchasePrice() == null);
        boolean missingRetailPrice =
                rows.stream().anyMatch(row -> row.getStocktakeRetailPrice() == null);

        if (missingPurchasePrice) {
            totals.setPurchaseValue(null);
            totals.setDifferencePurchaseValue(null);
        }
        if (missingRetailPrice) {
            totals.setSalesAmount(null);
            totals.setDifferenceSellingValue(null);
        }

        sortingService.sort(rows, filter.getSortBy(), filter.getSortDirection());
        List<ReportRow> groupedRows = groupingService.group(rows, filter.getPrimaryGrouping());
        for (ReportRow group : groupedRows) {
            if (group.getTotals() == null || group.getChildren() == null) continue;
            if (canViewPurchaseValues && group.getChildren().stream()
                    .anyMatch(row -> row.getStocktakePurchasePrice() == null)) {
                group.getTotals().setPurchaseValue(null);
                group.getTotals().setDifferencePurchaseValue(null);
            }
            if (group.getChildren().stream()
                    .anyMatch(row -> row.getStocktakeRetailPrice() == null)) {
                group.getTotals().setSalesAmount(null);
                group.getTotals().setDifferenceSellingValue(null);
            }
        }

        section.setRows(groupedRows);
        section.setTotals(totals);
        return section;
    }

    private void addTotals(ReportTotals totals, ReportRow row, boolean canViewPurchaseValues) {
        totals.setIncreaseQuantity(add(totals.getIncreaseQuantity(), row.getIncreaseQuantity()));
        totals.setDecreaseQuantity(add(totals.getDecreaseQuantity(), row.getDecreaseQuantity()));
        totals.setNetDifference(add(totals.getNetDifference(), row.getNetDifference()));
        if (canViewPurchaseValues) {
            totals.setPurchaseValue(add(totals.getPurchaseValue(), row.getPurchaseValue()));
            totals.setDifferencePurchaseValue(add(totals.getDifferencePurchaseValue(), row.getDifferencePurchaseValue()));
        }
        totals.setSalesAmount(add(totals.getSalesAmount(), row.getSalesAmount()));
        totals.setDifferenceSellingValue(add(totals.getDifferenceSellingValue(), row.getDifferenceSellingValue()));
    }

    private String resolveUserDisplayName(com.opticsappbg.opticsapp.user.model.User user) {
        if (user == null) {
            return null;
        }
        if (user.getFullName() != null && !user.getFullName().isBlank()) {
            return user.getFullName();
        }
        return user.getUsername();
    }

    private void setProduct(ReportRow row, Product product) {
        if (product == null) return;
        row.setProductId(product.getId());
        row.setProductName((product.getBrand() == null ? "" : product.getBrand())
                + " " + (product.getModel() == null ? "" : product.getModel()));
        row.setCategoryName(product.getCategory() == null ? null : product.getCategory().getDisplayName());
        row.setSph(product.getSph());
        row.setCyl(product.getCyl());
        row.setAddPower(product.getAddPower());
        row.setPrism(product.getPrism());
    }

    private boolean matchesProduct(Product product, ReportFilter filter) {
        if (product == null) return false;
        if (filter.getProductIds() != null && !filter.getProductIds().isEmpty()
                && !filter.getProductIds().contains(product.getId())) return false;
        if (filter.getCategories() != null && !filter.getCategories().isEmpty()
                && !filter.getCategories().contains(product.getCategory())) return false;
        if (hasText(filter.getBrand()) && !contains(product.getBrand(), filter.getBrand())) return false;
        if (hasText(filter.getModel()) && !contains(product.getModel(), filter.getModel())) return false;
        return !hasText(filter.getBarcode()) || contains(product.getBarcode(), filter.getBarcode());
    }

    private boolean matchesDate(LocalDateTime date, ReportFilter filter) {
        if (date == null) return false;
        return (filter.getFromDate() == null || !date.isBefore(filter.getFromDate().atStartOfDay()))
                && (filter.getToDate() == null || date.isBefore(filter.getToDate().plusDays(1).atStartOfDay()));
    }

    private boolean matchesUser(Long userId, ReportFilter filter) {
        return filter.getUserId() == null || filter.getUserId().equals(userId);
    }

    private BigDecimal multiply(BigDecimal price, long quantity) {
        return price == null ? null : price.multiply(BigDecimal.valueOf(quantity));
    }

    private Long add(Long first, Long second) {
        return (first == null ? 0L : first) + (second == null ? 0L : second);
    }

    private BigDecimal add(BigDecimal first, BigDecimal second) {
        if (first == null && second == null) return null;
        return (first == null ? ZERO : first).add(second == null ? ZERO : second);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private boolean contains(String value, String search) {
        return value != null && value.toLowerCase(java.util.Locale.ROOT)
                .contains(search.trim().toLowerCase(java.util.Locale.ROOT));
    }
}
