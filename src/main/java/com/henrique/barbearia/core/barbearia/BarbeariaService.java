package com.henrique.barbearia.core.barbearia;

import com.henrique.barbearia.core.tenant.TenantContext;
import com.henrique.barbearia.shared.RegraDeNegocioException;
import com.henrique.barbearia.shared.Telefones;
import java.time.DayOfWeek;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
public class BarbeariaService {

    /** {@code aberto = false} remove o expediente do dia. */
    public record DiaDeFuncionamento(DayOfWeek dia, boolean aberto, LocalTime abre, LocalTime fecha,
                                     LocalTime intervaloInicio, LocalTime intervaloFim) {

        public Expediente expediente() {
            return new Expediente(abre, fecha, intervaloInicio, intervaloFim);
        }
    }

    private final BarbeariaRepository barbearias;
    private final HorarioFuncionamentoRepository horarios;

    @Transactional(readOnly = true)
    public Barbearia atual() {
        return barbearias.findById(TenantContext.atual()).orElseThrow();
    }

    /** Dia ausente = fechado. */
    @Transactional(readOnly = true)
    public Map<DayOfWeek, Expediente> expedientes() {
        return horarios.findAll().stream()
                .collect(Collectors.toMap(HorarioFuncionamento::getDiaSemana, HorarioFuncionamento::expediente));
    }

    private Map<DayOfWeek, HorarioFuncionamento> funcionamento() {
        return horarios.findAll().stream()
                .collect(Collectors.toMap(HorarioFuncionamento::getDiaSemana, Function.identity()));
    }

    @Transactional
    public void configurar(String nome, String endereco, String telefoneAvisos, boolean avisarAgenda, int passoAgendaMin,
                           int diasReativacao, int horasPausaHumano) {
        if (nome.isBlank() || endereco.isBlank()) {
            throw new RegraDeNegocioException("Informe o nome e o endereço.");
        }
        if (passoAgendaMin < 5 || passoAgendaMin > 240 || diasReativacao < 1 || horasPausaHumano < 1) {
            throw new RegraDeNegocioException("Confira os números: o intervalo entre horários vai de 5 a 240 minutos.");
        }
        String telefone = Telefones.normalizar(telefoneAvisos);
        if (avisarAgenda && telefone == null) {
            throw new RegraDeNegocioException("Informe o seu WhatsApp para receber os avisos da agenda.");
        }
        atual().configurar(nome.strip(), endereco.strip(), telefone, avisarAgenda, passoAgendaMin, diasReativacao, horasPausaHumano);
    }

    @Transactional
    public void alterarFuncionamento(List<DiaDeFuncionamento> dias) {
        var atuais = funcionamento();
        for (var dia : dias) {
            var existente = atuais.get(dia.dia());
            if (!dia.aberto()) {
                if (existente != null) {
                    horarios.delete(existente);
                }
            } else if (existente != null) {
                existente.alterar(dia.abre(), dia.fecha(), dia.intervaloInicio(), dia.intervaloFim());
            } else {
                horarios.save(new HorarioFuncionamento(
                        dia.dia(), dia.abre(), dia.fecha(), dia.intervaloInicio(), dia.intervaloFim()));
            }
        }
    }
}
