package ar.edu.utn.frc.tup.piii.shop.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Pago de Mercado Pago que no se resolvió solo y necesita que alguien lo mire. */
@Entity
@Table(name = "mp_payment_reviews",
        uniqueConstraints = @UniqueConstraint(columnNames = {"mp_payment_id", "reason"}))
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class MpPaymentReview {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "mp_payment_id", nullable = false)
    private Long mpPaymentId;

    @Column(name = "purchase_id")
    private Long purchaseId;

    @Column(nullable = false, length = 30)
    private String reason;

    @Column(precision = 12, scale = 2)
    private BigDecimal amount;

    @Column(length = 10)
    private String currency;

    @Column(name = "external_reference")
    private String externalReference;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;
}
