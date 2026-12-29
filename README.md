# Low Latency Trading Engine

A modular Java platform for low-latency trading. The trading engine currently receives market data over Aeron and maintains per-instrument order books.

## Structure

- `transport` — transport contracts (`MessageReceiver`, `MessageHandler`, `SendResult`) and the Aeron receiver.
- `market-data-protocol` — SBE schema for market data messages, `MarketDataPublisher` (encoding) and `MarketDataAdapter` (decoding and dispatch to `MarketDataListener`).
- `trading-engine` — Spring Boot application: Aeron subscription, `MarketDataAgent` and `OrderBookUpdater` applying market data to the order books.
  - `orderbook` — `OnHeapOrderBook` with pooled orders and price levels kept in sorted arrays, and `OrderBookManager` with per-instrument books, snapshot and incremental synchronization, sequence number checks.
  - `strategy` — strategy contracts: `Strategy`, `SignalListener`, `Direction`.

## Build

Requires JDK 21 and Maven 3.9+.

```bash
mvn verify
```

The root `pom.xml` builds all Java modules in dependency order.

## Monitoring

Every application serves its metrics on `/actuator/prometheus`: `gateway-in` on port 8080, `trading-engine` on 8081, `gateway-out` on 8082. Prometheus finds the pods by the annotations in the `helm` chart, Grafana shows one dashboard from `monitoring/dashboards/hft.json`.

Install both into the cluster where the applications run, from the project root:

```bash
helm upgrade --install prometheus prometheus --version 31.3.4 \
  --repo https://prometheus-community.github.io/helm-charts \
  -n monitoring --create-namespace -f monitoring/prometheus-values.yaml

helm upgrade --install grafana grafana --version 15.7.1 \
  --repo https://grafana-community.github.io/helm-charts \
  -n monitoring -f monitoring/grafana-values.yaml \
  --set-file dashboards.default.hft.json=monitoring/dashboards/hft.json
```

Open the dashboard on http://localhost:3000, no login is needed:

```bash
kubectl -n monitoring port-forward service/grafana 3000:80
```

After a change in the dashboard run the second command again.

To remove the monitoring with its history: `helm uninstall grafana prometheus -n monitoring`.
