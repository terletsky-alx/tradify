package by.tradify.service;

import by.tradify.config.CacheConfig;
import by.tradify.dto.response.CategoryDto;
import by.tradify.dto.response.CityDto;
import by.tradify.repository.CategoryRepository;
import by.tradify.repository.CityRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;


@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class DictionaryService {

    private final CityRepository cityRepository;
    private final CategoryRepository categoryRepository;

    @Cacheable(CacheConfig.CITIES)
    public List<CityDto> getCities(){
        log.info("Loading cities from database");
        return cityRepository.findAll(Sort.by("region", "name")).stream()
                .map(city -> new CityDto(city.getId(), city.getName(), city.getRegion()))
                .toList();
    }

    @Cacheable(CacheConfig.CATEGORIES)
    public List<CategoryDto> getCategories(){
        log.info("Loading categories from database");
        return categoryRepository.findAll(Sort.by("name")).stream()
                .map(category -> new CategoryDto(
                        category.getId(),
                        category.getName(),
                        category.getSlug(),
                        category.getParent() != null ? category.getParent().getId() : null))
                .toList();
    }
}

