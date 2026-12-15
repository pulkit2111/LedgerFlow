package io.ledgerflow;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.ledgerflow.dto.History.Entry;
import io.ledgerflow.service.HistoryService;
import io.ledgerflow.service.ReceiptEntriesService;
import java.util.*;
import org.junit.jupiter.api.Test;
import redis.clients.jedis.JedisPooled;
import redis.clients.jedis.exceptions.JedisConnectionException;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

class ReceiptEntriesTest {
    final UUID owner = UUID.randomUUID(), id = UUID.randomUUID();
    final HistoryService history = mock(HistoryService.class);
    final JedisPooled redis = mock(JedisPooled.class);
    final ObjectMapper json = new ObjectMapper();
    final ReceiptEntriesService service = new ReceiptEntriesService(history, json, Optional.of(redis), 30, "lf:v1:");
    final List<Entry> rows = List.of(new Entry("DEBIT","a",100,"INR"),new Entry("CREDIT","b",100,"INR"));
    final String key = "lf:v1:entries:" + owner + ":" + id;
    { when(redis.eval(anyString(),anyList(),anyList())).thenReturn(0L); }

    @Test void cacheHitSkipsDatabaseAndIsScopedToViewer() throws Exception {
        when(redis.get(key)).thenReturn(json.writeValueAsString(rows));
        assertThat(service.read(owner,id).entries()).isEqualTo(rows);
        verifyNoInteractions(history);
        UUID other = UUID.randomUUID();
        assertThat(service.read(other,id).entries()).isEmpty();
        verify(history).entries(other,id);
        verify(redis,never()).setex(anyString(),anyLong(),anyString());
    }

    @Test void missCachesPostedPairForFiveMinutes() throws Exception {
        when(history.entries(owner,id)).thenReturn(rows);
        assertThat(service.read(owner,id).cache()).isEqualTo("MISS");
        verify(redis).setex(key,300L,json.writeValueAsString(rows));
    }

    @Test void hostedCacheAndLimitAreBothNamespaced() throws Exception {
        String prefix = "ledgerflow:demo:v1:";
        var hosted = new ReceiptEntriesService(history, json, Optional.of(redis), 30, prefix);
        when(history.entries(owner,id)).thenReturn(rows);
        assertThat(hosted.read(owner,id).cache()).isEqualTo("MISS");
        verify(redis).eval(anyString(), eq(List.of(prefix + "limit:entries:" + owner)), eq(List.of("30")));
        String cacheKey = prefix + "entries:" + owner + ":" + id;
        verify(redis).get(cacheKey);
        verify(redis).setex(cacheKey,300L,json.writeValueAsString(rows));
    }

    @Test void outageFallsBackToPostgres() {
        when(redis.get(key)).thenThrow(new JedisConnectionException("offline"));
        when(history.entries(owner,id)).thenReturn(rows);
        var result = service.read(owner,id);
        assertThat(result.cache()).isEqualTo("BYPASS");
        assertThat(result.entries()).isEqualTo(rows);
    }

    @Test void overLimitSkipsBothReads() {
        when(redis.eval(anyString(),anyList(),anyList())).thenReturn(12L);
        assertThat(service.read(owner,id).retryAfter()).isEqualTo(12L);
        verify(redis,never()).get(anyString());
        verifyNoInteractions(history);
    }
}
