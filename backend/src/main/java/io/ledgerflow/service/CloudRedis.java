package io.ledgerflow.service;

import javax.net.ssl.SSLParameters;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import redis.clients.jedis.DefaultJedisClientConfig;
import redis.clients.jedis.HostAndPort;
import redis.clients.jedis.JedisPooled;

@Configuration(proxyBeanMethods = false)
@Profile("upstash")
public class CloudRedis {
    @Bean(destroyMethod = "close")
    JedisPooled cloudReceiptRedis(@Value("${UPSTASH_HOST}") String host,
            @Value("${UPSTASH_PORT:6379}") int port,
            @Value("${UPSTASH_USER:default}") String username,
            @Value("${UPSTASH_PASSWORD}") String password) {
        if (!host.matches("[A-Za-z0-9.-]+") || port < 1 || port > 65535 || username.isBlank() || password.isBlank()) {
            throw new IllegalArgumentException("Set a Redis TCP hostname, port and database password");
        }
        var tls = new SSLParameters();
        tls.setEndpointIdentificationAlgorithm("HTTPS");
        var settings = DefaultJedisClientConfig.builder()
                .user(username).password(password).ssl(true).sslParameters(tls)
                .connectionTimeoutMillis(3000).socketTimeoutMillis(3000).build();
        return new JedisPooled(new HostAndPort(host, port), settings);
    }
}
