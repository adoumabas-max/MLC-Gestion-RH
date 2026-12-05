package cm.mlc.rh.repository;
import cm.mlc.rh.domain.Salarie;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.util.Optional;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface SalarieRepository extends JpaRepository<Salarie, Long> {
    List<Salarie> findBySociete(String societe);
    List<Salarie> findBySocieteAndStatut(String societe, String statut);
    /** Verrou transactionnel partagé par les validations RH d'un salarié. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select s from Salarie s where s.id = :id")
    Optional<Salarie> verrouillerParId(@Param("id") Long id);
}
