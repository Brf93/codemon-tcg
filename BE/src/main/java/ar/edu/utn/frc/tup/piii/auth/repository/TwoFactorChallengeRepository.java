package ar.edu.utn.frc.tup.piii.auth.repository;

import ar.edu.utn.frc.tup.piii.auth.entity.TwoFactorChallenge;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface TwoFactorChallengeRepository extends JpaRepository<TwoFactorChallenge, Long> {

    Optional<TwoFactorChallenge> findByTokenHash(String tokenHash);

    @Query("SELECT c.user.id FROM TwoFactorChallenge c WHERE c.tokenHash = :tokenHash")
    Optional<Long> findUserIdByTokenHash(@Param("tokenHash") String tokenHash);

    List<TwoFactorChallenge> findByUserId(Long userId);

    @Modifying
    @Query("DELETE FROM TwoFactorChallenge c WHERE c.user.id = :userId")
    void deleteByUserId(@Param("userId") Long userId);
}
