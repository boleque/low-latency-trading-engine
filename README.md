# Low Latency Trading Engine

A modular Java platform for low-latency trading. The trading engine currently receives market data over Aeron and maintains per-instrument order books.

## Structure

- `market-data-protocol` — SBE schema for market data messages, `MarketDataPublisher` (encoding) and `MarketDataAdapter` (decoding and dispatch to `MarketDataListener`).
- `transport/transport-api` — transport contracts: `MessageReceiver`, `MessageHandler`, `MessageSender`, `MessageEncoder`.
- `transport/transport-aeron` — Aeron implementation of the transport contracts.
- `trading-engine/order-book` — order book: `OnHeapOrderBook` with pooled orders and price levels kept in sorted arrays.
- `trading-engine/order-book-manager` — per-instrument order books, snapshot and incremental synchronization, sequence number checks.
- `trading-engine` — Spring Boot application: Aeron subscription, `MarketDataAgent` and `OrderBookUpdater` applying market data to the order books.

## Build

Requires JDK 21 and Maven 3.9+.

```bash
mvn verify
```

The root `pom.xml` builds all Java modules in dependency order.
