package by.tradify.controller;

import by.tradify.config.SecurityConfig;
import by.tradify.dto.response.NotificationDto;
import by.tradify.dto.response.PageResponse;
import by.tradify.entity.NotificationType;
import by.tradify.service.NotificationService;
import by.tradify.service.StorageService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.Pageable;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(NotificationController.class)
@Import(SecurityConfig.class)
class NotificationControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    NotificationService notificationService;

    @MockitoBean
    StorageService storageService; // его требует WebConfig

    @Test
    void list_withoutLogin_returns401() throws Exception {
        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isUnauthorized());

        verifyNoInteractions(notificationService);
    }

    @Test
    void unreadCount_withoutLogin_returns401() throws Exception {
        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void readAll_withoutLogin_returns401() throws Exception {
        mockMvc.perform(patch("/api/notifications/read-all"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(username = "alex")
    void list_withLogin_returns200() throws Exception {
        NotificationDto dto = new NotificationDto(1L, NotificationType.AD_CREATED,
                "Объявление «iPhone 13» опубликовано", 10L, false, Instant.now());
        when(notificationService.getMyNotifications(eq("alex"), any(Pageable.class)))
                .thenReturn(new PageResponse<>(List.of(dto), 0, 20, 1, 1));

        mockMvc.perform(get("/api/notifications"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].message").value("Объявление «iPhone 13» опубликовано"))
                .andExpect(jsonPath("$.content[0].adId").value(10))
                .andExpect(jsonPath("$.content[0].read").value(false));
    }

    @Test
    @WithMockUser(username = "alex")
    void unreadCount_withLogin_returnsCount() throws Exception {
        when(notificationService.getUnreadCount("alex")).thenReturn(3L);

        mockMvc.perform(get("/api/notifications/unread-count"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(3));
    }

    @Test
    @WithMockUser(username = "alex")
    void markAsRead_withLogin_returns204() throws Exception {
        mockMvc.perform(patch("/api/notifications/5/read"))
                .andExpect(status().isNoContent());

        verify(notificationService).markAsRead(5L, "alex");
    }
}
