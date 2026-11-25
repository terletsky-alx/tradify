package by.tradify.event;

import java.time.Instant;

/**
 * Событие по объявлению, которое уходит в Kafka (топик app.kafka.ad-events-topic).
 *
 * @param views число просмотров для AD_VIEWS_MILESTONE, для остальных типов — null
 */
public record AdEvent(
        AdEventType type,
        Long adId,
        Long sellerId,
        String adTitle,
        Integer views,
        Instant occurredAt
) {
    public static AdEvent of(AdEventType type, Long adId, Long sellerId, String adTitle, Integer views) {
        return new AdEvent(type, adId, sellerId, adTitle, views, Instant.now());
    }
}
