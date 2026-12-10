package com.opticsappbg.opticsapp.product.service;


import com.opticsappbg.opticsapp.delivery.repository.DeliveryItemRepository;
import com.opticsappbg.opticsapp.order.model.Order;
import com.opticsappbg.opticsapp.order.model.OrderItem;
import com.opticsappbg.opticsapp.order.repository.OrderItemRepository;
import com.opticsappbg.opticsapp.order.service.OrderPricingService;
import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.repository.ProductRepository;
import com.opticsappbg.opticsapp.product.repository.StockAdjustmentRepository;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryItemRequest;
import com.opticsappbg.opticsapp.web.dto.CreateOrderItemRequest;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreviewItem;
import com.opticsappbg.opticsapp.web.dto.ProductListFilterRequest;
import com.opticsappbg.opticsapp.activity.model.ActivityAction;
import com.opticsappbg.opticsapp.activity.service.ActivityLogService;

import jakarta.transaction.Transactional;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.core.PreparedStatementCallback;




import java.util.*;

import java.math.BigDecimal;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final JdbcTemplate jdbcTemplate;
    private final OrderItemRepository orderItemRepository;
    private final OrderPricingService orderPricingService;
    private final DeliveryItemRepository deliveryItemRepository;
    private final StockAdjustmentRepository stockAdjustmentRepository;
    private final ActivityLogService activityLogService;

    @Transactional
    public Product findOrCreate(CreateOrderItemRequest req) {

        String barcode = req.getBarcode() != null
                ? req.getBarcode().trim()
                : null;

        if (barcode != null && barcode.isEmpty()) {
            barcode = null;
        }

        if (req.getProductId() != null) {

            Product selectedProduct = productRepository.findById(req.getProductId())
                    .orElseThrow(() ->
                            new IllegalArgumentException(
                                    "Избраният продукт не съществува."
                            )
                    );

            boolean sameCharacteristics =
                    selectedProduct.getCategory() == req.getCategory()
                            && selectedProduct.getBrand().equals(req.getBrand())
                            && selectedProduct.getModel().equals(req.getModel())
                            && selectedProduct.getSph().compareTo(req.getSph()) == 0
                            && selectedProduct.getCyl().compareTo(req.getCyl()) == 0
                            && selectedProduct.getAddPower().compareTo(req.getAddPower()) == 0
                            && selectedProduct.getPrism().compareTo(req.getPrism()) == 0;

            if (sameCharacteristics) {
                if (java.util.Objects.equals(
                        selectedProduct.getBarcode(),
                        barcode
                )) {
                    return selectedProduct;
                }
            }

            if (java.util.Objects.equals(
                    selectedProduct.getBarcode(),
                    barcode
            )) {
                barcode = null;
            }
        }

        if (barcode != null) {

            Optional<Product> productWithBarcode =
                    productRepository.findByBarcode(barcode);

            if (productWithBarcode.isPresent()) {

                Optional<Product> exactProduct =
                        productRepository.findExactProduct(
                                req.getCategory(),
                                req.getBrand(),
                                req.getModel(),
                                barcode,
                                req.getSizeOrDiameter(),
                                req.getSph(),
                                req.getCyl(),
                                req.getAddPower(),
                                req.getPrism()
                        );

                if (exactProduct.isPresent()) {
                    return exactProduct.get();
                }

                throw new IllegalArgumentException(
                        "Баркодът " + barcode +
                                " вече се използва за друг продукт."
                );
            }

            List<Product> matchingProducts =
                    productRepository.findProductsByCharacteristicsWithoutSize(
                            req.getCategory(),
                            req.getBrand(),
                            req.getModel(),
                            req.getSph(),
                            req.getCyl(),
                            req.getAddPower(),
                            req.getPrism()
                    );

            if (!matchingProducts.isEmpty()) {
                throw new IllegalArgumentException(
                        describeDuplicateProducts(matchingProducts));
            }

            return createProductFromRequest(req, barcode);
        }

        List<Product> products =
                productRepository.findProductsByCharacteristicsWithoutSize(
                        req.getCategory(),
                        req.getBrand(),
                        req.getModel(),
                        req.getSph(),
                        req.getCyl(),
                        req.getAddPower(),
                        req.getPrism()
                );

        if (products.isEmpty()) {
            return createProductFromRequest(req, null);
        }

        if (products.size() == 1) {
            return products.get(0);
        }

        throw new IllegalArgumentException(
                "Намерени са няколко продукта с тези характеристики. " +
                        "Моля, изберете продукт чрез баркода."
        );
    }

    @Transactional
    public Map<Long, Product> findProductsByIds(Collection<Long> productIds) {
        if (productIds == null || productIds.isEmpty()) {
            return Map.of();
        }

        List<Long> ids = productIds.stream()
                .filter(Objects::nonNull)
                .distinct()
                .toList();

        Map<Long, Product> productsById = new HashMap<>();
        // Малки групи избягват прекалено голям IN параметърен списък при SQLite.
        final int batchSize = 500;
        for (int start = 0; start < ids.size(); start += batchSize) {
            int end = Math.min(start + batchSize, ids.size());
            productRepository.findAllById(ids.subList(start, end))
                    .forEach(product -> productsById.put(product.getId(), product));
        }
        return productsById;
    }

    @Transactional
    public Product findOrCreateFromDelivery(
            CreateDeliveryItemRequest req,
            Map<Long, Product> preloadedProducts,
            Map<String, Product> resolvedProducts) {

        if (req.getProductId() != null) {
            Product product = preloadedProducts.get(req.getProductId());
            if (product == null) {
                throw new IllegalArgumentException("Избраният продукт не съществува.");
            }
            return product;
        }

        String cacheKey = deliveryMatchCacheKey(req);
        Product cached = resolvedProducts.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        Product resolved = findOrCreateFromDelivery(req);
        resolvedProducts.put(cacheKey, resolved);
        return resolved;
    }

    private String deliveryMatchCacheKey(CreateDeliveryItemRequest req) {
        return String.join("\u001F",
                Objects.toString(req.getCategory(), ""),
                Objects.toString(req.getBrand(), ""),
                Objects.toString(req.getModel(), ""),
                Objects.toString(req.getBarcode() == null ? null : req.getBarcode().trim(), ""),
                Objects.toString(req.getSizeOrDiameter(), ""),
                normalizedDeliveryNumber(req.getSph()),
                normalizedDeliveryNumber(req.getCyl()),
                normalizedDeliveryNumber(req.getAddPower()),
                normalizedDeliveryNumber(req.getPrism())
        );
    }

    private String normalizedDeliveryNumber(BigDecimal value) {
        return value == null ? "0" : value.stripTrailingZeros().toPlainString();
    }

    @Transactional
    public Product findOrCreateFromDelivery(CreateDeliveryItemRequest req) {

        // Ако е избран съществуващ продукт, използваме него.
        if (req.getProductId() != null) {
            return productRepository.findById(req.getProductId())
                    .orElseThrow(() ->
                            new IllegalArgumentException(
                                    "Избраният продукт не съществува."
                            )
                    );
        }

        String barcode = req.getBarcode() != null
                ? req.getBarcode().trim()
                : null;

        if (barcode != null && barcode.isEmpty()) {
            barcode = null;
        }

        BigDecimal sph = req.getSph() != null
                ? req.getSph() : BigDecimal.ZERO;

        BigDecimal cyl = req.getCyl() != null
                ? req.getCyl() : BigDecimal.ZERO;

        BigDecimal addPower = req.getAddPower() != null
                ? req.getAddPower() : BigDecimal.ZERO;

        BigDecimal prism = req.getPrism() != null
                ? req.getPrism() : BigDecimal.ZERO;

        // Една заявка проверява едновременно баркода и характеристиките.
        // Това запазва проверките за дубликати, но избягва две SELECT заявки
        // за всеки нов ред от голяма доставка.
        List<Product> candidates = productRepository.findDeliveryCandidates(
                barcode,
                req.getCategory(),
                req.getBrand(),
                req.getModel(),
                req.getSizeOrDiameter(),
                sph,
                cyl,
                addPower,
                prism
        );

        if (barcode != null) {
            Product productWithBarcode = null;

            for (Product candidate : candidates) {
                if (Objects.equals(candidate.getBarcode(), barcode)) {
                    productWithBarcode = candidate;
                    break;
                }
            }

            if (productWithBarcode != null) {
                Product existing = productWithBarcode;
                if (matchesDeliveryCharacteristics(
                        existing, req, sph, cyl, addPower, prism)) {
                    return existing;
                }

                throw new IllegalArgumentException(
                        "Баркодът " + barcode +
                                " вече се използва за друг продукт."
                );
            }
        }

        List<Product> matchingProducts = candidates.stream()
                .filter(product -> matchesDeliveryCharacteristics(
                        product, req, sph, cyl, addPower, prism))
                .toList();

        if (matchingProducts.size() == 1) {
            return matchingProducts.get(0);
        }

        if (matchingProducts.size() > 1) {
            throw new IllegalArgumentException(
                    describeDuplicateProducts(matchingProducts)
            );
        }

        // Ако продуктът не съществува, създаваме нов.
        if (req.getCategory() == null
                || req.getBrand() == null || req.getBrand().isBlank()
                || req.getModel() == null || req.getModel().isBlank()) {

            throw new IllegalArgumentException(
                    "Моля, въведете категория, бранд и модел на продукта."
            );
        }

        Product newProduct = new Product();

        newProduct.setCategory(req.getCategory());
        newProduct.setBrand(req.getBrand().trim());
        newProduct.setModel(req.getModel().trim());
        newProduct.setBarcode(barcode);
        newProduct.setSizeOrDiameter(req.getSizeOrDiameter());

        newProduct.setSph(sph);
        newProduct.setCyl(cyl);
        newProduct.setAddPower(addPower);
        newProduct.setPrism(prism);

        newProduct.setQuantity(0);
        newProduct.setPurchasePrice(null);

        BigDecimal retailPrice = req.getRetailPrice() != null
                ? req.getRetailPrice()
                : BigDecimal.ZERO;

        if (retailPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Цената на дребно не може да бъде отрицателна."
            );
        }

        newProduct.setRetailPrice(retailPrice);
        newProduct.setCreatedOn(java.time.LocalDateTime.now());

        Product savedProduct = productRepository.save(newProduct);

        // Новите продукти, създадени като редове в доставка, се покриват
        // от общия лог за самия документ в DeliveryService.
        // Самостоятелното създаване на продукти продължава да се логва.

        return savedProduct;
    }

    private boolean matchesDeliveryCharacteristics(
            Product product,
            CreateDeliveryItemRequest req,
            BigDecimal sph,
            BigDecimal cyl,
            BigDecimal addPower,
            BigDecimal prism) {
        return product.getCategory() == req.getCategory()
                && Objects.equals(product.getBrand(), req.getBrand())
                && Objects.equals(product.getModel(), req.getModel())
                && Objects.equals(product.getSizeOrDiameter(), req.getSizeOrDiameter())
                && sameNumber(product.getSph(), sph)
                && sameNumber(product.getCyl(), cyl)
                && sameNumber(product.getAddPower(), addPower)
                && sameNumber(product.getPrism(), prism);
    }

    private boolean sameNumber(BigDecimal first, BigDecimal second) {
        return first != null && second != null && first.compareTo(second) == 0;
    }

    private Product createProductFromRequest(
            CreateOrderItemRequest req,
            String barcode) {

        Product newProduct = new Product();

        newProduct.setCategory(req.getCategory());
        newProduct.setBarcode(barcode);
        newProduct.setBrand(req.getBrand());
        newProduct.setModel(req.getModel());
        newProduct.setSizeOrDiameter(req.getSizeOrDiameter());

        newProduct.setSph(req.getSph());
        newProduct.setCyl(req.getCyl());
        newProduct.setAddPower(req.getAddPower());
        newProduct.setPrism(req.getPrism());

        newProduct.setCreatedOn(java.time.LocalDateTime.now());
        newProduct.setPurchasePrice(null);
        newProduct.setQuantity(0);
        newProduct.setRetailPrice(req.getSalePriceAtSale());

        Product savedProduct = productRepository.save(newProduct);

        activityLogService.log(
                ActivityAction.CREATE,
                "PRODUCT",
                savedProduct.getId(),
                "Създаден продукт: " + describeProduct(savedProduct)
        );

        return savedProduct;
    }

    public List<Product> findProductsByCharacteristics(CreateOrderItemRequest req) {

        return productRepository.findProductsByCharacteristicsWithoutSize(
                req.getCategory(),
                req.getBrand(),
                req.getModel(),
                req.getSph(),
                req.getCyl(),
                req.getAddPower(),
                req.getPrism()
        );
    }

    public List<Product> findProductsByCharacteristics(CreateDeliveryItemRequest req) {

        return productRepository.findProductsByCharacteristics(
                req.getCategory(),
                req.getBrand(),
                req.getModel(),
                req.getSizeOrDiameter(),
                req.getSph() != null ? req.getSph() : BigDecimal.ZERO,
                req.getCyl() != null ? req.getCyl() : BigDecimal.ZERO,
                req.getAddPower() != null ? req.getAddPower() : BigDecimal.ZERO,
                req.getPrism() != null ? req.getPrism() : BigDecimal.ZERO
        );
    }

    public List<Product> getAllProducts() {
        return productRepository.findAll();
    }

    public List<String> getBrandSuggestions(String query, String category) {
        if (query == null || query.isBlank() || category == null || category.isBlank()) {
            return List.of();
        }

        return productRepository.findDistinctBrandsContaining(
                toCaseInsensitiveGlobPattern(query.trim()),
                normalizeCategoryFilter(category)
        );
    }

    public List<String> getModelSuggestions(
            String query,
            String category,
            String brand) {
        if (query == null || query.isBlank()
                || category == null || category.isBlank()
                || brand == null || brand.isBlank()) {
            return List.of();
        }

        return productRepository.findDistinctModelsContaining(
                toCaseInsensitiveGlobPattern(query.trim()),
                normalizeCategoryFilter(category),
                cleanFilter(brand)
        );
    }

    public List<String> getStocktakeModelSuggestions(
            String query,
            String category,
            String brand) {
        if (query == null || query.isBlank()) {
            return List.of();
        }

        return productRepository.findDistinctModelsContaining(
                toCaseInsensitiveGlobPattern(query.trim()),
                normalizeCategoryFilter(category),
                cleanFilter(brand)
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

    public List<String> getBrandNamesForCategory(String category) {
        return productRepository.findDistinctBrandsByCategory(
                normalizeCategoryFilter(category)
        );
    }

    private String normalizeCategoryFilter(String category) {
        if (category == null || category.isBlank()) {
            return "";
        }

        return Arrays.stream(com.opticsappbg.opticsapp.product.model.ProductCategory.values())
                .filter(value -> value.getDisplayName().equals(category)
                        || value.name().equals(category))
                .map(Enum::name)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Невалидна категория."));
    }

    public boolean isPlanQuickSearch(String search) {
        return search != null && search.trim().equalsIgnoreCase("plan");
    }

    public List<Product> getProductsForPlanQuickSearch(
            ProductListFilterRequest filter, int offset, int limit) {
        ListFilterValues values = toListFilterValues(filter);
        return productRepository.findPlanZeroSphereProducts(values.stockFilter(), limit, offset);
    }

    public long countProductsForPlanQuickSearch(ProductListFilterRequest filter) {
        ListFilterValues values = toListFilterValues(filter);
        return productRepository.countPlanZeroSphereProducts(values.stockFilter());
    }

    public long[] countStockGroupsForPlanQuickSearch(ProductListFilterRequest filter) {
        ListFilterValues values = toListFilterValues(filter);
        List<Object[]> rows = productRepository.countPlanZeroSphereStockGroups(values.stockFilter());
        if (rows == null || rows.isEmpty() || rows.get(0) == null) return new long[]{0, 0};
        Object[] result = rows.get(0);
        return new long[]{
                result.length > 0 && result[0] != null ? ((Number) result[0]).longValue() : 0,
                result.length > 1 && result[1] != null ? ((Number) result[1]).longValue() : 0
        };
    }
    public boolean isExactNumericSearch(String search) {
        return search != null && search.trim().matches("-?\\d+[.,]\\d{2}");
    }

    private BigDecimal toExactNumericSearchValue(String search) {
        if (!isExactNumericSearch(search)) {
            throw new IllegalArgumentException("Невалидна числова стойност за търсене.");
        }
        return new BigDecimal(search.trim().replace(',', '.'));
    }

    public List<Product> getProductsForNumericQuickSearch(
            ProductListFilterRequest filter, int offset, int limit) {
        ListFilterValues values = toListFilterValues(filter);
        return productRepository.findProductsByExactNumericLensValue(
                values.stockFilter(), toExactNumericSearchValue(values.search()),
                limit, offset);
    }

    public long countProductsForNumericQuickSearch(ProductListFilterRequest filter) {
        ListFilterValues values = toListFilterValues(filter);
        return productRepository.countProductsByExactNumericLensValue(
                values.stockFilter(), toExactNumericSearchValue(values.search()));
    }

    public long[] countStockGroupsForNumericQuickSearch(ProductListFilterRequest filter) {
        ListFilterValues values = toListFilterValues(filter);
        List<Object[]> rows = productRepository.countStockGroupsByExactNumericLensValue(
                values.stockFilter(), toExactNumericSearchValue(values.search()));
        if (rows == null || rows.isEmpty() || rows.get(0) == null) return new long[]{0, 0};
        Object[] result = rows.get(0);
        return new long[]{
                result.length > 0 && result[0] != null ? ((Number) result[0]).longValue() : 0,
                result.length > 1 && result[1] != null ? ((Number) result[1]).longValue() : 0
        };
    }

    public List<Product> getProductsForQuickSearch(
            ProductListFilterRequest filter, int offset, int limit) {
        ListFilterValues values = toListFilterValues(filter);
        boolean planSearch = isPlanQuickSearch(values.search());
        BigDecimal numericValue = !planSearch && isExactNumericSearch(values.search())
                ? toExactNumericSearchValue(values.search())
                : null;
        return productRepository.findProductsForQuickSearch(
                values.stockFilter(), values.category(), values.brand(), values.model(),
                values.sph(), values.cyl(), values.addPower(), values.search(),
                numericValue, planSearch, limit, offset);
    }

    public long countProductsForQuickSearch(ProductListFilterRequest filter) {
        ListFilterValues values = toListFilterValues(filter);
        boolean planSearch = isPlanQuickSearch(values.search());
        BigDecimal numericValue = !planSearch && isExactNumericSearch(values.search())
                ? toExactNumericSearchValue(values.search())
                : null;
        return productRepository.countProductsForQuickSearch(
                values.stockFilter(), values.category(), values.brand(), values.model(),
                values.sph(), values.cyl(), values.addPower(), values.search(),
                numericValue, planSearch);
    }

    public StocktakeProductSearchResult searchProductsForStocktake(
            ProductListFilterRequest filter,
            int requestedPage) {

        int pageSize = 100;
        boolean quickSearch = filter.search() != null && !filter.search().isBlank();
        long total = quickSearch
                ? countProductsForQuickSearch(filter)
                : countProductsForList(filter);

        int lastPage = total == 0
                ? 0
                : (int) Math.min((total - 1) / pageSize, Integer.MAX_VALUE / pageSize);
        int page = Math.min(Math.max(requestedPage, 0), lastPage);
        int offset = page * pageSize;

        List<Product> products = quickSearch
                ? getProductsForQuickSearch(filter, offset, pageSize)
                : getProductsForList(filter, offset, pageSize);

        return new StocktakeProductSearchResult(products, total, page, pageSize);
    }

    public record StocktakeProductSearchResult(
            List<Product> products,
            long total,
            int page,
            int pageSize) {
    }

    public ProductListSearchResult getProductListSearchResult(
            ProductListFilterRequest filter,
            int offset,
            int limit,
            boolean quickSearch) {

        int safeOffset = Math.max(0, offset);
        int safeLimit = Math.max(1, Math.min(limit, 500));

        boolean planQuickSearch = quickSearch && isPlanQuickSearch(filter.search());
        boolean exactNumericQuickSearch = quickSearch
                && !planQuickSearch
                && isExactNumericSearch(filter.search());

        List<Product> products;
        long total;
        long[] stockCounts;

        if (planQuickSearch) {
            products = getProductsForPlanQuickSearch(filter, safeOffset, safeLimit);
            total = countProductsForPlanQuickSearch(filter);
            stockCounts = countStockGroupsForPlanQuickSearch(filter);
        } else if (exactNumericQuickSearch) {
            products = getProductsForNumericQuickSearch(filter, safeOffset, safeLimit);
            total = countProductsForNumericQuickSearch(filter);
            stockCounts = countStockGroupsForNumericQuickSearch(filter);
        } else {
            products = getProductsForList(filter, safeOffset, safeLimit);
            total = countProductsForList(filter);
            stockCounts = countStockGroupsForList(filter);
        }

        return new ProductListSearchResult(
                products,
                total,
                stockCounts[0],
                stockCounts[1],
                safeOffset + products.size() < total
        );
    }

    public record ProductListSearchResult(
            List<Product> products,
            long total,
            long inStockCount,
            long outOfStockCount,
            boolean hasMore) {
    }

    public List<Product> getProductsForList(
            ProductListFilterRequest filter,
            int offset,
            int limit) {
        return queryProductsForList(filter, offset, limit);
    }

    public List<Product> getAllFilteredProducts(ProductListFilterRequest filter) {
        return queryProductsForList(filter, 0, Integer.MAX_VALUE);
    }

    public List<Product> getAllFilteredQuickSearchProducts(ProductListFilterRequest filter) {
        return getProductsForQuickSearch(filter, 0, Integer.MAX_VALUE);
    }

    public long countProductsForList(ProductListFilterRequest filter) {
        ListFilterValues values = toListFilterValues(filter);
        return productRepository.countProductsForList(
                values.stockFilter(), values.category(), values.brand(),
                values.model(), values.sph(), values.cyl(),
                values.addPower(), values.search()
        );
    }

    public long[] countStockGroupsForList(ProductListFilterRequest filter) {
        ListFilterValues values = toListFilterValues(filter);
        List<Object[]> rows = productRepository.countStockGroupsForList(
                values.stockFilter(), values.category(), values.brand(),
                values.model(), values.sph(), values.cyl(),
                values.addPower(), values.search()
        );

        if (rows == null || rows.isEmpty() || rows.get(0) == null) {
            return new long[]{0, 0};
        }

        Object[] result = rows.get(0);
        return new long[]{
                result.length > 0 && result[0] != null
                        ? ((Number) result[0]).longValue() : 0,
                result.length > 1 && result[1] != null
                        ? ((Number) result[1]).longValue() : 0
        };
    }

    private List<Product> queryProductsForList(
            ProductListFilterRequest filter,
            int offset,
            int limit) {
        ListFilterValues values = toListFilterValues(filter);
        return productRepository.findProductsForList(
                values.stockFilter(), values.category(), values.brand(),
                values.model(), values.sph(), values.cyl(),
                values.addPower(), values.search(), limit, offset
        );
    }

    private ListFilterValues toListFilterValues(ProductListFilterRequest filter) {
        if (filter == null || filter.stockFilter() == null
                || !List.of("all", "non-zero", "in-stock", "zero-stock", "negative-stock")
                .contains(filter.stockFilter())) {
            throw new IllegalArgumentException("Избери валидна група наличности.");
        }

        String category = "";
        if (filter.category() != null && !filter.category().isBlank()) {
            category = Arrays.stream(com.opticsappbg.opticsapp.product.model.ProductCategory.values())
                    .filter(value -> value.getDisplayName().equals(filter.category())
                            || value.name().equals(filter.category()))
                    .map(Enum::name)
                    .findFirst()
                    .orElseThrow(() -> new IllegalArgumentException("Невалидна категория."));
        }

        return new ListFilterValues(
                filter.stockFilter(),
                category,
                cleanFilter(filter.brand()),
                cleanFilter(filter.model()),
                parseNumericFilter(filter.sph(), "SPH"),
                parseNumericFilter(filter.cyl(), "CYL"),
                parseNumericFilter(filter.addPower(), "ADD"),
                cleanFilter(filter.search())
        );
    }

    private String cleanFilter(String value) {
        return value == null ? "" : value.trim();
    }

    private BigDecimal parseNumericFilter(String value, String label) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return new BigDecimal(value.trim().replace(',', '.'));
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("Невалидна стойност за " + label + ".");
        }
    }

    private record ListFilterValues(
            String stockFilter,
            String category,
            String brand,
            String model,
            BigDecimal sph,
            BigDecimal cyl,
            BigDecimal addPower,
            String search
    ) {
    }

    public List<Product> getProductsByStockFilter(String stockFilter) {
        return switch (stockFilter) {
            case "all" -> productRepository.findAll();
            case "non-zero" -> productRepository.findByQuantityNot(0);
            case "in-stock" -> productRepository.findByQuantityGreaterThan(0);
            case "zero-stock" -> productRepository.findByQuantityIsNullOrQuantity(0);
            case "negative-stock" -> productRepository.findByQuantityLessThan(0);
            default -> List.of();
        };
    }

    @Transactional
    public Product getProductById(Long productId) {
        return productRepository.findById(productId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Продуктът не е намерен.")
                );
    }

    @Transactional
    public void deleteProduct(Long productId) {

        Product product = getProductById(productId);

        if (product.getQuantity() == null || product.getQuantity() != 0) {
            throw new IllegalArgumentException(
                    "Продуктът не може да бъде изтрит, защото наличността му не е нула."
            );
        }

        boolean usedInOrders =
                orderItemRepository.existsByProduct_Id(productId);

        boolean usedInDeliveries =
                deliveryItemRepository.existsByProduct_Id(productId);

        boolean usedInAdjustments =
                stockAdjustmentRepository.existsByProduct_Id(productId);

        if (usedInOrders || usedInDeliveries || usedInAdjustments) {
            throw new IllegalArgumentException(
                    "Продуктът не може да бъде изтрит, защото участва в документи."
            );
        }

        activityLogService.log(
                ActivityAction.DELETE,
                "PRODUCT",
                product.getId(),
                "Изтрит продукт: " + describeProduct(product)
        );

        productRepository.delete(product);
    }

    @Transactional
    public Product createProduct(Product product) {
        product.setId(null);

        // Проверка дали изобщо са въведени данни за продукта
        if (product.getCategory() == null
                && isBlank(product.getBrand())
                && isBlank(product.getModel())
                && isBlank(product.getBarcode())
                && isBlank(product.getSizeOrDiameter())
                && product.getRetailPrice() == null) {

            throw new IllegalArgumentException(
                    "Не са въведени данни за продукта. Моля, попълнете формата."
            );
        }

        // Задължителни данни за идентифициране на продукта
        if (product.getCategory() == null) {
            throw new IllegalArgumentException(
                    "Моля, изберете категория на продукта."
            );
        }

        if (isBlank(product.getBrand())) {
            throw new IllegalArgumentException(
                    "Моля, въведете бранд на продукта."
            );
        }

        if (isBlank(product.getModel())) {
            throw new IllegalArgumentException(
                    "Моля, въведете модел на продукта."
            );
        }

        if (product.getRetailPrice() == null) {
            throw new IllegalArgumentException(
                    "Моля, въведете цена на дребно на продукта."
            );
        }

        if (product.getRetailPrice().compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Цената на дребно не може да бъде отрицателна."
            );
        }

        validateProductIdentity(product, null);

        product.setQuantity(0);

        if (product.getCreatedOn() == null) {
            product.setCreatedOn(java.time.LocalDateTime.now());
        }

        Product savedProduct = productRepository.save(product);

        activityLogService.log(
                ActivityAction.CREATE,
                "PRODUCT",
                savedProduct.getId(),
                "Създаден продукт: " + describeProduct(savedProduct)
        );

        return savedProduct;
    }

    private boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    @Transactional
    public Product updateProduct(Long productId, Product formProduct) {

        Product existingProduct = getProductById(productId);

        validateProductIdentity(formProduct, productId);

        boolean changed = hasProductChanges(existingProduct, formProduct);

        existingProduct.setCategory(formProduct.getCategory());
        existingProduct.setBarcode(formProduct.getBarcode());
        existingProduct.setBrand(formProduct.getBrand());
        existingProduct.setModel(formProduct.getModel());
        existingProduct.setSizeOrDiameter(formProduct.getSizeOrDiameter());
        existingProduct.setSph(formProduct.getSph());
        existingProduct.setCyl(formProduct.getCyl());
        existingProduct.setAddPower(formProduct.getAddPower());
        existingProduct.setPrism(formProduct.getPrism());
        existingProduct.setRetailPrice(formProduct.getRetailPrice());
        existingProduct.setNote(formProduct.getNote());

        if (formProduct.getPurchasePrice() != null) {
            updatePurchasePrice(productId, formProduct.getPurchasePrice());
        }

        Product savedProduct = productRepository.save(existingProduct);

        if (changed) {
            activityLogService.log(
                    ActivityAction.UPDATE,
                    "PRODUCT",
                    savedProduct.getId(),
                    "Редактиран продукт: " + describeProduct(savedProduct)
            );
        }

        return savedProduct;
    }

    public List<String[]> getBrandModelPairs() {
        return productRepository.findAll().stream()
                .map(p -> new String[]{p.getBrand(), p.getModel()})
                .toList();
    }

    public List<String> getUniqueBrandNames() {
        return productRepository.findDistinctBrands();
    }

    public Product getByBarcode(String barcode) {
        String normalizedBarcode = barcode != null
                ? barcode.trim()
                : null;

        if (normalizedBarcode == null || normalizedBarcode.isEmpty()) {
            throw new IllegalArgumentException(
                    "Баркодът не може да бъде празен."
            );
        }
        return productRepository.findByBarcode(normalizedBarcode)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "Продукт с баркод " + normalizedBarcode +
                                        " не е намерен."
                        )
                );
    }

    /**
     * Прилага всички промени от една доставка наведнъж.
     * Продуктите вече са заредени/създадени в текущата транзакция,
     * затова не ги търсим отново по ID за всеки ред.
     */
    @Transactional
    public void applyDeliveryChanges(
            Map<Long, Product> productsById,
            Map<Long, Integer> stockChanges,
            Map<Long, BigDecimal> purchasePrices,
            Map<Long, BigDecimal> firstPurchasePricesForMissingOrderItems) {

        for (Map.Entry<Long, Integer> entry : stockChanges.entrySet()) {
            Product product = productsById.get(entry.getKey());
            if (product == null) {
                throw new IllegalArgumentException("Продуктът не е намерен.");
            }

            int currentQuantity = product.getQuantity() != null
                    ? product.getQuantity()
                    : 0;
            product.setQuantity(currentQuantity + entry.getValue());
        }

        for (Map.Entry<Long, BigDecimal> entry : purchasePrices.entrySet()) {
            Product product = productsById.get(entry.getKey());
            BigDecimal purchasePrice = entry.getValue();

            if (product == null) {
                throw new IllegalArgumentException("Продуктът не е намерен.");
            }
            if (purchasePrice == null || purchasePrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Доставната цена трябва да бъде нула или положителна стойност."
                );
            }

            product.setPurchasePrice(purchasePrice);
        }

        if (firstPurchasePricesForMissingOrderItems == null
                || firstPurchasePricesForMissingOrderItems.isEmpty()) {
            return;
        }

        List<Long> productIds = new ArrayList<>(
                firstPurchasePricesForMissingOrderItems.keySet());
        List<OrderItem> items = new ArrayList<>();

        // SQLite параметрите се подават на малки групи, за да работи и при
        // по-стари инсталации с по-нисък лимит за bind параметри.
        final int batchSize = 500;
        for (int start = 0; start < productIds.size(); start += batchSize) {
            int end = Math.min(start + batchSize, productIds.size());
            items.addAll(orderItemRepository
                    .findByProductIdInAndPurchasePriceAtSaleIsNull(
                            productIds.subList(start, end)
                    ));
        }

        Map<Long, Order> ordersToRecalculate = new LinkedHashMap<>();
        for (OrderItem item : items) {
            BigDecimal firstPurchasePrice =
                    firstPurchasePricesForMissingOrderItems.get(item.getProduct().getId());
            if (firstPurchasePrice == null) {
                continue;
            }

            item.setPurchasePriceAtSale(firstPurchasePrice);
            Order order = item.getOrder();
            ordersToRecalculate.putIfAbsent(order.getId(), order);
        }

        for (Order order : ordersToRecalculate.values()) {
            orderPricingService.recalculateProfits(order);
        }
    }

    @Transactional
    public void adjustQuantity(Long productId, int quantityChange) {
        Product product = productRepository.findById(productId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Продуктът не е намерен.")
                );

        int currentQuantity = product.getQuantity() != null
                ? product.getQuantity()
                : 0;

        product.setQuantity(currentQuantity + quantityChange);

        productRepository.save(product);
    }

    @Transactional
    public void updatePurchasePrice(Long productId, BigDecimal purchasePrice) {

        if (purchasePrice == null || purchasePrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(
                    "Доставната цена трябва да бъде нула или положителна стойност."
            );
        }

        Product product = productRepository.findById(productId)
                .orElseThrow(() ->
                        new IllegalArgumentException("Продуктът не е намерен.")
                );

        BigDecimal previousPurchasePrice = product.getPurchasePrice();

        product.setPurchasePrice(purchasePrice);
        productRepository.save(product);

        if (previousPurchasePrice != null) {
            return;
        }

        List<OrderItem> items =
                orderItemRepository.findByProductIdAndPurchasePriceAtSaleIsNull(
                        productId
                );

        Map<Long, Order> ordersToRecalculate = new LinkedHashMap<>();

        for (OrderItem item : items) {
            item.setPurchasePriceAtSale(purchasePrice);

            Order order = item.getOrder();
            ordersToRecalculate.putIfAbsent(order.getId(), order);
        }

        for (Order order : ordersToRecalculate.values()) {
            orderPricingService.recalculateProfits(order);
        }
    }

    private void validateProductIdentity(Product product, Long excludedProductId) {

        String barcode = product.getBarcode();

        if (barcode != null) {
            barcode = barcode.trim();

            if (barcode.isEmpty()) {
                barcode = null;
            }
        }

        product.setBarcode(barcode);

        if (barcode != null) {
            List<Product> productsWithBarcode =
                    productRepository.findAllByBarcode(barcode);

            boolean barcodeUsedByAnotherProduct =
                    productsWithBarcode.stream()
                            .anyMatch(existing ->
                                    !Objects.equals(
                                            existing.getId(),
                                            excludedProductId
                                    )
                            );

            if (barcodeUsedByAnotherProduct) {
                throw new IllegalArgumentException(
                        "Баркодът " + barcode
                                + " вече се използва за друг продукт."
                );
            }
        }

        List<Product> matchingProducts =
                productRepository.findProductsByCharacteristics(
                        product.getCategory(),
                        product.getBrand(),
                        product.getModel(),
                        product.getSizeOrDiameter(),
                        product.getSph(),
                        product.getCyl(),
                        product.getAddPower(),
                        product.getPrism()
                );

        List<Product> duplicates = matchingProducts.stream()
                .filter(existing ->
                        !Objects.equals(existing.getId(), excludedProductId))
                .toList();

        if (!duplicates.isEmpty()) {
            throw new IllegalArgumentException(
                    describeDuplicateProducts(duplicates)
            );
        }
    }

    private String describeDuplicateProducts(List<Product> products) {
        if (products.size() == 1) {
            Product existing = products.get(0);
            String existingBarcode = existing.getBarcode();

            if (existingBarcode != null && !existingBarcode.isBlank()) {
                return "Вече има продукт със същите характеристики и баркод "
                        + existingBarcode
                        + ". Използвайте съществуващия продукт.";
            }

            return "Вече има продукт със същите характеристики, но без баркод. "
                    + "Използвайте съществуващия продукт.";
        }

        String barcodes = products.stream()
                .map(Product::getBarcode)
                .filter(barcode -> barcode != null && !barcode.isBlank())
                .distinct()
                .collect(java.util.stream.Collectors.joining(", "));

        if (barcodes.isBlank()) {
            return "Намерени са няколко продукта със същите характеристики. "
                    + "Моля, проверете съществуващите продукти.";
        }

        return "Намерени са няколко продукта със същите характеристики. "
                + "Съществуващите баркодове са: " + barcodes
                + ". Моля, проверете кой продукт трябва да използвате.";
    }

    @Transactional
    public Map<String, Product> resolveImportedDeliveryProducts(
            List<CreateDeliveryItemRequest> requests) {

        Map<String, Product> resolved = new HashMap<>();
        Map<String, CreateDeliveryItemRequest> firstRequestByKey = new LinkedHashMap<>();
        Map<String, String> barcodeByKey = new HashMap<>();

        for (CreateDeliveryItemRequest request : requests) {
            String key = request.getNewProductKey();
            if (key == null || key.isBlank() || request.getProductId() != null) {
                continue;
            }

            String barcode = normalizeImportBarcode(request.getBarcode());
            String previousBarcode = barcodeByKey.get(key);
            if (previousBarcode != null && barcode != null && !previousBarcode.equals(barcode)) {
                throw new IllegalArgumentException(
                        "Редът описва същия нов продукт като друг ред, но има различен баркод.");
            }
            if (barcode != null) {
                barcodeByKey.putIfAbsent(key, barcode);
            }
            firstRequestByKey.putIfAbsent(key, request);
        }

        if (firstRequestByKey.isEmpty()) {
            return resolved;
        }

        // Една заявка за текущите продукти; след това съпоставянето е в паметта.
        List<Product> existingProducts = productRepository.findAll();
        Map<String, Product> productsByBarcode = new HashMap<>();
        Map<String, List<Product>> productsByCharacteristics = new HashMap<>();
        indexImportProducts(existingProducts, productsByBarcode, productsByCharacteristics);
        Map<String, Product> productsToCreate = new LinkedHashMap<>();

        for (Map.Entry<String, CreateDeliveryItemRequest> entry : firstRequestByKey.entrySet()) {
            String key = entry.getKey();
            CreateDeliveryItemRequest request = entry.getValue();
            String barcode = barcodeByKey.get(key);

            Product barcodeMatch = barcode == null ? null : productsByBarcode.get(barcode);

            if (barcodeMatch != null) {
                resolved.put(key, barcodeMatch);
                continue;
            }

            BigDecimal sph = importValue(request.getSph());
            BigDecimal cyl = importValue(request.getCyl());
            BigDecimal addPower = importValue(request.getAddPower());
            BigDecimal prism = importValue(request.getPrism());

            String characteristicsKey = importCharacteristicsKey(
                    request.getCategory(), request.getBrand().trim(), request.getModel().trim(),
                    sph, cyl, addPower, prism);
            List<Product> matches = productsByCharacteristics.getOrDefault(
                    characteristicsKey, List.of());

            if (matches.size() > 1) {
                throw new IllegalArgumentException(
                        "Намерени са няколко продукта със същите характеристики.");
            }
            if (matches.size() == 1) {
                Product match = matches.get(0);
                if (barcode != null && match.getBarcode() != null
                        && !barcode.equals(match.getBarcode().trim())) {
                    throw new IllegalArgumentException(
                            "Характеристиките съвпадат с продукт, който има друг баркод.");
                }
                resolved.put(key, match);
                continue;
            }

            Product product = new Product();
            product.setCategory(request.getCategory());
            product.setBrand(request.getBrand().trim());
            product.setModel(request.getModel().trim());
            product.setBarcode(barcode);
            product.setSizeOrDiameter(request.getSizeOrDiameter());
            product.setSph(sph);
            product.setCyl(cyl);
            product.setAddPower(addPower);
            product.setPrism(prism);
            product.setQuantity(0);
            product.setPurchasePrice(null);
            BigDecimal retailPrice = request.getRetailPrice() != null
                    ? request.getRetailPrice() : BigDecimal.ZERO;
            if (retailPrice.compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException("Цената на дребно не може да бъде отрицателна.");
            }
            product.setRetailPrice(retailPrice);
            product.setCreatedOn(java.time.LocalDateTime.now());
            productsToCreate.put(key, product);
            resolved.put(key, product);
        }

        if (!productsToCreate.isEmpty()) {
            resolved.putAll(insertImportedProductsInBatches(productsToCreate));
        }
        return resolved;
    }

    private Map<String, Product> insertImportedProductsInBatches(
            Map<String, Product> productsByImportKey) {
        List<Product> products = new ArrayList<>(productsByImportKey.values());
        Map<String, String> importKeyByCharacteristics = new HashMap<>();
        for (Map.Entry<String, Product> entry : productsByImportKey.entrySet()) {
            Product product = entry.getValue();
            String characteristicsKey = importCharacteristicsKey(
                    product.getCategory(), product.getBrand(), product.getModel(),
                    product.getSph(), product.getCyl(), product.getAddPower(), product.getPrism());
            importKeyByCharacteristics.put(characteristicsKey, entry.getKey());
        }

        final int batchSize = 200;
        Map<String, Long> idsByCharacteristics = new LinkedHashMap<>();
        java.time.format.DateTimeFormatter dateTimeFormatter =
                java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

        for (int start = 0; start < products.size(); start += batchSize) {
            int end = Math.min(start + batchSize, products.size());
            List<Product> batch = products.subList(start, end);

            String values = String.join(", ",
                    Collections.nCopies(batch.size(), "(?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)"));
            String sql = """
                    INSERT INTO products (
                        category, brand, model, barcode, size_or_diameter,
                        sph, cyl, add_power, prism, quantity, purchase_price,
                        retail_price, created_on, is_active
                    ) VALUES %s
                    RETURNING id, category, brand, model, sph, cyl, add_power, prism
                    """.formatted(values);

            PreparedStatementCreator statementCreator =
                    connection -> connection.prepareStatement(sql);

            PreparedStatementCallback<Map<String, Long>> statementCallback = ps -> {
                int parameter = 1;
                for (Product product : batch) {
                    ps.setString(parameter++, product.getCategory().name());
                    ps.setString(parameter++, product.getBrand());
                    ps.setString(parameter++, product.getModel());
                    ps.setString(parameter++, product.getBarcode());
                    ps.setString(parameter++, product.getSizeOrDiameter());
                    ps.setBigDecimal(parameter++, product.getSph());
                    ps.setBigDecimal(parameter++, product.getCyl());
                    ps.setBigDecimal(parameter++, product.getAddPower());
                    ps.setBigDecimal(parameter++, product.getPrism());
                    ps.setInt(parameter++, product.getQuantity());
                    ps.setBigDecimal(parameter++, product.getPurchasePrice());
                    ps.setBigDecimal(parameter++, product.getRetailPrice());
                    ps.setString(parameter++, product.getCreatedOn().format(dateTimeFormatter));
                    ps.setInt(parameter++, product.isActive() ? 1 : 0);
                }

                if (!ps.execute()) {
                    throw new IllegalStateException(
                            "Базата не върна идентификаторите на новите продукти.");
                }

                Map<String, Long> ids = new LinkedHashMap<>();
                try (java.sql.ResultSet rs = ps.getResultSet()) {
                    while (rs.next()) {
                        String key = importCharacteristicsKey(
                                rs.getString("category"),
                                rs.getString("brand"),
                                rs.getString("model"),
                                rs.getBigDecimal("sph"),
                                rs.getBigDecimal("cyl"),
                                rs.getBigDecimal("add_power"),
                                rs.getBigDecimal("prism"));
                        ids.put(key, rs.getLong("id"));
                    }
                }
                return ids;
            };

            Map<String, Long> batchIds = jdbcTemplate.execute(statementCreator, statementCallback);

            idsByCharacteristics.putAll(batchIds);
        }

        if (idsByCharacteristics.size() != products.size()) {
            throw new IllegalStateException(
                    "Не всички нови продукти бяха записани пакетно. Записването на доставката е прекратено.");
        }

        List<Long> ids = new ArrayList<>(idsByCharacteristics.values());
        Map<Long, Product> managedProductsById = new HashMap<>();
        final int idBatchSize = 500;
        for (int start = 0; start < ids.size(); start += idBatchSize) {
            int end = Math.min(start + idBatchSize, ids.size());
            productRepository.findAllById(ids.subList(start, end))
                    .forEach(product -> managedProductsById.put(product.getId(), product));
        }

        Map<String, Product> result = new HashMap<>();
        for (Map.Entry<String, Long> entry : idsByCharacteristics.entrySet()) {
            Product product = managedProductsById.get(entry.getValue());
            if (product == null) {
                throw new IllegalStateException("Нов продукт не беше зареден след пакетното записване.");
            }
            String importKey = importKeyByCharacteristics.get(entry.getKey());
            if (importKey == null) {
                throw new IllegalStateException("Не беше намерен ключът на новия продукт след пакетното записване.");
            }
            result.put(importKey, product);
        }
        return result;
    }

    @Transactional
    public void matchProductsForDeliveryImport(List<DeliveryImportPreviewItem> items) {
        if (items == null || items.isEmpty()) {
            return;
        }

        // Зареждаме продуктите само веднъж вместо две SELECT заявки за всеки Excel ред.
        List<Product> existingProducts = productRepository.findAll();
        Map<String, Product> productsByBarcode = new HashMap<>();
        Map<String, List<Product>> productsByCharacteristics = new HashMap<>();
        indexImportProducts(existingProducts, productsByBarcode, productsByCharacteristics);

        for (DeliveryImportPreviewItem item : items) {
            if (item.getErrorMessage() != null && !item.getErrorMessage().isBlank()) {
                continue;
            }

            String barcode = normalizeImportBarcode(item.getBarcode());
            Product barcodeMatch = barcode == null ? null : productsByBarcode.get(barcode);

            if (barcodeMatch != null) {
                item.setProductId(barcodeMatch.getId());
                item.setProductMatchType("FOUND");
                item.setProductDescription(describeImportProduct(barcodeMatch));
                item.setCurrentRetailPrice(barcodeMatch.getRetailPrice());
                continue;
            }

            String characteristicsKey = importCharacteristicsKey(
                    item.getCategory(), item.getBrand().trim(), item.getModel().trim(),
                    importValue(item.getSph()), importValue(item.getCyl()),
                    importValue(item.getAddPower()), importValue(item.getPrism()));
            List<Product> matches = productsByCharacteristics.getOrDefault(
                    characteristicsKey, List.of());

            if (matches.size() > 1) {
                item.setErrorMessage("Намерени са няколко продукта със същите характеристики.");
                continue;
            }

            if (matches.size() == 1) {
                Product product = matches.get(0);
                if (barcode != null && product.getBarcode() != null
                        && !barcode.equals(product.getBarcode().trim())) {
                    item.setErrorMessage(
                            "Характеристиките съвпадат с продукт, който има друг баркод.");
                    continue;
                }

                item.setProductId(product.getId());
                item.setProductMatchType("FOUND");
                item.setProductDescription(describeImportProduct(product));
                item.setCurrentRetailPrice(product.getRetailPrice());
                continue;
            }

            item.setProductMatchType("NEW");
            item.setNewProductKey(createNewProductKey(item));
            item.setProductDescription(item.getBrand() + " " + item.getModel());
        }
    }

    public void matchProductForDeliveryImport(DeliveryImportPreviewItem item) {

        if (item.getErrorMessage() != null
                && !item.getErrorMessage().isBlank()) {
            return;
        }

        String barcode = normalizeImportBarcode(item.getBarcode());

        // 1. Първо търсим по баркод.
        if (barcode != null) {
            Optional<Product> barcodeMatch = productRepository.findByBarcode(barcode);

            if (barcodeMatch.isPresent()) {
                Product product = barcodeMatch.get();

                item.setProductId(product.getId());
                item.setProductMatchType("FOUND");
                item.setProductDescription(describeImportProduct(product));
                item.setCurrentRetailPrice(product.getRetailPrice());
                return;
            }
        }

        // 2. Ако няма баркод съвпадение, търсим по характеристики.
        List<Product> matches =
                productRepository.findProductsByCharacteristicsWithoutSize(
                        item.getCategory(),
                        item.getBrand().trim(),
                        item.getModel().trim(),
                        importValue(item.getSph()),
                        importValue(item.getCyl()),
                        importValue(item.getAddPower()),
                        importValue(item.getPrism())
                );

        if (matches.size() > 1) {
            item.setErrorMessage(
                    "Намерени са няколко продукта със същите характеристики."
            );
            return;
        }

        if (matches.size() == 1) {
            Product product = matches.get(0);

            // Не презаписваме съществуващ баркод с друг.
            if (barcode != null
                    && product.getBarcode() != null
                    && !barcode.equals(product.getBarcode().trim())) {

                item.setErrorMessage(
                        "Характеристиките съвпадат с продукт, "
                                + "който има друг баркод."
                );
                return;
            }

            item.setProductId(product.getId());
            item.setProductMatchType("FOUND");
            item.setProductDescription(describeImportProduct(product));
            item.setCurrentRetailPrice(product.getRetailPrice());
            return;
        }

        // 3. Няма намерен продукт – маркираме го като нов.
        item.setProductMatchType("NEW");
        item.setNewProductKey(createNewProductKey(item));
        item.setProductDescription(
                item.getBrand() + " " + item.getModel()
        );
    }

    private void indexImportProducts(
            List<Product> products,
            Map<String, Product> productsByBarcode,
            Map<String, List<Product>> productsByCharacteristics) {

        for (Product product : products) {
            String barcode = product.getBarcode();
            if (barcode != null && !barcode.isBlank()) {
                productsByBarcode.putIfAbsent(barcode, product);
            }

            String key = importCharacteristicsKey(
                    product.getCategory(), product.getBrand(), product.getModel(),
                    product.getSph(), product.getCyl(), product.getAddPower(), product.getPrism());
            if (key != null) {
                productsByCharacteristics
                        .computeIfAbsent(key, ignored -> new ArrayList<>())
                        .add(product);
            }
        }
    }

    private String importCharacteristicsKey(
            Object category,
            String brand,
            String model,
            BigDecimal sph,
            BigDecimal cyl,
            BigDecimal addPower,
            BigDecimal prism) {

        if (category == null || brand == null || model == null
                || sph == null || cyl == null || addPower == null || prism == null) {
            return null;
        }

        return String.join("\u001F",
                category.toString(), brand, model,
                sph.stripTrailingZeros().toPlainString(),
                cyl.stripTrailingZeros().toPlainString(),
                addPower.stripTrailingZeros().toPlainString(),
                prism.stripTrailingZeros().toPlainString());
    }

    private String normalizeImportBarcode(String barcode) {
        if (barcode == null || barcode.isBlank()) {
            return null;
        }

        return barcode.trim();
    }

    private BigDecimal importValue(BigDecimal value) {
        return value != null ? value : BigDecimal.ZERO;
    }

    private String describeImportProduct(Product product) {
        return product.getCategory().getDisplayName()
                + " - " + product.getBrand()
                + " " + product.getModel();
    }

    private String createNewProductKey(DeliveryImportPreviewItem item) {

        return item.getCategory().name()
                + "|" + normalizeImportText(item.getBrand())
                + "|" + normalizeImportText(item.getModel())
                + "|" + importValue(item.getSph()).stripTrailingZeros().toPlainString()
                + "|" + importValue(item.getCyl()).stripTrailingZeros().toPlainString()
                + "|" + importValue(item.getAddPower()).stripTrailingZeros().toPlainString()
                + "|" + importValue(item.getPrism()).stripTrailingZeros().toPlainString();
    }

    private String normalizeImportText(String value) {
        return value == null
                ? ""
                : value.trim().toLowerCase(Locale.ROOT);
    }

    private String describeProduct(Product product) {

        String category = product.getCategory() != null
                ? product.getCategory().getDisplayName()
                : "Продукт";

        return category + " - "
                + product.getBrand() + " "
                + product.getModel();
    }

    private boolean hasProductChanges(Product existing, Product form) {

        return existing.getCategory() != form.getCategory()
                || !Objects.equals(existing.getBarcode(), form.getBarcode())
                || !Objects.equals(existing.getBrand(), form.getBrand())
                || !Objects.equals(existing.getModel(), form.getModel())
                || !Objects.equals(existing.getSizeOrDiameter(), form.getSizeOrDiameter())
                || !sameValue(existing.getSph(), form.getSph())
                || !sameValue(existing.getCyl(), form.getCyl())
                || !sameValue(existing.getAddPower(), form.getAddPower())
                || !sameValue(existing.getPrism(), form.getPrism())
                || !sameValue(existing.getRetailPrice(), form.getRetailPrice())
                || !Objects.equals(existing.getNote(), form.getNote())
                || (form.getPurchasePrice() != null
                && !sameValue(existing.getPurchasePrice(), form.getPurchasePrice()));
    }

    private boolean sameValue(BigDecimal first, BigDecimal second) {

        if (first == null || second == null) {
            return first == second;
        }

        return first.compareTo(second) == 0;
    }
}
