package adra.ifsp.edu.br.api.domain.repository;

import org.springframework.data.jpa.repository.JpaRepository;

import adra.ifsp.edu.br.api.domain.model.AnoLetivo;

public interface AnoLetivoRepository extends JpaRepository<AnoLetivo, Integer> {
}
