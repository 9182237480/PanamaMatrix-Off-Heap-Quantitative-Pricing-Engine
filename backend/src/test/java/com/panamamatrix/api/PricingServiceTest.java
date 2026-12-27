package com.panamamatrix.api;

import com.panamamatrix.api.ApiModels.DemoRequest;
import com.panamamatrix.api.ApiModels.PricingResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PricingServiceTest {
    @TempDir
    Path temporaryDirectory;

    private DatabaseRepository repository;
    private PricingService pricingService;

    @BeforeEach
    void setUp() {
        Path schema = List.of(Path.of("database/schema.sql"), Path.of("../database/schema.sql"),
                        Path.of("../../database/schema.sql"))
                .stream()
                .map(Path::toAbsolutePath)
                .map(Path::normalize)
                .filter(Files::isRegularFile)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Cannot locate database/schema.sql"));
        repository = new DatabaseRepository(temporaryDirectory.resolve("pricing-db"), schema);
        pricingService = new PricingService(repository);
    }

    @Test
    void pricesDemoPortfolioAndPersistsSummary() {
        PricingResponse response = pricingService.priceDemo(
                new DemoRequest(13, 100.0f, 100.0f, 1.0f, 0.05f, 0.20f, 0.01f, "CALL"));

        assertEquals(13, response.run().optionCount());
        assertEquals(13, response.sample().size());
        assertTrue(response.run().elapsedNanos() > 0);
        assertTrue(Double.isFinite(response.run().averagePrice()));
        assertEquals(1, repository.findRecent(10).size());
        assertEquals(response.run().id(), repository.findRecent(10).getFirst().id());
    }

    @Test
    void rejectsOversizedPortfolio() {
        assertThrows(IllegalArgumentException.class, () -> pricingService.priceDemo(
                new DemoRequest(100_001, 100.0f, 100.0f, 1.0f, 0.05f, 0.20f, 0.0f, "CALL")));
        assertTrue(repository.findRecent(10).isEmpty());
    }

    @Test
    void recordsSeparateRuns() {
        pricingService.priceDemo(new DemoRequest(2, 100, 100, 1, 0.05f, 0.2f, 0, "PUT"));
        pricingService.priceDemo(new DemoRequest(1, 100, 100, 1, 0.05f, 0.2f, 0, "CALL"));

        assertEquals(2, repository.findRecent(10).size());
        assertFalse(repository.findRecent(1).isEmpty());
    }
}
