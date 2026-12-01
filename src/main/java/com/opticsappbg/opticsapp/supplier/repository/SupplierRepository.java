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
                    WHERE s.company_name GLOB :searchPattern
                    ORDER BY s.company_name COLLATE NOCASE ASC
                    """,
            countQuery = """
                    SELECT COUNT(*)
                    FROM suppliers s
                    WHERE s.company_name GLOB :searchPattern
                    """,
            nativeQuery = true
    )
    Page<Supplier> searchSuppliers(
            @Param("searchPattern") String searchPattern,
            Pageable pageable
    );

    List<Supplier> findAllByOrderByCompanyNameAsc();
}