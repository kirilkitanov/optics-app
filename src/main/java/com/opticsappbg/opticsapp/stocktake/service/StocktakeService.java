package com.opticsappbg.opticsapp.stocktake.service;

import com.opticsappbg.opticsapp.activity.model.ActivityAction;
import com.opticsappbg.opticsapp.activity.service.ActivityLogService;
import com.opticsappbg.opticsapp.product.model.Product;
import com.opticsappbg.opticsapp.product.repository.ProductRepository;
import com.opticsappbg.opticsapp.stocktake.model.Stocktake;
import com.opticsappbg.opticsapp.stocktake.model.StocktakeItem;
import com.opticsappbg.opticsapp.stocktake.repository.StocktakeRepository;
import com.opticsappbg.opticsapp.user.model.User;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

@Service
@RequiredArgsConstructor
public class StocktakeService {

    private final StocktakeRepository stocktakeRepository;
    private final ProductRepository productRepository;
    private final ActivityLogService activityLogService;

    @Transactional
    public Stocktake createStocktake(List<Long> productIds, User createdBy) {

        if (productIds == null || productIds.isEmpty()) {
            throw new IllegalArgumentException(
                    "Не са избрани продукти за ревизията."
            );
        }

        if (createdBy == null) {
            throw new IllegalArgumentException(
                    "Не е намерен потребителят, създаващ ревизията."
            );
        }

        Set<Long> uniqueIds = new LinkedHashSet<>(productIds);

        if (uniqueIds.contains(null)) {
            throw new IllegalArgumentException(
                    "Списъкът съдържа невалиден продукт."
            );
        }

        List<Product> products =
                productRepository.findAllById(uniqueIds);

        if (products.size() != uniqueIds.size()) {
            throw new IllegalArgumentException(
                    "Някои от избраните продукти не съществуват."
            );
        }

        Stocktake stocktake = Stocktake.builder()
                .createdOn(LocalDateTime.now())
                .createdBy(createdBy)
                .build();

        for (Product product : products) {

            StocktakeItem item = StocktakeItem.builder()
                    .stocktake(stocktake)
                    .product(product)
                    .initialQuantity(
                            product.getQuantity() != null
                                    ? product.getQuantity()
                                    : 0
                    )
                    .countedQuantity(null)
                    .appliedDifference(0)
                    .build();

            stocktake.getItems().add(item);
        }

        Stocktake savedStocktake = stocktakeRepository.save(stocktake);

        activityLogService.log(
                ActivityAction.CREATE,
                "STOCKTAKE",
                savedStocktake.getId(),
                "Създадена складова ревизия №" + savedStocktake.getId()
        );

        return savedStocktake;
    }

    @Transactional(readOnly = true)
    public List<Stocktake> getAllStocktakes() {
        return stocktakeRepository.findAllByOrderByCreatedOnDesc();
    }

    @Transactional(readOnly = true)
    public Stocktake getStocktakeById(Long id) {
        return stocktakeRepository.findWithItemsAndProductsById(id)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Не е намерена складова ревизия с ID: " + id
                ));
    }
}
