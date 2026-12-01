package com.opticsappbg.opticsapp.customer.repository;

import com.opticsappbg.opticsapp.customer.model.Customer;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface CustomerRepository extends JpaRepository<Customer, Long> {

    @Query(
            value = """
                    SELECT c.*
                    FROM customers c
                    WHERE (
                        :searchPattern IS NULL
                        OR c.full_name GLOB :searchPattern
                        OR c.phone GLOB :searchPattern
                    )
                    ORDER BY c.id ASC
                    """,
            countQuery = """
                    SELECT COUNT(*)
                    FROM customers c
                    WHERE (
                        :searchPattern IS NULL
                        OR c.full_name GLOB :searchPattern
                        OR c.phone GLOB :searchPattern
                    )
                    """,
            nativeQuery = true
    )
    Page<Customer> searchCustomers(
            @Param("searchPattern") String searchPattern,
            Pageable pageable
    );

    @Query(
            value = """
                    WITH order_totals AS (
                        SELECT
                            o.customer_id,
                            SUM(
                                CASE
                                    WHEN o.status <> 'CANCELLED'
                                    THEN CAST(ROUND(o.total * 100) AS INTEGER)
                                    ELSE 0
                                END
                            ) AS total_cents
                        FROM orders o
                        GROUP BY o.customer_id
                    ),
                    payment_totals AS (
                        SELECT
                            o.customer_id,
                            SUM(
                                CASE
                                    WHEN o.status <> 'CANCELLED'
                                    THEN CAST(ROUND(COALESCE(p.amount, 0) * 100) AS INTEGER)
                                    ELSE 0
                                END
                            ) AS paid_cents,
                            SUM(
                                CASE
                                    WHEN o.status = 'CANCELLED'
                                    THEN CAST(ROUND(COALESCE(p.amount, 0) * 100) AS INTEGER)
                                    ELSE 0
                                END
                            ) AS cancelled_paid_cents
                        FROM orders o
                        LEFT JOIN customer_payments p ON p.order_id = o.id
                        GROUP BY o.customer_id
                    )
                    SELECT c.*
                    FROM customers c
                    LEFT JOIN order_totals ot ON ot.customer_id = c.id
                    LEFT JOIN payment_totals pt ON pt.customer_id = c.id
                    WHERE (
                        :searchPattern IS NULL
                        OR c.full_name GLOB :searchPattern
                        OR c.phone GLOB :searchPattern
                    )
                    AND (
                        (:balanceFilter = 'debtors'
                            AND (
                                COALESCE(ot.total_cents, 0)
                                - COALESCE(pt.paid_cents, 0)
                                - COALESCE(pt.cancelled_paid_cents, 0)
                            ) > 0)
                        OR (:balanceFilter = 'no-debt'
                            AND (
                                COALESCE(ot.total_cents, 0)
                                - COALESCE(pt.paid_cents, 0)
                                - COALESCE(pt.cancelled_paid_cents, 0)
                            ) = 0)
                        OR (:balanceFilter = 'creditors'
                            AND (
                                COALESCE(ot.total_cents, 0)
                                - COALESCE(pt.paid_cents, 0)
                                - COALESCE(pt.cancelled_paid_cents, 0)
                            ) < 0)
                    )
                    ORDER BY c.id ASC
                    """,
            countQuery = """
                    WITH order_totals AS (
                        SELECT
                            o.customer_id,
                            SUM(
                                CASE
                                    WHEN o.status <> 'CANCELLED'
                                    THEN CAST(ROUND(o.total * 100) AS INTEGER)
                                    ELSE 0
                                END
                            ) AS total_cents
                        FROM orders o
                        GROUP BY o.customer_id
                    ),
                    payment_totals AS (
                        SELECT
                            o.customer_id,
                            SUM(
                                CASE
                                    WHEN o.status <> 'CANCELLED'
                                    THEN CAST(ROUND(COALESCE(p.amount, 0) * 100) AS INTEGER)
                                    ELSE 0
                                END
                            ) AS paid_cents,
                            SUM(
                                CASE
                                    WHEN o.status = 'CANCELLED'
                                    THEN CAST(ROUND(COALESCE(p.amount, 0) * 100) AS INTEGER)
                                    ELSE 0
                                END
                            ) AS cancelled_paid_cents
                        FROM orders o
                        LEFT JOIN customer_payments p ON p.order_id = o.id
                        GROUP BY o.customer_id
                    )
                    SELECT COUNT(*)
                    FROM customers c
                    LEFT JOIN order_totals ot ON ot.customer_id = c.id
                    LEFT JOIN payment_totals pt ON pt.customer_id = c.id
                    WHERE (
                        :searchPattern IS NULL
                        OR c.full_name GLOB :searchPattern
                        OR c.phone GLOB :searchPattern
                    )
                    AND (
                        (:balanceFilter = 'debtors'
                            AND (
                                COALESCE(ot.total_cents, 0)
                                - COALESCE(pt.paid_cents, 0)
                                - COALESCE(pt.cancelled_paid_cents, 0)
                            ) > 0)
                        OR (:balanceFilter = 'no-debt'
                            AND (
                                COALESCE(ot.total_cents, 0)
                                - COALESCE(pt.paid_cents, 0)
                                - COALESCE(pt.cancelled_paid_cents, 0)
                            ) = 0)
                        OR (:balanceFilter = 'creditors'
                            AND (
                                COALESCE(ot.total_cents, 0)
                                - COALESCE(pt.paid_cents, 0)
                                - COALESCE(pt.cancelled_paid_cents, 0)
                            ) < 0)
                    )
                    """,
            nativeQuery = true
    )
    Page<Customer> searchCustomersByBalance(
            @Param("searchPattern") String searchPattern,
            @Param("balanceFilter") String balanceFilter,
            Pageable pageable
    );
}
