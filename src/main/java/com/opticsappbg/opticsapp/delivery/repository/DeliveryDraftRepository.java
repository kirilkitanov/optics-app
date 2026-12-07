package com.opticsappbg.opticsapp.delivery.repository;

import com.opticsappbg.opticsapp.delivery.model.DeliveryDraft;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface DeliveryDraftRepository extends JpaRepository<DeliveryDraft, String> {

    java.util.List<DeliveryDraft> findAllByStatus(String status);

    Optional<DeliveryDraft> findByIdAndOwnerUserId(String id, Long ownerUserId);

    Optional<DeliveryDraft> findFirstByOwnerUserIdAndDeliveryIdIsNullAndStatusOrderByUpdatedOnDesc(
            Long ownerUserId,
            String status
    );

    Optional<DeliveryDraft> findFirstByOwnerUserIdAndDeliveryIdAndStatusOrderByUpdatedOnDesc(
            Long ownerUserId,
            Long deliveryId,
            String status
    );
}
