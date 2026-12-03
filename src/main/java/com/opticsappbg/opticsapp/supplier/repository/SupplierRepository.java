package com.opticsappbg.opticsapp.supplier.repository;

import com.opticsappbg.opticsapp.supplier.model.Supplier;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface SupplierRepository extends JpaRepository<Supplier, Long> {

    Optional<Supplier> findByCompanyNameIgnoreCase(String companyName);

    @Query(
            value = """
                    SELECT s.*
                    FROM suppliers s
                    WHERE (
                        :searchPattern IS NULL
                        OR s.company_name GLOB :searchPattern
                        OR COALESCE(s.eik, '') GLOB :searchPattern
                        OR COALESCE(s.phone, '') GLOB :searchPattern
                    )
                    ORDER BY s.company_name COLLATE NOCASE ASC, s.id ASC
                    """,
            countQuery = """
                    SELECT COUNT(*)
                    FROM suppliers s
                    WHERE (
                        :searchPattern IS NULL
                        OR s.company_name GLOB :searchPattern
                        OR COALESCE(s.eik, '') GLOB :searchPattern
                        OR COALESCE(s.phone, '') GLOB :searchPattern
                    )
                    """,
            nativeQuery = true
    )
    Page<Supplier> searchSuppliers(
            @Param("searchPattern") String searchPattern,
            Pageable pageable
    );



    @Query(
            value = """
                    WITH delivery_totals AS (
                        SELECT
                            supplier_id,
                            SUM(CAST(ROUND(COALESCE(total_amount, 0) * 100) AS INTEGER)) AS total_cents
                        FROM deliveries
                        GROUP BY supplier_id
                    ),
                    payment_totals AS (
                        SELECT
                            supplier_id,
                            SUM(CAST(ROUND(COALESCE(amount, 0) * 100) AS INTEGER)) AS paid_cents
                        FROM supplier_payments
                        GROUP BY supplier_id
                    )
                    SELECT s.*
                    FROM suppliers s
                    LEFT JOIN delivery_totals dt ON dt.supplier_id = s.id
                    LEFT JOIN payment_totals pt ON pt.supplier_id = s.id
                    WHERE (
                        :searchPattern IS NULL
                        OR s.company_name GLOB :searchPattern
                        OR COALESCE(s.eik, '') GLOB :searchPattern
                        OR COALESCE(s.phone, '') GLOB :searchPattern
                    )
                    AND (
                        :balanceFilter = 'all'
                        OR (:balanceFilter = 'owed'
                            AND COALESCE(dt.total_cents, 0) - COALESCE(pt.paid_cents, 0) > 0)
                        OR (:balanceFilter = 'zero'
                            AND COALESCE(dt.total_cents, 0) - COALESCE(pt.paid_cents, 0) = 0)
                        OR (:balanceFilter = 'refund'
                            AND COALESCE(dt.total_cents, 0) - COALESCE(pt.paid_cents, 0) < 0)
                    )
                    ORDER BY s.company_name COLLATE NOCASE ASC, s.id ASC
                    """,
            countQuery = """
                    WITH delivery_totals AS (
                        SELECT
                            supplier_id,
                            SUM(CAST(ROUND(COALESCE(total_amount, 0) * 100) AS INTEGER)) AS total_cents
                        FROM deliveries
                        GROUP BY supplier_id
                    ),
                    payment_totals AS (
                        SELECT
                            supplier_id,
                            SUM(CAST(ROUND(COALESCE(amount, 0) * 100) AS INTEGER)) AS paid_cents
                        FROM supplier_payments
                        GROUP BY supplier_id
                    )
                    SELECT COUNT(*)
                    FROM suppliers s
                    LEFT JOIN delivery_totals dt ON dt.supplier_id = s.id
                    LEFT JOIN payment_totals pt ON pt.supplier_id = s.id
                    WHERE (
                        :searchPattern IS NULL
                        OR s.company_name GLOB :searchPattern
                        OR COALESCE(s.eik, '') GLOB :searchPattern
                        OR COALESCE(s.phone, '') GLOB :searchPattern
                    )
                    AND (
                        :balanceFilter = 'all'
                        OR (:balanceFilter = 'owed'
                            AND COALESCE(dt.total_cents, 0) - COALESCE(pt.paid_cents, 0) > 0)
                        OR (:balanceFilter = 'zero'
                            AND COALESCE(dt.total_cents, 0) - COALESCE(pt.paid_cents, 0) = 0)
                        OR (:balanceFilter = 'refund'
                            AND COALESCE(dt.total_cents, 0) - COALESCE(pt.paid_cents, 0) < 0)
                    )
                    """,
            nativeQuery = true
    )
    Page<Supplier> searchSuppliers(
            @Param("searchPattern") String searchPattern,
            @Param("balanceFilter") String balanceFilter,
            Pageable pageable
    );

    List<Supplier> findAllByOrderByCompanyNameAsc();
}