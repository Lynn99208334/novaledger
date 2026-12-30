package com.example.novaledger.ratelimit;

import com.example.novaledger.common.service.SystemConfigService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class RedisLoginRateLimiterFallbackTest {

    @Mock
    private StringRedisTemplate redisTemplate;
    @Mock
    private SystemConfigService systemConfigService;

    private RedisLoginRateLimiter limiter;

    @BeforeEach
    void setUp() {
        lenient().when(systemConfigService.getInteger("auth.login.max.attempts")).thenReturn(3);
        lenient().when(systemConfigService.getInteger("auth.login.lockout.minutes")).thenReturn(15);
        // Redis 全部故障
        lenient().when(redisTemplate.opsForValue()).thenThrow(new RedisConnectionFailureException("down"));
        lenient().when(redisTemplate.hasKey(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        lenient().when(redisTemplate.delete(anyString())).thenThrow(new RedisConnectionFailureException("down"));
        limiter = new RedisLoginRateLimiter(redisTemplate, systemConfigService);
    }

    @Test
    void should_not_throw_and_not_block_when_redis_down_and_below_limit() {
        limiter.recordFailure("1.1.1.1");
        limiter.recordFailure("1.1.1.1");

        assertThat(limiter.isBlocked("1.1.1.1")).isFalse();
    }

    @Test
    void should_block_when_redis_down_and_failures_reach_limit() {
        for (int i = 0; i < 3; i++) {
            limiter.recordFailure("1.1.1.2");
        }

        assertThat(limiter.isBlocked("1.1.1.2")).isTrue();
        assertThat(limiter.isBlocked("1.1.1.3")).isFalse();
    }

    @Test
    void should_unblock_when_redis_down_and_failures_cleared() {
        for (int i = 0; i < 3; i++) {
            limiter.recordFailure("1.1.1.4");
        }

        limiter.clearFailures("1.1.1.4");

        assertThat(limiter.isBlocked("1.1.1.4")).isFalse();
    }
}
