package com.sequel.demo.payments.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import com.sequel.payments.domain.ProviderPaymentEvent;
import com.sequel.payments.infrastructure.persistence.PostgresPaymentStore;
import com.sequel.payments.infrastructure.stripe.StripeCheckoutGateway;
import com.stripe.Stripe;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

class PaymentRecoveryIntegrationTest {
    @Test
    void rejectedStripeCreationDoesNotRegisterCheckoutOrPendingEffect() throws Exception {
        var server =
                com.sun.net.httpserver.HttpServer.create(
                        new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/v1/checkout/sessions",
                exchange -> {
                    byte[] response =
                            "{\"error\":{\"type\":\"invalid_request_error\",\"message\":\"synthetic provider rejection\"}}"
                                    .getBytes(StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(400, response.length);
                    try (var stream = exchange.getResponseBody()) {
                        stream.write(response);
                    }
                });
        server.start();
        try {
            var client =
                    com.stripe.StripeClient.builder()
                            .setApiKey("sk_test_synthetic")
                            .setApiBase("http://127.0.0.1:" + server.getAddress().getPort())
                            .build();
            var payments =
                    new com.sequel.payments.application.Payments(
                            new StripeCheckoutGateway(client, WEBHOOK_SECRET, "acct_a"), store);
            var service =
                    new com.sequel.demo.payments.application.services.CheckoutService(
                            payments,
                            java.net.URI.create("https://app.example.test/success"),
                            java.net.URI.create("https://app.example.test/cancel"));
            var failure =
                    assertThrows(
                            com.sequel.payments.domain.PaymentException.class,
                            () ->
                                    service.start(
                                            tenant,
                                            UUID.fromString(
                                                    "66666666-6666-6666-6666-666666666666")));
            assertTrue(failure.getCause() instanceof com.stripe.exception.StripeException);
            assertEquals(1, count("payment_mapping"), "Only the unrelated setup mapping exists");
            assertEquals(0, count("processed_event"));
            assertEquals(0, count("pending_effect"));
        } finally {
            server.stop(0);
        }
    }

    @Test
    void conflictingPaymentIntentCannotRebindCheckoutOrCommitItsEvent() throws Exception {
        var conflicting =
                new ProviderPaymentEvent(
                        "stripe",
                        "acct_a",
                        "evt_conflict",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED,
                        "pi_other");
        assertThrows(IllegalArgumentException.class, () -> store.accept(conflicting));
        assertEquals("PENDING", state());
        assertEquals(0, count("processed_event"));
        assertEquals(0, count("pending_effect"));
    }

    @Test
    void demoCheckoutUsesOfficialSdkAndPersistsBeforeSignedWebhookFulfillment() throws Exception {
        // This scenario starts from a fresh consumer operation, not the pre-registered reference
        // fixture.
        try (var connection = store.connect();
                var statement = connection.createStatement()) {
            statement.executeUpdate("DELETE FROM payment_mapping");
        }
        var received = new java.util.concurrent.atomic.AtomicReference<String>();
        var operationKey = new java.util.concurrent.atomic.AtomicReference<String>();
        var server =
                com.sun.net.httpserver.HttpServer.create(
                        new java.net.InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext(
                "/v1/checkout/sessions",
                exchange -> {
                    received.set(
                            new String(
                                    exchange.getRequestBody().readAllBytes(),
                                    java.nio.charset.StandardCharsets.UTF_8));
                    operationKey.set(exchange.getRequestHeaders().getFirst("Idempotency-Key"));
                    byte[] response =
                            ("{\"id\":\"cs_created\",\"object\":\"checkout.session\",\"url\":\"https://checkout.example.test/new\",\"payment_intent\":null}")
                                    .getBytes(java.nio.charset.StandardCharsets.UTF_8);
                    exchange.getResponseHeaders().set("Content-Type", "application/json");
                    exchange.sendResponseHeaders(200, response.length);
                    try (var stream = exchange.getResponseBody()) {
                        stream.write(response);
                    }
                });
        server.start();
        try {
            var client =
                    com.stripe.StripeClient.builder()
                            .setApiKey("sk_test_synthetic")
                            .setApiBase("http://127.0.0.1:" + server.getAddress().getPort())
                            .build();
            var payments =
                    new com.sequel.payments.application.Payments(
                            new StripeCheckoutGateway(client, WEBHOOK_SECRET, "acct_a"), store);
            var service =
                    new com.sequel.demo.payments.application.services.CheckoutService(
                            payments,
                            java.net.URI.create("https://app.example.test/success"),
                            java.net.URI.create("https://app.example.test/cancel"));
            UUID newPayment = UUID.fromString("66666666-6666-6666-6666-666666666666");
            var result = service.start(tenant, newPayment);
            assertEquals("cs_created", result.sessionReference());
            assertEquals("https://checkout.example.test/new", result.redirectUrl());
            assertEquals(
                    "11111111-1111-1111-1111-111111111111:66666666-6666-6666-6666-666666666666:checkout",
                    operationKey.get());
            String parameters =
                    java.net.URLDecoder.decode(
                            received.get(), java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(parameters.contains("unit_amount]=13200"));
            assertTrue(parameters.contains("currency]=mxn"));
            assertFalse(parameters.contains("payment_method_types"));
            String payload =
                    stripePayload("checkout.session.completed", "paid", "acct_a", "evt_created")
                            .replace("cs_a", "cs_created");
            assertEquals(
                    com.sequel.payments.domain.PaymentLedger.Acceptance.APPLIED,
                    payments.webhook(payload, signature(payload)));
            try (var connection = store.connect();
                    var statement =
                            connection.prepareStatement(
                                    "SELECT intent_ref FROM payment_mapping WHERE tenant=? AND"
                                            + " payment=?")) {
                statement.setObject(1, tenant);
                statement.setObject(2, newPayment);
                try (var row = statement.executeQuery()) {
                    row.next();
                    assertEquals("pi_a", row.getString(1));
                }
            }
            assertTrue(payments.deliverOne(effect -> TestEffectReceiver.record(store, effect)));
            assertEquals(1, count("external_dedup"));
        } finally {
            server.stop(0);
        }
    }

    private static void map(
            String account, String session, String intent, UUID tenant, UUID payment) {
        store.register(
                new com.sequel.payments.domain.HostedCheckout(
                        "stripe",
                        account,
                        session,
                        intent,
                        "https://checkout.example.test/session"),
                tenant,
                payment);
    }

    private static final PostgreSQLContainer<?> DB =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16-alpine"));
    private static PostgresPaymentStore store;
    private final UUID tenant = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private final UUID payment = UUID.fromString("22222222-2222-2222-2222-222222222222");

    @BeforeAll
    static void start() throws Exception {
        DB.start();
        store = PaymentTestDatabase.store(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        store.initializeSchema();
        try (var c = store.connect();
                var s = c.createStatement()) {
            s.execute(
                    "CREATE TABLE external_receipt (effect_key TEXT NOT NULL); CREATE TABLE"
                            + " external_dedup (effect_key TEXT PRIMARY KEY)");
        }
        try (var c = store.connect();
                var s = c.createStatement();
                var r = s.executeQuery("select version()")) {
            r.next();
            System.out.println("Evaluation database: " + r.getString(1));
        }
    }

    @AfterAll
    static void stop() {
        DB.stop();
    }

    @BeforeEach
    void reset() throws Exception {
        try (var c = store.connect();
                var s = c.createStatement()) {
            s.execute(
                    "TRUNCATE"
                        + " pending_effect,processed_event,payment_mapping,external_receipt,external_dedup");
        }
        map("acct_a", "cs_a", "pi_a", tenant, payment);
    }

    private long count(String table) throws Exception {
        try (var c = store.connect();
                var s = c.createStatement();
                var r = s.executeQuery("SELECT count(*) FROM " + table)) {
            r.next();
            return r.getLong(1);
        }
    }

    private String state() throws Exception {
        try (var c = store.connect();
                var s =
                        c.prepareStatement(
                                "SELECT state FROM payment_mapping WHERE tenant=? AND payment=?")) {
            s.setObject(1, tenant);
            s.setObject(2, payment);
            try (var r = s.executeQuery()) {
                r.next();
                return r.getString(1);
            }
        }
    }

    @Test
    void successPersistsEventStateAndPendingEffectTogether() throws Exception {
        assertEquals(
                PostgresPaymentStore.Acceptance.APPLIED,
                store.accept(
                        new ProviderPaymentEvent(
                                "stripe",
                                "acct_a",
                                "evt_1",
                                "cs_a",
                                ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                                ProviderPaymentEvent.Outcome.SUCCEEDED,
                                null)));
        assertEquals("SUCCEEDED", state());
        assertEquals(1, count("processed_event"));
        assertEquals(1, count("pending_effect"));
    }

    private ProviderPaymentEvent event(
            String id,
            String reference,
            ProviderPaymentEvent.ReferenceKind kind,
            ProviderPaymentEvent.Outcome outcome) {
        return new ProviderPaymentEvent("stripe", "acct_a", id, reference, kind, outcome, null);
    }

    @Test
    void eightConcurrentDeliveriesCreateOneEventAndOneEffect() throws Exception {
        var barrier = new CyclicBarrier(8);
        try (var workers = Executors.newFixedThreadPool(8)) {
            var futures =
                    new ArrayList<java.util.concurrent.Future<PostgresPaymentStore.Acceptance>>();
            for (int i = 0; i < 8; i++) {
                futures.add(
                        workers.submit(
                                () -> {
                                    barrier.await(10, TimeUnit.SECONDS);
                                    return store.accept(
                                            event(
                                                    "evt_same",
                                                    "cs_a",
                                                    ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                                                    ProviderPaymentEvent.Outcome.SUCCEEDED));
                                }));
            }
            int applied = 0, duplicates = 0;
            for (var future : futures) {
                var result = future.get(15, TimeUnit.SECONDS);
                if (result == PostgresPaymentStore.Acceptance.APPLIED) applied++;
                if (result == PostgresPaymentStore.Acceptance.DUPLICATE) duplicates++;
            }
            assertEquals(1, applied);
            assertEquals(7, duplicates);
        }
        assertEquals(1, count("processed_event"));
        assertEquals(1, count("pending_effect"));
        assertEquals("SUCCEEDED", state());
    }

    @Test
    void checkoutAndPaymentIntentEventsCorrelateToOneOperation() throws Exception {
        store.accept(
                event(
                        "evt_checkout",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED));
        store.accept(
                event(
                        "evt_payment",
                        "pi_a",
                        ProviderPaymentEvent.ReferenceKind.PAYMENT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED));
        assertEquals(2, count("processed_event"));
        assertEquals(1, count("pending_effect"));
    }

    @Test
    void delayedPaymentWaitsForSuccessAndLaterFailureDoesNotUndoSuccess() throws Exception {
        store.accept(
                event(
                        "evt_unpaid",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.UNPAID));
        assertEquals("PENDING", state());
        assertEquals(0, count("pending_effect"));
        store.accept(
                event(
                        "evt_paid",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED));
        store.accept(
                event(
                        "evt_stale_failure",
                        "pi_a",
                        ProviderPaymentEvent.ReferenceKind.PAYMENT,
                        ProviderPaymentEvent.Outcome.FAILED));
        assertEquals("SUCCEEDED", state());
        assertEquals(1, count("pending_effect"));
    }

    @Test
    void failedDeliveryRemainsPendingAndCanBeRetriedByNewStoreInstance() throws Exception {
        store.accept(
                event(
                        "evt_1",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED));
        var attempts = new AtomicInteger();
        assertThrows(
                IllegalStateException.class,
                () ->
                        store.deliverOne(
                                effect -> {
                                    attempts.incrementAndGet();
                                    throw new IllegalStateException("synthetic remote outage");
                                }));
        assertEquals(1, count("pending_effect"));
        var restarted =
                PaymentTestDatabase.store(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        assertTrue(
                restarted.deliverOne(
                        effect -> {
                            assertEquals(
                                    "11111111-1111-1111-1111-111111111111:22222222-2222-2222-2222-222222222222:fulfill",
                                    effect.key());
                            attempts.incrementAndGet();
                        }));
        assertEquals(2, attempts.get());
        assertFalse(restarted.deliverOne(effect -> fail("Already acknowledged")));
    }

    private void crashWorker(String mode, int expectedExit) throws Exception {
        Path output = Files.createTempFile("sequel-payment-crash-", ".log");
        String executable = java.io.File.separatorChar == '\\' ? "java.exe" : "java";
        String classpath =
                Path.of(
                                PaymentCrashProbe.class
                                        .getProtectionDomain()
                                        .getCodeSource()
                                        .getLocation()
                                        .toURI())
                        + java.io.File.pathSeparator
                        + Path.of(
                                Class.forName("org.postgresql.Driver")
                                        .getProtectionDomain()
                                        .getCodeSource()
                                        .getLocation()
                                        .toURI());
        var builder =
                new ProcessBuilder(
                        Path.of(System.getProperty("java.home"), "bin", executable).toString(),
                        "-cp",
                        classpath
                                + java.io.File.pathSeparator
                                + Path.of(
                                        PostgresPaymentStore.class
                                                .getProtectionDomain()
                                                .getCodeSource()
                                                .getLocation()
                                                .toURI()),
                        PaymentCrashProbe.class.getName(),
                        mode);
        builder.environment().put("EVALUATION_DB_URL", DB.getJdbcUrl());
        builder.environment().put("EVALUATION_DB_USER", DB.getUsername());
        builder.environment().put("EVALUATION_DB_PASSWORD", DB.getPassword());
        var worker = builder.redirectErrorStream(true).redirectOutput(output.toFile()).start();
        try {
            assertTrue(worker.waitFor(20, TimeUnit.SECONDS), "Child did not exit in time");
            assertEquals(expectedExit, worker.exitValue(), Files.readString(output));
        } finally {
            if (worker.isAlive()) worker.destroyForcibly().waitFor(5, TimeUnit.SECONDS);
            Files.deleteIfExists(output);
        }
    }

    @Test
    void abruptJvmExitBeforeCommitRollsBackAllThreeWritesAndAllowsReplay() throws Exception {
        crashWorker("before-commit", 31);
        assertEquals("PENDING", state());
        assertEquals(0, count("processed_event"));
        assertEquals(0, count("pending_effect"));
        var restarted =
                PaymentTestDatabase.store(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        assertEquals(
                PostgresPaymentStore.Acceptance.APPLIED,
                restarted.accept(
                        event(
                                "evt_restart",
                                "cs_a",
                                ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                                ProviderPaymentEvent.Outcome.SUCCEEDED)));
        assertEquals("SUCCEEDED", state());
        assertEquals(1, count("pending_effect"));
    }

    @Test
    void abruptJvmExitAfterCommitLeavesEffectAvailableToAnotherProcess() throws Exception {
        crashWorker("after-commit", 32);
        assertEquals("SUCCEEDED", state());
        assertEquals(1, count("processed_event"));
        assertEquals(1, count("pending_effect"));
        var restarted =
                PaymentTestDatabase.store(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        assertTrue(restarted.deliverOne(effect -> TestEffectReceiver.record(restarted, effect)));
        assertEquals(1, count("external_receipt"));
        assertFalse(restarted.deliverOne(effect -> fail("Should already be delivered")));
    }

    @Test
    void crashAfterExternalSuccessBeforeAcknowledgmentReplaysWithSameKey() throws Exception {
        store.accept(
                event(
                        "evt_1",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED));
        crashWorker("after-effect", 33);
        assertEquals(1, count("external_receipt"));
        assertEquals(1, count("external_dedup"));
        var restarted =
                PaymentTestDatabase.store(DB.getJdbcUrl(), DB.getUsername(), DB.getPassword());
        assertTrue(restarted.deliverOne(effect -> TestEffectReceiver.record(restarted, effect)));
        assertEquals(2, count("external_receipt"), "An unprotected external effect executes twice");
        assertEquals(
                1, count("external_dedup"), "An idempotent receiver applies one effective change");
        try (var c = store.connect();
                var s = c.createStatement();
                var r = s.executeQuery("SELECT count(DISTINCT effect_key) FROM external_receipt")) {
            r.next();
            assertEquals(1, r.getInt(1));
        }
    }

    @Test
    void concurrentDeliveryWorkersDoNotExecuteSamePendingEffectWhileLocked() throws Exception {
        store.accept(
                event(
                        "evt_1",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED));
        var entered = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var calls = new AtomicInteger();
        try (var workers = Executors.newFixedThreadPool(2)) {
            var first =
                    workers.submit(
                            () ->
                                    store.deliverOne(
                                            effect -> {
                                                calls.incrementAndGet();
                                                entered.countDown();
                                                assertTrue(release.await(10, TimeUnit.SECONDS));
                                            }));
            try {
                assertTrue(entered.await(10, TimeUnit.SECONDS));
                var second =
                        workers.submit(() -> store.deliverOne(effect -> calls.incrementAndGet()));
                assertFalse(second.get(5, TimeUnit.SECONDS));
            } finally {
                release.countDown();
            }
            assertTrue(first.get(10, TimeUnit.SECONDS));
        }
        assertEquals(1, calls.get());
    }

    @Test
    void providerAccountScopesIdenticalReferencesAndEventIdsWithoutCrossingTenants()
            throws Exception {
        UUID tenantB = UUID.fromString("33333333-3333-3333-3333-333333333333");
        UUID paymentB = UUID.fromString("44444444-4444-4444-4444-444444444444");
        map("acct_b", "cs_a", "pi_a", tenantB, paymentB);
        store.accept(
                new ProviderPaymentEvent(
                        "stripe",
                        "acct_b",
                        "evt_same",
                        "cs_a",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED,
                        null));
        assertEquals("PENDING", state(), "Account B must not modify tenant A's payment");
        try (var c = store.connect();
                var s =
                        c.prepareStatement(
                                "SELECT state FROM payment_mapping WHERE tenant=? AND payment=?")) {
            s.setObject(1, tenantB);
            s.setObject(2, paymentB);
            try (var r = s.executeQuery()) {
                r.next();
                assertEquals("SUCCEEDED", r.getString(1));
            }
        }
        assertEquals(
                PostgresPaymentStore.Acceptance.APPLIED,
                store.accept(
                        event(
                                "evt_same",
                                "cs_a",
                                ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                                ProviderPaymentEvent.Outcome.SUCCEEDED)));
        assertEquals(2, count("processed_event"));
        assertEquals(2, count("pending_effect"));
    }

    @Test
    void unresolvedReferenceIsNotAcknowledgedAsProcessedAndCanReplayAfterMapping()
            throws Exception {
        var event =
                event(
                        "evt_early",
                        "cs_missing",
                        ProviderPaymentEvent.ReferenceKind.CHECKOUT,
                        ProviderPaymentEvent.Outcome.SUCCEEDED);
        assertEquals(PostgresPaymentStore.Acceptance.UNRESOLVED, store.accept(event));
        assertEquals(0, count("processed_event"));
        assertEquals(0, count("pending_effect"));
        map(
                "acct_a",
                "cs_missing",
                "pi_missing",
                tenant,
                UUID.fromString("55555555-5555-5555-5555-555555555555"));
        assertEquals(PostgresPaymentStore.Acceptance.APPLIED, store.accept(event));
        assertEquals(1, count("processed_event"));
        assertEquals(1, count("pending_effect"));
        assertEquals("PENDING", state(), "Unrelated payment stays unchanged");
    }

    @Test
    void signedCheckoutWithoutPaymentStatusIsRejectedBeforePersistence() throws Exception {
        var stripe =
                new StripeCheckoutGateway(
                        new com.stripe.StripeClient("sk_test_synthetic"), WEBHOOK_SECRET, "acct_a");
        String payload =
                stripePayload("checkout.session.completed", "paid", "acct_a", "evt_malformed")
                        .replace("\"payment_status\":\"paid\",", "");
        assertThrows(
                IllegalArgumentException.class,
                () -> store.accept(stripe.verify(payload, signature(payload))));
        assertEquals("PENDING", state());
        assertEquals(0, count("processed_event"));
    }

    private static final String WEBHOOK_SECRET = "whsec_synthetic_demo_evaluation";

    private String stripePayload(
            String type, String paymentStatus, String account, String eventId) {
        return "{\"id\":\""
                + eventId
                + "\",\"object\":\"event\",\"api_version\":\""
                + Stripe.API_VERSION
                + "\",\"account\":\""
                + account
                + "\",\"type\":\""
                + type
                + "\",\"data\":{\"object\":{\"id\":\"cs_a\",\"object\":\"checkout.session\","
                + "\"mode\":\"payment\",\"payment_status\":\""
                + paymentStatus
                + "\",\"payment_intent\":\"pi_a\"}}}";
    }

    private String signature(String payload) throws Exception {
        long timestamp = Instant.now().getEpochSecond();
        var mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(WEBHOOK_SECRET.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return "t="
                + timestamp
                + ",v1="
                + HexFormat.of()
                        .formatHex(
                                mac.doFinal(
                                        (timestamp + "." + payload)
                                                .getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void signedStripeCheckoutSuccessReachesNeutralStoreAndDurableConsumerEffect() throws Exception {
        var stripe =
                new StripeCheckoutGateway(
                        new com.stripe.StripeClient("sk_test_synthetic"), WEBHOOK_SECRET, "acct_a");
        String payload = stripePayload("checkout.session.completed", "paid", "acct_a", "evt_paid");
        ProviderPaymentEvent event = stripe.verify(payload, signature(payload));
        assertEquals("stripe", event.provider());
        assertEquals(ProviderPaymentEvent.ReferenceKind.CHECKOUT, event.kind());
        assertEquals(ProviderPaymentEvent.Outcome.SUCCEEDED, event.outcome());
        assertEquals(PostgresPaymentStore.Acceptance.APPLIED, store.accept(event));
        assertEquals("SUCCEEDED", state());
        assertTrue(store.deliverOne(effect -> TestEffectReceiver.record(store, effect)));
        assertEquals(1, count("external_dedup"));
    }

    @Test
    void tamperedStripePayloadCannotChangePersistentState() throws Exception {
        var stripe =
                new StripeCheckoutGateway(
                        new com.stripe.StripeClient("sk_test_synthetic"), WEBHOOK_SECRET, "acct_a");
        String payload =
                stripePayload("checkout.session.completed", "unpaid", "acct_a", "evt_unpaid");
        String originalSignature = signature(payload);
        assertThrows(
                com.sequel.payments.domain.PaymentException.class,
                () ->
                        store.accept(
                                stripe.verify(
                                        payload.replace("unpaid", "paid"), originalSignature)));
        assertEquals("PENDING", state());
        assertEquals(0, count("processed_event"));
        assertEquals(0, count("pending_effect"));
    }

    @Test
    void verifiedEventFromUnexpectedAccountCannotUseAnotherTenantsMapping() throws Exception {
        var stripe =
                new StripeCheckoutGateway(
                        new com.stripe.StripeClient("sk_test_synthetic"), WEBHOOK_SECRET, "acct_a");
        String payload = stripePayload("checkout.session.completed", "paid", "acct_b", "evt_other");
        assertThrows(
                IllegalArgumentException.class,
                () -> store.accept(stripe.verify(payload, signature(payload))));
        assertEquals("PENDING", state());
        assertEquals(0, count("processed_event"));
    }

    @Test
    void signedDelayedCheckoutDoesNotFulfillUntilAsyncPaymentSucceeds() throws Exception {
        var stripe =
                new StripeCheckoutGateway(
                        new com.stripe.StripeClient("sk_test_synthetic"), WEBHOOK_SECRET, "acct_a");
        String completed =
                stripePayload("checkout.session.completed", "unpaid", "acct_a", "evt_unpaid");
        store.accept(stripe.verify(completed, signature(completed)));
        assertEquals("PENDING", state());
        assertFalse(store.deliverOne(effect -> fail("Unpaid Checkout must not fulfill")));
        String succeeded =
                stripePayload(
                        "checkout.session.async_payment_succeeded",
                        "paid",
                        "acct_a",
                        "evt_async_success");
        store.accept(stripe.verify(succeeded, signature(succeeded)));
        assertTrue(store.deliverOne(effect -> TestEffectReceiver.record(store, effect)));
        assertEquals("SUCCEEDED", state());
        assertEquals(2, count("processed_event"));
        assertEquals(1, count("external_dedup"));
    }

    @Test
    void signedAsyncFailureRecordsFailureWithoutFulfillment() throws Exception {
        var stripe =
                new StripeCheckoutGateway(
                        new com.stripe.StripeClient("sk_test_synthetic"), WEBHOOK_SECRET, "acct_a");
        String failed =
                stripePayload(
                        "checkout.session.async_payment_failed", "unpaid", "acct_a", "evt_failed");
        store.accept(stripe.verify(failed, signature(failed)));
        assertEquals("FAILED", state());
        assertEquals(1, count("processed_event"));
        assertEquals(0, count("pending_effect"));
    }

    @Test
    void signedNoPaymentRequiredCheckoutCanFulfillAndDuplicateIsIgnored() throws Exception {
        var stripe =
                new StripeCheckoutGateway(
                        new com.stripe.StripeClient("sk_test_synthetic"), WEBHOOK_SECRET, "acct_a");
        String payload =
                stripePayload(
                        "checkout.session.completed", "no_payment_required", "acct_a", "evt_free");
        var event = stripe.verify(payload, signature(payload));
        assertEquals(PostgresPaymentStore.Acceptance.APPLIED, store.accept(event));
        assertEquals(PostgresPaymentStore.Acceptance.DUPLICATE, store.accept(event));
        assertTrue(store.deliverOne(effect -> TestEffectReceiver.record(store, effect)));
        assertEquals(1, count("external_dedup"));
    }
}
