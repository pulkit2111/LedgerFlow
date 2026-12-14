# Phase 7 • Watch a payment travel through Kafka

Kafka lets one part of an application announce something that happened so another part can respond later. Here a successful deposit creates an alert. Spring Boot plays both roles. You still run one backend.

| Term | What it means in this exercise |
| --- | --- |
| Broker | The Kafka server running on your laptop on port 9092. KRaft manages the broker without ZooKeeper. |
| Producer | PaymentEvents.publish checks PostgreSQL every two seconds and sends a committed transaction ID to Kafka. |
| Topic | ledgerflow.payments.v1, the named stream where those IDs are recorded. |
| Partition and offset | This topic has one ordered log. Each record has a position called an offset. |
| Consumer | PaymentEvents.receive reads the ID and creates inbox entries using the original database posting. |
| Consumer group | ledgerflow-inbox-v1 tracks how far the notification consumer has read. A separate console reader can observe events independently. |

## First launch on Windows

Start Docker Desktop. Use three PowerShell terminals in VS Code, each starting in the project root. Run each command individually. Stop on errors.

### Terminal 1 • Download and run Kafka

    docker version
    docker compose version
    docker compose up -d --wait
    docker compose -f compose.kafka.yaml pull
    docker compose -f compose.kafka.yaml up -d --wait
    docker compose -f compose.kafka.yaml ps

The first Compose command starts your existing PostgreSQL. The pull downloads Apache Kafka 3.9.1. On later launches you can skip pull. Look for healthy next to kafka. The separate Compose project ledgerflow-events keeps Kafka controls independent from PostgreSQL.

### Terminal 2 • Test and run Spring Boot

    cd backend
    mvn clean verify
    mvn spring-boot:run "-Dspring-boot.run.profiles=kafka"

Maven downloads the Java dependencies automatically. The tests use isolated embedded Kafka and PostgreSQL. Let BUILD SUCCESS appear before starting Spring. Spring applies migration V5 on startup. Wait for the startup log and topic initialization. The first run may deliver historical successful payments from your existing outbox. No balances change from this replay.

### Terminal 3 • Run the existing UI

    cd frontend
    npm.cmd run dev

If starting from a fresh checkout run npm.cmd ci in frontend first. Open http://127.0.0.1:5173 and sign in. The Overview bell shows unread alerts among the latest 30 notifications. While Overview is visible the UI polls every four seconds. Open an alert to mark it read and view the original receipt.

## Exercise 1 • See your first event

After Spring Boot starts, run this in Terminal 1.

    docker compose -f compose.kafka.yaml exec kafka /opt/kafka/bin/kafka-console-consumer.sh --bootstrap-server 127.0.0.1:9092 --topic ledgerflow.payments.v1 --from-beginning --property print.offset=true

Leave this running. Add ₹100 of test funds in the browser, then return to Overview. Look for a new offset and UUID in the terminal and a +₹100.00 alert under the bell. Kafka receives only the transaction UUID as the key and value. The short LF reference is a separate display number. Ctrl+C stops this console reader. The broker and application keep running.

Try a transfer to another test account. The sender and recipient each get an alert from one event. A completed refund also creates alerts. Declines have no posted journal entry and generate no success alert.

## Exercise 2 • Take Kafka offline

Stop the console reader first. Leave Spring Boot, PostgreSQL and the UI running.

    docker compose -f compose.kafka.yaml stop kafka

Wait for the broker to stop. Deposit ₹123 once, then return to Overview. Check the updated balance and receipt. Kafka connection warnings are expected. The new notification will be delayed. Do not resubmit the deposit. Restart Kafka.

    docker compose -f compose.kafka.yaml up -d --wait

Wait for the bell to update. Check that ₹123 appeared once in Activity and once in notifications. Reconnection can take longer than normal delivery. To inspect the most recent rows, run this command at the project root.

    docker compose exec postgres psql -U ledgerflow -d ledgerflow -c "SELECT transaction_id, created_at, published_at, consumed_at FROM payment_outbox ORDER BY created_at DESC LIMIT 5;"

A blank published_at means the producer has yet to record acknowledgement. A populated consumed_at means the inbox transaction committed. These timestamps can briefly appear out of order because producer and consumer run independently.

## Why payments survive an outage

The existing database transaction updates the wallets and journal and saves a pending event in payment_outbox. This pattern is called the transactional outbox. Once committed, that row survives a broker outage. The producer retries and also republishes acknowledged rows that remain unconsumed for two minutes. Kafka may deliver an event more than once. A unique key on owner and transaction prevents duplicate alerts and preserves the read state. The consumer never posts funds.

## Optional Postman check

Use your existing Bearer token with GET http://127.0.0.1:8080/api/v1/notifications. Copy a transactionId from items. Send PATCH http://127.0.0.1:8080/api/v1/notifications/{transactionId}/read with the actual UUID replacing the braces and no body. Expect 204 and then unread=false on the next GET. A different user without that alert gets 404. The enabled field indicates the Spring profile, independent of current broker health.

## Troubleshooting and shutdown

- If Docker cannot connect, start Docker Desktop and wait for the engine. If port 9092 is busy, identify the existing process with Get-NetTCPConnection -LocalPort 9092 and stop your other local broker if appropriate.
- If Kafka is unhealthy, run docker compose -f compose.kafka.yaml logs --tail 80 kafka. Verify that Docker Desktop is running Linux containers.
- If alerts are paused, restart Spring with the quoted profile argument. If the topic is missing, start Kafka first and restart Spring. Inspect the group with the following command.

      docker compose -f compose.kafka.yaml exec kafka /opt/kafka/bin/kafka-consumer-groups.sh --bootstrap-server 127.0.0.1:9092 --describe --group ledgerflow-inbox-v1

- To finish, press Ctrl+C in the frontend and backend terminals, then run docker compose -f compose.kafka.yaml stop and docker compose stop at the root. Avoid deleting database volumes. To use the app with notifications paused, start Spring without the kafka profile.

## Scope and cost

This is a local learning setup with one broker, one replica, plaintext loopback access and a 24-hour Kafka retention setting. PostgreSQL keeps payment history and notifications independently. Use simulated data on your own machine. No hosted account, paid messaging service or external email delivery is involved.

- Apache Kafka downloads and Docker image — https://kafka.apache.org/39/getting-started/quickstart/
- Spring Kafka — https://github.com/spring-projects/spring-kafka
- Docker Desktop personal and educational use — https://docs.docker.com/subscription/desktop-license/
