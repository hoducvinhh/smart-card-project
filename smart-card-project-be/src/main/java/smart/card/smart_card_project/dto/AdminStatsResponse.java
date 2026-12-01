package smart.card.smart_card_project.dto;

public record AdminStatsResponse(
        long totalCards,
        long activeCards,
        long lockedCards,
        long disabledCards
) {
}
