package com.opticsappbg.opticsapp.delivery.service;

import com.opticsappbg.opticsapp.delivery.model.DeliveryDraft;
import com.opticsappbg.opticsapp.delivery.model.DeliveryDraftItem;
import com.opticsappbg.opticsapp.delivery.repository.DeliveryDraftRepository;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryItemRequest;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryRequest;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreview;
import com.opticsappbg.opticsapp.web.dto.DeliveryImportPreviewItem;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class DeliveryDraftService {

    private final DeliveryDraftRepository draftRepository;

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

        draft.replaceItems(items);
        return draftRepository.save(draft);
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
        draft.replaceItems(items);

        return draftRepository.save(draft);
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
        draftRepository.save(draft);
    }

    @Transactional
    public void saveItem(
            String draftId,
            Long ownerUserId,
            int lineNumber,
            CreateDeliveryItemRequest request) {

        DeliveryDraft draft = getEditableDraft(draftId, ownerUserId);
        List<DeliveryDraftItem> items = draft.getItems().stream()
                .sorted(Comparator.comparing(DeliveryDraftItem::getLineNumber))
                .toList();

        if (lineNumber < 0 || lineNumber > items.size()) {
            throw new IllegalArgumentException("Невалиден номер на ред в доставката.");
        }

        if (lineNumber == items.size()) {
            draft.addItem(toDraftItem(request, lineNumber));
        } else {
            copyItem(request, items.get(lineNumber));
        }

        draft.setUpdatedOn(LocalDateTime.now());
        draftRepository.save(draft);
    }

    @Transactional
    public void removeItem(
            String draftId,
            Long ownerUserId,
            int lineNumber) {

        DeliveryDraft draft = getEditableDraft(draftId, ownerUserId);
        if (draft.getItems().size() <= 1) {
            throw new IllegalArgumentException("Доставката трябва да съдържа поне един продукт.");
        }

        DeliveryDraftItem item = draft.getItems().stream()
                .filter(candidate -> candidate.getLineNumber() == lineNumber)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Редът не е намерен."));

        draft.getItems().remove(item);
        draft.getItems().sort(Comparator.comparing(DeliveryDraftItem::getLineNumber));
        for (int i = 0; i < draft.getItems().size(); i++) {
            draft.getItems().get(i).setLineNumber(i);
        }

        draft.setUpdatedOn(LocalDateTime.now());
        draftRepository.save(draft);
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

        if (!interrupted.isEmpty()) {
            draftRepository.saveAll(interrupted);
        }
        return interrupted.size();
    }

    @Transactional
    public void markProcessing(String draftId, Long ownerUserId) {
        DeliveryDraft draft = getEditableDraft(draftId, ownerUserId);
        draft.setStatus("PROCESSING");
        draft.setLastError(null);
        draft.setUpdatedOn(LocalDateTime.now());
        draftRepository.save(draft);
    }

    @Transactional
    public void markCompleted(String draftId, Long ownerUserId, Long deliveryId) {
        DeliveryDraft draft = getDraft(draftId, ownerUserId);
        draft.setStatus("COMPLETED");
        draft.setDeliveryId(deliveryId);
        draft.setLastError(null);
        draft.setUpdatedOn(LocalDateTime.now());
        draftRepository.save(draft);
    }

    @Transactional
    public void markFailed(String draftId, Long ownerUserId, String errorMessage) {
        DeliveryDraft draft = getDraft(draftId, ownerUserId);
        draft.setStatus("EDITING");
        draft.setLastError(errorMessage == null ? "Неуспешно записване." :
                errorMessage.substring(0, Math.min(errorMessage.length(), 2000)));
        draft.setUpdatedOn(LocalDateTime.now());
        draftRepository.save(draft);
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
