package com.opticsappbg.opticsapp.delivery.service;

import com.opticsappbg.opticsapp.delivery.model.DeliveryDraft;
import com.opticsappbg.opticsapp.delivery.model.DeliveryDraftItem;
import com.opticsappbg.opticsapp.delivery.repository.DeliveryDraftRepository;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryItemRequest;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryRequest;
import com.opticsappbg.opticsapp.product.model.ProductCategory;
import java.math.BigDecimal;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreview;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreviewItem;
import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.BatchPreparedStatementSetter;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeliveryDraftService {

    private final DeliveryDraftRepository draftRepository;
    private final JdbcTemplate jdbcTemplate;

    @Transactional
    public DeliveryDraft createFromPreview(
            DeliveryImportPreview preview,
            Long ownerUserId,
            CreateDeliveryRequest header) {

        if (preview == null || !preview.isValid()) {
            throw new IllegalArgumentException("Excel прегледът не е валиден.");
        }

        DeliveryDraft draft = newDraft(ownerUserId, null);
        copyHeader(header, draft);

        List<DeliveryDraftItem> items = new ArrayList<>(preview.getItems().size());
        int lineNumber = 0;
        for (DeliveryImportPreviewItem source : preview.getItems()) {
            CreateDeliveryItemRequest request = new CreateDeliveryItemRequest();
            request.setProductId(source.getProductId());
            request.setNewProductKey(source.getNewProductKey());
            request.setCategory(source.getCategory());
            request.setBrand(source.getBrand());
            request.setModel(source.getModel());
            request.setBarcode(source.getBarcode());
            request.setSizeOrDiameter(source.getSizeOrDiameter());
            request.setSph(source.getSph());
            request.setCyl(source.getCyl());
            request.setAddPower(source.getAddPower());
            request.setPrism(source.getPrism());
            request.setQuantity(source.getQuantity());
            request.setPurchasePriceAtDelivery(source.getPurchasePriceAtDelivery());
            request.setRetailPrice(source.getRetailPrice());
            items.add(toDraftItem(request, lineNumber++));
        }

        persistItemsInBatch(draft, items);
        return draft;
    }

    public CreateDeliveryRequest createNewDeliveryRequest() {
        CreateDeliveryRequest request = new CreateDeliveryRequest();
        CreateDeliveryItemRequest initialItem = new CreateDeliveryItemRequest();
        initialItem.setCategory(ProductCategory.LENS);
        initialItem.setQuantity(1);
        initialItem.setSph(BigDecimal.ZERO);
        initialItem.setCyl(BigDecimal.ZERO);
        initialItem.setAddPower(BigDecimal.ZERO);
        initialItem.setPrism(BigDecimal.ZERO);
        request.setItems(List.of(initialItem));
        return request;
    }

    @Transactional(readOnly = true)
    public Optional<DeliveryDraft> findEditableDraft(String draftId, Long ownerUserId) {
        try {
            DeliveryDraft draft = getDraft(draftId, ownerUserId);
            return "EDITING".equals(draft.getStatus())
                    ? Optional.of(draft)
                    : Optional.empty();
        } catch (RuntimeException ignored) {
            return Optional.empty();
        }
    }

    @Transactional
    public DeliveryDraft createFromRequest(
            CreateDeliveryRequest request,
            Long ownerUserId,
            Long deliveryId) {

        if (request == null || request.getItems() == null || request.getItems().isEmpty()) {
            throw new IllegalArgumentException("Доставката трябва да съдържа поне един продукт.");
        }

        DeliveryDraft draft = newDraft(ownerUserId, deliveryId);
        copyHeader(request, draft);

        List<DeliveryDraftItem> items = new ArrayList<>(request.getItems().size());
        for (int i = 0; i < request.getItems().size(); i++) {
            items.add(toDraftItem(request.getItems().get(i), i));
        }
        persistItemsInBatch(draft, items);

        return draft;
    }

    @Transactional(readOnly = true)
    public Optional<DeliveryDraft> findLatestNewDraft(Long ownerUserId) {
        return draftRepository
                .findFirstByOwnerUserIdAndDeliveryIdIsNullAndStatusOrderByUpdatedOnDesc(
                        ownerUserId,
                        "EDITING"
                );
    }

    @Transactional(readOnly = true)
    public Optional<DeliveryDraft> findLatestEditDraft(Long ownerUserId, Long deliveryId) {
        return draftRepository
                .findFirstByOwnerUserIdAndDeliveryIdAndStatusOrderByUpdatedOnDesc(
                        ownerUserId,
                        deliveryId,
                        "EDITING"
                );
    }

    @Transactional(readOnly = true)
    public DeliveryDraft getDraft(String draftId, Long ownerUserId) {
        return draftRepository.findByIdAndOwnerUserId(draftId, ownerUserId)
                .orElseThrow(() -> new IllegalArgumentException(
                        "Черновата на доставката не е намерена или вече не е достъпна."
                ));
    }

    @Transactional
    public void saveHeader(
            String draftId,
            Long ownerUserId,
            CreateDeliveryRequest header) {

        DeliveryDraft draft = getEditableDraft(draftId, ownerUserId);
        copyHeader(header, draft);
        draft.setUpdatedOn(LocalDateTime.now());
        // draft е managed в текущата транзакция; dirty checking записва само заглавните полета.
    }

    @Transactional
    public void saveItem(
            String draftId,
            Long ownerUserId,
            int lineNumber,
            CreateDeliveryItemRequest request) {

        DeliveryDraft draft = getEditableDraft(draftId, ownerUserId);
        int itemCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM delivery_draft_items WHERE draft_id = ?",
                Integer.class,
                draftId
        );

        if (lineNumber < 0 || lineNumber > itemCount) {
            throw new IllegalArgumentException("Невалиден номер на ред в доставката.");
        }

        if (lineNumber == itemCount) {
            insertDraftItem(draftId, toDraftItem(request, lineNumber));
        } else {
            int updated = jdbcTemplate.update("""
                    UPDATE delivery_draft_items
                    SET product_id = ?, new_product_key = ?, category = ?, brand = ?,
                        model = ?, barcode = ?, size_or_diameter = ?, sph = ?, cyl = ?,
                        add_power = ?, prism = ?, quantity = ?,
                        purchase_price_at_delivery = ?, retail_price = ?
                    WHERE draft_id = ? AND line_number = ?
                    """,
                    request.getProductId(),
                    request.getNewProductKey(),
                    request.getCategory() == null ? null : request.getCategory().name(),
                    request.getBrand(),
                    request.getModel(),
                    request.getBarcode(),
                    request.getSizeOrDiameter(),
                    request.getSph(),
                    request.getCyl(),
                    request.getAddPower(),
                    request.getPrism(),
                    request.getQuantity(),
                    request.getPurchasePriceAtDelivery(),
                    request.getRetailPrice(),
                    draftId,
                    lineNumber
            );
            if (updated != 1) {
                throw new IllegalArgumentException("Редът не е намерен.");
            }
        }

        draft.setUpdatedOn(LocalDateTime.now());
    }

    @Transactional
    public void removeItem(
            String draftId,
            Long ownerUserId,
            int lineNumber) {

        DeliveryDraft draft = getEditableDraft(draftId, ownerUserId);
        int itemCount = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM delivery_draft_items WHERE draft_id = ?",
                Integer.class,
                draftId
        );

        if (itemCount <= 1) {
            throw new IllegalArgumentException("Доставката трябва да съдържа поне един продукт.");
        }

        int deleted = jdbcTemplate.update(
                "DELETE FROM delivery_draft_items WHERE draft_id = ? AND line_number = ?",
                draftId,
                lineNumber
        );
        if (deleted != 1) {
            throw new IllegalArgumentException("Редът не е намерен.");
        }

        jdbcTemplate.update("""
                UPDATE delivery_draft_items
                SET line_number = line_number - 1
                WHERE draft_id = ? AND line_number > ?
                """,
                draftId,
                lineNumber
        );

        draft.setUpdatedOn(LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public CreateDeliveryRequest toDeliveryRequest(String draftId, Long ownerUserId) {
        DeliveryDraft draft = getDraft(draftId, ownerUserId);
        CreateDeliveryRequest request = new CreateDeliveryRequest();
        request.setInvoiceNumber(draft.getInvoiceNumber());
        request.setInvoiceDate(draft.getInvoiceDate());
        request.setDocumentType(draft.getDocumentType());
        request.setSupplierId(draft.getSupplierId());
        request.setNote(draft.getNote());
        request.setDiscountPercentage(draft.getDiscountPercentage());
        request.setTotalAmount(draft.getTotalAmount());
        request.setUpdateProductPurchasePrices(draft.isUpdateProductPurchasePrices());

        List<CreateDeliveryItemRequest> items = draft.getItems().stream()
                .sorted(Comparator.comparing(DeliveryDraftItem::getLineNumber))
                .map(source -> {
                    CreateDeliveryItemRequest item = new CreateDeliveryItemRequest();
                    item.setProductId(source.getProductId());
                    item.setNewProductKey(source.getNewProductKey());
                    item.setCategory(source.getCategory());
                    item.setBrand(source.getBrand());
                    item.setModel(source.getModel());
                    item.setBarcode(source.getBarcode());
                    item.setSizeOrDiameter(source.getSizeOrDiameter() == null ? "" : source.getSizeOrDiameter());
                    item.setSph(source.getSph());
                    item.setCyl(source.getCyl());
                    item.setAddPower(source.getAddPower());
                    item.setPrism(source.getPrism());
                    item.setQuantity(source.getQuantity());
                    item.setPurchasePriceAtDelivery(source.getPurchasePriceAtDelivery());
                    item.setRetailPrice(source.getRetailPrice());
                    return item;
                })
                .toList();

        request.setItems(items);
        return request;
    }

    @Transactional
    public int recoverInterruptedDrafts() {
        List<DeliveryDraft> interrupted = draftRepository.findAllByStatus("PROCESSING");
        LocalDateTime now = LocalDateTime.now();

        for (DeliveryDraft draft : interrupted) {
            draft.setStatus("EDITING");
            draft.setLastError(
                    "Предишната обработка беше прекъсната. Проверете данните и опитайте да запазите отново."
            );
            draft.setUpdatedOn(now);
        }

        // Всички намерени чернови са managed; dirty checking записва промените.
        return interrupted.size();
    }

    @Transactional
    public void markProcessing(String draftId, Long ownerUserId) {
        DeliveryDraft draft = getEditableDraft(draftId, ownerUserId);
        draft.setStatus("PROCESSING");
        draft.setLastError(null);
        draft.setUpdatedOn(LocalDateTime.now());
    }

    @Transactional
    public void markCompleted(String draftId, Long ownerUserId, Long deliveryId) {
        DeliveryDraft draft = getDraft(draftId, ownerUserId);
        draft.setStatus("COMPLETED");
        draft.setDeliveryId(deliveryId);
        draft.setLastError(null);
        draft.setUpdatedOn(LocalDateTime.now());
    }

    @Transactional
    public void markFailed(String draftId, Long ownerUserId, String errorMessage) {
        DeliveryDraft draft = getDraft(draftId, ownerUserId);
        draft.setStatus("EDITING");
        draft.setLastError(errorMessage == null ? "Неуспешно записване." :
                errorMessage.substring(0, Math.min(errorMessage.length(), 2000)));
        draft.setUpdatedOn(LocalDateTime.now());
    }

    private void insertDraftItem(String draftId, DeliveryDraftItem item) {
        jdbcTemplate.update("""
                INSERT INTO delivery_draft_items (
                    draft_id, line_number, product_id, new_product_key, category,
                    brand, model, barcode, size_or_diameter, sph, cyl, add_power,
                    prism, quantity, purchase_price_at_delivery, retail_price
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                draftId,
                item.getLineNumber(),
                item.getProductId(),
                item.getNewProductKey(),
                item.getCategory() == null ? null : item.getCategory().name(),
                item.getBrand(),
                item.getModel(),
                item.getBarcode(),
                item.getSizeOrDiameter(),
                item.getSph(),
                item.getCyl(),
                item.getAddPower(),
                item.getPrism(),
                item.getQuantity(),
                item.getPurchasePriceAtDelivery(),
                item.getRetailPrice()
        );
    }

    private void persistItemsInBatch(DeliveryDraft draft, List<DeliveryDraftItem> items) {
        draftRepository.saveAndFlush(draft);
        if (items.isEmpty()) {
            return;
        }

        // IDENTITY генерирането пречи на Hibernate JDBC batching.
        // Вмъкваме редовете директно на пакети, без промяна на схемата.
        String sql = """
                INSERT INTO delivery_draft_items (
                    draft_id, line_number, product_id, new_product_key, category,
                    brand, model, barcode, size_or_diameter, sph, cyl, add_power,
                    prism, quantity, purchase_price_at_delivery, retail_price
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;

        jdbcTemplate.batchUpdate(sql, new BatchPreparedStatementSetter() {
            @Override
            public void setValues(PreparedStatement ps, int index) throws SQLException {
                DeliveryDraftItem item = items.get(index);
                ps.setString(1, draft.getId());
                ps.setInt(2, item.getLineNumber());
                ps.setObject(3, item.getProductId());
                ps.setString(4, item.getNewProductKey());
                ps.setString(5, item.getCategory() == null ? null : item.getCategory().name());
                ps.setString(6, item.getBrand());
                ps.setString(7, item.getModel());
                ps.setString(8, item.getBarcode());
                ps.setString(9, item.getSizeOrDiameter());
                ps.setBigDecimal(10, item.getSph());
                ps.setBigDecimal(11, item.getCyl());
                ps.setBigDecimal(12, item.getAddPower());
                ps.setBigDecimal(13, item.getPrism());
                ps.setObject(14, item.getQuantity());
                ps.setBigDecimal(15, item.getPurchasePriceAtDelivery());
                ps.setBigDecimal(16, item.getRetailPrice());
            }

            @Override
            public int getBatchSize() {
                return items.size();
            }
        });
    }

    private DeliveryDraft newDraft(Long ownerUserId, Long deliveryId) {
        LocalDateTime now = LocalDateTime.now();
        DeliveryDraft draft = new DeliveryDraft();
        draft.setId(UUID.randomUUID().toString());
        draft.setOwnerUserId(ownerUserId);
        draft.setStatus("EDITING");
        draft.setCreatedOn(now);
        draft.setUpdatedOn(now);
        draft.setDeliveryId(deliveryId);
        return draft;
    }

    private DeliveryDraft getEditableDraft(String draftId, Long ownerUserId) {
        DeliveryDraft draft = getDraft(draftId, ownerUserId);
        if (!"EDITING".equals(draft.getStatus())) {
            throw new IllegalArgumentException("Черновата вече е записана и не може да бъде редактирана.");
        }
        return draft;
    }

    private void copyHeader(CreateDeliveryRequest source, DeliveryDraft target) {
        if (source == null) {
            return;
        }
        target.setInvoiceNumber(source.getInvoiceNumber());
        target.setInvoiceDate(source.getInvoiceDate());
        target.setDocumentType(source.getDocumentType());
        target.setSupplierId(source.getSupplierId());
        target.setNote(source.getNote());
        target.setDiscountPercentage(source.getDiscountPercentage());
        target.setTotalAmount(source.getTotalAmount());
        target.setUpdateProductPurchasePrices(source.isUpdateProductPurchasePrices());
    }

    private DeliveryDraftItem toDraftItem(CreateDeliveryItemRequest source, int lineNumber) {
        DeliveryDraftItem item = new DeliveryDraftItem();
        item.setLineNumber(lineNumber);
        copyItem(source, item);
        return item;
    }

    private void copyItem(CreateDeliveryItemRequest source, DeliveryDraftItem target) {
        target.setProductId(source.getProductId());
        target.setNewProductKey(source.getNewProductKey());
        target.setCategory(source.getCategory());
        target.setBrand(source.getBrand());
        target.setModel(source.getModel());
        target.setBarcode(source.getBarcode());
        target.setSizeOrDiameter(source.getSizeOrDiameter());
        target.setSph(source.getSph());
        target.setCyl(source.getCyl());
        target.setAddPower(source.getAddPower());
        target.setPrism(source.getPrism());
        target.setQuantity(source.getQuantity());
        target.setPurchasePriceAtDelivery(source.getPurchasePriceAtDelivery());
        target.setRetailPrice(source.getRetailPrice());
    }
}
