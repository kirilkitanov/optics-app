package com.opticsappbg.opticsapp.web.dto;

public record ProductListFilterRequest(
        String stockFilter,
        String search,
        String category,
        String brand,
        String model,
        String sph,
        String cyl,
        String addPower
) {
}
