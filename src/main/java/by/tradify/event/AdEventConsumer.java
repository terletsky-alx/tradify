package by.tradify.event;

import by.tradify.service.NotificationService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.json.JsonMapper;

/**
 * Читает события объявлений из Kafka и превращает их в уведомления продавцу.
 * «Битые» сообщения логируются и пропускаются, чтобы consumer не зацикливался.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class AdEventConsumer {

    private final JsonMapper jsonMapper;
    private final NotificationService notificationService;

    @KafkaListener(topics = "${app.kafka.ad-events-topic}")
    public void consume(String message) {
        AdEvent event;
        try {
            event = jsonMapper.readValue(message, AdEvent.class);
        } catch (JacksonException e) {
            log.warn("Skipping malformed ad event: {} ({})", message, e.getOriginalMessage());
            return;
        }

        try {
            notificationService.createFromEvent(event);
            log.info("Created notification {} for ad {} (seller {})", event.type(), event.adId(), event.sellerId());
        } catch (RuntimeException e) {
            log.warn("Failed to create notification from {}: {}", event, e.getMessage());
        }
    }
}
