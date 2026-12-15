package io.ledgerflow.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.ledgerflow.dto.History.Entry;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.*;
import org.springframework.stereotype.Service;
import redis.clients.jedis.*;
import redis.clients.jedis.exceptions.JedisException;

@Service
public class ReceiptEntriesService {
    @Configuration(proxyBeanMethods = false)
    @Profile("redis & !upstash")
    static class LocalRedis {
        @Bean(destroyMethod = "close")
        JedisPooled receiptRedis(@Value("${ledgerflow.redis.host:127.0.0.1}") String host,
                                 @Value("${ledgerflow.redis.port:6379}") int port) {
            return new JedisPooled(new HostAndPort(host, port),
                    DefaultJedisClientConfig.builder().connectionTimeoutMillis(250)
                            .socketTimeoutMillis(300).build());
        }
    }

    // Atomic fixed window. The first request starts the clock, including on cache hits.
    private static final String LIMIT = """
            local n = redis.call('INCR', KEYS[1])
            if n == 1 then redis.call('EXPIRE', KEYS[1], 60) end
            if n > tonumber(ARGV[1]) then
                return math.max(1, redis.call('TTL', KEYS[1]))
            end
            return 0
            """;
    private final HistoryService history;
    private final ObjectMapper json;
    private final Optional<JedisPooled> client;
    private final int limit;
    private final String prefix;

    public ReceiptEntriesService(HistoryService history, ObjectMapper json, Optional<JedisPooled> client,
                                 @Value("${ledgerflow.entries.limit:30}") int limit,
                                 @Value("${ledgerflow.redis.prefix:lf:v1:}") String prefix) {
        this.history = history;
        this.json = json;
        this.client = client;
        this.limit = limit;
        this.prefix = prefix;
    }

    public record Result(List<Entry> entries, String cache, long retryAfter) {}

    public Result read(UUID owner, UUID id) {
        if (client.isEmpty()) return bypass(owner, id);
        var redis = client.get();
        // Both identifiers are essential. Only the scoped PostgreSQL lookup can fill a key.
        String key = prefix + "entries:" + owner + ":" + id;
        try {
            long retry = (Long) redis.eval(LIMIT, List.of(prefix + "limit:entries:" + owner),
                    List.of(Integer.toString(limit)));
            if (retry > 0) return new Result(List.of(), "LIMITED", retry);
            String cached = redis.get(key);
            if (cached != null) {
                List<Entry> rows = json.readValue(cached, new TypeReference<List<Entry>>() {});
                if (rows != null && rows.size() == 2) return new Result(rows, "HIT", 0);
            }
        } catch (JedisException | JsonProcessingException unavailable) {
            return bypass(owner, id);
        }

        var rows = history.entries(owner, id);
        if (rows.size() != 2) return new Result(rows, "BYPASS", 0);
        try {
            redis.setex(key, 300, json.writeValueAsString(rows));
            return new Result(rows, "MISS", 0);
        } catch (JedisException | JsonProcessingException unavailable) {
            return new Result(rows, "BYPASS", 0);
        }
    }

    private Result bypass(UUID owner, UUID id) {
        return new Result(history.entries(owner, id), "BYPASS", 0);
    }
}
