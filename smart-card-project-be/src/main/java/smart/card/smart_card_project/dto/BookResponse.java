package smart.card.smart_card_project.dto;

import smart.card.smart_card_project.entity.BookStatus;

import java.time.OffsetDateTime;
import java.util.UUID;

public record BookResponse(
        UUID id,
        String bookCode,
        String title,
        String author,
        String category,
        int totalQuantity,
        int availableQuantity,
        BookStatus status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}
