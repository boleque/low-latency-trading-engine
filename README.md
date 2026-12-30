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

## CI

GitHub Actions, `.github/workflows/ci.yml`, runs on every push:

| Job | Branches | What it does |
|---|---|---|
| `test` | all | `mvn verify`: compiles all modules and runs the tests |
| `helm` | all | `helm lint`, and checks the rendered manifests against the Kubernetes schemas (`kubeconform`) |
| `docker-check` | all except `main` | checks that all four images can be built, does not publish them |
| `publish-images` | `main` | after `test` and `helm` pass, builds the images and pushes them to `ghcr.io` |

The images are `ghcr.io/boleque/hft/<application>`, the tag is the full commit SHA, the platform is `linux/amd64`. CI does not deploy them. To install the images of a commit:

```bash
helm upgrade --install hft ./helm -n hft --wait \
  --set image.repository=ghcr.io/boleque/hft \
  --set image.tag=<commit SHA>
```

New packages in `ghcr.io` are private. The chart does not support `imagePullSecrets` yet, so make the packages public in their settings on GitHub or give the cluster access to the registry.

## Deployment

The Helm chart in `helm` runs three applications in Kubernetes, one pod each:

| Application | Role | Receives over Aeron |
|---|---|---|
| `gateway-in` | Bitfinex market data → `trading-engine` | — |
| `trading-engine` | order books and strategies, sends order commands to `gateway-out` | UDP 40123 |
| `gateway-out` | order commands → Bitfinex | UDP 40124 |

Every pod also has a `media-driver` sidecar, which shares the Aeron directory with the application through memory.

### Requirements

- Docker
- Helm
- Kubernetes 1.29+ (the media driver is a native sidecar container)
- Bitfinex API key and secret. The default instrument is the paper trading pair `tTESTBTC:TESTUSD`, use the keys of a paper trading account.

Check that `kubectl` points to the right cluster before you start:

```bash
kubectl config current-context
```

### 1. Build the images

```bash
for app in gateway-in trading-engine gateway-out media-driver; do
  docker build --target "$app" -t "hft/$app:dev" .
done
```

The cluster must be able to get these images. For a local cluster see [Run in minikube](#run-in-minikube).

For a remote cluster, push them to a registry and set `image.repository` and `image.tag`.

### 2. Create the secret

The chart does not create the secret, so that the keys never get into Git or the Helm release history. Put them in `.env`, which is ignored by Git:

```
BITFINEX_API_KEY=...
BITFINEX_API_SECRET=...
```

```bash
kubectl create namespace hft
kubectl -n hft create secret generic bitfinex-api --from-env-file=.env
```

Without the secret the `gateway-out` pod stays in `CreateContainerConfigError`.

### 3. Install the chart

```bash
helm upgrade --install hft ./helm -n hft --wait
```

### 4. Check

```bash
kubectl -n hft get pods
kubectl -n hft logs deployment/gateway-out -c gateway-out
```

All three pods must be `Running` with `2/2` containers ready.

### Run in minikube

All steps for a local cluster, from the project root. Requires [minikube](https://minikube.sigs.k8s.io), Docker, `kubectl` and Helm.

1. Start the cluster. The pods request 1.5 CPU and 3.75 GiB of memory in total, so Docker must have more than 6 GB available:

   ```bash
   minikube start --driver=docker --container-runtime=docker --cpus=4 --memory=6g
   kubectl config current-context   # must print "minikube"
   ```

2. Build the images directly in the Docker of minikube, no registry is needed:

   ```bash
   eval $(minikube docker-env)
   for app in gateway-in trading-engine gateway-out media-driver; do
     docker build --target "$app" -t "hft/$app:dev" .
   done
   eval $(minikube docker-env --unset)
   ```

3. Create the secret from `.env`, see [Create the secret](#2-create-the-secret):

   ```bash
   kubectl create namespace hft
   kubectl -n hft create secret generic bitfinex-api --from-env-file=.env
   ```

4. Install the chart and check the pods:

   ```bash
   helm upgrade --install hft ./helm -n hft --wait
   kubectl -n hft get pods
   ```

After a change in the code repeat step 2 and restart the pods:

```bash
kubectl -n hft rollout restart deployment
```

`minikube stop` stops the cluster and keeps its state, `minikube delete` removes it with the images and the secret.

### Update

Run the same `helm upgrade` command after a change in the chart. If you rebuilt the images with the same tag, make them available to the cluster again and restart the pods, because Helm sees no change:

```bash
kubectl -n hft rollout restart deployment
```

Each application always has one replica and is stopped before the new version starts (`Recreate`): two copies could send the same orders twice. Trading stops during an update.

### Uninstall

```bash
helm uninstall hft -n hft
```

The secret and the namespace stay in the cluster.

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

## License

[MIT](LICENSE)
