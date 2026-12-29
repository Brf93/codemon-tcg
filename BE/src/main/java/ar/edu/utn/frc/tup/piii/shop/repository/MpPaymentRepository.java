package ar.edu.utn.frc.tup.piii.shop.repository;

import ar.edu.utn.frc.tup.piii.shop.entity.MpPayment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface MpPaymentRepository extends JpaRepository<MpPayment, Long> {

    Optional<MpPayment> findByMpPreferenceId(String mpPreferenceId);

    Optional<MpPayment> findByMpPaymentId(Long mpPaymentId);

    Optional<MpPayment> findByExternalReference(String externalReference);

    /**
     * Bloquea la compra hasta el final de la transacción y descarta lo leído antes,
     * para que la lectura siguiente vea el estado actual.
     */
    @Modifying(flushAutomatically = true, clearAutomatically = true)
    @Query("update MpPayment p set p.status = p.status where p.id = :id")
    int lockById(@Param("id") Long id);

    List<MpPayment> findByUserIdAndStatusOrderByCreatedAtDesc(Long userId, String status);

    Page<MpPayment> findByUserIdAndStatusOrderByCreatedAtDesc(Long userId, String status, Pageable pageable);
}
