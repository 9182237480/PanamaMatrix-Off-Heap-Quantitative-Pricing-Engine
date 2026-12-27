# PanamaMatrix — Quantitative Pricing Workspace

PanamaMatrix is split into three independently understandable components: a React frontend, a Java REST backend, and a file-backed H2 database. The Java service retains the off-heap Project Panama / Vector API pricing engine.

> **Educational prototype:** Not a production trading, valuation, or risk system. Review numerical accuracy, access controls, model assumptions, and operational failure handling before using it for financial decisions.

## Project layout

- **Frontend — [frontend/](frontend/):** React + Vite dashboard. Runs separately at `http://127.0.0.1:5173`, calls the backend through Vite's `/api` development proxy, and displays portfolio KPIs, a price chart, sample Greeks, and saved runs.
- **Backend — [backend/](backend/):** Maven / Java 22 REST service. Owns API validation, portfolio generation, off-heap allocation, SIMD Black-Scholes pricing, and persistence calls. The existing engine, reference implementation, matrix multiplier, and Disruptor feed are under `backend/src/`.
- **Database — [database/](database/):** H2 schema and local database files. The backend creates `database/panamamatrix.mv.db` on first launch; this generated file is ignored by Git. It persists run summaries, not every contract row.

## Requirements

- JDK 22+
- Maven 3.8.7+
- Node.js 20+ and npm

The Vector API is an incubating module, so the backend compiler/test/demo configuration enables `jdk.incubator.vector`. For native CBLAS calls, the backend also enables FFM native access.

## Run the application locally

Open two PowerShell terminals at the repository root.

**Terminal 1 — backend and database:**

```powershell
mvn -f backend/pom.xml '-Dpanamamatrix.mainClass=com.panamamatrix.api.PanamaMatrixServer' exec:exec
```

The API listens on `http://127.0.0.1:8080`. The database schema is loaded from [database/schema.sql](database/schema.sql), and history is stored in the ignored `database/panamamatrix.mv.db` file. Set `PANAMAMATRIX_DB_PATH`, `PANAMAMATRIX_DB_USER`, `PANAMAMATRIX_DB_PASSWORD`, `PANAMAMATRIX_DB_SCHEMA`, `PANAMAMATRIX_HOST`, or `PANAMAMATRIX_PORT` to override the local defaults.

**Terminal 2 — frontend:**

```powershell
cd frontend
npm install
npm run dev
```

Open `http://127.0.0.1:5173`. Keep the backend terminal running; the frontend checks `/api/health` and shows whether the backend/database are connected.

## API endpoints

- `GET /api/health` — service and database status.
- `POST /api/pricing/demo` — generate and price a synthetic portfolio without sending a 100,000-row JSON body. Example body:

```json
{
  "optionCount": 100000,
  "spot": 100,
  "strike": 100,
  "timeToExpiry": 1,
  "riskFreeRate": 0.05,
  "volatility": 0.2,
  "dividendYield": 0.01,
  "type": "CALL"
}
```

- `POST /api/pricing` — price an explicit `{"options":[...]}` array with fields `spot`, `strike`, `timeToExpiry`, `riskFreeRate`, `volatility`, `dividendYield`, and `type` (`CALL` or `PUT`). Request bodies are limited to 20 MiB and batches to 100,000 options.
- `GET /api/runs?limit=20` — list up to 100 recent run summaries persisted in H2.

The pricing response includes summary Greeks and a 32-option sample. Full per-contract results are computed off-heap but are not persisted or returned as a giant response.

## Build and verify

From the repository root:

```powershell
mvn -f backend/pom.xml clean verify
```

Build the frontend separately:

```powershell
cd frontend
npm ci
npm run build
```

Run the original standalone 100,000-option pricing smoke test instead of the REST server:

```powershell
mvn -f backend/pom.xml exec:exec
```

The REST server is selected by the `panamamatrix.mainClass` property shown above. The CLI demonstration is the Maven default. To change the demo count, use `mvn -f backend/pom.xml '-Doptions.count=250000' exec:exec`.

## Numerical and runtime notes

- Matrices are allocated outside the Java heap and closed through scoped arenas. This reduces heap pressure; it does not eliminate all garbage collection.
- Black-Scholes uses `float` SIMD arithmetic and an Abramowitz-Stegun CDF approximation. Results are useful for demonstrating vectorized throughput, not as a substitute for a calibrated pricing library.
- A 256-bit vector represents eight 32-bit lanes, but the API does not promise one instruction or one CPU cycle for every operation. Actual lowering depends on the JVM and CPU.
- The optional native CBLAS binding remains in the backend. Native calls require a trusted library built for the matching ABI and can crash the process if the signature is wrong.
- The Disruptor sample uses busy spinning and reuses event objects; it is a low-latency integration example, not a production feed handler.

CI is configured in [`.github/workflows/ci.yml`](.github/workflows/ci.yml). Nothing has been committed to a remote or pushed to GitHub; review and manually test the components before authorizing any push.
