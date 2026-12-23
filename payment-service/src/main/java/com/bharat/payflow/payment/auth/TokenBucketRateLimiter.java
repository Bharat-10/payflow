package com.bharat.payflow.payment.auth;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Token bucket per merchant, stored in Redis and updated by a Lua script.
 *
 * Why Lua: "read tokens, refill, take one, write back" must happen as ONE step. Redis runs a Lua script
 * atomically, so two instances of payment-service can never both take the last token.
 * Why Redis TIME: all instances use the same clock, so a skewed server clock can't cheat the limit.
 */
@Slf4j
@Component
public class TokenBucketRateLimiter {

    public record Decision(boolean allowed, long retryAfterMs) {
    }

    private static final String SCRIPT = """
            local key = KEYS[1]
            local capacity = tonumber(ARGV[1])
            local refill_per_ms = tonumber(ARGV[2])
            local t = redis.call('TIME')
            local now = t[1] * 1000 + math.floor(t[2] / 1000)
            local data = redis.call('HMGET', key, 'tokens', 'ts')
            local tokens = tonumber(data[1])
            local ts = tonumber(data[2])
            if tokens == nil then
              tokens = capacity
              ts = now
            end
            tokens = math.min(capacity, tokens + math.max(0, now - ts) * refill_per_ms)
            local allowed = 0
            local retry_after = 0
            if tokens >= 1 then
              tokens = tokens - 1
              allowed = 1
            else
              retry_after = math.ceil((1 - tokens) / refill_per_ms)
            end
            redis.call('HSET', key, 'tokens', tostring(tokens), 'ts', tostring(now))
            redis.call('PEXPIRE', key, math.ceil(capacity / refill_per_ms) + 1000)
            return {allowed, retry_after}
            """;

    @SuppressWarnings("rawtypes")
    private static final DefaultRedisScript<List> REDIS_SCRIPT = new DefaultRedisScript<>(SCRIPT, List.class);

    private final StringRedisTemplate redis;
    private final long capacity;
    private final double refillPerMs;

    public TokenBucketRateLimiter(StringRedisTemplate redis,
                                  @Value("${payflow.rate-limit.capacity:100}") long capacity,
                                  @Value("${payflow.rate-limit.refill-per-second:50}") double refillPerSecond) {
        this.redis = redis;
        this.capacity = capacity;
        this.refillPerMs = refillPerSecond / 1000.0;
    }

    public long capacity() {
        return capacity;
    }

    public Decision tryAcquire(String merchantId) {
        try {
            List<?> result = redis.execute(REDIS_SCRIPT, List.of("ratelimit:" + merchantId),
                    String.valueOf(capacity), String.valueOf(refillPerMs));
            long allowed = ((Number) result.get(0)).longValue();
            long retryAfter = ((Number) result.get(1)).longValue();
            return new Decision(allowed == 1, retryAfter);
        } catch (RuntimeException e) {
            // Fail open: if Redis is down we would rather accept payments than reject every merchant.
            log.warn("Rate limiter unavailable, allowing request: {}", e.getMessage());
            return new Decision(true, 0);
        }
    }
}
