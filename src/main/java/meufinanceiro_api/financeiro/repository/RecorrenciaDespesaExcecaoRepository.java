package meufinanceiro_api.financeiro.repository;

import meufinanceiro_api.financeiro.domain.RecorrenciaDespesaExcecao;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Set;

@Repository
public interface RecorrenciaDespesaExcecaoRepository extends JpaRepository<RecorrenciaDespesaExcecao, Long> {

    @Query("SELECT e.competenciaMensal FROM RecorrenciaDespesaExcecao e WHERE e.recorrenciaId = :recorrenciaId")
    Set<String> findCompetenciasByRecorrenciaId(@Param("recorrenciaId") Long recorrenciaId);

    @Modifying
    @Query(value = """
            INSERT INTO recorrencias_despesa_excecoes (recorrencia_id, competencia_mensal, criado_em)
            VALUES (:recorrenciaId, :competenciaMensal, CURRENT_TIMESTAMP)
            ON CONFLICT (recorrencia_id, competencia_mensal) DO NOTHING
            """, nativeQuery = true)
    int inserirSeNaoExistir(
            @Param("recorrenciaId") Long recorrenciaId,
            @Param("competenciaMensal") String competenciaMensal);
}
