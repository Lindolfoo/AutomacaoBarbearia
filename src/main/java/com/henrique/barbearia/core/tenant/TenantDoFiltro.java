package com.henrique.barbearia.core.tenant;

import java.util.function.Supplier;

/** Fornece ao {@code @Filter} do Hibernate a barbearia atual. Sem tenant, usa um id que não existe. */
public class TenantDoFiltro implements Supplier<Long> {

    private static final Long NENHUM = -1L;

    @Override
    public Long get() {
        Long id = TenantContext.atualOuNulo();
        return id == null ? NENHUM : id;
    }
}
