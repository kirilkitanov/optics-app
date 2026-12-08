
package com.opticsappbg.opticsapp.report.service;

import com.opticsappbg.opticsapp.customer.model.Customer;
import com.opticsappbg.opticsapp.customer.repository.CustomerRepository;
import com.opticsappbg.opticsapp.product.repository.ProductRepository;
import com.opticsappbg.opticsapp.report.model.ReportSource;
import com.opticsappbg.opticsapp.supplier.model.Supplier;
import com.opticsappbg.opticsapp.supplier.repository.SupplierRepository;
import com.opticsappbg.opticsapp.user.repository.UserRepository;
import com.opticsappbg.opticsapp.web.dto.report.ReportFilter;
import com.opticsappbg.opticsapp.web.dto.report.ReportResult;
import com.opticsappbg.opticsapp.web.dto.report.ReportProductFilterOption;
import com.opticsappbg.opticsapp.web.dto.report.ReportProductOption;
import com.opticsappbg.opticsapp.web.dto.report.ReportSupplierOption;
import com.opticsappbg.opticsapp.web.dto.CustomerDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.model.ProductCategory;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ReportService {

    private final SalesReportService salesReportService;
    private final DeliveryReportService deliveryReportService;
    private final PaymentReportService paymentReportService;
    private final BalanceReportService balanceReportService;
    private final StocktakeReportService stocktakeReportService;
    private final CustomerRepository customerRepository;
    private final SupplierRepository supplierRepository;
    private final ProductRepository productRepository;
    private final UserRepository userRepository;

    public ReportResult generate(
            ReportFilter filter,
            boolean canViewPurchaseValues
    ) {
        ReportResult result = new ReportResult();
        result.setFilter(filter);
        result.setGeneratedOn(LocalDateTime.now());

        if (filter.getSources() != null
                && filter.getSources().contains(ReportSource.SALES)) {
            result.getSections().add(
                    salesReportService.generate(filter, canViewPurchaseValues)
            );
        }

        if (filter.getSources() != null
                && filter.getSources().contains(ReportSource.DELIVERIES)) {
            result.getSections().add(
                    deliveryReportService.generate(filter, canViewPurchaseValues)
            );
        }

        if (filter.getSources() != null
                && filter.getSources().contains(ReportSource.CUSTOMER_PAYMENTS)) {
            result.getSections().add(paymentReportService.generateCustomerPayments(filter));
        }

        if (filter.getSources() != null
                && filter.getSources().contains(ReportSource.SUPPLIER_PAYMENTS)) {
            result.getSections().add(paymentReportService.generateSupplierPayments(filter));
        }

        if (filter.getSources() != null
                && filter.getSources().contains(ReportSource.BALANCES)) {
            result.getSections().addAll(balanceReportService.generate(filter));
        }

        if (filter.getSources() != null
                && filter.getSources().contains(ReportSource.STOCKTAKES)) {
            result.getSections().add(
                    stocktakeReportService.generate(filter, canViewPurchaseValues)
            );
        }

        return result;
    }

    public Map<String, Object> getFilterOptions() {
        return Map.of(
                "users",
                userRepository.findAllByOrderByCreatedOnDesc()
        );
    }

    public Page<CustomerDto> searchReportCustomers(String query, int page) {
        if (query == null || query.isBlank()) {
            return Page.empty(PageRequest.of(0, 10));
        }

        Pageable pageable = PageRequest.of(Math.max(page, 0), 10);
        return customerRepository.searchCustomers(
                toCaseInsensitiveGlobPattern(query.trim()),
                pageable
        ).map(customer -> new CustomerDto(
                customer.getId(),
                customer.getFullName(),
                customer.getPhone()
        ));
    }

    public Page<ReportSupplierOption> searchReportSuppliers(String query, int page) {
        if (query == null || query.isBlank()) {
            return Page.empty(PageRequest.of(0, 10));
        }

        Pageable pageable = PageRequest.of(Math.max(page, 0), 10);
        return supplierRepository.searchSuppliers(
                toCaseInsensitiveGlobPattern(query.trim()),
                pageable
        ).map(supplier -> new ReportSupplierOption(
                supplier.getId(),
                supplier.getCompanyName()
        ));
    }

    public CustomerDto getSelectedCustomer(Long id) {
        if (id == null) return null;
        return customerRepository.findById(id)
                .map(customer -> new CustomerDto(
                        customer.getId(),
                        customer.getFullName(),
                        customer.getPhone()
                ))
                .orElse(null);
    }

    public ReportSupplierOption getSelectedSupplier(Long id) {
        if (id == null) return null;
        return supplierRepository.findById(id)
                .map(supplier -> new ReportSupplierOption(
                        supplier.getId(),
                        supplier.getCompanyName()
                ))
                .orElse(null);
    }

    private String toCaseInsensitiveGlobPattern(String value) {
        StringBuilder pattern = new StringBuilder("*");

        value.codePoints().forEach(codePoint -> {
            int lower = Character.toLowerCase(codePoint);
            int upper = Character.toUpperCase(codePoint);

            if (lower != upper) {
                pattern.append('[')
                        .appendCodePoint(lower)
                        .appendCodePoint(upper)
                        .append(']');
            } else if (codePoint == '*' || codePoint == '?') {
                pattern.append('[').appendCodePoint(codePoint).append(']');
            } else if (codePoint == '[') {
                pattern.append("[[]");
            } else if (codePoint == ']') {
                pattern.append("[]]");
            } else {
                pattern.appendCodePoint(codePoint);
            }
        });

        return pattern.append('*').toString();
    }
    public List<ReportProductFilterOption> getReportProductFilters() {
        return productRepository.findDistinctReportProductFilters().stream()
                .map(row -> new ReportProductFilterOption((ProductCategory) row[0], (String) row[1], (String) row[2]))
                .toList();
    }

    public List<ReportProductOption> searchReportProducts(String query, Set<ProductCategory> categories, String brand, String model, int offset) {
        if (query == null || query.isBlank()) return List.of();
        String normalized = query.trim().toLowerCase(Locale.ROOT).replace(',', '.').replaceAll("\\s+", " ");
        String categoryCsv = categories == null || categories.isEmpty() ? "" :
                categories.stream().map(Enum::name).collect(java.util.stream.Collectors.joining(","));
        DecimalFormat format = new DecimalFormat("0.00", DecimalFormatSymbols.getInstance(Locale.US));

        java.math.BigDecimal numericValue = normalized.matches("-?\\d+\\.\\d{2}")
                ? new java.math.BigDecimal(normalized)
                : null;

        return productRepository.searchReportProducts(normalized, numericValue, categoryCsv,
                brand == null ? "" : brand, model == null ? "" : model, Math.max(0, offset))
                .stream()
                .map(p -> new ReportProductOption(p.getId(),
                        p.getBrand() + " " + p.getModel()
                                + " | S" + format.format(p.getSph())
                                + " C" + format.format(p.getCyl())
                                + " A" + format.format(p.getAddPower())
                                + " P" + format.format(p.getPrism())
                                + (p.getSizeOrDiameter() != null ? " | " + p.getSizeOrDiameter() : "")
                                + (p.getBarcode() != null ? " | " + p.getBarcode() : ""),
                        p.getCategory().name(), p.getBrand(), p.getModel()))
                .toList();
    }

    public List<Product> getProductsByIds(Set<Long> ids) {
        return ids == null || ids.isEmpty() ? List.of() : productRepository.findAllById(ids);
    }
}

