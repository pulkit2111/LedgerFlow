package io.ledgerflow.messaging;

import io.ledgerflow.repository.NotificationRepository;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import org.apache.kafka.clients.admin.NewTopic;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.*;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.kafka.config.TopicBuilder;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.*;

@Configuration(proxyBeanMethods=false)
@Profile("kafka")
@EnableScheduling
public class PaymentEvents {
    public static final String TOPIC = "ledgerflow.payments.v1";
    private static final Logger log = LoggerFactory.getLogger(PaymentEvents.class);
    private final NotificationRepository outbox;
    private final KafkaTemplate<String,String> kafka;

    public PaymentEvents(NotificationRepository outbox, KafkaTemplate<String,String> kafka) {
        this.outbox=outbox;
        this.kafka=kafka;
    }

    @Bean
    @Profile("!aiven") // The managed topic is provisioned in Aiven with its fixed partition count.
    NewTopic paymentTopic() {
        return TopicBuilder.name(TOPIC).partitions(1).replicas(1).build();
    }

    @Scheduled(fixedDelayString="${ledgerflow.publish-delay-ms:2000}")
    public void publish() {
        for (UUID id : outbox.pending()) {
            try {
                // Wait for the broker outside the financial transaction. Only send the UUID.
                kafka.send(TOPIC,id.toString(),id.toString()).get(30,TimeUnit.SECONDS);
                outbox.published(id);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return;
            } catch (Exception ex) {
                log.warn("Payment event {} remains queued for retry ({})",id,ex.getClass().getSimpleName());
                return;
            }
        }
    }

    @KafkaListener(topics=TOPIC,groupId="ledgerflow-inbox-v1")
    public void receive(String event) {
        outbox.deliver(UUID.fromString(event));
    }
}
