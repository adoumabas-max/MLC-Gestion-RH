package cm.mlc.rh.repository;
import cm.mlc.rh.domain.Poste;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;

public interface PosteRepository extends JpaRepository<Poste, Long> {
    List<Poste> findBySociete(String societe);

    @Transactional
    @Modifying
    @Query("delete from Poste p where p.id = :id and p.societe = :societe")
    int supprimerDansSociete(@Param("id") Long id, @Param("societe") String societe);
}
