package com.example.novaledger.finance.category.service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.EntityManager;

/**
 * 預設支出分類：帳本第一次用到分類時補建（註冊的帳本一開始沒有分類；auth 模組不能依賴 finance，所以放這裡）。
 * categories 有 UNIQUE(TENANT_ID, NAME)，同名已存在就沿用、不重複建。
 */
@Service
public class DefaultCategoryService {

    /** 名稱、圖示、顏色、排序；沿用 V13 測試帳本的預設分類，再補「購物」「訂閱服務」 */
    private record Default(String name, String icon, String color, int sortOrder) {
    }

    private static final List<Default> DEFAULTS = List.of(
            new Default("飲食", "restaurant", "#F44336", 1),
            new Default("交通", "car", "#FF9800", 2),
            new Default("購物", "shopping-cart", "#3F51B5", 3),
            new Default("居家生活", "home", "#795548", 4),
            new Default("娛樂", "game-pad", "#E91E63", 5),
            new Default("醫療健康", "health", "#00BCD4", 6),
            new Default("訂閱服務", "repeat", "#673AB7", 7),
            new Default(CategoryClassifier.FALLBACK, "more-horiz", "#9E9E9E", 99));

    private final EntityManager entityManager;
    private final CategoryClassifier classifier;

    public DefaultCategoryService(EntityManager entityManager, CategoryClassifier classifier) {
        this.entityManager = entityManager;
        this.classifier = classifier;
    }

    /**
     * 確保這個帳本有 8 個預設分類。
     *
     * @return 分類名稱 → id（帳本裡原本就有的同名分類也在內）
     */
    @Transactional
    public Map<String, Long> ensureDefaultCategories(Long tenantId) {
        Map<String, Long> existing = loadIdsByName(tenantId);
        for (Default d : DEFAULTS) {
            if (existing.containsKey(d.name())) {
                continue;
            }
            entityManager.createNativeQuery(
                            "INSERT INTO categories (TENANT_ID, PARENT_ID, NAME, TYPE, ICON_NAME, COLOR_HEX, "
                                    + "IS_SYSTEM_DEFAULT, SOURCE_TEMPLATE_ID, SORT_ORDER, IS_ACTIVE, CREATED_AT, UPDATED_AT) "
                                    + "VALUES (:tenantId, NULL, :name, 'EXPENSE', :icon, :color, TRUE, NULL, :sort, TRUE, NOW(), NOW())")
                    .setParameter("tenantId", tenantId)
                    .setParameter("name", d.name())
                    .setParameter("icon", d.icon())
                    .setParameter("color", d.color())
                    .setParameter("sort", d.sortOrder())
                    .executeUpdate();
        }
        return loadIdsByName(tenantId);
    }

    /**
     * 每筆摘要各帶一個分類 id（比對不到歸「其他支出」）。順序與輸入一致。
     */
    @Transactional
    public List<Long> assignCategories(Long tenantId, List<String> descriptions) {
        Map<String, Long> ids = ensureDefaultCategories(tenantId);
        List<Long> result = new ArrayList<>(descriptions.size());
        for (String description : descriptions) {
            result.add(ids.get(classifier.classify(description)));
        }
        return result;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Long> loadIdsByName(Long tenantId) {
        List<Object[]> rows = entityManager.createNativeQuery(
                        "SELECT NAME, ID FROM categories WHERE TENANT_ID = :tenantId")
                .setParameter("tenantId", tenantId)
                .getResultList();
        Map<String, Long> map = new LinkedHashMap<>();
        for (Object[] row : rows) {
            map.put((String) row[0], ((Number) row[1]).longValue());
        }
        return map;
    }
}
