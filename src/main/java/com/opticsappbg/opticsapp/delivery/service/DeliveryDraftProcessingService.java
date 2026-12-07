package com.opticsappbg.opticsapp.delivery.service;

import com.opticsappbg.opticsapp.delivery.model.Delivery;
import com.opticsappbg.opticsapp.delivery.model.DeliveryDraft;
import com.opticsappbg.opticsapp.user.model.User;
import com.opticsappbg.opticsapp.user.service.UserService;
import com.opticsappbg.opticsapp.web.dto.CreateDeliveryRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

@Service
@RequiredArgsConstructor
public class DeliveryDraftProcessingService {

    private final DeliveryDraftService draftService;
    private final DeliveryService deliveryService;
    private final UserService userService;
    private final PlatformTransactionManager transactionManager;

    public Long save(
            String draftId,
            Long ownerUserId,
            CreateDeliveryRequest header) {

        draftService.saveHeader(draftId, ownerUserId, header);
        DeliveryDraft draft = draftService.getDraft(draftId, ownerUserId);
        if (!"EDITING".equals(draft.getStatus())) {
            throw new IllegalArgumentException("Черновата вече се обработва или е записана.");
        }

        CreateDeliveryRequest request = draftService.toDeliveryRequest(draftId, ownerUserId);
        User user = userService.getById(ownerUserId);
        Long existingDeliveryId = draft.getDeliveryId();

        // Статусът се записва отделно, за да остане видим и при прекъсната обработка.
        draftService.markProcessing(draftId, ownerUserId);

        try {
            TransactionTemplate transaction = new TransactionTemplate(transactionManager);
            Long savedDeliveryId = transaction.execute(status -> {
                Long resultId;
                if (existingDeliveryId == null) {
                    Delivery delivery = deliveryService.createDelivery(request, user);
                    resultId = delivery.getId();
                } else {
                    deliveryService.updateDelivery(existingDeliveryId, request);
                    resultId = existingDeliveryId;
                }

                // Доставката и статусът COMPLETED се записват в една транзакция.
                draftService.markCompleted(draftId, ownerUserId, resultId);
                return resultId;
            });

            if (savedDeliveryId == null) {
                throw new IllegalStateException("Не беше върнат номер на записаната доставка.");
            }
            return savedDeliveryId;
        } catch (RuntimeException exception) {
            try {
                draftService.markFailed(draftId, ownerUserId, exception.getMessage());
            } catch (RuntimeException ignored) {
                // Keep the original delivery-processing exception.
            }
            throw exception;
        }
    }
}
