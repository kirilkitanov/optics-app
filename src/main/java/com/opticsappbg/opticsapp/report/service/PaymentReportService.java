package com.opticsappbg.opticsapp.report.service;

import com.opticsappbg.opticsapp.customer.model.CustomerPayment;
import com.opticsappbg.opticsapp.customer.model.PaymentMethod;
import com.opticsappbg.opticsapp.customer.repository.CustomerPaymentRepository;
import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.report.model.ReportGrouping;
import com.opticsappbg.opticsapp.report.model.ReportSource;
import com.opticsappbg.opticsapp.supplier.model.SupplierPayment;
import com.opticsappbg.opticsapp.supplier.repository.SupplierPaymentRepository;
import com.opticsappbg.opticsapp.web.dto.report.ReportFilter;
import com.opticsappbg.opticsapp.web.dto.report.ReportRow;
import com.opticsappbg.opticsapp.web.dto.report.ReportSection;
import com.opticsappbg.opticsapp.web.dto.report.ReportTotals;
import com.opticsappbg.opticsapp.order.model.Order;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Set;

@Service
@Transactional(readOnly = true)
public class PaymentReportService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;

    private final CustomerPaymentRepository customerPaymentRepository;
    private final SupplierPaymentRepository supplierPaymentRepository;
    private final ReportGroupingService groupingService;
    private final ReportSortingService sortingService;

    public PaymentReportService(
            CustomerPaymentRepository customerPaymentRepository,
            SupplierPaymentRepository supplierPaymentRepository,
            ReportGroupingService groupingService,
            ReportSortingService sortingService
    ) {
        this.customerPaymentRepository = customerPaymentRepository;
        this.supplierPaymentRepository = supplierPaymentRepository;
        this.groupingService = groupingService;
        this.sortingService = sortingService;
    }

    public ReportSection generateCustomerPayments(ReportFilter filter) {
        ReportSection section = createSection(ReportSource.CUSTOMER_PAYMENTS);
        List<ReportRow> rows = new ArrayList<>();
        ReportTotals totals = new ReportTotals();

        LocalDateTime from = filter.getFromDate() == null
                ? null : filter.getFromDate().atStartOfDay();
        LocalDateTime to = filter.getToDate() == null
                ? null : filter.getToDate().plusDays(1).atStartOfDay();
        Set<PaymentMethod> methods = filter.getPaymentMethods() == null
                ? Set.of() : filter.getPaymentMethods();

        for (CustomerPayment payment : customerPaymentRepository.findAll()) {
            if (!matches(payment.getPaymentDate(), from, to)
                    || !matchesMethod(payment.getPaymentMethod(), methods)
                    || (filter.getUserId() != null && (payment.getCreatedBy() == null
                    || !filter.getUserId().equals(payment.getCreatedBy().getId())))) {
                continue;
            }

            Order order = payment.getOrder();
            if (order == null || order.getCustomer() == null
                    || (filter.getCustomerId() != null
                    && !filter.getCustomerId().equals(order.getCustomer().getId()))) {
                continue;
            }

            ReportRow row = new ReportRow();
            row.setDate(payment.getPaymentDate());
            row.setDocumentId(order.getId());
            row.setDocumentNumber(order.getOrderNumber());
            row.setDocumentType("Продажба");
            row.setCustomerId(order.getCustomer().getId());
            row.setCustomerName(order.getCustomer().getFullName());
            row.setUsername(resolveUserDisplayName(payment.getCreatedBy()));
            row.setUserId(payment.getCreatedBy() == null
                    ? null : payment.getCreatedBy().getId());
            row.setPaymentMethod(payment.getPaymentMethod());
            row.setReceivedAmount(payment.getAmount());
            row.setNetAmount(payment.getAmount());
            if (payment.getPaymentMethod() == PaymentMethod.CASH) row.setCashAmount(payment.getAmount());
            if (payment.getPaymentMethod() == PaymentMethod.BANK) row.setBankAmount(payment.getAmount());
            row.setGroupLabel(order.getOrderNumber());
            rows.add(row);
            addPaymentTotals(totals, payment.getAmount(), payment.getPaymentMethod(), true);
        }

        return finishSection(section, rows, totals, filter, ReportGrouping.CUSTOMER);
    }

    public ReportSection generateSupplierPayments(ReportFilter filter) {
        ReportSection section = createSection(ReportSource.SUPPLIER_PAYMENTS);
        List<ReportRow> rows = new ArrayList<>();
        ReportTotals totals = new ReportTotals();

        LocalDateTime from = filter.getFromDate() == null
                ? null : filter.getFromDate().atStartOfDay();
        LocalDateTime to = filter.getToDate() == null
                ? null : filter.getToDate().plusDays(1).atStartOfDay();
        Set<PaymentMethod> methods = filter.getPaymentMethods() == null
                ? Set.of() : filter.getPaymentMethods();

        for (SupplierPayment payment : supplierPaymentRepository.findAll()) {
            if (!matches(payment.getPaymentDate(), from, to)
                    || !matchesMethod(payment.getPaymentMethod(), methods)
                    || (filter.getUserId() != null && (payment.getCreatedBy() == null
                    || !filter.getUserId().equals(payment.getCreatedBy().getId())))
                    || (filter.getSupplierId() != null && (payment.getSupplier() == null
                    || !filter.getSupplierId().equals(payment.getSupplier().getId())))) {
                continue;
            }

            Delivery delivery = payment.getDelivery();
            ReportRow row = new ReportRow();
            row.setDate(payment.getPaymentDate());
            row.setDocumentId(delivery == null ? null : delivery.getId());
            row.setDocumentNumber(delivery == null ? null : delivery.getInvoiceNumber());
            row.setDocumentType(delivery == null || delivery.getDocumentType() == null
                    ? "Доставка" : delivery.getDocumentType().getDisplayName());
            row.setSupplierName(payment.getSupplier() == null
                    ? null : payment.getSupplier().getCompanyName());
            row.setUsername(resolveUserDisplayName(payment.getCreatedBy()));
            row.setUserId(payment.getCreatedBy() == null
                    ? null : payment.getCreatedBy().getId());
            row.setPaymentMethod(payment.getPaymentMethod());
            row.setPaidAmount(payment.getAmount());
            row.setNetAmount(payment.getAmount());
            if (payment.getPaymentMethod() == PaymentMethod.CASH) row.setCashAmount(payment.getAmount());
            if (payment.getPaymentMethod() == PaymentMethod.BANK) row.setBankAmount(payment.getAmount());
            row.setGroupLabel(row.getDocumentNumber());
            rows.add(row);
            addPaymentTotals(totals, payment.getAmount(), payment.getPaymentMethod(), false);
        }

        return finishSection(section, rows, totals, filter, ReportGrouping.SUPPLIER);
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

    private ReportSection createSection(ReportSource source) {
        ReportSection section = new ReportSection();
        section.setSource(source);
        section.setTitle(source.getDisplayName());
        return section;
    }

    private ReportSection finishSection(
            ReportSection section,
            List<ReportRow> rows,
            ReportTotals totals,
            ReportFilter filter,
            ReportGrouping defaultPartyGrouping
    ) {
        sortingService.sort(rows, filter.getSortBy(), filter.getSortDirection());

        ReportGrouping grouping = filter.getPrimaryGrouping();
        if (grouping == null) grouping = ReportGrouping.NONE;
        if (grouping == ReportGrouping.CUSTOMER && defaultPartyGrouping == ReportGrouping.SUPPLIER) {
            grouping = ReportGrouping.SUPPLIER;
        } else if (grouping == ReportGrouping.SUPPLIER && defaultPartyGrouping == ReportGrouping.CUSTOMER) {
            grouping = ReportGrouping.CUSTOMER;
        } else if (grouping == ReportGrouping.PRODUCT || grouping == ReportGrouping.CATEGORY) {
            grouping = defaultPartyGrouping;
        }

        section.setRows(groupingService.group(rows, grouping));
        section.setTotals(totals);
        return section;
    }

    private boolean matches(LocalDateTime date, LocalDateTime from, LocalDateTime to) {
        return date != null
                && (from == null || !date.isBefore(from))
                && (to == null || date.isBefore(to));
    }

    private boolean matchesMethod(PaymentMethod method, Set<PaymentMethod> selected) {
        return selected.isEmpty() || selected.contains(method);
    }

    private void addPaymentTotals(
            ReportTotals totals,
            BigDecimal amount,
            PaymentMethod method,
            boolean received
    ) {
        BigDecimal value = amount == null ? ZERO : amount;
        if (received) {
            totals.setReceivedAmount(add(totals.getReceivedAmount(), value));
        } else {
            totals.setPaidAmount(add(totals.getPaidAmount(), value));
        }
        totals.setNetAmount(add(totals.getNetAmount(), value));
        if (method == PaymentMethod.CASH) {
            totals.setCashAmount(add(totals.getCashAmount(), value));
        } else if (method == PaymentMethod.BANK) {
            totals.setBankAmount(add(totals.getBankAmount(), value));
        }
    }

    private BigDecimal add(BigDecimal first, BigDecimal second) {
        return (first == null ? ZERO : first).add(second == null ? ZERO : second);
    }
}
