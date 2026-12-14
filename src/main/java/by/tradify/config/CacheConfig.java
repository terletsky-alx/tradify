package by.tradify.config;

import by.tradify.dto.response.CategoryDto;
import by.tradify.dto.response.CityDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext.SerializationPair;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.type.TypeFactory;

import java.util.List;

@Slf4j
@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    public static final String CITIES = "cities";
    public static final String CATEGORIES = "categories";

    /**
     * Каждому кэшу — свой JSON-сериализатор (Jackson 3) с точным типом List&lt;Dto&gt;.
     * В Redis лежит чистый JSON без служебного "@class", а при чтении восстанавливаются
     * именно record'ы, а не LinkedHashMap. TTL и key-prefix берутся из spring.cache.redis.*.
     */
    @Bean
    public RedisCacheManagerBuilderCustomizer dictionaryCachesCustomizer() {
        return builder -> {
            RedisCacheConfiguration defaults = builder.cacheDefaults();
            builder.withCacheConfiguration(CITIES, defaults.serializeValuesWith(listOf(CityDto.class)))
                    .withCacheConfiguration(CATEGORIES, defaults.serializeValuesWith(listOf(CategoryDto.class)));
        };
    }

    private static SerializationPair<Object> listOf(Class<?> elementType) {
        JsonMapper mapper = JsonMapper.builder().build();
        JavaType type = TypeFactory.createDefaultInstance().constructCollectionType(List.class, elementType);
        return SerializationPair.fromSerializer(new JacksonJsonRedisSerializer<>(mapper, type));
    }

    /**
     * Если Redis недоступен — не падаем с 500, а логируем и идём в базу.
     */
    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
                log.warn("Cache '{}' GET failed for key {}, falling back to database: {}", cache.getName(), key, e.getMessage());
            }

            @Override
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
                log.warn("Cache '{}' PUT failed for key {}: {}", cache.getName(), key, e.getMessage());
            }

            @Override
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
                log.warn("Cache '{}' EVICT failed for key {}: {}", cache.getName(), key, e.getMessage());
            }

            @Override
            public void handleCacheClearError(RuntimeException e, Cache cache) {
                log.warn("Cache '{}' CLEAR failed: {}", cache.getName(), e.getMessage());
            }
        };
    }
}
