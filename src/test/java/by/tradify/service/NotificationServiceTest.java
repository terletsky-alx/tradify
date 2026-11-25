package by.tradify.service;

import by.tradify.entity.Notification;
import by.tradify.entity.NotificationType;
import by.tradify.entity.User;
import by.tradify.event.AdEvent;
import by.tradify.event.AdEventType;
import by.tradify.repository.AdRepository;
import by.tradify.repository.NotificationRepository;
import by.tradify.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock NotificationRepository notificationRepository;
    @Mock UserRepository userRepository;
    @Mock AdRepository adRepository;

    @InjectMocks NotificationService notificationService;

    private User alex;

    @BeforeEach
    void setUp() {
        alex = new User();
        alex.setId(1L);
        alex.setUsername("alex");
    }

    private Notification createFrom(AdEventType type, Integer views) {
        when(userRepository.existsById(1L)).thenReturn(true);
        when(userRepository.getReferenceById(1L)).thenReturn(alex);
        when(adRepository.existsById(10L)).thenReturn(false);

        notificationService.createFromEvent(AdEvent.of(type, 10L, 1L, "iPhone 13", views));

        ArgumentCaptor<Notification> captor = ArgumentCaptor.forClass(Notification.class);
        verify(notificationRepository).save(captor.capture());
        return captor.getValue();
    }

    @Test
    void createFromEvent_adCreated() {
        Notification n = createFrom(AdEventType.AD_CREATED, null);

        assertThat(n.getType()).isEqualTo(NotificationType.AD_CREATED);
        assertThat(n.getMessage()).isEqualTo("Объявление «iPhone 13» опубликовано");
        assertThat(n.getUser()).isSameAs(alex);
        assertThat(n.isRead()).isFalse();
    }

    @Test
    void createFromEvent_adSold() {
        Notification n = createFrom(AdEventType.AD_SOLD, null);

        assertThat(n.getType()).isEqualTo(NotificationType.AD_SOLD);
        assertThat(n.getMessage()).isEqualTo("Объявление «iPhone 13» отмечено как проданное");
    }

    @Test
    void createFromEvent_viewsMilestone() {
        Notification n = createFrom(AdEventType.AD_VIEWS_MILESTONE, 20);

        assertThat(n.getType()).isEqualTo(NotificationType.AD_VIEWS_MILESTONE);
        assertThat(n.getMessage()).isEqualTo("Объявление «iPhone 13» просмотрели уже 20 раз");
    }

    @Test
    void createFromEvent_unknownSeller_isSkipped() {
        when(userRepository.existsById(99L)).thenReturn(false);

        notificationService.createFromEvent(AdEvent.of(AdEventType.AD_CREATED, 10L, 99L, "iPhone 13", null));

        verify(notificationRepository, never()).save(any());
    }

    @Test
    void markAsRead_foreignNotification_throwsForbidden() {
        Notification n = new Notification();
        n.setId(5L);
        n.setUser(alex);
        when(notificationRepository.findById(5L)).thenReturn(Optional.of(n));

        assertThatThrownBy(() -> notificationService.markAsRead(5L, "bob"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.FORBIDDEN);

        assertThat(n.isRead()).isFalse();
    }

    @Test
    void markAsRead_missingNotification_throwsNotFound() {
        when(notificationRepository.findById(5L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> notificationService.markAsRead(5L, "alex"))
                .isInstanceOf(ResponseStatusException.class)
                .extracting(e -> ((ResponseStatusException) e).getStatusCode())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void markAsRead_ownNotification_setsRead() {
        Notification n = new Notification();
        n.setId(5L);
        n.setUser(alex);
        when(notificationRepository.findById(5L)).thenReturn(Optional.of(n));

        notificationService.markAsRead(5L, "alex");

        assertThat(n.isRead()).isTrue();
    }
}
