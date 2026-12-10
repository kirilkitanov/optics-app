package com.opticsappbg.opticsapp.product.repository;

import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.model.ProductCategory;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

public interface ProductRepository extends JpaRepository<Product, Long> {

    Optional<Product> findByBarcode(String barcode);
    List<Product> findByQuantityNot(Integer quantity);
    List<Product> findByQuantityGreaterThan(Integer quantity);
    List<Product> findByQuantity(Integer quantity);
    List<Product> findByQuantityIsNullOrQuantity(Integer quantity);
    List<Product> findByQuantityLessThan(Integer quantity);

    @Query("""
            SELECT p
            FROM Product p
            WHERE p.category = :category
              AND p.brand = :brand
              AND p.model = :model
              AND (p.barcode = :barcode OR (p.barcode IS NULL AND :barcode IS NULL))
              AND (p.sizeOrDiameter = :sizeOrDiameter OR (p.sizeOrDiameter IS NULL AND :sizeOrDiameter IS NULL))
              AND p.sph = :sph
              AND p.cyl = :cyl
              AND p.addPower = :addPower
              AND p.prism = :prism
            """)
    Optional<Product> findExactProduct(
            @Param("category") ProductCategory category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("barcode") String barcode,
            @Param("sizeOrDiameter") String sizeOrDiameter,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("prism") BigDecimal prism
    );

    @Query("""
            SELECT p
            FROM Product p
            WHERE p.category = :category
              AND p.brand = :brand
              AND p.model = :model
              AND (p.sizeOrDiameter = :sizeOrDiameter OR (p.sizeOrDiameter IS NULL AND :sizeOrDiameter IS NULL))
              AND p.sph = :sph
              AND p.cyl = :cyl
              AND p.addPower = :addPower
              AND p.prism = :prism
            """)
    List<Product> findProductsByCharacteristics(
            @Param("category") ProductCategory category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sizeOrDiameter") String sizeOrDiameter,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("prism") BigDecimal prism
    );

    @Query("""
            SELECT p
            FROM Product p
            WHERE (:barcode IS NOT NULL AND p.barcode = :barcode)
               OR (
                    p.category = :category
                    AND p.brand = :brand
                    AND p.model = :model
                    AND (p.sizeOrDiameter = :sizeOrDiameter
                         OR (p.sizeOrDiameter IS NULL AND :sizeOrDiameter IS NULL))
                    AND p.sph = :sph
                    AND p.cyl = :cyl
                    AND p.addPower = :addPower
                    AND p.prism = :prism
               )
            """)
    List<Product> findDeliveryCandidates(
            @Param("barcode") String barcode,
            @Param("category") ProductCategory category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sizeOrDiameter") String sizeOrDiameter,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("prism") BigDecimal prism
    );

    @Query("SELECT DISTINCT p.brand FROM Product p WHERE p.brand IS NOT NULL AND TRIM(p.brand) != ''")
    List<String> findDistinctBrands();

    @Query(value = """
            SELECT DISTINCT p.brand
            FROM products p
            WHERE p.brand IS NOT NULL
              AND TRIM(p.brand) != ''
              AND (:category = '' OR p.category = :category)
            ORDER BY p.brand COLLATE NOCASE
            """, nativeQuery = true)
    List<String> findDistinctBrandsByCategory(@Param("category") String category);

    @Query(value = """
            SELECT DISTINCT brand
            FROM products
            WHERE brand IS NOT NULL
              AND TRIM(brand) != ''
              AND brand GLOB :queryPattern
              AND (:category = '' OR category = :category)
            ORDER BY brand COLLATE NOCASE
            LIMIT 10
            """, nativeQuery = true)
    List<String> findDistinctBrandsContaining(
            @Param("queryPattern") String queryPattern,
            @Param("category") String category
    );

    @Query(value = """
            SELECT DISTINCT model
            FROM products
            WHERE model IS NOT NULL
              AND TRIM(model) != ''
              AND model GLOB :queryPattern
              AND (:category = '' OR category = :category)
              AND (:brand = '' OR brand = :brand)
            ORDER BY model COLLATE NOCASE
            LIMIT 10
            """, nativeQuery = true)
    List<String> findDistinctModelsContaining(
            @Param("queryPattern") String queryPattern,
            @Param("category") String category,
            @Param("brand") String brand
    );

    List<Product> findAllByBarcode(String barcode);

    @Query("""
    SELECT p FROM Product p
    WHERE p.category = :category
    AND p.brand = :brand
    AND p.model = :model
    AND p.sph = :sph
    AND p.cyl = :cyl
    AND p.addPower = :addPower
    AND p.prism = :prism
    """)
    List<Product> findProductsByCharacteristicsWithoutSize(
            @Param("category") ProductCategory category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("prism") BigDecimal prism
    );

    @Query(value = """
            SELECT p.* FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (:category = '' OR p.category = :category)
              AND (:brand = '' OR p.brand = :brand)
              AND (:model = '' OR lower(coalesce(p.model, '')) LIKE '%' || lower(:model) || '%')
              AND (:sph IS NULL OR p.sph = :sph)
              AND (:cyl IS NULL OR p.cyl = :cyl)
              AND (:addPower IS NULL OR p.add_power = :addPower)
              AND (:search = '' OR lower(
                    coalesce(p.category, '') || ' ' ||
                    CASE p.category
                      WHEN 'FRAME' THEN 'Рамки'
                      WHEN 'SUNGLASSES' THEN 'Слънчеви очила'
                      WHEN 'LENS' THEN 'Стъкла'
                      WHEN 'CONTACT_LENS' THEN 'Контактни лещи'
                      WHEN 'ACCESSORY' THEN 'Аксесоари'
                      ELSE ''
                    END || ' ' || coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                    coalesce(p.barcode, '') || ' ' || coalesce(p.size_or_diameter, '') || ' ' ||
                    printf('%.2f', p.sph) || ' ' || printf('%.2f', p.cyl) || ' ' ||
                    printf('%.2f', p.add_power) || ' ' || printf('%.2f', p.prism)
                  ) LIKE '%' || lower(:search) || '%')
            ORDER BY p.brand COLLATE NOCASE, p.model COLLATE NOCASE, p.sph, p.cyl, p.id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Product> findProductsForList(
            @Param("stockFilter") String stockFilter,
            @Param("category") String category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("search") String search,
            @Param("limit") int limit,
            @Param("offset") int offset
    );

    @Query(value = """
            SELECT p.* FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (
                (p.category IN ('LENS', 'CONTACT_LENS') AND (
                    p.sph = :numericValue OR p.cyl = :numericValue
                    OR p.add_power = :numericValue OR p.prism = :numericValue
                )))
            ORDER BY p.brand COLLATE NOCASE, p.model COLLATE NOCASE, p.id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Product> findProductsByExactNumericLensValue(
            @Param("stockFilter") String stockFilter,
            @Param("numericValue") BigDecimal numericValue,
            @Param("limit") int limit,
            @Param("offset") int offset
    );

    @Query(value = """
            SELECT p.* FROM products p
            WHERE p.category IN ('LENS', 'CONTACT_LENS')
              AND p.sph = 0.00
              AND COALESCE(p.cyl, 0) = 0.00
              AND COALESCE(p.add_power, 0) = 0.00
              AND COALESCE(p.prism, 0) = 0.00
              AND (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
            ORDER BY p.brand COLLATE NOCASE, p.model COLLATE NOCASE, p.id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Product> findPlanZeroSphereProducts(
            @Param("stockFilter") String stockFilter,
            @Param("limit") int limit,
            @Param("offset") int offset
    );

    @Query(value = """
            SELECT COUNT(*) FROM products p
            WHERE p.category IN ('LENS', 'CONTACT_LENS')
              AND p.sph = 0.00
              AND COALESCE(p.cyl, 0) = 0.00
              AND COALESCE(p.add_power, 0) = 0.00
              AND COALESCE(p.prism, 0) = 0.00
              AND (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
            """, nativeQuery = true)
    long countPlanZeroSphereProducts(@Param("stockFilter") String stockFilter);

    @Query(value = """
            SELECT
              SUM(CASE WHEN p.quantity > 0 THEN 1 ELSE 0 END),
              SUM(CASE WHEN p.quantity < 0 THEN 1 ELSE 0 END)
            FROM products p
            WHERE p.category IN ('LENS', 'CONTACT_LENS')
              AND p.sph = 0.00
              AND COALESCE(p.cyl, 0) = 0.00
              AND COALESCE(p.add_power, 0) = 0.00
              AND COALESCE(p.prism, 0) = 0.00
              AND (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
            """, nativeQuery = true)
    List<Object[]> countPlanZeroSphereStockGroups(@Param("stockFilter") String stockFilter);

    @Query(value = """
            SELECT COUNT(*) FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (
                (p.category IN ('LENS', 'CONTACT_LENS') AND (
                    p.sph = :numericValue OR p.cyl = :numericValue
                    OR p.add_power = :numericValue OR p.prism = :numericValue
                )))
            """, nativeQuery = true)
    long countProductsByExactNumericLensValue(
            @Param("stockFilter") String stockFilter,
            @Param("numericValue") BigDecimal numericValue
    );

    @Query(value = """
            SELECT
              SUM(CASE WHEN p.quantity > 0 THEN 1 ELSE 0 END),
              SUM(CASE WHEN p.quantity < 0 THEN 1 ELSE 0 END)
            FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (
                (p.category IN ('LENS', 'CONTACT_LENS') AND (
                    p.sph = :numericValue OR p.cyl = :numericValue
                    OR p.add_power = :numericValue OR p.prism = :numericValue
                )))
            """, nativeQuery = true)
    List<Object[]> countStockGroupsByExactNumericLensValue(
            @Param("stockFilter") String stockFilter,
            @Param("numericValue") BigDecimal numericValue
    );

    @Query(value = """
            SELECT COUNT(*) FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (:category = '' OR p.category = :category)
              AND (:brand = '' OR p.brand = :brand)
              AND (:model = '' OR lower(coalesce(p.model, '')) LIKE '%' || lower(:model) || '%')
              AND (:sph IS NULL OR p.sph = :sph)
              AND (:cyl IS NULL OR p.cyl = :cyl)
              AND (:addPower IS NULL OR p.add_power = :addPower)
              AND (:search = '' OR lower(
                    coalesce(p.category, '') || ' ' ||
                    CASE p.category
                      WHEN 'FRAME' THEN 'Рамки'
                      WHEN 'SUNGLASSES' THEN 'Слънчеви очила'
                      WHEN 'LENS' THEN 'Стъкла'
                      WHEN 'CONTACT_LENS' THEN 'Контактни лещи'
                      WHEN 'ACCESSORY' THEN 'Аксесоари'
                      ELSE ''
                    END || ' ' || coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                    coalesce(p.barcode, '') || ' ' || coalesce(p.size_or_diameter, '') || ' ' ||
                    printf('%.2f', p.sph) || ' ' || printf('%.2f', p.cyl) || ' ' ||
                    printf('%.2f', p.add_power) || ' ' || printf('%.2f', p.prism)
                  ) LIKE '%' || lower(:search) || '%')
            """, nativeQuery = true)
    long countProductsForList(
            @Param("stockFilter") String stockFilter,
            @Param("category") String category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("search") String search
    );

    @Query(value = """
            SELECT
              SUM(CASE WHEN p.quantity > 0 THEN 1 ELSE 0 END),
              SUM(CASE WHEN p.quantity < 0 THEN 1 ELSE 0 END)
            FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (:category = '' OR p.category = :category)
              AND (:brand = '' OR p.brand = :brand)
              AND (:model = '' OR lower(coalesce(p.model, '')) LIKE '%' || lower(:model) || '%')
              AND (:sph IS NULL OR p.sph = :sph)
              AND (:cyl IS NULL OR p.cyl = :cyl)
              AND (:addPower IS NULL OR p.add_power = :addPower)
              AND (:search = '' OR lower(
                    coalesce(p.category, '') || ' ' ||
                    CASE p.category
                      WHEN 'FRAME' THEN 'Рамки'
                      WHEN 'SUNGLASSES' THEN 'Слънчеви очила'
                      WHEN 'LENS' THEN 'Стъкла'
                      WHEN 'CONTACT_LENS' THEN 'Контактни лещи'
                      WHEN 'ACCESSORY' THEN 'Аксесоари'
                      ELSE ''
                    END || ' ' || coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                    coalesce(p.barcode, '') || ' ' || coalesce(p.size_or_diameter, '') || ' ' ||
                    printf('%.2f', p.sph) || ' ' || printf('%.2f', p.cyl) || ' ' ||
                    printf('%.2f', p.add_power) || ' ' || printf('%.2f', p.prism)
                  ) LIKE '%' || lower(:search) || '%')
            """, nativeQuery = true)
    List<Object[]> countStockGroupsForList(
            @Param("stockFilter") String stockFilter,
            @Param("category") String category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("search") String search
    );


    @Query(value = """
            SELECT p.* FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (:category = '' OR p.category = :category)
              AND (:brand = '' OR p.brand = :brand)
              AND (:model = '' OR lower(coalesce(p.model, '')) LIKE '%' || lower(:model) || '%')
              AND (:sph IS NULL OR p.sph = :sph)
              AND (:cyl IS NULL OR p.cyl = :cyl)
              AND (:addPower IS NULL OR p.add_power = :addPower)
              AND (
                (:planSearch = true AND p.category IN ('LENS', 'CONTACT_LENS')
              AND p.sph = 0.00
              AND COALESCE(p.cyl, 0) = 0.00
              AND COALESCE(p.add_power, 0) = 0.00
              AND COALESCE(p.prism, 0) = 0.00)
                OR
                (:planSearch = false AND :numericValue IS NULL AND lower(
                    coalesce(p.category, '') || ' ' ||
                    CASE p.category
                      WHEN 'FRAME' THEN 'Рамки'
                      WHEN 'SUNGLASSES' THEN 'Слънчеви очила'
                      WHEN 'LENS' THEN 'Стъкла'
                      WHEN 'CONTACT_LENS' THEN 'Контактни лещи'
                      WHEN 'ACCESSORY' THEN 'Аксесоари'
                      ELSE ''
                    END || ' ' || coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                    coalesce(p.barcode, '') || ' ' || coalesce(p.size_or_diameter, '') || ' ' ||
                    printf('%.2f', p.sph) || ' ' || printf('%.2f', p.cyl) || ' ' ||
                    printf('%.2f', p.add_power) || ' ' || printf('%.2f', p.prism)
                ) LIKE '%' || lower(:searchText) || '%')
                OR
                (:planSearch = false AND :numericValue IS NOT NULL AND (
                    (p.category IN ('LENS', 'CONTACT_LENS') AND (
                        p.sph = :numericValue OR p.cyl = :numericValue
                        OR p.add_power = :numericValue OR p.prism = :numericValue
                    ))
                    OR lower(
                        coalesce(p.category, '') || ' ' ||
                        CASE p.category
                          WHEN 'FRAME' THEN 'Рамки'
                          WHEN 'SUNGLASSES' THEN 'Слънчеви очила'
                          WHEN 'LENS' THEN 'Стъкла'
                          WHEN 'CONTACT_LENS' THEN 'Контактни лещи'
                          WHEN 'ACCESSORY' THEN 'Аксесоари'
                          ELSE ''
                        END || ' ' || coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                        coalesce(p.barcode, '') || ' ' || coalesce(p.size_or_diameter, '')
                    ) LIKE '%' || lower(:searchText) || '%'
                ))
              )
            ORDER BY p.brand COLLATE NOCASE, p.model COLLATE NOCASE, p.sph, p.cyl, p.id
            LIMIT :limit OFFSET :offset
            """, nativeQuery = true)
    List<Product> findProductsForQuickSearch(
            @Param("stockFilter") String stockFilter,
            @Param("category") String category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("searchText") String searchText,
            @Param("numericValue") BigDecimal numericValue,
            @Param("planSearch") boolean planSearch,
            @Param("limit") int limit,
            @Param("offset") int offset
    );

    @Query(value = """
            SELECT COUNT(*) FROM products p
            WHERE
              (:stockFilter = 'all'
                OR (:stockFilter = 'non-zero' AND p.quantity <> 0)
                OR (:stockFilter = 'in-stock' AND p.quantity > 0)
                OR (:stockFilter = 'zero-stock' AND (p.quantity IS NULL OR p.quantity = 0))
                OR (:stockFilter = 'negative-stock' AND p.quantity < 0))
              AND (:category = '' OR p.category = :category)
              AND (:brand = '' OR p.brand = :brand)
              AND (:model = '' OR lower(coalesce(p.model, '')) LIKE '%' || lower(:model) || '%')
              AND (:sph IS NULL OR p.sph = :sph)
              AND (:cyl IS NULL OR p.cyl = :cyl)
              AND (:addPower IS NULL OR p.add_power = :addPower)
              AND (
                (:planSearch = true AND p.category IN ('LENS', 'CONTACT_LENS')
              AND p.sph = 0.00
              AND COALESCE(p.cyl, 0) = 0.00
              AND COALESCE(p.add_power, 0) = 0.00
              AND COALESCE(p.prism, 0) = 0.00)
                OR
                (:planSearch = false AND :numericValue IS NULL AND lower(
                    coalesce(p.category, '') || ' ' ||
                    CASE p.category
                      WHEN 'FRAME' THEN 'Рамки'
                      WHEN 'SUNGLASSES' THEN 'Слънчеви очила'
                      WHEN 'LENS' THEN 'Стъкла'
                      WHEN 'CONTACT_LENS' THEN 'Контактни лещи'
                      WHEN 'ACCESSORY' THEN 'Аксесоари'
                      ELSE ''
                    END || ' ' || coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                    coalesce(p.barcode, '') || ' ' || coalesce(p.size_or_diameter, '') || ' ' ||
                    printf('%.2f', p.sph) || ' ' || printf('%.2f', p.cyl) || ' ' ||
                    printf('%.2f', p.add_power) || ' ' || printf('%.2f', p.prism)
                ) LIKE '%' || lower(:searchText) || '%')
                OR
                (:planSearch = false AND :numericValue IS NOT NULL AND (
                    (p.category IN ('LENS', 'CONTACT_LENS') AND (
                        p.sph = :numericValue OR p.cyl = :numericValue
                        OR p.add_power = :numericValue OR p.prism = :numericValue
                    ))
                    OR lower(
                        coalesce(p.category, '') || ' ' ||
                        CASE p.category
                          WHEN 'FRAME' THEN 'Рамки'
                          WHEN 'SUNGLASSES' THEN 'Слънчеви очила'
                          WHEN 'LENS' THEN 'Стъкла'
                          WHEN 'CONTACT_LENS' THEN 'Контактни лещи'
                          WHEN 'ACCESSORY' THEN 'Аксесоари'
                          ELSE ''
                        END || ' ' || coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                        coalesce(p.barcode, '') || ' ' || coalesce(p.size_or_diameter, '')
                    ) LIKE '%' || lower(:searchText) || '%'
                ))
              )
            """, nativeQuery = true)
    long countProductsForQuickSearch(
            @Param("stockFilter") String stockFilter,
            @Param("category") String category,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("sph") BigDecimal sph,
            @Param("cyl") BigDecimal cyl,
            @Param("addPower") BigDecimal addPower,
            @Param("searchText") String searchText,
            @Param("numericValue") BigDecimal numericValue,
            @Param("planSearch") boolean planSearch
    );

    @Query("SELECT DISTINCT p.category, p.brand, p.model FROM Product p ORDER BY p.category, p.brand, p.model")
    List<Object[]> findDistinctReportProductFilters();

    @Query(value = """
            SELECT p.* FROM products p
            WHERE (:categoryCsv = '' OR instr(',' || :categoryCsv || ',', ',' || p.category || ',') > 0)
              AND (:brand = '' OR p.brand = :brand)
              AND (:model = '' OR p.model = :model)
              AND (
                (:planSearch = true
                  AND p.category IN ('LENS', 'CONTACT_LENS')
                  AND p.sph = 0.00
                  AND COALESCE(p.cyl, 0) = 0.00
                  AND COALESCE(p.add_power, 0) = 0.00
                  AND COALESCE(p.prism, 0) = 0.00)
                OR
                (:planSearch = false AND lower(
                    coalesce(p.brand, '') || ' ' || coalesce(p.model, '') || ' ' ||
                    's' || printf('%.2f', p.sph) || ' ' ||
                    'c' || printf('%.2f', p.cyl) || ' ' ||
                    'a' || printf('%.2f', p.add_power) || ' ' ||
                    'p' || printf('%.2f', p.prism) || ' ' ||
                    coalesce(p.size_or_diameter, '') || ' ' || coalesce(p.barcode, '')
                ) LIKE '%' || lower(:query) || '%')
              )
            ORDER BY p.brand COLLATE NOCASE, p.model COLLATE NOCASE, p.sph, p.cyl, p.id
            LIMIT 40 OFFSET :offset
            """, nativeQuery = true)
    List<Product> searchReportProducts(
            @Param("query") String query,
            @Param("categoryCsv") String categoryCsv,
            @Param("brand") String brand,
            @Param("model") String model,
            @Param("offset") int offset,
            @Param("planSearch") boolean planSearch
    );
}

