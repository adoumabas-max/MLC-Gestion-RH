package cm.mlc.rh.repository;
import cm.mlc.rh.domain.Parametre;
import org.springframework.data.jpa.repository.JpaRepository;
import java.util.List;
import java.time.LocalDate;

public interface ParametreRepository extends JpaRepository<Parametre, Long> {
    List<Parametre> findByDateEffetLessThanEqualOrderByDateEffetAscIdAsc(LocalDate date);
    List<Parametre> findByDateEffet(LocalDate date);
}
