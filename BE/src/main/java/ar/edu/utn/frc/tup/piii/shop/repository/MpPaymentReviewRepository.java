package ar.edu.utn.frc.tup.piii.shop.repository;

import ar.edu.utn.frc.tup.piii.shop.entity.MpPaymentReview;
import org.springframework.data.jpa.repository.JpaRepository;

public interface MpPaymentReviewRepository extends JpaRepository<MpPaymentReview, Long> {

    boolean existsByMpPaymentIdAndReason(Long mpPaymentId, String reason);
}
