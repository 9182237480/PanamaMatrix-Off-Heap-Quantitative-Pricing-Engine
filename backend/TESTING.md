# Backend tests

Run from the repository root with JDK 22+ and Maven: `mvn -f backend/pom.xml clean verify`.

The suite checks the existing off-heap matrix, SIMD pricing/reference comparison, masked vector tails, matrix multiplication, Disruptor delivery, and API pricing persistence in a temporary H2 file database. The REST server itself can be smoke-tested at `GET /api/health` after starting it using the command in the root README.
