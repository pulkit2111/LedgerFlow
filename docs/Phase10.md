# Local monitoring walkthrough

The monitoring Spring profile opens a second loopback listener on port 9091. Actuator exposes health and Prometheus metrics there. The payment API stays on 8080. Prometheus collects samples every ten seconds. Grafana displays those samples in the LedgerFlow · Operations dashboard. These services run on the laptop without a cloud account.

| Local address | What to check |
| --- | --- |
| http://127.0.0.1:5173 | Open Overview to see the available balance in words. |
| http://127.0.0.1:9091/actuator/health | Overall Spring health, including database health. |
| http://127.0.0.1:9091/actuator/prometheus | Raw metrics. Search for ledgerflow_payments_total. |
| http://127.0.0.1:9090/targets | Check the ledgerflow target is UP. |
| http://127.0.0.1:3000 | Preconfigured Grafana home dashboard. |

## Try it

1. Wait until Prometheus records two successful scrapes. Sign in with a test account. Add ₹25,400.51. Look for Twenty-Five Thousand Four Hundred Rupees And Fifty-One Paise Only on the form, review, receipt and Overview if the wallet started at zero.
2. Send a small transfer to a second test account and refund it from the recipient account. After the next scrape, Completed Since Start should increase by three across both users. Replaying a successful request using its original idempotency key does not increase the counter.
3. To see a decline, use Postman to attempt a transfer from an empty simulated wallet to another valid wallet with a new key. The browser checks funds before sending so it can stop the request locally. A backend INSUFFICIENT_FUNDS outcome increases the decline counter once.
4. Open Prometheus at http://127.0.0.1:9090 and run the following query to group outcomes by transaction type.

       sum by (kind, outcome) (ledgerflow_payments_total{job="ledgerflow"})

## Read the dashboard

Completed and declined counters start from zero each time Spring Boot starts. They record new terminal decisions after commit. Replays, validation errors, rolled-back writes and requests rejected before settlement do not count. The only payment labels are type and outcome. The counters are operational estimates. Use PostgreSQL for exact accounting and reconciliation.

The per-minute graphs use a two-minute moving average. P95 estimates the duration below which 95 percent of measured API requests finished in that window. API traffic groups requests by HTTP status. A 422 is a business decline or an unprocessable request. Server errors appear as 5xx statuses. Empty latency graphs are normal during idle periods. Generate traffic over several scrapes. JVM uptime, heap and CPU describe the Spring Boot process. Metrics Endpoint UP means Prometheus can reach the endpoint. It does not prove Kafka or Redis is healthy.

## Scope and troubleshooting

- Use this local setup on a trusted machine with simulated data. Anyone with access to these local ports can view monitoring data. Grafana provides anonymous Viewer access. Keep loopback bindings. Do not publish the ports. Prometheus retains samples for about three days in its named volume. No alert delivery or external telemetry service is configured.
- If port 9091 refuses connections, verify the monitoring profile was included and look for both 8080 and 9091 in the startup log. Keep the management port at 9091 because the GET permission is restricted to that port and the two listed paths.
- If Prometheus shows DOWN, check the health and metrics URLs locally first. From the project root run docker compose -f compose.monitoring.yaml exec prometheus wget -qO- http://host.docker.internal:9091/actuator/health. This checks Docker Desktop connectivity to Spring on Windows. If local access succeeds but that request fails, check Docker Desktop networking, VPN and firewall settings. Keep the backend on loopback. Docker Desktop is the intended environment.
- If Grafana shows no data, check docker compose -f compose.monitoring.yaml logs --tail 60 and the Prometheus targets page. Verify the monitoring folder sits beside compose.monitoring.yaml. The dashboard and data source are provisioned from files. No login or import is required.
- To stop just the monitoring containers use docker compose -f compose.monitoring.yaml stop. To restart use docker compose -f compose.monitoring.yaml up -d. Starting Spring Boot with the previous kafka,redis profiles keeps the separate monitoring listener off.
