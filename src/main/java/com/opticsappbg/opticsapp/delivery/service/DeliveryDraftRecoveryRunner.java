package com.opticsappbg.opticsapp.delivery.service;

import lombok.RequiredArgsConstructor;
import org.springframework.boot.CommandLineRunner;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DeliveryDraftRecoveryRunner implements CommandLineRunner {

    private final DeliveryDraftService deliveryDraftService;

    @Override
    public void run(String... args) {
        deliveryDraftService.recoverInterruptedDrafts();
    }
}
