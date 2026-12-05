package cm.mlc.rh.repository;
import cm.mlc.rh.domain.Temps;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.Optional;
import java.util.List;

public interface TempsRepository extends JpaRepository<Temps, Long> {
    Optional<Temps> findBySalarieIdAndPeriode(Long salarieId, String periode);
    List<Temps> findBySalarieIdIn(List<Long> ids);
}
