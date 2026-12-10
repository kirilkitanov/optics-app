package com.opticsappbg.opticsapp.customer.repository;

import com.opticsappbg.opticsapp.customer.model.CustomerPayment;
import com.opticsappbg.opticsapp.order.model.OrderStatus;
import com.opticsappbg.opticsapp.customer.model.PaymentMethod;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.LocalDateTime;
import java.util.Set;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface CustomerPaymentRepository
        extends JpaRepository<CustomerPayment, Long> {

    List<CustomerPayment> findByOrder_Customer_IdAndOrder_StatusNot(
            Long customerId,
            OrderStatus status
    );

    List<CustomerPayment> findByOrder_IdAndOrder_StatusNot(
            Long orderId,
            OrderStatus status
    );

    List<CustomerPayment> findByOrder_IdOrderByPaymentDateDesc(Long orderId);

    List<CustomerPayment> findByOrder_IdInOrderByPaymentDateDesc(List<Long> orderIds);

    List<CustomerPayment> findByOrder_IdInOrderByPaymentDateAsc(List<Long> orderIds);

    @Query("""
            SELECT p
            FROM CustomerPayment p
            JOIN FETCH p.order o
            JOIN FETCH o.customer c
            LEFT JOIN FETCH p.createdBy u
            WHERE (:fromDate IS NULL OR p.paymentDate >= :fromDate)
              AND (:toDate IS NULL OR p.paymentDate < :toDate)
              AND (:userId IS NULL OR u.id = :userId)
              AND (:customerId IS NULL OR c.id = :customerId)
              AND p.paymentMethod IN :methods
            """)
    List<CustomerPayment> findForPaymentReport(
            @Param("fromDate") LocalDateTime fromDate,
            @Param("toDate") LocalDateTime toDate,
            @Param("userId") Long userId,
            @Param("customerId") Long customerId,
            @Param("methods") Set<PaymentMethod> methods
    );

}
