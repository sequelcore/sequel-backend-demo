package com.sequel.demo.cash.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sequel.demo.cash.application.services.CashCollectionService;
import com.sequel.demo.cash.domain.CashAllocations;
import com.sequel.demo.cash.domain.CashCommands;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.Id;
import jakarta.persistence.LockModeType;
import jakarta.persistence.Table;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.orm.jpa.JpaTransactionManager;
import org.springframework.orm.jpa.LocalContainerEntityManagerFactoryBean;
import org.springframework.orm.jpa.SharedEntityManagerCreator;
import org.springframework.orm.jpa.vendor.HibernateJpaVendorAdapter;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.io.Serializable;
import java.util.Map;
import java.util.UUID;

/** Representative product entities, not an import or migration of private product models. */
class CashJpaCompositionIntegrationTest {
    private static final PostgreSQLContainer<?> DATABASE =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16"));
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();
    private static final UUID DEBT = UUID.randomUUID();
    private static final UUID SALE = UUID.randomUUID();
    private static final UUID COLLECTOR = UUID.randomUUID();
    private static final UUID DRAWER = UUID.randomUUID();
    private static JdbcTemplate jdbc;
    private static EntityManagerFactory factory;
    private static EntityManager entities;
    private static TransactionTemplate transactions;
    private static CashCollectionService service;

    @BeforeAll
    static void start() throws Exception {
        DATABASE.start();
        var source = new PGSimpleDataSource();
        source.setURL(DATABASE.getJdbcUrl());
        source.setUser(DATABASE.getUsername());
        source.setPassword(DATABASE.getPassword());
        jdbc = new JdbcTemplate(source);
        new PostgresCashBook(jdbc).initializeSchema();
        jdbc.execute(
                "CREATE TABLE demo_product_sale (id UUID PRIMARY KEY, tenant UUID NOT NULL, state"
                        + " TEXT NOT NULL)");
        var builder = new LocalContainerEntityManagerFactoryBean();
        builder.setDataSource(source);
        builder.setPackagesToScan(CashJpaCompositionIntegrationTest.class.getPackageName());
        builder.setJpaVendorAdapter(new HibernateJpaVendorAdapter());
        builder.setJpaPropertyMap(Map.of("hibernate.hbm2ddl.auto", "validate"));
        builder.afterPropertiesSet();
        factory = builder.getObject();
        entities = SharedEntityManagerCreator.createSharedEntityManager(factory);
        var manager = new JpaTransactionManager(factory);
        manager.setDataSource(source);
        transactions = new TransactionTemplate(manager);
        transactions.setTimeout(10);
        service =
                new CashCollectionService(
                        new PostgresCashBook(jdbc),
                        new JpaCreditAllocations(entities, jdbc),
                        transactions);
    }

    @AfterAll
    static void stop() {
        if (factory != null) {
            factory.close();
        }
        DATABASE.stop();
    }

    @BeforeEach
    void prepare() {
        jdbc.execute(
                "TRUNCATE demo_cash_debt, demo_cash_holder, demo_cash_operation, pgledger_accounts,"
                        + " demo_product_sale CASCADE");
        jdbc.update("INSERT INTO demo_cash_debt VALUES (?,?,?,30000,30000)", TENANT, DEBT, "MXN");
        jdbc.update("INSERT INTO demo_product_sale VALUES (?,?,'PENDING')", SALE, TENANT);
        account(COLLECTOR, false);
        account(DRAWER, false);
        account(UUID.randomUUID(), true);
    }

    @Test
    void cashSaleAndJpaCompletionCommitTogetherWithoutCreditAllocation() {
        var receipt = saleReceipt(UUID.randomUUID());
        transactions.executeWithoutResult(
                status -> {
                    var sale =
                            entities.find(ProductSale.class, SALE, LockModeType.PESSIMISTIC_WRITE);
                    assertTrue(service.collectSale(receipt));
                    sale.complete(TENANT);
                    entities.flush();
                });
        assertEquals("PAID", saleState());
        assertEquals(12000L, balance(COLLECTOR));
        assertEquals(30000L, debt());
        assertEquals(0, count("demo_cash_allocation"));
        assertFalse(service.collectSale(receipt));
        assertEquals(1, count("pgledger_transfers"));
    }

    @Test
    void productFailureAfterJpaFlushRollsBackCashAndSale() {
        var receipt = saleReceipt(UUID.randomUUID());
        assertThrows(
                IllegalStateException.class,
                () ->
                        transactions.executeWithoutResult(
                                status -> {
                                    service.collectSale(receipt);
                                    entities.find(ProductSale.class, SALE).complete(TENANT);
                                    entities.flush();
                                    throw new IllegalStateException(
                                            "Product finalization failed after both writes");
                                }));
        assertEquals("PENDING", saleState());
        assertEquals(0L, balance(COLLECTOR));
        assertEquals(0, count("demo_cash_operation"));
        assertEquals(0, count("pgledger_transfers"));
        assertTrue(service.collectSale(receipt));
    }

    @Test
    void creditPaymentCommitsJpaBalanceAndJdbcReceiptInOneTransaction() {
        var payment = creditPayment(UUID.randomUUID(), 10000);
        assertTrue(service.payCredit(payment));
        assertFalse(service.payCredit(payment));
        assertEquals(20000L, debt());
        assertEquals(10000L, balance(COLLECTOR));
        assertEquals(1, count("demo_cash_allocation"));
        assertEquals(1, count("pgledger_transfers"));
        transactions.executeWithoutResult(
                status -> {
                    var jpaTransaction =
                            ((Number)
                                            entities.createNativeQuery("SELECT txid_current()")
                                                    .getSingleResult())
                                    .longValue();
                    var jdbcTransaction = jdbc.queryForObject("SELECT txid_current()", Long.class);
                    assertEquals(
                            jpaTransaction,
                            jdbcTransaction,
                            "Both adapters must use the same PostgreSQL transaction");
                });
    }

    @Test
    void failedProductAllocationRollsBackAnAlreadyRecordedReceipt() {
        assertThrows(
                IllegalArgumentException.class,
                () -> service.payCredit(creditPayment(UUID.randomUUID(), 40000)));
        assertEquals(30000L, debt());
        assertEquals(0L, balance(COLLECTOR));
        assertEquals(0, count("demo_cash_operation"));
        assertEquals(0, count("demo_cash_receipt"));
        assertEquals(0, count("pgledger_transfers"));
    }

    @Test
    void rollbackAfterJpaCreditFlushRemovesAllocationAndMonetaryFacts() {
        var payment = creditPayment(UUID.randomUUID(), 10000);
        assertThrows(
                IllegalStateException.class,
                () ->
                        transactions.executeWithoutResult(
                                status -> {
                                    service.payCredit(payment);
                                    entities.flush();
                                    throw new IllegalStateException(
                                            "Product rejected credit payment after flush");
                                }));
        assertEquals(30000L, debt());
        assertEquals(0L, balance(COLLECTOR));
        assertEquals(0, count("demo_cash_allocation"));
        assertEquals(0, count("pgledger_transfers"));
        assertTrue(service.payCredit(payment));
    }

    @Test
    void saleRefundFromCurrentDrawerReversesSaleWithoutTouchingCredit() {
        var receipt = saleReceipt(UUID.randomUUID());
        transactions.executeWithoutResult(
                status -> {
                    service.collectSale(receipt);
                    entities.find(ProductSale.class, SALE).complete(TENANT);
                    entities.flush();
                });
        service.handoff(
                new CashCommands.Handoff(
                        TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 12000, 12000));
        var refund =
                new CashCommands.Refund(
                        TENANT,
                        UUID.randomUUID(),
                        ACTOR,
                        receipt.operation(),
                        DRAWER,
                        "MXN",
                        12000);
        transactions.executeWithoutResult(
                status -> {
                    if (service.refundSale(refund)) {
                        entities.find(ProductSale.class, SALE, LockModeType.PESSIMISTIC_WRITE)
                                .refund(TENANT);
                    }
                    entities.flush();
                });
        assertEquals("REFUNDED", saleState());
        assertEquals(30000L, debt());
        assertEquals(0L, balance(COLLECTOR));
        assertEquals(0L, balance(DRAWER));
        assertEquals(0, count("demo_cash_allocation"));
        assertFalse(service.refundSale(refund));
        assertEquals(3, count("pgledger_transfers"));
    }

    @Test
    void failedSaleReversalRollsBackTheCurrentDrawerDisbursement() {
        var receipt = saleReceipt(UUID.randomUUID());
        service.collectSale(receipt);
        service.handoff(
                new CashCommands.Handoff(
                        TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 12000, 12000));
        var refund =
                new CashCommands.Refund(
                        TENANT,
                        UUID.randomUUID(),
                        ACTOR,
                        receipt.operation(),
                        DRAWER,
                        "MXN",
                        12000);
        // Sale is deliberately still PENDING: the product must reject this reversal.
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        transactions.executeWithoutResult(
                                status -> {
                                    service.refundSale(refund);
                                    entities.find(ProductSale.class, SALE).refund(TENANT);
                                }));
        assertEquals("PENDING", saleState());
        assertEquals(12000L, balance(DRAWER));
        assertEquals(0L, jdbc.queryForObject("SELECT refunded FROM demo_cash_receipt", Long.class));
        assertEquals(2, count("pgledger_transfers"));
        transactions.executeWithoutResult(
                status -> entities.find(ProductSale.class, SALE).complete(TENANT));
        assertTrue(
                service.refundSale(refund),
                "Rolled-back disbursement identity must remain retryable");
    }

    @Test
    void creditRefundUsesJpaReversalOnlyWhenProductChoosesThatPolicy() {
        var payment = creditPayment(UUID.randomUUID(), 10000);
        service.payCredit(payment);
        var refund =
                new CashCommands.Refund(
                        TENANT,
                        UUID.randomUUID(),
                        ACTOR,
                        payment.operation(),
                        COLLECTOR,
                        "MXN",
                        3000);
        assertTrue(service.refundCreditPayment(refund));
        assertFalse(service.refundCreditPayment(refund));
        assertEquals(23000L, debt());
        assertEquals(7000L, balance(COLLECTOR));
        assertEquals(
                3000L,
                jdbc.queryForObject("SELECT reversed FROM demo_cash_allocation", Long.class));
    }

    @Test
    void mismatchedJpaDataSourceFailsBeforeCashCanCommit() {
        var otherSource = new PGSimpleDataSource();
        otherSource.setURL(DATABASE.getJdbcUrl());
        otherSource.setUser(DATABASE.getUsername());
        otherSource.setPassword(DATABASE.getPassword());
        var wrongManager = new JpaTransactionManager(factory);
        wrongManager.setDataSource(otherSource);
        var wrongTransactions = new TransactionTemplate(wrongManager);
        var mismatched =
                new CashCollectionService(
                        new PostgresCashBook(jdbc),
                        new JpaCreditAllocations(entities, jdbc),
                        wrongTransactions);
        assertThrows(
                IllegalStateException.class,
                () ->
                        wrongTransactions.executeWithoutResult(
                                status -> {
                                    entities.find(ProductSale.class, SALE).complete(TENANT);
                                    entities.flush();
                                    mismatched.collectSale(saleReceipt(UUID.randomUUID()));
                                }));
        assertEquals("PENDING", saleState());
        assertEquals(0, count("demo_cash_operation"));
        assertEquals(0L, balance(COLLECTOR));
    }

    private static CashCommands.CreditPayment creditPayment(UUID operation, long amount) {
        return new CashCommands.CreditPayment(
                TENANT, operation, ACTOR, DEBT, COLLECTOR, "MXN", amount);
    }

    private static CashCommands.CashReceipt saleReceipt(UUID operation) {
        return new CashCommands.CashReceipt(
                TENANT, operation, ACTOR, "sale:" + SALE, COLLECTOR, "MXN", 12000);
    }

    private static void account(UUID holder, boolean external) {
        var id =
                jdbc.queryForObject(
                        "SELECT id FROM pgledger_create_account(?,?,?)",
                        String.class,
                        holder.toString(),
                        "MXN",
                        external);
        jdbc.update(
                "INSERT INTO demo_cash_holder VALUES (?,?,?,?,?)",
                TENANT,
                holder,
                "MXN",
                external ? "EXTERNAL" : "HOLDER",
                id);
    }

    private static String saleState() {
        return jdbc.queryForObject(
                "SELECT state FROM demo_product_sale WHERE id=?", String.class, SALE);
    }

    private static long debt() {
        return jdbc.queryForObject(
                "SELECT remaining FROM demo_cash_debt WHERE tenant=? AND id=?",
                Long.class,
                TENANT,
                DEBT);
    }

    private static long balance(UUID holder) {
        return jdbc.queryForObject(
                "SELECT a.balance FROM pgledger_accounts a JOIN demo_cash_holder h ON"
                        + " h.account=a.id WHERE h.tenant=? AND h.id=?",
                Long.class,
                TENANT,
                holder);
    }

    private static int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    @Embeddable
    public record DebtId(UUID tenant, UUID id) implements Serializable {}

    @Entity(name = "CashEvaluationDebt")
    @Table(name = "demo_cash_debt")
    public static class ProductDebt {
        @EmbeddedId private DebtId key;

        @Column(nullable = false)
        private String currency;

        @Column(nullable = false)
        private long original;

        @Column(nullable = false)
        private long remaining;

        protected ProductDebt() {}

        void allocate(long amount, String unit) {
            if (!currency.equals(unit) || amount > remaining) {
                throw new IllegalArgumentException("Invalid credit allocation");
            }
            remaining -= amount;
        }

        void reverse(long amount) {
            if (amount > original - remaining) {
                throw new IllegalArgumentException("Invalid credit reversal");
            }
            remaining += amount;
        }
    }

    @Entity(name = "CashEvaluationSale")
    @Table(name = "demo_product_sale")
    public static class ProductSale {
        @Id private UUID id;

        @Column(nullable = false)
        private UUID tenant;

        @Column(nullable = false)
        private String state;

        protected ProductSale() {}

        void complete(UUID scope) {
            if (!tenant.equals(scope) || !state.equals("PENDING")) {
                throw new IllegalArgumentException("Sale cannot be completed");
            }
            state = "PAID";
        }

        void refund(UUID scope) {
            if (!tenant.equals(scope) || !state.equals("PAID")) {
                throw new IllegalArgumentException("Sale cannot be refunded");
            }
            state = "REFUNDED";
        }
    }

    private record JpaCreditAllocations(EntityManager entities, JdbcTemplate jdbc)
            implements CashAllocations {
        @Override
        public void allocate(CashCommands.CreditPayment payment) {
            var debt =
                    entities.find(
                            ProductDebt.class,
                            new DebtId(payment.tenant(), payment.obligation()),
                            LockModeType.PESSIMISTIC_WRITE);
            if (debt == null) {
                throw new IllegalArgumentException("Missing credit");
            }
            debt.allocate(payment.amount(), payment.currency());
            entities.flush();
            jdbc.update(
                    "INSERT INTO demo_cash_allocation(tenant,receipt,obligation,amount) VALUES"
                            + " (?,?,?,?)",
                    payment.tenant(),
                    payment.operation(),
                    payment.obligation(),
                    payment.amount());
        }

        @Override
        public void reverse(CashCommands.Refund refund) {
            var obligations =
                    jdbc.query(
                            "UPDATE demo_cash_allocation SET reversed=reversed+? WHERE tenant=? AND"
                                    + " receipt=? AND amount-reversed>=? RETURNING obligation",
                            (row, index) -> row.getObject(1, UUID.class),
                            refund.amount(),
                            refund.tenant(),
                            refund.receipt(),
                            refund.amount());
            if (obligations.size() != 1) {
                throw new IllegalArgumentException("Missing allocation");
            }
            var debt =
                    entities.find(
                            ProductDebt.class,
                            new DebtId(refund.tenant(), obligations.getFirst()),
                            LockModeType.PESSIMISTIC_WRITE);
            debt.reverse(refund.amount());
            entities.flush();
        }
    }
}
