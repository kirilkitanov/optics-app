package com.opticsappbg.opticsapp.customer.service;

import com.opticsappbg.opticsapp.activity.model.ActivityAction;
import com.opticsappbg.opticsapp.activity.service.ActivityLogService;
import com.opticsappbg.opticsapp.customer.model.Customer;
import com.opticsappbg.opticsapp.customer.model.CustomerPayment;
import com.opticsappbg.opticsapp.customer.repository.CustomerPaymentRepository;
import com.opticsappbg.opticsapp.customer.repository.CustomerRepository;
import com.opticsappbg.opticsapp.order.model.Order;
import com.opticsappbg.opticsapp.order.model.OrderStatus;
import com.opticsappbg.opticsapp.order.repository.OrderRepository;
import com.opticsappbg.opticsapp.web.dto.*;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class CustomerService {

    private final CustomerRepository customerRepository;
    private final CustomerPaymentRepository customerPaymentRepository;
    private final OrderRepository orderRepository;
    private final ActivityLogService activityLogService;

    public List<Customer> getAllCustomers() {
        return customerRepository.findAll();
    }

    public Customer getCustomerById(Long id) {
        return customerRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Клиентът не е намерен: " + id));
    }

    @Transactional(readOnly = true)
    public Page<CustomerDto> searchCustomersForOrder(String query, int page) {
        if (query == null || query.isBlank()) {
            return Page.empty(PageRequest.of(0, 10));
        }

        String searchPattern = toCaseInsensitiveGlobPattern(query.trim());
        Pageable pageable = PageRequest.of(Math.max(page, 0), 10);

        return customerRepository.searchCustomers(searchPattern, pageable)
                .map(customer -> new CustomerDto(
                        customer.getId(),
                        customer.getFullName(),
                        customer.getPhone()
                ));
    }

    public CustomerDto quickCreateCustomer(CreateCustomerRequest req) {
        Customer customer = new Customer();
        customer.setFullName(req.getName());
        customer.setPhone(req.getPhoneNumber());
        customer.setCreatedOn(LocalDateTime.now());

        Customer saved = customerRepository.save(customer);

        activityLogService.log(
                ActivityAction.CREATE,
                "CUSTOMER",
                saved.getId(),
                "Създаден клиент: " + saved.getFullName()
        );

        return new CustomerDto(
                saved.getId(),
                saved.getFullName(),
                saved.getPhone()
        );
    }

    // Създаване на клиент от пълната форма
    public Customer createCustomer(CustomerFormRequest req) {
        Customer customer = new Customer();

        customer.setFullName(req.getFullName().trim());
        customer.setPhone(req.getPhone().trim());
        customer.setCity(req.getCity());
        customer.setEmail(req.getEmail());
        customer.setEik(req.getEik());
        customer.setVat(req.getVat());
        customer.setMol(req.getMol());
        customer.setNote(req.getNote());
        customer.setCreatedOn(LocalDateTime.now());

        Customer saved = customerRepository.save(customer);

        activityLogService.log(
                ActivityAction.CREATE,
                "CUSTOMER",
                saved.getId(),
                "Създаден клиент: " + saved.getFullName()
        );

        return saved;
    }

    // Редакция на съществуващ клиент
    public Customer updateCustomer(Long id, CustomerFormRequest req) {
        Customer customer = getCustomerById(id);

        customer.setFullName(req.getFullName().trim());
        customer.setPhone(req.getPhone().trim());
        customer.setCity(req.getCity());
        customer.setEmail(req.getEmail());
        customer.setEik(req.getEik());
        customer.setVat(req.getVat());
        customer.setMol(req.getMol());
        customer.setNote(req.getNote());
        customer.setUpdatedOn(LocalDateTime.now());

        Customer saved = customerRepository.save(customer);

        activityLogService.log(
                ActivityAction.UPDATE,
                "CUSTOMER",
                saved.getId(),
                "Редактиран клиент: " + saved.getFullName()
        );

        return saved;
    }

    @Transactional(readOnly = true)
    public Page<CustomerSummaryDto> getCustomerSummaries(
            String search,
            String balanceFilter,
            int page,
            int pageSize) {

        int normalizedPageSize = pageSize == 200 ? 200 : 100;
        int normalizedPage = Math.max(page, 0);

        String normalizedFilter = switch (balanceFilter == null ? "all" : balanceFilter) {
            case "debtors", "no-debt", "creditors" -> balanceFilter;
            default -> "all";
        };

        String searchText = search == null || search.isBlank()
                ? null
                : search.trim();

        String searchPattern = searchText == null
                ? null
                : toCaseInsensitiveGlobPattern(searchText);

        Pageable pageable = PageRequest.of(normalizedPage, normalizedPageSize);

        Page<Customer> customersPage = normalizedFilter.equals("all")
                ? customerRepository.searchCustomers(searchPattern, pageable)
                : customerRepository.searchCustomersByBalance(
                        searchPattern,
                        normalizedFilter,
                        pageable
                );

        if (customersPage.getTotalPages() > 0
                && normalizedPage >= customersPage.getTotalPages()) {
            pageable = PageRequest.of(
                    customersPage.getTotalPages() - 1,
                    normalizedPageSize
            );

            customersPage = normalizedFilter.equals("all")
                    ? customerRepository.searchCustomers(searchPattern, pageable)
                    : customerRepository.searchCustomersByBalance(
                            searchPattern,
                            normalizedFilter,
                            pageable
                    );
        }

        return buildCustomerSummaryPage(customersPage, pageable);
    }

    private Page<CustomerSummaryDto> buildCustomerSummaryPage(
            Page<Customer> customersPage,
            Pageable pageable) {

        List<Customer> customers = customersPage.getContent();

        if (customers.isEmpty()) {
            return new PageImpl<>(
                    List.of(),
                    pageable,
                    customersPage.getTotalElements()
            );
        }

        List<Long> customerIds = customers.stream()
                .map(Customer::getId)
                .toList();

        // Зареждаме поръчките само за клиентите от текущата страница.
        List<Order> orders = orderRepository.findByCustomer_IdIn(customerIds);

        Map<Long, Order> ordersById = new HashMap<>();
        Map<Long, List<Order>> ordersByCustomer = new HashMap<>();

        for (Order order : orders) {
            ordersById.put(order.getId(), order);
            ordersByCustomer
                    .computeIfAbsent(order.getCustomer().getId(), ignored -> new ArrayList<>())
                    .add(order);
        }

        List<Long> orderIds = orders.stream()
                .map(Order::getId)
                .toList();

        // Всички плащания за тези поръчки се зареждат с една заявка.
        List<CustomerPayment> payments = orderIds.isEmpty()
                ? List.of()
                : customerPaymentRepository.findByOrder_IdInOrderByPaymentDateAsc(orderIds);

        Map<Long, BigDecimal> paidByCustomer = new HashMap<>();
        Map<Long, BigDecimal> cancelledPaymentsByCustomer = new HashMap<>();

        for (CustomerPayment payment : payments) {
            if (payment.getAmount() == null) {
                continue;
            }

            Order order = ordersById.get(payment.getOrder().getId());
            if (order == null) {
                continue;
            }

            Long customerId = order.getCustomer().getId();

            if (order.getStatus() == OrderStatus.CANCELLED) {
                cancelledPaymentsByCustomer.merge(
                        customerId,
                        payment.getAmount(),
                        BigDecimal::add
                );
            } else {
                paidByCustomer.merge(
                        customerId,
                        payment.getAmount(),
                        BigDecimal::add
                );
            }
        }

        List<CustomerSummaryDto> summaries = new ArrayList<>();

        for (Customer customer : customers) {
            BigDecimal totalOrders = ordersByCustomer
                    .getOrDefault(customer.getId(), List.of())
                    .stream()
                    .filter(order -> order.getStatus() != OrderStatus.CANCELLED)
                    .map(Order::getTotal)
                    .filter(total -> total != null)
                    .reduce(BigDecimal.ZERO, BigDecimal::add);

            BigDecimal paid = paidByCustomer.getOrDefault(
                    customer.getId(),
                    BigDecimal.ZERO
            );

            BigDecimal cancelledPayments = cancelledPaymentsByCustomer.getOrDefault(
                    customer.getId(),
                    BigDecimal.ZERO
            );

            // Запазваме досегашната формула, включително плащанията
            // по анулирани поръчки и отрицателните суми за възстановяване.
            BigDecimal outstanding = totalOrders
                    .subtract(paid)
                    .subtract(cancelledPayments);

            summaries.add(new CustomerSummaryDto(
                    customer,
                    totalOrders,
                    paid,
                    outstanding
            ));
        }

        return new PageImpl<>(
                summaries,
                pageable,
                customersPage.getTotalElements()
        );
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
            } else {
                if (codePoint == '*' || codePoint == '?') {
                    pattern.append('[')
                            .appendCodePoint(codePoint)
                            .append(']');
                } else if (codePoint == '[') {
                    pattern.append("[[]");
                } else if (codePoint == ']') {
                    pattern.append("[]]");
                } else {
                    pattern.appendCodePoint(codePoint);
                }
            }
        });

        return pattern.append('*').toString();
    }

    @Transactional(readOnly = true)
    public List<CustomerOrderSummaryDto> getCustomerOrderSummaries(Long customerId) {
        Customer customer = getCustomerById(customerId);

        List<CustomerOrderSummaryDto> summaries = new ArrayList<>();

        customer.getOrders().stream()
                .sorted(Comparator.comparing(
                        Order::getCreatedOn,
                        Comparator.nullsLast(Comparator.reverseOrder())
                ))
                .forEach(order -> {
                    BigDecimal paid = customerPaymentRepository
                            .findByOrder_IdOrderByPaymentDateDesc(order.getId())
                            .stream()
                            .map(CustomerPayment::getAmount)
                            .filter(amount -> amount != null)
                            .reduce(BigDecimal.ZERO, BigDecimal::add);

                    // Запазваме историческата сума на поръчката.
                    BigDecimal total = order.getTotal() != null
                            ? order.getTotal()
                            : BigDecimal.ZERO;

                    // При анулирана поръчка остатъкът показва
                    // колко пари трябва да бъдат върнати.
                    BigDecimal outstanding = order.getStatus() == OrderStatus.CANCELLED
                            ? paid.negate()
                            : total.subtract(paid);

                    summaries.add(new CustomerOrderSummaryDto(
                            order,
                            paid,
                            outstanding
                    ));
                });

        return summaries;
    }
}

