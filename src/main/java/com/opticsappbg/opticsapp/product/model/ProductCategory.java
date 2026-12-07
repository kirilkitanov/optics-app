package com.opticsappbg.opticsapp.product.model;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum ProductCategory {
    FRAME("Рамки"),
    SUNGLASSES("Слънчеви очила"),
    LENS("Стъкла"),
    CONTACT_LENS("Контактни лещи"),
    ACCESSORY("Аксесоари");

    private final String displayName;
}