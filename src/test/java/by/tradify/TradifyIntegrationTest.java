package by.tradify;

import by.tradify.dto.response.CityDto;
import by.tradify.repository.CityRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.interceptor.SimpleKey;
import org.springframework.data.domain.Sort;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Duration;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.kafka.KafkaContainer;
import org.testcontainers.postgresql.PostgreSQLContainer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.InstanceOfAssertFactories.LIST;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.clearInvocations;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class TradifyIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Container
    @ServiceConnection
    static KafkaContainer kafka = new KafkaContainer("apache/kafka:4.1.1");

    @Container
    @ServiceConnection(name = "redis")
    static GenericContainer<?> redis = new GenericContainer<>("redis:7.4.2-alpine").withExposedPorts(6379);

    @Autowired
    MockMvc mockMvc;

    @Autowired
    CacheManager cacheManager;

    @MockitoSpyBean
    CityRepository cityRepository;

    @Test
    void dictionariesAreLoadedByFlyway() throws Exception {
        mockMvc.perform(get("/api/cities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").exists());
    }

    @Test
    void cities_areCachedInRedis_andRepositoryIsCalledOnce() throws Exception {
        Cache cities = cacheManager.getCache("cities");
        assertThat(cities).isNotNull();
        cities.clear();
        clearInvocations(cityRepository);

        mockMvc.perform(get("/api/cities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").exists());
        mockMvc.perform(get("/api/cities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].name").exists());

        verify(cityRepository, times(1)).findAll(any(Sort.class));
        Cache.ValueWrapper cached = cities.get(SimpleKey.EMPTY);
        assertThat(cached).isNotNull();
        assertThat(cached.get()).asInstanceOf(LIST)
                .isNotEmpty()
                .first().isInstanceOf(CityDto.class);
    }

    @Test
    void registerLoginCreateAndSearchAd() throws Exception {

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"tester","email":"tester@example.com","password":"password123",
                                 "displayName":"Тестер","cityId":1}
                                """))
                .andExpect(status().isCreated());

        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"tester","password":"password123"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);

        mockMvc.perform(post("/api/ads")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Велосипед Stels","price":450,"condition":"USED","cityId":1,"categoryId":7}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.seller.displayName").value("Тестер"));

        mockMvc.perform(get("/api/ads").param("q", "stels"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalElements").value(1))
                .andExpect(jsonPath("$.content[0].title").value("Велосипед Stels"));
    }

    @Test
    void createAd_producesNotificationThroughKafka() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"seller","email":"seller@example.com","password":"password123",
                                 "displayName":"Продавец","cityId":1}
                                """))
                .andExpect(status().isCreated());

        MockHttpSession session = (MockHttpSession) mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"seller","password":"password123"}
                                """))
                .andExpect(status().isOk())
                .andReturn().getRequest().getSession(false);

        mockMvc.perform(post("/api/ads")
                        .session(session)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"title":"Ноутбук Lenovo","price":900,"condition":"USED","cityId":1,"categoryId":7}
                                """))
                .andExpect(status().isCreated());

        await().atMost(Duration.ofSeconds(10)).pollInterval(Duration.ofMillis(300)).untilAsserted(() ->
                mockMvc.perform(get("/api/notifications").session(session))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.totalElements").value(1))
                        .andExpect(jsonPath("$.content[0].type").value("AD_CREATED"))
                        .andExpect(jsonPath("$.content[0].message").value("Объявление «Ноутбук Lenovo» опубликовано"))
                        .andExpect(jsonPath("$.content[0].read").value(false)));

        mockMvc.perform(get("/api/notifications/unread-count").session(session))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.count").value(1));

        mockMvc.perform(patch("/api/notifications/read-all").session(session))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/notifications/unread-count").session(session))
                .andExpect(jsonPath("$.count").value(0));
    }

    @Test
    void wrongPassword_returns401() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"nobody","password":"wrong-password"}
                                """))
                .andExpect(status().isUnauthorized());
    }
}