package com.menta.billing.infrastructure.persistence.repository;

import com.menta.billing.infrastructure.persistence.entity.PurchaseJpaEntity;
import com.menta.billing.infrastructure.persistence.projection.ExceptionPurchaseRow;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

/**
 * Spring Data repository over {@code billing_purchases}.
 *
 * <p>Besides plain CRUD it exposes two reads by payment id, one deliberately non-locking and one
 * locking, and the admin inbox projection of purchases in {@code EXCEPTION}. Used only through
 * {@code PurchaseRepositoryAdapter}.
 */
public interface PurchaseJpaRepository extends JpaRepository<PurchaseJpaEntity, UUID> {

    /**
     * A PLAIN consistent read — deliberately non-locking. This is the
     * pre-insert existence check {@code CreatePurchaseFromPaymentEventUseCase}
     * runs BEFORE possibly calling {@code
     * PurchaseRepositoryAdapter#saveIsolated}. Locking this read (#245) would
     * self-block that very insert: InnoDB's {@code FOR UPDATE} on a
     * non-existent {@code payment_id} takes a gap lock on the surrounding
     * index range, and the isolated {@code REQUIRES_NEW} sub-transaction's
     * {@code INSERT} into that same gap — on a DIFFERENT connection, from the
     * SAME calling thread — would then have to wait for an insert-intention
     * lock that only THIS transaction can release, which it never does
     * because it is itself blocked waiting for {@code saveIsolated} to
     * return. Measured: every happy-path confirmation test failed with
     * "Lock wait timeout exceeded" once this method was made a locking read.
     */
    Optional<PurchaseJpaEntity> findByPaymentId(UUID paymentId);

    /**
     * A LOCKING read (#245) — the sibling of {@code
     * PhysicalCapacityHoldJpaRepository#countActiveBySessionIdForUpdate} and
     * the #216 lesson documented on {@code AssignCapacityUseCase}: under
     * REPEATABLE READ, a plain consistent read fixes this transaction's MVCC
     * snapshot at the point it runs, so it would silently miss a row {@code
     * PurchaseRepositoryAdapter#saveIsolated} committed moments earlier on a
     * genuinely different connection. Used only where no insert
     * into the SAME row's gap follows in this transaction, so — unlike {@link
     * #findByPaymentId(UUID)} — there is no self-block risk here: {@code
     * CreatePurchaseFromPaymentEventUseCase}'s own post-{@code saveIsolated}
     * fallback (the row already exists, committed by the race's winner) and
     * {@code MarkPurchaseAssignedUseCase}/{@code MarkPurchaseExceptionUseCase}
     * (an {@code UPDATE} of an existing row, not an {@code INSERT}).
     */
    @Query(
        value = "SELECT * FROM billing_purchases WHERE payment_id = :paymentId FOR UPDATE",
        nativeQuery = true
    )
    Optional<PurchaseJpaEntity> findByPaymentIdForUpdate(@Param("paymentId") UUID paymentId);

    /** A LOCKING read by primary key (#539), for the admin resolution that updates the row it reads. */
    @Query(value = "SELECT * FROM billing_purchases WHERE id = :id FOR UPDATE", nativeQuery = true)
    Optional<PurchaseJpaEntity> findByIdForUpdate(@Param("id") UUID id);

    /**
     * The admin EXCEPTION-purchases inbox (#237, design C2). {@code PurchaseJpaEntity} has no
     * {@code @ManyToOne} to {@code PaymentJpaEntity} ({@code payment_id} is a bare {@code UUID}
     * column), so every admin-useful field is reached through an explicit entity join with {@code
     * ON} rather than a path expression. An explicit {@code countQuery} is mandatory — Spring Data
     * cannot derive a count from a constructor-expression projection. No index on {@code
     * billing_purchases.status} exists (accepted tradeoff, per proposal): revisit if this table
     * exceeds ~10⁵ rows.
     */
    @Query(value =
        """
        SELECT new com.menta.billing.infrastructure.persistence.projection.ExceptionPurchaseRow(
            pu.id, pu.paymentId, pay.userId, pay.targetModality, pay.targetReference,
            pay.expectedAmount, pay.expectedCurrency, pay.createdAt)
          FROM PurchaseJpaEntity pu
          JOIN PaymentJpaEntity pay ON pu.paymentId = pay.id
         WHERE pu.status = :status
         ORDER BY pay.createdAt ASC
        """,
        countQuery = "SELECT COUNT(pu) FROM PurchaseJpaEntity pu "
            + "JOIN PaymentJpaEntity pay ON pu.paymentId = pay.id WHERE pu.status = :status")
    Page<ExceptionPurchaseRow> findByStatusOrderByPaymentCreatedAt(
        @Param("status") String status, Pageable pageable);

    /** A plain read by primary key restricted to one status (#924), for the admin detail of a purchase in exception. */
    Optional<PurchaseJpaEntity> findByIdAndStatus(UUID id, String status);
}
