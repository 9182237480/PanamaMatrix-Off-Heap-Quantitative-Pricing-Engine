# Backend engine notes

The REST server in `src/main/java/com/panamamatrix/api/` is an adapter around the standalone off-heap pricing core. It validates JSON requests, writes option inputs into scoped native matrices, calls `BlackScholesVectorEngine`, calculates response summaries, and records the run in H2.

The demo endpoint generates up to 100,000 varied European calls or puts inside the backend. The explicit batch endpoint accepts option rows. Both return summary averages and a sample of up to 32 contracts; only run summaries are persisted.

The core remains independently runnable as a command-line smoke test. From the repository root, run `mvn -f backend/pom.xml exec:exec`. Run the HTTP service with `mvn -f backend/pom.xml '-Dpanamamatrix.mainClass=com.panamamatrix.api.PanamaMatrixServer' exec:exec`.

See the repository [README](../README.md) for the full component contract, run instructions, endpoints, and numerical limitations.
