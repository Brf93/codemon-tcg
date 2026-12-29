-- ── Acreditación única de cada compra ──────────────────────────────────────
-- Cada movimiento de Mercado Pago lleva una clave que no se puede repetir.
ALTER TABLE wallet_transactions ADD COLUMN idempotency_key VARCHAR(80);

-- Historial: si una compra ya tuviera más de un movimiento, se marca solo el
-- primero. Los demás quedan sin clave; no se borra ni se cambia ningún saldo.
UPDATE wallet_transactions
   SET idempotency_key = 'mp-credit:' || ref_id
 WHERE id IN (SELECT MIN(id)
                FROM wallet_transactions
               WHERE reason = 'MP_PURCHASE' AND ref_table = 'mp_payments' AND ref_id IS NOT NULL
               GROUP BY ref_id);

CREATE UNIQUE INDEX uq_wt_idempotency_key ON wallet_transactions (idempotency_key);

-- Una devolución sin saldo para descontar queda registrada con delta 0.
ALTER TABLE wallet_transactions DROP CONSTRAINT chk_wt_delta_nonzero;
ALTER TABLE wallet_transactions ADD CONSTRAINT chk_wt_delta_nonzero CHECK (delta <> 0 OR reason = 'REFUND');

-- ── Referencia que se envía a Mercado Pago ─────────────────────────────────
-- Las compras anteriores quedan en NULL: su referencia es el id local.
ALTER TABLE mp_payments ADD COLUMN external_reference VARCHAR(64);
CREATE UNIQUE INDEX uq_mp_payments_external_reference ON mp_payments (external_reference);

-- ── Pagos que hay que revisar a mano ───────────────────────────────────────
CREATE TABLE mp_payment_reviews (
    id                 BIGSERIAL     PRIMARY KEY,
    mp_payment_id      BIGINT        NOT NULL,
    purchase_id        BIGINT,
    reason             VARCHAR(30)   NOT NULL,
    amount             NUMERIC(12, 2),
    currency           VARCHAR(10),
    external_reference VARCHAR(255),
    created_at         TIMESTAMP     DEFAULT CURRENT_TIMESTAMP NOT NULL,
    CONSTRAINT uq_mp_review UNIQUE (mp_payment_id, reason)
);
