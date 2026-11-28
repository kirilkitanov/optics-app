package com.opticsappbg.opticsapp.product.model;

import com.opticsappbg.opticsapp.user.model.User;
import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;
import java.math.BigDecimal;

@Getter
@Setter
@Builder
@AllArgsConstructor
@NoArgsConstructor
@Entity
@Table(name = "stock_adjustments")
public class StockAdjustment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "product_id", nullable = false)
    private Product product;

    @Column(name = "previous_quantity", nullable = false)
    private Integer previousQuantity;

    @Column(name = "new_quantity", nullable = false)
    private Integer newQuantity;

    @Column(nullable = false)
    private Integer difference;

    @Column(name = "purchase_price_at_adjustment", precision = 12, scale = 2)
    private BigDecimal purchasePriceAtAdjustment;

    @Column(name = "retail_price_at_adjustment", precision = 12, scale = 2)
    private BigDecimal retailPriceAtAdjustment;

    @Column(nullable = false)
    private LocalDateTime createdOn;

    @Column(length = 200)
    private String reason;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "performed_by", nullable = false)
    private User performedBy;
}

