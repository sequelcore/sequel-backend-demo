CREATE TABLE demo_cash_debt (
    tenant UUID NOT NULL, id UUID NOT NULL, currency TEXT NOT NULL,
    original BIGINT NOT NULL CHECK (original > 0),
    remaining BIGINT NOT NULL CHECK (remaining >= 0 AND remaining <= original),
    PRIMARY KEY (tenant, id)
);
CREATE TABLE demo_cash_holder (
    tenant UUID NOT NULL, id UUID NOT NULL, currency TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('HOLDER', 'EXTERNAL')),
    account TEXT NOT NULL UNIQUE REFERENCES pgledger_accounts(id),
    PRIMARY KEY (tenant, id)
);
CREATE UNIQUE INDEX demo_cash_external ON demo_cash_holder(tenant, currency)
    WHERE kind = 'EXTERNAL';
CREATE TABLE demo_cash_operation (
    tenant UUID NOT NULL, id UUID NOT NULL, fingerprint TEXT NOT NULL,
    kind TEXT NOT NULL CHECK (kind IN ('RECEIPT', 'HANDOFF', 'REFUND')),
    actor UUID NOT NULL, currency TEXT NOT NULL, amount BIGINT NOT NULL CHECK (amount > 0),
    claimed BIGINT CHECK (claimed >= amount),
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(), PRIMARY KEY (tenant, id)
);
CREATE TABLE demo_cash_receipt (
    tenant UUID NOT NULL, id UUID NOT NULL, reference TEXT NOT NULL,
    holder UUID NOT NULL, currency TEXT NOT NULL,
    amount BIGINT NOT NULL CHECK (amount > 0),
    refunded BIGINT NOT NULL DEFAULT 0 CHECK (refunded >= 0 AND refunded <= amount),
    PRIMARY KEY (tenant, id),
    FOREIGN KEY (tenant, id) REFERENCES demo_cash_operation(tenant, id),
    FOREIGN KEY (tenant, holder) REFERENCES demo_cash_holder(tenant, id)
);
CREATE TABLE demo_cash_allocation (
    tenant UUID NOT NULL, receipt UUID NOT NULL, obligation UUID NOT NULL,
    amount BIGINT NOT NULL CHECK (amount > 0),
    reversed BIGINT NOT NULL DEFAULT 0 CHECK (reversed >= 0 AND reversed <= amount),
    PRIMARY KEY (tenant, receipt),
    FOREIGN KEY (tenant, receipt) REFERENCES demo_cash_receipt(tenant, id),
    FOREIGN KEY (tenant, obligation) REFERENCES demo_cash_debt(tenant, id)
);
