package by.tradify.service;

import by.tradify.dto.response.NotificationDto;
import by.tradify.dto.response.PageResponse;
import by.tradify.entity.Notification;
import by.tradify.entity.NotificationType;
import by.tradify.entity.User;
import by.tradify.event.AdEvent;
import by.tradify.repository.AdRepository;
import by.tradify.repository.NotificationRepository;
import by.tradify.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Slf4j
@Service
@RequiredArgsConstructor
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final UserRepository userRepository;
    private final AdRepository adRepository;

    @Transactional
    public void createFromEvent(AdEvent event) {
        if (event.type() == null || event.sellerId() == null) {
            log.warn("Skipping ad event without type or seller: {}", event);
            return;
        }
        if (!userRepository.existsById(event.sellerId())) {
            log.warn("Skipping ad event for unknown user {}", event.sellerId());
            return;
        }

        Notification notification = new Notification();
        notification.setUser(userRepository.getReferenceById(event.sellerId()));
        if (event.adId() != null && adRepository.existsById(event.adId())) {
            notification.setAd(adRepository.getReferenceById(event.adId()));
        }
        notification.setType(NotificationType.valueOf(event.type().name()));
        notification.setMessage(buildMessage(event));

        notificationRepository.save(notification);
    }

    @Transactional(readOnly = true)
    public PageResponse<NotificationDto> getMyNotifications(String username, Pageable pageable) {
        User user = findUser(username);
        return PageResponse.from(notificationRepository
                .findByUserIdOrderByCreatedAtDesc(user.getId(), pageable)
                .map(this::toDto));
    }

    @Transactional(readOnly = true)
    public long getUnreadCount(String username) {
        return notificationRepository.countByUserIdAndReadFalse(findUser(username).getId());
    }

    @Transactional
    public void markAsRead(Long id, String username) {
        Notification notification = notificationRepository.findById(id)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Notification not found"));
        if (!notification.getUser().getUsername().equals(username)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You can only read your own notifications");
        }
        notification.setRead(true);
    }

    @Transactional
    public void markAllAsRead(String username) {
        notificationRepository.markAllAsRead(findUser(username).getId());
    }

    // helpers

    String buildMessage(AdEvent event) {
        String title = truncate(event.adTitle());
        return switch (event.type()) {
            case AD_CREATED -> "Объявление «" + title + "» опубликовано";
            case AD_SOLD -> "Объявление «" + title + "» отмечено как проданное";
            case AD_VIEWS_MILESTONE -> "Объявление «" + title + "» просмотрели уже " + event.views() + " раз";
        };
    }

    private static String truncate(String title) {
        if (title == null) {
            return "";
        }
        // заголовок до 120 символов, текст уведомления ограничен 255
        return title.length() > 150 ? title.substring(0, 150) + "…" : title;
    }

    private User findUser(String username) {
        return userRepository.findByUsername(username)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));
    }

    private NotificationDto toDto(Notification n) {
        return new NotificationDto(
                n.getId(),
                n.getType(),
                n.getMessage(),
                n.getAd() == null ? null : n.getAd().getId(),
                n.isRead(),
                n.getCreatedAt()
        );
    }
}
