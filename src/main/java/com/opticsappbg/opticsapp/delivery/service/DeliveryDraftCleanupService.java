package com.opticsappbg.opticsapp.delivery.service;

import lombok.RequiredArgsConstructor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class DeliveryDraftCleanupService {

    private final JdbcTemplate jdbcTemplate;

    // Почистваме веднъж дневно временните чернови, които не са променяни
    // повече от 7 дни. Реалните доставки не се засягат.
    @Scheduled(initialDelay = 86_400_000, fixedDelay = 86_400_000)
    @Transactional
    public void cleanupExpiredDrafts() {
        Timestamp cutoff = Timestamp.valueOf(LocalDateTime.now().minusDays(7));

        // Изтриваме редовете първо, за да не разчитаме на каскадно изтриване
        // и да работи коректно и при включени SQLite foreign keys.
        jdbcTemplate.update("""
                DELETE FROM delivery_draft_items
                WHERE draft_id IN (
                    SELECT id
                    FROM delivery_drafts
                    WHERE updated_on < ?
                )
                """, cutoff);

        jdbcTemplate.update("""
                DELETE FROM delivery_drafts
                WHERE updated_on < ?
                """, cutoff);
    }
}
