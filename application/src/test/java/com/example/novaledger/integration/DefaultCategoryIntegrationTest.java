package com.example.novaledger.integration;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import com.example.novaledger.finance.category.service.DefaultCategoryService;

import jakarta.persistence.EntityManager;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class DefaultCategoryIntegrationTest {

    @Autowired
    private DefaultCategoryService service;
    @Autowired
    private EntityManager entityManager;

    private Long anyTenantId() {
        return ((Number) entityManager.createNativeQuery("SELECT MIN(ID) FROM tenants").getSingleResult()).longValue();
    }

    private long count(Long tenantId) {
        return ((Number) entityManager.createNativeQuery("SELECT COUNT(*) FROM categories WHERE TENANT_ID = :t")
                .setParameter("t", tenantId).getSingleResult()).longValue();
    }

    @Test
    void should_create_all_eight_defaults_when_tenant_has_no_categories() {
        Long tenantId = anyTenantId();
        entityManager.createNativeQuery("UPDATE categories SET PARENT_ID = NULL WHERE TENANT_ID = :t")
                .setParameter("t", tenantId).executeUpdate();
        entityManager.createNativeQuery("DELETE FROM categories WHERE TENANT_ID = :t")
                .setParameter("t", tenantId).executeUpdate();

        Map<String, Long> ids = service.ensureDefaultCategories(tenantId);

        assertThat(ids).containsKeys("飲食", "交通", "購物", "居家生活", "娛樂", "醫療健康", "訂閱服務", "其他支出");
        assertThat(count(tenantId)).isEqualTo(8);
    }

    @Test
    void should_add_only_missing_defaults_and_be_idempotent_when_tenant_already_has_some() {
        Long tenantId = anyTenantId();
        Map<String, Long> first = service.ensureDefaultCategories(tenantId);
        long afterFirst = count(tenantId);

        Map<String, Long> second = service.ensureDefaultCategories(tenantId);

        assertThat(first).containsKeys("購物", "訂閱服務", "飲食");
        assertThat(count(tenantId)).isEqualTo(afterFirst);
        assertThat(second.get("飲食")).isEqualTo(first.get("飲食"));
    }

    @Test
    void should_assign_category_id_per_description_and_fall_back_to_other() {
        Long tenantId = anyTenantId();

        List<Long> ids = service.assignCategories(tenantId, List.of("連加＊全家便利商店", "完全不認識的店", "NETFLIX.COM"));
        Map<String, Long> byName = service.ensureDefaultCategories(tenantId);

        assertThat(ids).containsExactly(byName.get("飲食"), byName.get("其他支出"), byName.get("訂閱服務"));
    }
}
