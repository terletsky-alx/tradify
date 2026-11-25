package by.tradify.dto.response;

import by.tradify.entity.NotificationType;

import java.time.Instant;

public record NotificationDto(
        Long id,
        NotificationType type,
        String message,
        Long adId,
        boolean read,
        Instant createdAt
) {
}
