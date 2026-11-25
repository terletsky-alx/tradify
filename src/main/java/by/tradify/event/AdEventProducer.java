package by.tradify.event;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;
import tools.jackson.databind.json.JsonMapper;

/**
 * Отправляет события объявлений в Kafka только после успешного коммита транзакции.
 * Ошибки отправки не пробрасываются — запрос пользователя не должен падать из-за Kafka.
 */
@Slf4j
@Component
public class AdEventProducer {

    private final KafkaTemplate<String, String> kafkaTemplate;
    private final JsonMapper jsonMapper;
    private final String topic;

    public AdEventProducer(KafkaTemplate<String, String> kafkaTemplate,
                           JsonMapper jsonMapper,
                           @Value("${app.kafka.ad-events-topic}") String topic) {
        this.kafkaTemplate = kafkaTemplate;
        this.jsonMapper = jsonMapper;
        this.topic = topic;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onAdEvent(AdEvent event) {
        try {
            String payload = jsonMapper.writeValueAsString(event);
            kafkaTemplate.send(topic, String.valueOf(event.adId()), payload)
                    .whenComplete((result, ex) -> {
                        if (ex != null) {
                            log.warn("Failed to send {} for ad {} to Kafka: {}",
                                    event.type(), event.adId(), ex.getMessage());
                        } else {
                            log.info("Sent {} for ad {} to topic {} (offset {})", event.type(), event.adId(),
                                    topic, result.getRecordMetadata().offset());
                        }
                    });
        } catch (Exception e) {
            log.warn("Failed to send {} for ad {} to Kafka: {}", event.type(), event.adId(), e.getMessage());
        }
    }
}
