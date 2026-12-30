package com.example.novaledger.ratelimit;

import com.example.novaledger.common.service.SystemConfigService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Redis 計數版登入限流實作。
 * Key 設計：
 *   login_fail:{ip}   → 失敗次數（Integer，TTL = lockout 分鐘數）
 *   login_lock:{ip}   → 鎖定標記（TTL = lockout 分鐘數，值不重要）
 */
@Slf4j
@Component
public class RedisLoginRateLimiter implements LoginRateLimiter {

    private static final String FAIL_KEY_PREFIX = "login_fail:";
    private static final String LOCK_KEY_PREFIX = "login_lock:";

    private final ConcurrentHashMap<String, MemoryEntry> memoryFailures = new ConcurrentHashMap<>();
    private final StringRedisTemplate redisTemplate;
    private final SystemConfigService systemConfigService;

    public RedisLoginRateLimiter(StringRedisTemplate redisTemplate,
                                  SystemConfigService systemConfigService) {
        this.redisTemplate = redisTemplate;
        this.systemConfigService = systemConfigService;
    }

    @Override
    public void recordFailure(String ip) {
        int maxAttempts = systemConfigService.getInteger("auth.login.max.attempts");
        int lockoutMinutes = systemConfigService.getInteger("auth.login.lockout.minutes");

        try {
            String failKey = FAIL_KEY_PREFIX + ip;
            String lockKey = LOCK_KEY_PREFIX + ip;

            Long count = redisTemplate.opsForValue().increment(failKey);

            // 第一次失敗時設定 TTL
            if (count != null && count == 1) {
                redisTemplate.expire(failKey, Duration.ofMinutes(lockoutMinutes));
            }

            // 達到上限，設定鎖定標記
            if (count != null && count >= maxAttempts) {
                redisTemplate.opsForValue().set(lockKey, "1", Duration.ofMinutes(lockoutMinutes));
                log.warn("action=LOGIN_BLOCKED ip={} failCount={}", ip, count);
            }
        } catch (Exception e) {
            log.warn("Redis unavailable, using in-memory login rate limit: {}", e.getMessage());
            recordFailureInMemory(ip, maxAttempts, lockoutMinutes);
        }
    }

    @Override
    public boolean isBlocked(String ip) {
        try {
            return Boolean.TRUE.equals(redisTemplate.hasKey(LOCK_KEY_PREFIX + ip));
        } catch (Exception e) {
            log.warn("Redis unavailable, using in-memory login rate limit: {}", e.getMessage());
            return isBlockedInMemory(ip);
        }
    }

    @Override
    public void clearFailures(String ip) {
        memoryFailures.remove(ip);
        try {
            redisTemplate.delete(FAIL_KEY_PREFIX + ip);
            redisTemplate.delete(LOCK_KEY_PREFIX + ip);
        } catch (Exception e) {
            log.warn("Redis unavailable, skip clearing login failures: {}", e.getMessage());
        }
    }

    // ===== Redis 故障時的記憶體降級（重啟歸零、多台各算各的）=====

    private void recordFailureInMemory(String ip, int maxAttempts, int lockoutMinutes) {
        long now = System.currentTimeMillis();
        long windowMillis = Duration.ofMinutes(lockoutMinutes).toMillis();
        memoryFailures.compute(ip, (k, old) -> {
            MemoryEntry entry = (old == null || old.windowEnd <= now)
                    ? new MemoryEntry(now + windowMillis) : old;
            entry.count++;
            if (entry.count >= maxAttempts && entry.lockedUntil == 0) {
                entry.lockedUntil = now + windowMillis;
                log.warn("action=LOGIN_BLOCKED ip={} failCount={} store=memory", ip, entry.count);
            }
            return entry;
        });
    }

    private boolean isBlockedInMemory(String ip) {
        MemoryEntry entry = memoryFailures.get(ip);
        return entry != null && entry.lockedUntil > System.currentTimeMillis();
    }

    private static final class MemoryEntry {
        private final long windowEnd;
        private int count;
        private long lockedUntil;

        private MemoryEntry(long windowEnd) {
            this.windowEnd = windowEnd;
        }
    }
}
