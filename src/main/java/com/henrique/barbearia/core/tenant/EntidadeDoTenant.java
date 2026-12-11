package com.henrique.barbearia.core.tenant;

import jakarta.persistence.Column;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.MappedSuperclass;
import jakarta.persistence.PrePersist;
import lombok.Getter;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.FilterDef;
import org.hibernate.annotations.ParamDef;

/**
 * Base de toda entidade de negócio. O filtro é ligado automaticamente em cada sessão e vale também para
 * busca por id, então uma barbearia nunca enxerga os dados de outra. Não vale para SQL nativo.
 */
@Getter
@MappedSuperclass
@FilterDef(
        name = EntidadeDoTenant.FILTRO,
        parameters = @ParamDef(name = "barbeariaId", type = Long.class, resolver = TenantDoFiltro.class),
        defaultCondition = "barbearia_id = :barbeariaId",
        autoEnabled = true,
        applyToLoadByKey = true)
@Filter(name = EntidadeDoTenant.FILTRO)
public abstract class EntidadeDoTenant {

    public static final String FILTRO = "tenant";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "barbearia_id", nullable = false, updatable = false)
    private Long barbeariaId;

    @PrePersist
    void preencherBarbearia() {
        barbeariaId = TenantContext.atual();
    }
}
