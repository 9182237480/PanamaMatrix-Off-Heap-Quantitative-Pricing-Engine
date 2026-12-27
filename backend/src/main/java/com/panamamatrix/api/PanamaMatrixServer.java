package com.panamamatrix.api;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.panamamatrix.api.ApiModels.BatchRequest;
import com.panamamatrix.api.ApiModels.DemoRequest;
import com.panamamatrix.api.ApiModels.ErrorResponse;
import com.panamamatrix.api.ApiModels.HealthResponse;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Small, separately runnable JSON REST backend for the off-heap pricing engine. */
public final class PanamaMatrixServer {
    private static final Logger LOGGER = Logger.getLogger(PanamaMatrixServer.class.getName());
    private static final int MAX_REQUEST_BYTES = 20 * 1024 * 1024;

    private final ObjectMapper mapper = new ObjectMapper();
    private final PricingService pricingService;
    private final DatabaseRepository repository;

    private PanamaMatrixServer(DatabaseRepository repository) {
        this.repository = repository;
        this.pricingService = new PricingService(repository);
    }

    public static void main(String[] args) throws IOException {
        String host = System.getenv().getOrDefault("PANAMAMATRIX_HOST", "127.0.0.1");
        int port = Integer.parseInt(System.getenv().getOrDefault("PANAMAMATRIX_PORT", "8080"));
        DatabaseRepository repository = new DatabaseRepository();
        PanamaMatrixServer application = new PanamaMatrixServer(repository);
        HttpServer server = HttpServer.create(new InetSocketAddress(host, port), 0);
        ExecutorService executor = Executors.newFixedThreadPool(
                Math.max(2, Math.min(8, Runtime.getRuntime().availableProcessors())));
        server.setExecutor(executor);
        server.createContext("/api", application::handle);
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            server.stop(1);
            executor.shutdown();
        }, "panamamatrix-shutdown"));
        server.start();
        System.out.println("PanamaMatrix API listening at http://" + host + ":" + port + "/api");
        System.out.println("H2 database: " + System.getenv().getOrDefault("PANAMAMATRIX_DB_PATH", "database/panamamatrix"));
    }

    private void handle(HttpExchange exchange) throws IOException {
        addCorsHeaders(exchange);
        try {
            if ("OPTIONS".equalsIgnoreCase(exchange.getRequestMethod())) {
                exchange.sendResponseHeaders(204, -1);
                return;
            }
            String path = exchange.getRequestURI().getPath();
            String method = exchange.getRequestMethod().toUpperCase();
            if ("GET".equals(method) && "/api/health".equals(path)) {
                boolean databaseAvailable = repository.isAvailable();
                sendJson(exchange, databaseAvailable ? 200 : 503,
                        new HealthResponse(databaseAvailable ? "ok" : "degraded",
                                databaseAvailable ? "connected" : "unavailable", "8 x float32 (256-bit)"));
            } else if ("GET".equals(method) && "/api/runs".equals(path)) {
                int limit = readLimit(exchange.getRequestURI().getRawQuery());
                sendJson(exchange, 200, repository.findRecent(limit));
            } else if ("POST".equals(method) && "/api/pricing/demo".equals(path)) {
                DemoRequest request = mapper.readValue(readBody(exchange), DemoRequest.class);
                sendJson(exchange, 200, pricingService.priceDemo(request));
            } else if ("POST".equals(method) && "/api/pricing".equals(path)) {
                BatchRequest request = mapper.readValue(readBody(exchange), BatchRequest.class);
                sendJson(exchange, 200, pricingService.priceBatch(request));
            } else {
                sendJson(exchange, 404, new ErrorResponse("Route not found"));
            }
        } catch (PayloadTooLargeException exception) {
            sendJson(exchange, 413, new ErrorResponse(exception.getMessage()));
        } catch (JsonProcessingException | IllegalArgumentException exception) {
            sendJson(exchange, 400, new ErrorResponse(exception.getMessage()));
        } catch (Exception exception) {
            LOGGER.log(Level.SEVERE, "API request failed", exception);
            sendJson(exchange, 500, new ErrorResponse("The pricing request could not be completed"));
        } finally {
            exchange.close();
        }
    }

    private static byte[] readBody(HttpExchange exchange) throws IOException {
        byte[] body = exchange.getRequestBody().readNBytes(MAX_REQUEST_BYTES + 1);
        if (body.length > MAX_REQUEST_BYTES) {
            throw new PayloadTooLargeException("Request body exceeds 20 MiB");
        }
        return body;
    }

    private static int readLimit(String rawQuery) {
        int limit = 20;
        if (rawQuery != null) {
            for (String parameter : rawQuery.split("&")) {
                String[] parts = parameter.split("=", 2);
                if (parts.length == 2 && "limit".equals(parts[0])) {
                    limit = Integer.parseInt(parts[1]);
                }
            }
        }
        if (limit < 1 || limit > 100) {
            throw new IllegalArgumentException("History limit must be between 1 and 100");
        }
        return limit;
    }

    private void sendJson(HttpExchange exchange, int status, Object body) throws IOException {
        byte[] json = mapper.writeValueAsString(body).getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "application/json; charset=utf-8");
        exchange.getResponseHeaders().set("Cache-Control", "no-store");
        exchange.sendResponseHeaders(status, json.length);
        exchange.getResponseBody().write(json);
    }

    private static void addCorsHeaders(HttpExchange exchange) {
        String origin = exchange.getRequestHeaders().getFirst("Origin");
        if ("http://localhost:5173".equals(origin) || "http://127.0.0.1:5173".equals(origin)) {
            exchange.getResponseHeaders().set("Access-Control-Allow-Origin", origin);
            exchange.getResponseHeaders().set("Vary", "Origin");
        }
        exchange.getResponseHeaders().set("Access-Control-Allow-Methods", "GET, POST, OPTIONS");
        exchange.getResponseHeaders().set("Access-Control-Allow-Headers", "Content-Type");
    }

    private static final class PayloadTooLargeException extends IOException {
        private PayloadTooLargeException(String message) {
            super(message);
        }
    }
}
