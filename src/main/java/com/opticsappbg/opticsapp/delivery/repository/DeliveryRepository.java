package com.opticsappbg.opticsapp.delivery.repository;

import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.web.dto.SupplierAmountTotalDto;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface DeliveryRepository extends JpaRepository<Delivery, Long> {

    @Query(
        value = """
            SELECT d.*
            FROM deliveries d
            JOIN suppliers s ON s.id = d.supplier_id
            WHERE (
                :searchPattern IS NULL
                OR d.invoice_number GLOB :searchPattern
                OR s.company_name GLOB :searchPattern
            )
            AND (:startDate IS NULL OR d.invoice_date >= :startDate)
            AND (:endDate IS NULL OR d.invoice_date < :endDate)
            ORDER BY d.invoice_date DESC, d.id DESC
            """,
        countQuery = """
            SELECT COUNT(*)
            FROM deliveries d
            JOIN suppliers s ON s.id = d.supplier_id
            WHERE (
                :searchPattern IS NULL
                OR d.invoice_number GLOB :searchPattern
                OR s.company_name GLOB :searchPattern
            )
            AND (:startDate IS NULL OR d.invoice_date >= :startDate)
            AND (:endDate IS NULL OR d.invoice_date < :endDate)
            """,
        nativeQuery = true
    )
    Page<Delivery> searchDeliveries(
            @Param("searchPattern") String searchPattern,
            @Param("startDate") String startDate,
            @Param("endDate") String endDate,
            Pageable pageable
    );

    @Query("""
    SELECT DISTINCT d
    FROM Delivery d
    JOIN FETCH d.supplier
    LEFT JOIN FETCH d.items i
    LEFT JOIN FETCH i.product
    WHERE d.id = :id
    """)
    Optional<Delivery> findByIdWithItemsAndProducts(@Param("id") Long id);

    @Query("""
    SELECT d.id, SUM(i.quantity)
    FROM Delivery d
    LEFT JOIN d.items i
    WHERE d.id IN :deliveryIds
    GROUP BY d.id
    """)
    List<Object[]> sumItemQuantitiesByDeliveryIds(
            @Param("deliveryIds") List<Long> deliveryIds
    );

    List<Delivery> findBySupplier_Id(Long supplierId);

    @Query("""
    SELECT new com.opticsappbg.opticsapp.web.dto.SupplierAmountTotalDto(
        d.supplier.id, SUM(d.totalAmount)
    )
    FROM Delivery d
    WHERE d.supplier.id IN :supplierIds
    GROUP BY d.supplier.id
    """)
    List<SupplierAmountTotalDto> sumTotalAmountsBySupplierIds(
            @Param("supplierIds") List<Long> supplierIds
    );


    Optional<Delivery> findFirstByItems_Product_IdOrderByInvoiceDateDescIdDesc(Long productId);

    @Query("""
    SELECT DISTINCT d FROM Delivery d
    JOIN FETCH d.supplier s
    LEFT JOIN FETCH d.createdBy
    LEFT JOIN FETCH d.items i
    LEFT JOIN FETCH i.product
    WHERE (:startDate IS NULL OR d.invoiceDate >= :startDate)
      AND (:endDate IS NULL OR d.invoiceDate < :endDate)
    ORDER BY d.invoiceDate DESC
    """)
    List<Delivery> findAllForReport(
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );

    @Query("""
    SELECT DISTINCT d FROM Delivery d
    JOIN FETCH d.supplier s
    LEFT JOIN FETCH d.createdBy
    LEFT JOIN FETCH d.items i
    LEFT JOIN FETCH i.product
    WHERE (:endDate IS NULL OR d.invoiceDate < :endDate)
      AND (:supplierId IS NULL OR s.id = :supplierId)
    ORDER BY d.invoiceDate DESC
    """)
    List<Delivery> findAllForReportBySupplierId(
            @Param("endDate") LocalDateTime endDate,
            @Param("supplierId") Long supplierId
    );

    @Query("""
    SELECT d FROM Delivery d
    JOIN FETCH d.supplier s
    WHERE (:startDate IS NULL OR d.invoiceDate >= :startDate)
      AND (:endDate IS NULL OR d.invoiceDate < :endDate)
    ORDER BY d.invoiceDate DESC
    """)
    List<Delivery> findAllForSearch(
            @Param("startDate") LocalDateTime startDate,
            @Param("endDate") LocalDateTime endDate
    );
}
