package com.opticsappbg.opticsapp.delivery.model;

import jakarta.persistence.*;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

@Getter
@Setter
@NoArgsConstructor
@Entity
@Table(name = "delivery_drafts", indexes = {
        @Index(name = "idx_delivery_drafts_status", columnList = "status"),
        @Index(name = "idx_delivery_drafts_updated_on", columnList = "updated_on")
})
public class DeliveryDraft {

    @Id
    @Column(length = 36, nullable = false, updatable = false)
    private String id;

    @Column(name = "owner_user_id", nullable = false)
    private Long ownerUserId;

    @Column(nullable = false, length = 20)
    private String status = "EDITING";

    @Column(name = "created_on", nullable = false)
    private LocalDateTime createdOn;

    @Column(name = "updated_on", nullable = false)
    private LocalDateTime updatedOn;

    @Column(name = "last_error", length = 2000)
    private String lastError;

    @Column(name = "delivery_id")
    private Long deliveryId;

    @Column(name = "invoice_number", length = 100)
    private String invoiceNumber;

    @Column(name = "invoice_date")
    private LocalDate invoiceDate;

    @Enumerated(EnumType.STRING)
    @Column(name = "document_type", length = 30)
    private DeliveryDocumentType documentType = DeliveryDocumentType.INVOICE;

    @Column(name = "supplier_id")
    private Long supplierId;

    @Column(length = 500)
    private String note;

    @Column(name = "discount_percentage", precision = 12, scale = 2)
    private BigDecimal discountPercentage;

    @Column(name = "total_amount", precision = 12, scale = 2)
    private BigDecimal totalAmount;

    @Column(name = "update_product_purchase_prices")
    private boolean updateProductPurchasePrices = true;

    @OneToMany(mappedBy = "draft", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("lineNumber ASC")
    private List<DeliveryDraftItem> items = new ArrayList<>();

    public void addItem(DeliveryDraftItem item) {
        item.setDraft(this);
        items.add(item);
    }

    public void replaceItems(List<DeliveryDraftItem> newItems) {
        items.clear();
        for (DeliveryDraftItem item : newItems) {
            addItem(item);
        }
    }
}
