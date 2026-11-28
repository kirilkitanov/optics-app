package com.opticsappbg.opticsapp.report.service;

import com.opticsappbg.opticsapp.customer.model.CustomerPayment;
import com.opticsappbg.opticsapp.customer.repository.CustomerPaymentRepository;
import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.delivery.repository.DeliveryRepository;
import com.opticsappbg.opticsapp.order.model.Order;
import com.opticsappbg.opticsapp.order.repository.OrderRepository;
import com.opticsappbg.opticsapp.report.model.ReportSource;
import com.opticsappbg.opticsapp.supplier.model.SupplierPayment;
import com.opticsappbg.opticsapp.supplier.repository.SupplierPaymentRepository;
import com.opticsappbg.opticsapp.web.dto.report.ReportFilter;
import com.opticsappbg.opticsapp.web.dto.report.ReportRow;
import com.opticsappbg.opticsapp.web.dto.report.ReportSection;
import com.opticsappbg.opticsapp.web.dto.report.ReportTotals;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;

@Service
@Transactional(readOnly = true)
public class BalanceReportService {

    private static final BigDecimal ZERO = BigDecimal.ZERO;
    private static final int SCALE = 2;

    private final OrderRepository orderRepository;
    private final CustomerPaymentRepository customerPaymentRepository;
    private final DeliveryRepository deliveryRepository;
    private final SupplierPaymentRepository supplierPaymentRepository;

    public BalanceReportService(
            OrderRepository orderRepository,
            CustomerPaymentRepository customerPaymentRepository,
            DeliveryRepository deliveryRepository,
            SupplierPaymentRepository supplierPaymentRepository
    ) {
        this.orderRepository = orderRepository;
        this.customerPaymentRepository = customerPaymentRepository;
        this.deliveryRepository = deliveryRepository;
        this.supplierPaymentRepository = supplierPaymentRepository;
    }

    public List<ReportSection> generate(ReportFilter filter) {
        LocalDate balanceDate = filter.getToDate() == null
                ? LocalDate.now() : filter.getToDate();
        LocalDateTime endExclusive = balanceDate.plusDays(1).atStartOfDay();

        ReportSection customerSection = generateCustomerBalances(filter, endExclusive);
        ReportSection supplierSection = generateSupplierBalances(filter, endExclusive);

        return List.of(customerSection, supplierSection);
    }

    private ReportSection generateCustomerBalances(
            ReportFilter filter,
            LocalDateTime endExclusive
    ) {
        ReportSection section = new ReportSection();
        section.setSource(ReportSource.BALANCES);
        section.setTitle("Задължения от клиенти");

        List<Order> orders = orderRepository.findOrdersForBalance(
                endExclusive,
                filter.getCustomerId()
        );

        Map<Long, Balance> balances = new LinkedHashMap<>();
        List<Long> orderIds = new ArrayList<>();

        for (Order order : orders) {
            if (order.getCustomer() == null) {
                continue;
            }
            Balance balance = balances.computeIfAbsent(
                    order.getCustomer().getId(),
                    ignored -> new Balance(order.getCustomer().getFullName())
            );
            // Анулираните поръчки не са продажби, но плащанията по тях
            // остават във финансовия баланс, докато не бъдат напълно възстановени.
            if (order.getStatus() != com.opticsappbg.opticsapp.order.model.OrderStatus.CANCELLED) {
                balance.documents = balance.documents.add(
                        order.getTotal() == null ? ZERO : order.getTotal()
                );
            }
            orderIds.add(order.getId());
        }

        if (!orderIds.isEmpty()) {
            for (CustomerPayment payment : customerPaymentRepository
                    .findByOrder_IdInOrderByPaymentDateAsc(orderIds)) {
                if (isAfterEnd(payment.getPaymentDate(), endExclusive)
                        || payment.getOrder() == null
                        || payment.getOrder().getCustomer() == null) {
                    continue;
                }
                Long customerId = payment.getOrder().getCustomer().getId();
                Balance balance = balances.get(customerId);
                if (balance != null && payment.getAmount() != null) {
                    balance.paid = balance.paid.add(payment.getAmount());
                }
            }
        }

        ReportTotals totals = new ReportTotals();
        List<ReportRow> rows = new ArrayList<>();

        for (Map.Entry<Long, Balance> entry : balances.entrySet()) {
            Balance balance = entry.getValue();
            BigDecimal documentAmount = round(balance.documents);
            BigDecimal paidAmount = round(balance.paid);
            BigDecimal outstanding = round(documentAmount.subtract(paidAmount));

            totals.setDocumentAmount(add(totals.getDocumentAmount(), documentAmount));
            totals.setNetAmount(add(totals.getNetAmount(), paidAmount));
            totals.setOutstandingAmount(add(totals.getOutstandingAmount(), outstanding));

            if (outstanding.compareTo(ZERO) == 0) {
                continue;
            }

            ReportRow row = new ReportRow();
            row.setCustomerId(entry.getKey());
            row.setCustomerName(balance.name);
            row.setDocumentAmount(documentAmount);
            row.setNetAmount(paidAmount);
            row.setOutstandingAmount(outstanding);
            row.setPaymentStatus(outstanding.compareTo(ZERO) > 0
                    ? "Задължение" : "Надплатено");
            rows.add(row);
        }

        rows.sort(Comparator.comparing(
                ReportRow::getOutstandingAmount,
                Comparator.reverseOrder()
        ));
        section.setRows(rows);
        section.setTotals(totals);
        return section;
    }

    private ReportSection generateSupplierBalances(
            ReportFilter filter,
            LocalDateTime endExclusive
    ) {
        ReportSection section = new ReportSection();
        section.setSource(ReportSource.BALANCES);
        section.setTitle("Задължения към доставчици");

        List<Delivery> deliveries = deliveryRepository.findAllForReport(null, endExclusive)
                .stream()
                .filter(delivery -> filter.getSupplierId() == null
                        || (delivery.getSupplier() != null
                        && filter.getSupplierId().equals(delivery.getSupplier().getId())))
                .toList();

        Map<Long, Balance> balances = new LinkedHashMap<>();
        List<Long> deliveryIds = new ArrayList<>();

        for (Delivery delivery : deliveries) {
            if (delivery.getSupplier() == null) {
                continue;
            }
            Balance balance = balances.computeIfAbsent(
                    delivery.getSupplier().getId(),
                    ignored -> new Balance(delivery.getSupplier().getCompanyName())
            );
            balance.documents = balance.documents.add(
                    delivery.getTotalAmount() == null ? ZERO : delivery.getTotalAmount()
            );
            deliveryIds.add(delivery.getId());
        }

        if (!deliveryIds.isEmpty()) {
            for (SupplierPayment payment : supplierPaymentRepository
                    .findByDelivery_IdInOrderByPaymentDateAsc(deliveryIds)) {
                if (isAfterEnd(payment.getPaymentDate(), endExclusive)
                        || payment.getDelivery() == null
                        || payment.getSupplier() == null) {
                    continue;
                }
                Balance balance = balances.get(payment.getSupplier().getId());
                if (balance != null && payment.getAmount() != null) {
                    balance.paid = balance.paid.add(payment.getAmount());
                }
            }
        }

        ReportTotals totals = new ReportTotals();
        List<ReportRow> rows = new ArrayList<>();

        for (Map.Entry<Long, Balance> entry : balances.entrySet()) {
            Balance balance = entry.getValue();
            BigDecimal documentAmount = round(balance.documents);
            BigDecimal paidAmount = round(balance.paid);
            BigDecimal outstanding = round(documentAmount.subtract(paidAmount));

            totals.setDocumentAmount(add(totals.getDocumentAmount(), documentAmount));
            totals.setNetAmount(add(totals.getNetAmount(), paidAmount));
            totals.setOutstandingAmount(add(totals.getOutstandingAmount(), outstanding));

            if (outstanding.compareTo(ZERO) == 0) {
                continue;
            }

            ReportRow row = new ReportRow();
            row.setSupplierName(balance.name);
            row.setDocumentAmount(documentAmount);
            row.setNetAmount(paidAmount);
            row.setOutstandingAmount(outstanding);
            row.setPaymentStatus(outstanding.compareTo(ZERO) > 0
                    ? "Задължение" : "Надплатено");
            rows.add(row);
        }

        rows.sort(Comparator.comparing(
                ReportRow::getOutstandingAmount,
                Comparator.reverseOrder()
        ));
        section.setRows(rows);
        section.setTotals(totals);
        return section;
    }

    private boolean isAfterEnd(LocalDateTime date, LocalDateTime endExclusive) {
        return endExclusive != null && date != null && !date.isBefore(endExclusive);
    }

    private BigDecimal add(BigDecimal current, BigDecimal value) {
        return (current == null ? ZERO : current).add(value);
    }

    private BigDecimal round(BigDecimal value) {
        return value.setScale(SCALE, RoundingMode.HALF_UP);
    }

    private static class Balance {
        private final String name;
        private BigDecimal documents = ZERO;
        private BigDecimal paid = ZERO;

        private Balance(String name) {
            this.name = name;
        }
    }
}