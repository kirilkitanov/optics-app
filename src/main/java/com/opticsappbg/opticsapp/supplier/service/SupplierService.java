package com.opticsappbg.opticsapp.supplier.service;

import com.opticsappbg.opticsapp.activity.model.ActivityAction;
import com.opticsappbg.opticsapp.activity.service.ActivityLogService;
import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.delivery.repository.DeliveryRepository;
import com.opticsappbg.opticsapp.supplier.model.Supplier;
import com.opticsappbg.opticsapp.supplier.model.SupplierPayment;
import com.opticsappbg.opticsapp.supplier.repository.SupplierPaymentRepository;
import com.opticsappbg.opticsapp.supplier.repository.SupplierRepository;
import com.opticsappbg.opticsapp.web.dto.SupplierAmountTotalDto;
import com.opticsappbg.opticsapp.web.dto.SupplierFormRequest;
import com.opticsappbg.opticsapp.web.dto.SupplierSummaryDto;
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
import java.util.HashMap;
import java.util.Map;
import java.util.List;

@Service
@RequiredArgsConstructor
public class SupplierService {

    private final SupplierRepository supplierRepository;
    private final DeliveryRepository deliveryRepository;
    private final SupplierPaymentRepository supplierPaymentRepository;
    private final ActivityLogService activityLogService;

    @Transactional(readOnly = true)
    public List<Supplier> getAllSuppliers() {
        return supplierRepository.findAllByOrderByCompanyNameAsc();
    }

    @Transactional(readOnly = true)
    public Supplier getSupplierById(Long id) {
        return supplierRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException("Доставчикът не е намерен."));
    }

    @Transactional
    public Supplier createSupplier(SupplierFormRequest request) {
        validateCompanyName(request.getCompanyName());

        supplierRepository.findByCompanyNameIgnoreCase(request.getCompanyName().trim())
                .ifPresent(existing -> {
                    throw new IllegalArgumentException("Вече съществува доставчик с това име.");
                });

        LocalDateTime now = LocalDateTime.now();

        Supplier supplier = Supplier.builder()
                .companyName(request.getCompanyName().trim())
                .eik(request.getEik())
                .vat(request.getVat())
                .mol(request.getMol())
                .phone(request.getPhone())
                .email(request.getEmail())
                .address(request.getAddress())
                .note(request.getNote())
                .createdOn(now)
                .updatedOn(now)
                .build();

        Supplier saved = supplierRepository.save(supplier);

        activityLogService.log(
                ActivityAction.CREATE,
                "SUPPLIER",
                saved.getId(),
                "Създаден доставчик: " + saved.getCompanyName()
        );

        return saved;
    }

    @Transactional
    public Supplier updateSupplier(Long id, SupplierFormRequest request) {
        validateCompanyName(request.getCompanyName());

        Supplier supplier = getSupplierById(id);

        supplierRepository.findByCompanyNameIgnoreCase(request.getCompanyName().trim())
                .filter(existing -> !existing.getId().equals(id))
                .ifPresent(existing -> {
                    throw new IllegalArgumentException("Вече съществува доставчик с това име.");
                });

        supplier.setCompanyName(request.getCompanyName().trim());
        supplier.setEik(request.getEik());
        supplier.setVat(request.getVat());
        supplier.setMol(request.getMol());
        supplier.setPhone(request.getPhone());
        supplier.setEmail(request.getEmail());
        supplier.setAddress(request.getAddress());
        supplier.setNote(request.getNote());
        supplier.setUpdatedOn(LocalDateTime.now());

        Supplier saved = supplierRepository.save(supplier);

        activityLogService.log(
                ActivityAction.UPDATE,
                "SUPPLIER",
                saved.getId(),
                "Редактиран доставчик: " + saved.getCompanyName()
        );

        return saved;
    }

    private void validateCompanyName(String companyName) {
        if (companyName == null || companyName.isBlank()) {
            throw new IllegalArgumentException("Името на фирмата е задължително.");
        }
    }

    @Transactional(readOnly = true)
    public Page<Supplier> searchSupplierSuggestions(String search, int page) {
        int normalizedPage = Math.max(page, 0);
        Pageable pageable = PageRequest.of(normalizedPage, 10);

        if (search == null || search.isBlank()) {
            return Page.empty(pageable);
        }

        String searchPattern = toCaseInsensitiveGlobPattern(search.trim());
        return supplierRepository.searchSuppliers(searchPattern, pageable);
    }

    @Transactional(readOnly = true)
    public Page<SupplierSummaryDto> getSupplierSummaries(
            String search,
            String balanceFilter,
            int page,
            int pageSize) {

        int normalizedPageSize = pageSize == 200 ? 200 : 100;
        int normalizedPage = Math.max(page, 0);

        String normalizedFilter = switch (balanceFilter == null ? "all" : balanceFilter) {
            case "owed", "zero", "refund" -> balanceFilter;
            default -> "all";
        };

        String searchPattern = search == null || search.isBlank()
                ? null
                : toCaseInsensitiveGlobPattern(search.trim());

        Pageable pageable = PageRequest.of(normalizedPage, normalizedPageSize);
        Page<Supplier> suppliersPage = normalizedFilter.equals("all")
                ? supplierRepository.searchSuppliers(searchPattern, pageable)
                : supplierRepository.searchSuppliers(searchPattern, normalizedFilter, pageable);

        if (suppliersPage.getTotalPages() > 0
                && normalizedPage >= suppliersPage.getTotalPages()) {
            pageable = PageRequest.of(
                    suppliersPage.getTotalPages() - 1,
                    normalizedPageSize
            );
            suppliersPage = normalizedFilter.equals("all")
                    ? supplierRepository.searchSuppliers(searchPattern, pageable)
                    : supplierRepository.searchSuppliers(searchPattern, normalizedFilter, pageable);
        }

        List<Supplier> suppliers = suppliersPage.getContent();
        if (suppliers.isEmpty()) {
            return new PageImpl<>(List.of(), pageable, suppliersPage.getTotalElements());
        }

        List<Long> supplierIds = suppliers.stream()
                .map(Supplier::getId)
                .toList();

        Map<Long, BigDecimal> deliveriesBySupplier = new HashMap<>();
        for (SupplierAmountTotalDto total : deliveryRepository.sumTotalAmountsBySupplierIds(supplierIds)) {
            deliveriesBySupplier.put(total.supplierId(), total.amount());
        }

        Map<Long, BigDecimal> paymentsBySupplier = new HashMap<>();
        for (SupplierAmountTotalDto total : supplierPaymentRepository.sumAmountsBySupplierIds(supplierIds)) {
            paymentsBySupplier.put(total.supplierId(), total.amount());
        }

        List<SupplierSummaryDto> summaries = new ArrayList<>();
        for (Supplier supplier : suppliers) {
            BigDecimal totalDeliveries = deliveriesBySupplier.getOrDefault(
                    supplier.getId(), BigDecimal.ZERO);
            BigDecimal paid = paymentsBySupplier.getOrDefault(
                    supplier.getId(), BigDecimal.ZERO);
            BigDecimal outstanding = totalDeliveries.subtract(paid);

            summaries.add(new SupplierSummaryDto(
                    supplier,
                    totalDeliveries,
                    paid,
                    outstanding
            ));
        }

        return new PageImpl<>(summaries, pageable, suppliersPage.getTotalElements());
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
}

