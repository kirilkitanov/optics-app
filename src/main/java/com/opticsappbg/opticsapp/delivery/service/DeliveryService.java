package com.opticsappbg.opticsapp.delivery.service;

import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.delivery.model.DeliveryDocumentType;
import com.opticsappbg.opticsapp.delivery.model.DeliveryItem;
import com.opticsappbg.opticsapp.delivery.repository.DeliveryRepository;
import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.service.ProductService;
import com.opticsappbg.opticsapp.supplier.model.Supplier;
import com.opticsappbg.opticsapp.supplier.repository.SupplierRepository;
import com.opticsappbg.opticsapp.user.model.User;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryRequest;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryItemRequest;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreview;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreviewItem;
import com.opticsappbg.opticsapp.product.model.ProductCategory;
import com.opticsappbg.opticsapp.activity.model.ActivityAction;
import com.opticsappbg.opticsapp.activity.service.ActivityLogService;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.Locale;
import java.util.List;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashMap;

@Service
@RequiredArgsConstructor
public class DeliveryService {

    private final DeliveryRepository deliveryRepository;
    private final JdbcTemplate jdbcTemplate;
    private final SupplierRepository supplierRepository;
    private final ProductService productService;
    private final ActivityLogService activityLogService;

    public CreateDeliveryRequest createNewDeliveryRequest() {
        CreateDeliveryRequest request = new CreateDeliveryRequest();
        CreateDeliveryItemRequest initialItem = new CreateDeliveryItemRequest();
        initialItem.setCategory(ProductCategory.LENS);
        initialItem.setQuantity(1);
        initialItem.setSph(BigDecimal.ZERO);
        initialItem.setCyl(BigDecimal.ZERO);
        initialItem.setAddPower(BigDecimal.ZERO);
        initialItem.setPrism(BigDecimal.ZERO);
        request.setItems(List.of(initialItem));
        return request;
    }

    public CreateDeliveryRequest toDeliveryRequest(
            DeliveryImportPreview preview,
            CreateDeliveryRequest header) {

        if (preview == null || !preview.isValid()) {
            throw new IllegalArgumentException("Excel прегледът не е валиден.");
        }

        CreateDeliveryRequest request = new CreateDeliveryRequest();
        if (header != null) {
            request.setInvoiceNumber(header.getInvoiceNumber());
            request.setInvoiceDate(header.getInvoiceDate());
            request.setDocumentType(header.getDocumentType());
            request.setSupplierId(header.getSupplierId());
            request.setNote(header.getNote());
            request.setDiscountPercentage(header.getDiscountPercentage());
            request.setTotalAmount(header.getTotalAmount());
            request.setUpdateProductPurchasePrices(header.isUpdateProductPurchasePrices());
        }

        List<CreateDeliveryItemRequest> items = new ArrayList<>(preview.getItems().size());
        for (DeliveryImportPreviewItem source : preview.getItems()) {
            CreateDeliveryItemRequest item = new CreateDeliveryItemRequest();
            item.setProductId(source.getProductId());
            item.setNewProductKey(source.getNewProductKey());
            item.setCategory(source.getCategory());
            item.setBrand(source.getBrand());
            item.setModel(source.getModel());
            item.setBarcode(source.getBarcode());
            item.setSizeOrDiameter(source.getSizeOrDiameter());
            item.setSph(source.getSph());
            item.setCyl(source.getCyl());
            item.setAddPower(source.getAddPower());
            item.setPrism(source.getPrism());
            item.setQuantity(source.getQuantity());
            item.setPurchasePriceAtDelivery(source.getPurchasePriceAtDelivery());
            item.setRetailPrice(source.getRetailPrice());
            items.add(item);
        }

        request.setItems(items);
        return request;
    }

    @Transactional
    public Delivery createDelivery(CreateDeliveryRequest request, User user) {

        // Проверка на основните данни.
        if (request.getInvoiceNumber() == null
                || request.getInvoiceNumber().isBlank()) {
            throw new IllegalArgumentException(
                    "Моля, въведете номер на фактурата."
            );
        }

        if (request.getInvoiceDate() == null) {
            throw new IllegalArgumentException(
                    "Моля, въведете дата на фактурата."
            );
        }

        if (request.getSupplierId() == null) {
            throw new IllegalArgumentException(
                    "Моля, изберете доставчик."
            );
        }

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new IllegalArgumentException(
                    "Доставката трябва да съдържа поне един продукт."
            );
        }

        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() ->
                        new IllegalArgumentException("Доставчикът не е намерен.")
                );

        List<Long> selectedProductIds = request.getItems().stream()
                .map(CreateDeliveryItemRequest::getProductId)
                .filter(id -> id != null)
                .toList();
        Map<Long, Product> preloadedProducts =
                productService.findProductsByIds(selectedProductIds);
        Map<String, Product> resolvedProducts = new HashMap<>();
        Map<Long, Product> productsToUpdate = new HashMap<>(preloadedProducts);
        Map<Long, Integer> stockChanges = new HashMap<>();
        Map<Long, BigDecimal> purchasePrices = new HashMap<>();
        Map<Long, BigDecimal> firstPurchasePricesForMissingOrderItems = new HashMap<>();

        LocalDateTime now = LocalDateTime.now();

        Delivery delivery = new Delivery();

        delivery.setInvoiceNumber(request.getInvoiceNumber().trim());
        delivery.setInvoiceDate(request.getInvoiceDate().atStartOfDay());
        delivery.setDocumentType( request.getDocumentType() != null
                        ? request.getDocumentType()
                        : DeliveryDocumentType.INVOICE);
        delivery.setSupplier(supplier);
        delivery.setCreatedOn(now);
        delivery.setCreatedBy(user);
        delivery.setNote(request.getNote());
        delivery.setUpdateProductPurchasePrices(request.isUpdateProductPurchasePrices());

        BigDecimal totalBeforeDiscount = BigDecimal.ZERO;

        // Първо проверяваме редовете и изчисляваме сумата преди отстъпката.
        for (CreateDeliveryItemRequest itemRequest : request.getItems()) {

            if (itemRequest.getQuantity() == null
                    || itemRequest.getQuantity() <= 0) {
                throw new IllegalArgumentException(
                        "Количеството трябва да бъде по-голямо от нула."
                );
            }

            BigDecimal purchasePrice = itemRequest.getPurchasePriceAtDelivery();

            if (purchasePrice == null
                    || purchasePrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Доставната цена трябва да бъде нула или положителна."
                );
            }

            BigDecimal itemTotal = purchasePrice.multiply(
                    BigDecimal.valueOf(itemRequest.getQuantity())
            );

            totalBeforeDiscount = totalBeforeDiscount.add(itemTotal);
        }

        totalBeforeDiscount = totalBeforeDiscount.setScale(2, RoundingMode.HALF_UP);

        Map<String, Product> importedProducts =
                productService.resolveImportedDeliveryProducts(request.getItems());

        // Определяме крайната сума и процента отстъпка.
        BigDecimal discountPercentage = request.getDiscountPercentage() != null
                ? request.getDiscountPercentage()
                : BigDecimal.ZERO;

        BigDecimal totalAmount;

        if (request.getTotalAmount() != null) {
            totalAmount = request.getTotalAmount().setScale(2, RoundingMode.HALF_UP);

            if (totalAmount.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Крайната сума не може да бъде отрицателна."
                );
            }

            if (totalBeforeDiscount.compareTo(BigDecimal.ZERO) > 0) {
                discountPercentage = totalBeforeDiscount
                        .subtract(totalAmount)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(totalBeforeDiscount, 2, RoundingMode.HALF_UP);
            } else if (totalAmount.compareTo(BigDecimal.ZERO) != 0) {
                throw new IllegalArgumentException(
                        "Крайната сума не може да бъде по-голяма от нула."
                );
            }

        } else {

            totalAmount = totalBeforeDiscount
                    .multiply(
                            BigDecimal.ONE.subtract(
                                    discountPercentage.divide(
                                            BigDecimal.valueOf(100), 6, RoundingMode.HALF_UP
                                    )
                            )
                    )
                    .setScale(2, RoundingMode.HALF_UP);
        }

        BigDecimal sign = delivery.getDocumentType() == DeliveryDocumentType.CREDIT_NOTE
                ? BigDecimal.valueOf(-1)
                : BigDecimal.ONE;

        delivery.setTotalBeforeDiscount(totalBeforeDiscount.multiply(sign));
        delivery.setDiscountPercentage(discountPercentage);
        delivery.setTotalAmount(totalAmount.multiply(sign));

        // Разпределяме отстъпката между редовете.
        List<DeliveryItem> itemsToPersist = new java.util.ArrayList<>(request.getItems().size());

        BigDecimal allocatedTotal = BigDecimal.ZERO;

        for (int i = 0; i < request.getItems().size(); i++) {

            CreateDeliveryItemRequest itemRequest = request.getItems().get(i);

            BigDecimal originalLineTotal = itemRequest.getPurchasePriceAtDelivery()
                    .multiply(BigDecimal.valueOf(itemRequest.getQuantity()));

            BigDecimal discountedLineTotal;

            if (i == request.getItems().size() - 1) {
                // Последният ред поема разликата от закръгляването.
                discountedLineTotal = totalAmount.subtract(allocatedTotal);
            } else if (totalBeforeDiscount.compareTo(BigDecimal.ZERO) > 0) {
                discountedLineTotal = originalLineTotal
                        .multiply(totalAmount)
                        .divide(totalBeforeDiscount, 2, RoundingMode.HALF_UP);

                allocatedTotal = allocatedTotal.add(discountedLineTotal);
            } else {
                discountedLineTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }

            BigDecimal actualPurchasePrice = discountedLineTotal
                    .divide(
                            BigDecimal.valueOf(itemRequest.getQuantity()),
                            2,
                            RoundingMode.HALF_UP
                    );

            Product product = itemRequest.getNewProductKey() != null
                    && itemRequest.getProductId() == null
                    ? importedProducts.get(itemRequest.getNewProductKey())
                    : productService.findOrCreateFromDelivery(itemRequest, preloadedProducts, resolvedProducts);
            if (product == null) {
                throw new IllegalArgumentException("Не беше намерен или създаден продукт от Excel импорта.");
            }

            DeliveryItem deliveryItem = new DeliveryItem();
            deliveryItem.setDelivery(delivery);
            deliveryItem.setProduct(product);
            deliveryItem.setQuantity(itemRequest.getQuantity());
            deliveryItem.setOriginalPurchasePriceAtDelivery(itemRequest.getPurchasePriceAtDelivery());
            deliveryItem.setPurchasePriceAtDelivery(actualPurchasePrice);
            deliveryItem.setCreatedOn(now);

            itemsToPersist.add(deliveryItem);

            productsToUpdate.put(product.getId(), product);

            int stockChange = getStockChange(
                    delivery.getDocumentType(),
                    itemRequest.getQuantity()
            );
            stockChanges.merge(product.getId(), stockChange, Integer::sum);

            if (request.isUpdateProductPurchasePrices()
                    && delivery.getDocumentType() == DeliveryDocumentType.INVOICE) {
                if (product.getPurchasePrice() == null) {
                    firstPurchasePricesForMissingOrderItems.putIfAbsent(
                            product.getId(), actualPurchasePrice);
                }
                purchasePrices.put(product.getId(), actualPurchasePrice);
            }
        }

        productService.applyDeliveryChanges(
                productsToUpdate,
                stockChanges,
                purchasePrices,
                firstPurchasePricesForMissingOrderItems
        );

        Delivery savedDelivery = deliveryRepository.saveAndFlush(delivery);
        insertDeliveryItemsInBatch(savedDelivery.getId(), itemsToPersist);

        activityLogService.log(
                ActivityAction.CREATE,
                "DELIVERY",
                savedDelivery.getId(),
                "Създадена доставка №"
                        + savedDelivery.getInvoiceNumber()
                        + " от доставчик "
                        + savedDelivery.getSupplier().getCompanyName()
        );

        return savedDelivery;
    }

    @Transactional
    public Page<Delivery> searchDeliveries(
            String search,
            LocalDate startDate,
            LocalDate endDate,
            Pageable pageable) {

        String searchPattern = search == null || search.isBlank()
                ? null
                : toCaseInsensitiveGlobPattern(search.trim());

        DateTimeFormatter dateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        String start = startDate != null
                ? startDate.atStartOfDay().format(dateTimeFormatter)
                : null;

        String end = endDate != null
                ? endDate.plusDays(1).atStartOfDay().format(dateTimeFormatter)
                : null;

        return deliveryRepository.searchDeliveries(
                searchPattern,
                start,
                end,
                pageable
        );
    }

    public Map<Long, Long> getDeliveryItemCounts(List<Delivery> deliveries) {
        if (deliveries == null || deliveries.isEmpty()) {
            return Map.of();
        }

        List<Long> deliveryIds = deliveries.stream()
                .map(Delivery::getId)
                .toList();

        Map<Long, Long> itemCounts = new HashMap<>();
        deliveryRepository.sumItemQuantitiesByDeliveryIds(deliveryIds)
                .forEach(row -> itemCounts.put(
                        (Long) row[0],
                        row[1] == null ? 0L : ((Number) row[1]).longValue()
                ));

        return itemCounts;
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
        });

        return pattern.append('*').toString();
    }

    @Transactional
    public List<Delivery> searchAllDeliveries(
            String search,
            LocalDate startDate,
            LocalDate endDate) {

        String normalizedSearch = search == null
                ? ""
                : search.trim().toLowerCase(Locale.forLanguageTag("bg"));

        LocalDateTime start = startDate != null
                ? startDate.atStartOfDay()
                : null;

        LocalDateTime end = endDate != null
                ? endDate.plusDays(1).atStartOfDay()
                : null;

        List<Delivery> deliveries =
                deliveryRepository.findAllForSearch(start, end);

        if (normalizedSearch.isEmpty()) {
            return deliveries;
        }

        return deliveries.stream()
                .filter(delivery -> {

                    String invoiceNumber = delivery.getInvoiceNumber() == null
                            ? ""
                            : delivery.getInvoiceNumber()
                            .toLowerCase(Locale.forLanguageTag("bg"));

                    String supplierName = delivery.getSupplier() == null
                            || delivery.getSupplier().getCompanyName() == null
                            ? ""
                            : delivery.getSupplier().getCompanyName()
                            .toLowerCase(Locale.forLanguageTag("bg"));

                    return invoiceNumber.contains(normalizedSearch)
                            || supplierName.contains(normalizedSearch);
                })
                .toList();
    }

    @Transactional
    public Delivery getDeliveryById(Long id) {
        return deliveryRepository.findById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Фактурата не е намерена."));
    }

    @Transactional
    public List<Delivery> getDeliveriesBySupplierId(Long supplierId) {
        return deliveryRepository.findBySupplier_Id(supplierId)
                .stream()
                .sorted((a, b) -> b.getInvoiceDate().compareTo(a.getInvoiceDate()))
                .toList();
    }

    @Transactional
    public CreateDeliveryRequest getDeliveryForEdit(Long id) {

        Delivery delivery = deliveryRepository.findByIdWithItemsAndProducts(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Фактурата не е намерена.")
                );

        CreateDeliveryRequest request = new CreateDeliveryRequest();

        request.setInvoiceNumber(delivery.getInvoiceNumber());
        request.setInvoiceDate(delivery.getInvoiceDate().toLocalDate());
        request.setDocumentType(delivery.getDocumentType());
        request.setSupplierId(delivery.getSupplier().getId());
        request.setNote(delivery.getNote());
        request.setDiscountPercentage(delivery.getDiscountPercentage());
        request.setTotalAmount(
                delivery.getTotalAmount() != null
                        ? delivery.getTotalAmount().abs()
                        : null);
        request.setUpdateProductPurchasePrices(delivery.isUpdateProductPurchasePrices());

        List<CreateDeliveryItemRequest> items = delivery.getItems().stream()
                .map(deliveryItem -> {
                    Product product = deliveryItem.getProduct();

                    CreateDeliveryItemRequest item = new CreateDeliveryItemRequest();

                    item.setProductId(product.getId());
                    item.setCategory(product.getCategory());
                    item.setBrand(product.getBrand());
                    item.setModel(product.getModel());
                    item.setBarcode(product.getBarcode());
                    item.setSizeOrDiameter(product.getSizeOrDiameter());
                    item.setSph(product.getSph());
                    item.setCyl(product.getCyl());
                    item.setAddPower(product.getAddPower());
                    item.setPrism(product.getPrism());
                    item.setQuantity(deliveryItem.getQuantity());
                    item.setPurchasePriceAtDelivery(deliveryItem.getOriginalPurchasePriceAtDelivery());

                    return item;
                })
                .toList();

        request.setItems(items);

        return request;
    }

    @Transactional
    public void updateDelivery(Long id, CreateDeliveryRequest request) {

        Delivery delivery = deliveryRepository.findByIdWithItemsAndProducts(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Фактурата не е намерена.")
                );

        if (request.getInvoiceNumber() == null
                || request.getInvoiceNumber().isBlank()) {
            throw new IllegalArgumentException("Моля, въведете номер на фактурата.");
        }

        if (request.getInvoiceDate() == null) {
            throw new IllegalArgumentException("Моля, въведете дата на фактурата.");
        }

        if (request.getSupplierId() == null) {
            throw new IllegalArgumentException("Моля, изберете доставчик.");
        }

        if (request.getItems() == null || request.getItems().isEmpty()) {
            throw new IllegalArgumentException(
                    "Доставката трябва да съдържа поне един продукт."
            );
        }

        Supplier supplier = supplierRepository.findById(request.getSupplierId())
                .orElseThrow(() ->
                        new IllegalArgumentException("Доставчикът не е намерен.")
                );

        List<Long> selectedProductIds = request.getItems().stream()
                .map(CreateDeliveryItemRequest::getProductId)
                .filter(productId -> productId != null)
                .toList();
        Map<Long, Product> preloadedProducts =
                productService.findProductsByIds(selectedProductIds);
        Map<String, Product> resolvedProducts = new HashMap<>();
        Map<Long, Product> productsToUpdate = new HashMap<>(preloadedProducts);
        Map<Long, Integer> stockChanges = new HashMap<>();
        Map<Long, BigDecimal> purchasePrices = new HashMap<>();
        Map<Long, BigDecimal> firstPurchasePricesForMissingOrderItems = new HashMap<>();

        // Връщаме старите количества в склада чрез общата промяна за продукта.
        for (DeliveryItem oldItem : delivery.getItems()) {
            Product oldProduct = oldItem.getProduct();
            productsToUpdate.put(oldProduct.getId(), oldProduct);

            int stockChange = getStockChange(
                    delivery.getDocumentType(),
                    oldItem.getQuantity()
            );
            stockChanges.merge(oldProduct.getId(), -stockChange, Integer::sum);
        }

        BigDecimal totalBeforeDiscount = BigDecimal.ZERO;

        // Проверяваме новите редове и изчисляваме сумата преди отстъпката.
        for (CreateDeliveryItemRequest itemRequest : request.getItems()) {

            if (itemRequest.getQuantity() == null
                    || itemRequest.getQuantity() <= 0) {
                throw new IllegalArgumentException(
                        "Количеството трябва да бъде по-голямо от нула."
                );
            }

            BigDecimal purchasePrice = itemRequest.getPurchasePriceAtDelivery();

            if (purchasePrice == null
                    || purchasePrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Доставната цена трябва да бъде нула или положителна."
                );
            }

            totalBeforeDiscount = totalBeforeDiscount.add(
                    purchasePrice.multiply(
                            BigDecimal.valueOf(itemRequest.getQuantity())
                    )
            );
        }

        totalBeforeDiscount = totalBeforeDiscount.setScale(2, RoundingMode.HALF_UP);

        Map<String, Product> importedProducts =
                productService.resolveImportedDeliveryProducts(request.getItems());

        BigDecimal discountPercentage = request.getDiscountPercentage() != null
                ? request.getDiscountPercentage()
                : BigDecimal.ZERO;

        BigDecimal totalAmount;

        if (request.getTotalAmount() != null) {

            totalAmount = request.getTotalAmount()
                    .setScale(2, RoundingMode.HALF_UP);

            if (totalAmount.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Крайната сума не може да бъде отрицателна."
                );
            }

            if (totalBeforeDiscount.compareTo(BigDecimal.ZERO) > 0) {
                discountPercentage = totalBeforeDiscount
                        .subtract(totalAmount)
                        .multiply(BigDecimal.valueOf(100))
                        .divide(totalBeforeDiscount, 2, RoundingMode.HALF_UP);

            } else if (totalAmount.compareTo(BigDecimal.ZERO) != 0) {
                throw new IllegalArgumentException(
                        "Крайната сума не може да бъде по-голяма от нула."
                );
            }

        } else {

            totalAmount = totalBeforeDiscount
                    .multiply(
                            BigDecimal.ONE.subtract(
                                    discountPercentage.divide(
                                            BigDecimal.valueOf(100),
                                            6,
                                            RoundingMode.HALF_UP
                                    )
                            )
                    )
                    .setScale(2, RoundingMode.HALF_UP);
        }

        // Обновяваме самата доставка, без да променяме нейното ID.
        delivery.setInvoiceNumber(request.getInvoiceNumber().trim());
        delivery.setInvoiceDate(request.getInvoiceDate().atStartOfDay());
        delivery.setDocumentType(request.getDocumentType() != null
                        ? request.getDocumentType()
                        : DeliveryDocumentType.INVOICE);
        delivery.setSupplier(supplier);
        delivery.setNote(request.getNote());
        BigDecimal sign = delivery.getDocumentType() == DeliveryDocumentType.CREDIT_NOTE
                ? BigDecimal.valueOf(-1)
                : BigDecimal.ONE;
        delivery.setTotalBeforeDiscount(totalBeforeDiscount.multiply(sign));
        delivery.setDiscountPercentage(discountPercentage);
        delivery.setTotalAmount(totalAmount.multiply(sign));
        delivery.setUpdateProductPurchasePrices(request.isUpdateProductPurchasePrices()
                        && delivery.getDocumentType() == DeliveryDocumentType.INVOICE);
        delivery.setUpdatedOn(LocalDateTime.now());

        // Премахваме старите редове с една SQL операция вместо хиляди отделни DELETE заявки.
        jdbcTemplate.update("DELETE FROM delivery_items WHERE delivery_id = ?", id);

        // Добавяме новите редове и количествата.
        List<DeliveryItem> itemsToPersist = new java.util.ArrayList<>(request.getItems().size());
        BigDecimal allocatedTotal = BigDecimal.ZERO;
        LocalDateTime now = LocalDateTime.now();

        for (int i = 0; i < request.getItems().size(); i++) {

            CreateDeliveryItemRequest itemRequest = request.getItems().get(i);

            BigDecimal originalLineTotal = itemRequest.getPurchasePriceAtDelivery()
                    .multiply(BigDecimal.valueOf(itemRequest.getQuantity()));

            BigDecimal discountedLineTotal;

            if (i == request.getItems().size() - 1) {

                discountedLineTotal = totalAmount.subtract(allocatedTotal);

            } else if (totalBeforeDiscount.compareTo(BigDecimal.ZERO) > 0) {

                discountedLineTotal = originalLineTotal
                        .multiply(totalAmount)
                        .divide(totalBeforeDiscount, 2, RoundingMode.HALF_UP);

                allocatedTotal = allocatedTotal.add(discountedLineTotal);

            } else {

                discountedLineTotal = BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
            }

            BigDecimal actualPurchasePrice = discountedLineTotal
                    .divide(
                            BigDecimal.valueOf(itemRequest.getQuantity()),
                            2,
                            RoundingMode.HALF_UP
                    );

            Product product = itemRequest.getNewProductKey() != null
                    && itemRequest.getProductId() == null
                    ? importedProducts.get(itemRequest.getNewProductKey())
                    : productService.findOrCreateFromDelivery(itemRequest, preloadedProducts, resolvedProducts);
            if (product == null) {
                throw new IllegalArgumentException("Не беше намерен или създаден продукт от Excel импорта.");
            }

            DeliveryItem deliveryItem = new DeliveryItem();
            deliveryItem.setDelivery(delivery);
            deliveryItem.setProduct(product);
            deliveryItem.setQuantity(itemRequest.getQuantity());
            deliveryItem.setOriginalPurchasePriceAtDelivery(itemRequest.getPurchasePriceAtDelivery());
            deliveryItem.setPurchasePriceAtDelivery(actualPurchasePrice);
            deliveryItem.setCreatedOn(now);
            itemsToPersist.add(deliveryItem);

            productsToUpdate.put(product.getId(), product);

            int stockChange = getStockChange(
                    delivery.getDocumentType(),
                    itemRequest.getQuantity()
            );
            stockChanges.merge(product.getId(), stockChange, Integer::sum);

            if (request.isUpdateProductPurchasePrices()
                    && delivery.getDocumentType() == DeliveryDocumentType.INVOICE) {
                if (product.getPurchasePrice() == null) {
                    firstPurchasePricesForMissingOrderItems.putIfAbsent(
                            product.getId(), actualPurchasePrice);
                }
                purchasePrices.put(product.getId(), actualPurchasePrice);
            }
        }

        productService.applyDeliveryChanges(
                productsToUpdate,
                stockChanges,
                purchasePrices,
                firstPurchasePricesForMissingOrderItems
        );

        deliveryRepository.flush();
        insertDeliveryItemsInBatch(id, itemsToPersist);

        activityLogService.log(
                ActivityAction.UPDATE,
                "DELIVERY",
                delivery.getId(),
                "Редактирана доставка №"
                        + delivery.getInvoiceNumber()
                        + " от доставчик "
                        + delivery.getSupplier().getCompanyName()
        );
    }

    private void insertDeliveryItemsInBatch(
            Long deliveryId,
            List<DeliveryItem> items) {

        if (items.isEmpty()) {
            return;
        }

        String sql = """
                INSERT INTO delivery_items (
                    delivery_id, product_id, quantity, purchase_price_at_delivery,
                    original_purchase_price_at_delivery, created_on, updated_on
                ) VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int index) throws SQLException {
                DeliveryItem item = items.get(index);
                ps.setLong(1, deliveryId);
                ps.setLong(2, item.getProduct().getId());
                ps.setInt(3, item.getQuantity());
                ps.setBigDecimal(4, item.getPurchasePriceAtDelivery());
                ps.setBigDecimal(5, item.getOriginalPurchasePriceAtDelivery());
                ps.setString(6, item.getCreatedOn().format(formatter));
                ps.setString(7, item.getUpdatedOn() == null
                        ? null
                        : item.getUpdatedOn().format(formatter));
            }

            @Override
            public int getBatchSize() {
                return items.size();
            }
        });
    }

    private int getStockChange(DeliveryDocumentType documentType, int quantity) {
        return documentType == DeliveryDocumentType.CREDIT_NOTE
                ? -quantity
                : quantity;
    }
}
