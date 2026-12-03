package com.opticsappbg.opticsapp.supplier.repository;

import com.opticsappbg.opticsapp.supplier.model.SupplierPayment;
import com.opticsappbg.opticsapp.web.dto.SupplierAmountTotalDto;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.time.LocalDateTime;
import java.util.Set;
import com.opticsappbg.opticsapp.customer.model.PaymentMethod;

public interface SupplierPaymentRepository extends JpaRepository<SupplierPayment, Long> {

    List<SupplierPayment> findByDelivery_IdOrderByPaymentDateDesc(Long deliveryId);

    List<SupplierPayment> findByDelivery_IdInOrderByPaymentDateAsc(List<Long> deliveryIds);

    List<SupplierPayment> findByDelivery_IdInOrderByPaymentDateDesc(List<Long> deliveryIds);

    List<SupplierPayment> findBySupplier_IdOrderByPaymentDateDesc(Long supplierId);

    @Query("""
            SELECT p
            FROM SupplierPayment p
            JOIN FETCH p.supplier s
            LEFT JOIN FETCH p.delivery d
            LEFT JOIN FETCH p.createdBy u
            WHERE (:fromDate IS NULL OR p.paymentDate >= :fromDate)
              AND (:toDate IS NULL OR p.paymentDate < :toDate)
              AND (:userId IS NULL OR u.id = :userId)
              AND (:supplierId IS NULL OR s.id = :supplierId)
              AND p.paymentMethod IN :methods
            """)
    List<SupplierPayment> findForPaymentReport(
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate,
            @Param("userId") Long userId,
            @Param("supplierId") Long supplierId,
            @Param("methods") Set<PaymentMethod> methods
    );

    @Query("""
    SELECT new com.opticsappbg.opticsapp.web.dto.SupplierAmountTotalDto(
        p.supplier.id, SUM(p.amount)
    )
    FROM SupplierPayment p
    WHERE p.supplier.id IN :supplierIds
    GROUP BY p.supplier.id
    """)
    List<SupplierAmountTotalDto> sumAmountsBySupplierIds(
            @Param("supplierIds") List<Long> supplierIds
    );

}