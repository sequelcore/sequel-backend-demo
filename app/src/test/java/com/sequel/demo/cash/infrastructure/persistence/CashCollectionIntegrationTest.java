package com.sequel.demo.cash.infrastructure.persistence;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.sequel.demo.cash.application.services.CashCollectionService;
import com.sequel.demo.cash.domain.CashCommands;

import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.ds.PGSimpleDataSource;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.JdbcTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import java.util.ArrayList;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

class CashCollectionIntegrationTest {
    private static final PostgreSQLContainer<?> DATABASE =
            new PostgreSQLContainer<>(DockerImageName.parse("postgres:16"));
    private static final UUID TENANT = UUID.randomUUID();
    private static final UUID ACTOR = UUID.randomUUID();
    private static final UUID DEBT = UUID.randomUUID();
    private static final UUID COLLECTOR = UUID.randomUUID();
    private static final UUID DRAWER = UUID.randomUUID();
    private static JdbcTemplate jdbc;
    private static CashCollectionService service;
    private static TransactionTemplate transactions;

    @BeforeAll
    static void start() throws Exception {
        DATABASE.start();
        var source = new PGSimpleDataSource();
        source.setURL(DATABASE.getJdbcUrl());
        source.setUser(DATABASE.getUsername());
        source.setPassword(DATABASE.getPassword());
        jdbc = new JdbcTemplate(source);
        new PostgresCashBook(jdbc).initializeSchema();
        transactions = new TransactionTemplate(new JdbcTransactionManager(source));
        transactions.setTimeout(10);
        service =
                new CashCollectionService(
                        new PostgresCashBook(jdbc),
                        new PostgresCashAllocations(jdbc),
                        transactions);
    }

    @AfterAll
    static void stop() {
        DATABASE.stop();
    }

    @BeforeEach
    void prepare() {
        jdbc.execute(
                "TRUNCATE demo_cash_debt, demo_cash_holder, demo_cash_operation, pgledger_accounts"
                        + " CASCADE");
        jdbc.update("INSERT INTO demo_cash_debt VALUES (?,?,?,30000,30000)", TENANT, DEBT, "MXN");
        account(TENANT, COLLECTOR, "MXN", false);
        account(TENANT, DRAWER, "MXN", false);
        account(TENANT, UUID.randomUUID(), "MXN", true);
    }

    private static void account(UUID tenant, UUID holder, String currency, boolean external) {
        var id =
                jdbc.queryForObject(
                        "SELECT id FROM pgledger_create_account(?,?,?)",
                        String.class,
                        holder.toString(),
                        currency,
                        external);
        jdbc.update(
                "INSERT INTO demo_cash_holder VALUES (?,?,?,?,?)",
                tenant,
                holder,
                currency,
                external ? "EXTERNAL" : "HOLDER",
                id);
    }

    @Test
    void immediateSaleRecordsCashWithoutCreatingOrChangingDebt() {
        jdbc.update("DELETE FROM demo_cash_debt");
        var receipt =
                new CashCommands.CashReceipt(
                        TENANT, UUID.randomUUID(), ACTOR, "sale:42", COLLECTOR, "MXN", 25000);
        assertTrue(service.collectSale(receipt));
        assertFalse(service.collectSale(receipt));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.collectSale(
                                new CashCommands.CashReceipt(
                                        TENANT,
                                        receipt.operation(),
                                        ACTOR,
                                        "sale:43",
                                        COLLECTOR,
                                        "MXN",
                                        25000)));
        assertEquals(0, count("demo_cash_debt"));
        assertEquals(25000L, balance(COLLECTOR));
        assertEquals(1, count("demo_cash_receipt"));
        assertEquals(1, count("pgledger_transfers"));
    }

    @Test
    void monetaryAdapterWorksWithoutProductCreditTablesOrAllocationCollaborator() {
        jdbc.execute("ALTER TABLE demo_cash_allocation RENAME TO unrelated_allocation");
        jdbc.execute("ALTER TABLE demo_cash_debt RENAME TO unrelated_debt");
        try {
            var book = new PostgresCashBook(jdbc);
            var receipt =
                    new CashCommands.CashReceipt(
                            TENANT, UUID.randomUUID(), ACTOR, "sale:101", COLLECTOR, "MXN", 12000);
            var refund =
                    new CashCommands.Refund(
                            TENANT,
                            UUID.randomUUID(),
                            ACTOR,
                            receipt.operation(),
                            COLLECTOR,
                            "MXN",
                            12000);
            transactions.executeWithoutResult(
                    status -> {
                        assertTrue(book.recordReceipt(receipt));
                        assertTrue(book.refund(refund));
                        assertFalse(book.refund(refund));
                    });
            assertEquals(0L, balance(COLLECTOR));
            assertEquals(1, count("demo_cash_receipt"));
            assertEquals(2, count("pgledger_transfers"));
        } finally {
            jdbc.execute("ALTER TABLE unrelated_debt RENAME TO demo_cash_debt");
            jdbc.execute("ALTER TABLE unrelated_allocation RENAME TO demo_cash_allocation");
        }
    }

    @Test
    void saleRefundDisbursesFromCurrentDrawerWithoutAnyCreditAllocation() {
        jdbc.update("DELETE FROM demo_cash_debt");
        var receipt =
                new CashCommands.CashReceipt(
                        TENANT, UUID.randomUUID(), ACTOR, "sale:42", COLLECTOR, "MXN", 12000);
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
        assertTrue(service.refundSale(refund));
        assertFalse(service.refundSale(refund));
        assertEquals(0, count("demo_cash_debt"));
        assertEquals(0, count("demo_cash_allocation"));
        assertEquals(0L, balance(COLLECTOR));
        assertEquals(0L, balance(DRAWER));
        assertEquals(3, count("pgledger_transfers"));
        assertEquals(
                0L, jdbc.queryForObject("SELECT sum(balance) FROM pgledger_accounts", Long.class));
    }

    @Test
    void cashReceiptReducesDebtAndRecordsCollectorCustody() {
        assertTrue(
                service.payCredit(
                        new CashCommands.CreditPayment(
                                TENANT, UUID.randomUUID(), ACTOR, DEBT, COLLECTOR, "MXN", 10000)));
        assertEquals(
                20000L,
                jdbc.queryForObject(
                        "SELECT remaining FROM demo_cash_debt WHERE tenant=? AND id=?",
                        Long.class,
                        TENANT,
                        DEBT));
        assertEquals(
                10000L,
                jdbc.queryForObject(
                        "SELECT a.balance FROM pgledger_accounts a JOIN demo_cash_holder h ON"
                                + " h.account=a.id WHERE h.tenant=? AND h.id=?",
                        Long.class,
                        TENANT,
                        COLLECTOR));
    }

    @Test
    void partialHandoffMovesCustodyWithoutSettlingCustomerTwice() {
        service.payCredit(
                new CashCommands.CreditPayment(
                        TENANT, UUID.randomUUID(), ACTOR, DEBT, COLLECTOR, "MXN", 10000));
        var handoff =
                new CashCommands.Handoff(
                        TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 10000, 9000);
        assertTrue(service.handoff(handoff));
        assertEquals(1000L, handoff.unresolved());
        assertEquals(20000L, debt());
        assertEquals(1000L, balance(COLLECTOR));
        assertEquals(9000L, balance(DRAWER));
        assertEquals(
                1000L,
                jdbc.queryForObject(
                        "SELECT claimed-amount FROM demo_cash_operation WHERE tenant=? AND id=?",
                        Long.class,
                        TENANT,
                        handoff.operation()));
    }

    private static long debt() {
        return jdbc.queryForObject(
                "SELECT remaining FROM demo_cash_debt WHERE tenant=? AND id=?",
                Long.class,
                TENANT,
                DEBT);
    }

    @Test
    void refundAfterHandoffUsesCurrentDrawerAndReopensOnlyRefundedDebt() {
        var receipt =
                new CashCommands.CreditPayment(
                        TENANT, UUID.randomUUID(), ACTOR, DEBT, COLLECTOR, "MXN", 10000);
        service.payCredit(receipt);
        service.handoff(
                new CashCommands.Handoff(
                        TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 10000, 9000));
        assertTrue(
                service.refundCreditPayment(
                        new CashCommands.Refund(
                                TENANT,
                                UUID.randomUUID(),
                                ACTOR,
                                receipt.operation(),
                                DRAWER,
                                "MXN",
                                3000)));
        assertEquals(23000L, debt());
        assertEquals(1000L, balance(COLLECTOR));
        assertEquals(6000L, balance(DRAWER));
        assertEquals(
                3000L,
                jdbc.queryForObject(
                        "SELECT refunded FROM demo_cash_receipt WHERE tenant=? AND id=?",
                        Long.class,
                        TENANT,
                        receipt.operation()));
        assertEquals(
                0L, jdbc.queryForObject("SELECT sum(balance) FROM pgledger_accounts", Long.class));
        assertEquals(
                3, jdbc.queryForObject("SELECT count(*) FROM pgledger_transfers", Integer.class));
        assertEquals(
                6, jdbc.queryForObject("SELECT count(*) FROM pgledger_entries", Integer.class));
    }

    private static long balance(UUID holder) {
        return jdbc.queryForObject(
                "SELECT a.balance FROM pgledger_accounts a JOIN demo_cash_holder h ON"
                        + " h.account=a.id WHERE h.tenant=? AND h.id=?",
                Long.class,
                TENANT,
                holder);
    }

    @Test
    void identicalRetriesDoNotRepeatReceiptHandoffOrRefund() {
        var receipt = receipt(UUID.randomUUID(), 10000);
        var handoff =
                new CashCommands.Handoff(
                        TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 10000, 9000);
        var refund =
                new CashCommands.Refund(
                        TENANT, UUID.randomUUID(), ACTOR, receipt.operation(), DRAWER, "MXN", 3000);
        assertTrue(service.payCredit(receipt));
        assertTrue(service.handoff(handoff));
        assertTrue(service.refundCreditPayment(refund));
        assertFalse(service.payCredit(receipt));
        assertFalse(service.handoff(handoff));
        assertFalse(service.refundCreditPayment(refund));
        assertEquals(23000L, debt());
        assertEquals(1000L, balance(COLLECTOR));
        assertEquals(6000L, balance(DRAWER));
        assertEquals(3, count("demo_cash_operation"));
        assertEquals(3, count("pgledger_transfers"));
    }

    @Test
    void sameIdentityWithChangedContentOrKindConflictsWithoutMutation() {
        var original = receipt(UUID.randomUUID(), 10000);
        service.payCredit(original);
        assertThrows(
                IllegalArgumentException.class,
                () -> service.payCredit(receipt(original.operation(), 2000)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.handoff(
                                new CashCommands.Handoff(
                                        TENANT,
                                        original.operation(),
                                        ACTOR,
                                        COLLECTOR,
                                        DRAWER,
                                        "MXN",
                                        10000,
                                        9000)));
        var handoff =
                new CashCommands.Handoff(
                        TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 10000, 9000);
        service.handoff(handoff);
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.handoff(
                                new CashCommands.Handoff(
                                        TENANT,
                                        handoff.operation(),
                                        ACTOR,
                                        COLLECTOR,
                                        DRAWER,
                                        "MXN",
                                        11000,
                                        9000)));
        var refund =
                new CashCommands.Refund(
                        TENANT,
                        UUID.randomUUID(),
                        ACTOR,
                        original.operation(),
                        DRAWER,
                        "MXN",
                        3000);
        service.refundCreditPayment(refund);
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.refundCreditPayment(
                                new CashCommands.Refund(
                                        TENANT,
                                        refund.operation(),
                                        ACTOR,
                                        original.operation(),
                                        COLLECTOR,
                                        "MXN",
                                        3000)));
        assertEquals(23000L, debt());
        assertEquals(3, count("pgledger_transfers"));
    }

    @Test
    void concurrentIdenticalRequestsCommitOnlyOneReceipt() throws Exception {
        var command = receipt(UUID.randomUUID(), 10000);
        assertEquals(1, concurrently(8, () -> service.payCredit(command)));
        assertEquals(20000L, debt());
        assertEquals(10000L, balance(COLLECTOR));
        assertEquals(1, count("demo_cash_receipt"));
        assertEquals(1, count("pgledger_transfers"));
    }

    @Test
    void concurrentPaymentsCannotBothConsumeStaleDebt() throws Exception {
        assertEquals(
                5,
                concurrently(
                        8,
                        () -> {
                            try {
                                return service.payCredit(receipt(UUID.randomUUID(), 6000));
                            } catch (IllegalArgumentException expectedRejection) {
                                return false;
                            }
                        }));
        assertEquals(0L, debt());
        assertEquals(30000L, balance(COLLECTOR));
        assertEquals(5, count("demo_cash_operation"));
        assertEquals(5, count("demo_cash_receipt"));
    }

    @Test
    void concurrentRefundsCannotExceedOriginalReceipt() throws Exception {
        var original = receipt(UUID.randomUUID(), 10000);
        service.payCredit(original);
        assertEquals(
                1,
                concurrently(
                        2,
                        () -> {
                            try {
                                return service.refundCreditPayment(
                                        new CashCommands.Refund(
                                                TENANT,
                                                UUID.randomUUID(),
                                                ACTOR,
                                                original.operation(),
                                                COLLECTOR,
                                                "MXN",
                                                6000));
                            } catch (IllegalArgumentException expectedRejection) {
                                return false;
                            }
                        }));
        assertEquals(26000L, debt());
        assertEquals(4000L, balance(COLLECTOR));
        assertEquals(2, count("demo_cash_operation"));
    }

    @Test
    void outerProductRollbackRevertsDebtReceiptIdentityAndCustody() {
        var command = receipt(UUID.randomUUID(), 10000);
        assertThrows(
                IllegalStateException.class,
                () ->
                        transactions.execute(
                                status -> {
                                    service.payCredit(command);
                                    throw new IllegalStateException(
                                            "Product rejects finalization after cash write");
                                }));
        assertEquals(30000L, debt());
        assertEquals(0L, balance(COLLECTOR));
        assertEquals(0, count("demo_cash_operation"));
        assertEquals(0, count("demo_cash_receipt"));
        assertEquals(0, count("pgledger_transfers"));
        assertTrue(service.payCredit(command), "Rolled-back identity must remain retryable");
    }

    @Test
    void adapterRejectsCallsWithoutProductTransaction() {
        assertThrows(
                IllegalStateException.class,
                () ->
                        new PostgresCashBook(jdbc)
                                .recordReceipt(
                                        new CashCommands.CashReceipt(
                                                TENANT,
                                                UUID.randomUUID(),
                                                ACTOR,
                                                "sale:42",
                                                COLLECTOR,
                                                "MXN",
                                                10000)));
        assertEquals(0, count("demo_cash_operation"));
    }

    @Test
    void transactionForAnotherDataSourceCannotAuthorizeIndependentCashCommit() {
        var otherSource = new PGSimpleDataSource();
        otherSource.setURL(DATABASE.getJdbcUrl());
        otherSource.setUser(DATABASE.getUsername());
        otherSource.setPassword(DATABASE.getPassword());
        var wrongTransactions = new TransactionTemplate(new JdbcTransactionManager(otherSource));
        var mismatchedService =
                new CashCollectionService(
                        new PostgresCashBook(jdbc),
                        new PostgresCashAllocations(jdbc),
                        wrongTransactions);
        assertThrows(
                IllegalStateException.class,
                () -> mismatchedService.payCredit(receipt(UUID.randomUUID(), 10000)));
        assertEquals(30000L, debt());
        assertEquals(0, count("demo_cash_operation"));
        assertEquals(0L, balance(COLLECTOR));
    }

    @Test
    void foreignTenantOrCurrencyHolderCannotReceiveOrMoveCash() {
        var foreign = UUID.randomUUID();
        account(UUID.randomUUID(), foreign, "MXN", false);
        var usd = UUID.randomUUID();
        account(TENANT, usd, "USD", false);
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.payCredit(
                                new CashCommands.CreditPayment(
                                        TENANT,
                                        UUID.randomUUID(),
                                        ACTOR,
                                        DEBT,
                                        foreign,
                                        "MXN",
                                        10000)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.payCredit(
                                new CashCommands.CreditPayment(
                                        TENANT,
                                        UUID.randomUUID(),
                                        ACTOR,
                                        DEBT,
                                        usd,
                                        "MXN",
                                        10000)));
        service.payCredit(receipt(UUID.randomUUID(), 10000));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.handoff(
                                new CashCommands.Handoff(
                                        TENANT,
                                        UUID.randomUUID(),
                                        ACTOR,
                                        COLLECTOR,
                                        foreign,
                                        "MXN",
                                        10000,
                                        9000)));
        assertEquals(20000L, debt());
        assertEquals(10000L, balance(COLLECTOR));
        assertEquals(1, count("demo_cash_operation"));
    }

    @Test
    void insufficientCurrentCustodyRollsBackRefundAllocationAndCanBeRetried() {
        var original = receipt(UUID.randomUUID(), 10000);
        service.payCredit(original);
        var refund =
                new CashCommands.Refund(
                        TENANT,
                        UUID.randomUUID(),
                        ACTOR,
                        original.operation(),
                        DRAWER,
                        "MXN",
                        3000);
        assertThrows(DataAccessException.class, () -> service.refundCreditPayment(refund));
        assertEquals(20000L, debt());
        assertEquals(0L, jdbc.queryForObject("SELECT refunded FROM demo_cash_receipt", Long.class));
        assertEquals(1, count("demo_cash_operation"));
        assertEquals(1, count("pgledger_transfers"));
        service.handoff(
                new CashCommands.Handoff(
                        TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 10000, 9000));
        assertTrue(service.refundCreditPayment(refund));
        assertEquals(23000L, debt());
        assertEquals(6000L, balance(DRAWER));
    }

    @Test
    void excessHandoffAndRefundDoNotCreatePartialAuditFacts() {
        var original = receipt(UUID.randomUUID(), 10000);
        service.payCredit(original);
        assertThrows(
                DataAccessException.class,
                () ->
                        service.handoff(
                                new CashCommands.Handoff(
                                        TENANT,
                                        UUID.randomUUID(),
                                        ACTOR,
                                        COLLECTOR,
                                        DRAWER,
                                        "MXN",
                                        20000,
                                        20000)));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.refundCreditPayment(
                                new CashCommands.Refund(
                                        TENANT,
                                        UUID.randomUUID(),
                                        ACTOR,
                                        original.operation(),
                                        COLLECTOR,
                                        "MXN",
                                        10001)));
        assertEquals(20000L, debt());
        assertEquals(10000L, balance(COLLECTOR));
        assertEquals(0L, balance(DRAWER));
        assertEquals(1, count("demo_cash_operation"));
        assertEquals(1, count("pgledger_transfers"));
    }

    @Test
    void missingObligationAndCounterEntryFailWithoutCustodyMutation() {
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        service.payCredit(
                                new CashCommands.CreditPayment(
                                        TENANT,
                                        UUID.randomUUID(),
                                        ACTOR,
                                        UUID.randomUUID(),
                                        COLLECTOR,
                                        "MXN",
                                        10000)));
        jdbc.update("DELETE FROM demo_cash_holder WHERE kind='EXTERNAL'");
        assertThrows(
                IllegalArgumentException.class,
                () -> service.payCredit(receipt(UUID.randomUUID(), 10000)));
        assertEquals(30000L, debt());
        assertEquals(0L, balance(COLLECTOR));
        assertEquals(0, count("demo_cash_operation"));
    }

    @Test
    void invalidAmountsIdentitiesAndHandoffAreRejectedBeforePersistence() {
        assertThrows(IllegalArgumentException.class, () -> receipt(UUID.randomUUID(), 0));
        assertThrows(IllegalArgumentException.class, () -> receipt(UUID.randomUUID(), -1));
        assertThrows(NullPointerException.class, () -> receipt(null, 100));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new CashCommands.CreditPayment(
                                TENANT, UUID.randomUUID(), ACTOR, DEBT, COLLECTOR, "bad", 100));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new CashCommands.Handoff(
                                TENANT, UUID.randomUUID(), ACTOR, COLLECTOR, DRAWER, "MXN", 1, 2));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        new CashCommands.Handoff(
                                TENANT,
                                UUID.randomUUID(),
                                ACTOR,
                                COLLECTOR,
                                COLLECTOR,
                                "MXN",
                                1,
                                1));
        assertEquals(0, count("demo_cash_operation"));
    }

    private static CashCommands.CreditPayment receipt(UUID operation, long amount) {
        return new CashCommands.CreditPayment(
                TENANT, operation, ACTOR, DEBT, COLLECTOR, "MXN", amount);
    }

    private static int count(String table) {
        return jdbc.queryForObject("SELECT count(*) FROM " + table, Integer.class);
    }

    private static int concurrently(int workers, Callable<Boolean> work) throws Exception {
        var barrier = new CyclicBarrier(workers);
        try (var executor = Executors.newFixedThreadPool(workers)) {
            var futures = new ArrayList<java.util.concurrent.Future<Boolean>>();
            for (int i = 0; i < workers; i++) {
                futures.add(
                        executor.submit(
                                () -> {
                                    barrier.await(20, TimeUnit.SECONDS);
                                    return work.call();
                                }));
            }
            int applied = 0;
            for (var future : futures) {
                if (future.get(20, TimeUnit.SECONDS)) {
                    applied++;
                }
            }
            return applied;
        }
    }
}
