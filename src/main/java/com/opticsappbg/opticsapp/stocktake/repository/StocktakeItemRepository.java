package com.opticsappbg.opticsapp.stocktake.repository;

import com.opticsappbg.opticsapp.stocktake.model.StocktakeItem;
import org.springframework.data.jpa.repository.JpaRepository;

public interface StocktakeItemRepository extends JpaRepository<StocktakeItem, Long> {
}
