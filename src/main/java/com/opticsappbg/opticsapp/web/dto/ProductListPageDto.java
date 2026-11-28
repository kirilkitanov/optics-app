package com.opticsappbg.opticsapp.web.dto;

import java.util.List;

public record ProductListPageDto(
        List<ProductListItemDto> content,
        long totalElements,
        long inStockCount,
        long negativeStockCount,
        boolean hasMore
) {
}
