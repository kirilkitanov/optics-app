package com.opticsappbg.opticsapp.delivery.model;

import com.opticsappbg.opticsapp.product.model.ProductCategory;
import jakarta.persistence.*;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "delivery_draft_items", indexes = {
        @Index(name = "idx_delivery_draft_items_draft", columnList = "draft_id,line_number")
})
public class DeliveryDraftItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "draft_id", nullable = false)
    private DeliveryDraft draft;

    @Column(name = "line_number", nullable = false)
    private Integer lineNumber;

    @Column(name = "product_id")
    private Long productId;

    @Column(name = "new_product_key", length = 100)
    private String newProductKey;

    @Enumerated(EnumType.STRING)
    @Column(length = 30)
    private ProductCategory category;

    @Column(length = 255)
    private String brand;

    @Column(length = 255)
    private String model;

    @Column(length = 100)
    private String barcode;

    @Column(name = "size_or_diameter", length = 100)
    private String sizeOrDiameter;

    @Column(precision = 12, scale = 2)
    private BigDecimal sph;

    @Column(precision = 12, scale = 2)
    private BigDecimal cyl;

    @Column(name = "add_power", precision = 12, scale = 2)
    private BigDecimal addPower;

    @Column(precision = 12, scale = 2)
    private BigDecimal prism;

    private Integer quantity;

    @Column(name = "purchase_price_at_delivery", precision = 12, scale = 2)
    private BigDecimal purchasePriceAtDelivery;

    @Column(name = "retail_price", precision = 12, scale = 2)
    private BigDecimal retailPrice;
}
