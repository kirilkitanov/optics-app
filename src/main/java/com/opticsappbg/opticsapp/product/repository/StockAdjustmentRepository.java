package com.opticsappbg.opticsapp.product.repository;

import com.opticsappbg.opticsapp.product.model.StockAdjustment;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.EntityGraph;

import java.util.List;

public interface StockAdjustmentRepository
        extends JpaRepository<StockAdjustment, Long> {

    List<StockAdjustment> findByProductIdOrderByCreatedOnDesc(Long productId);

    @EntityGraph(attributePaths = {"product", "performedBy"})
    List<StockAdjustment> findAllByOrderByCreatedOnDesc();

    boolean existsByProduct_Id(Long productId);
}

