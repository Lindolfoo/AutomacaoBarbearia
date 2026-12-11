package com.henrique.barbearia.mensageria.envio;

import java.util.List;
import java.util.stream.Collectors;

/** Mensagem para o cliente, sem detalhes do formato da Meta. Os limites são os da API. */
public sealed interface MensagemSaida {

    /** Texto guardado no histórico da conversa. */
    String resumo();

    record Opcao(String id, String titulo, String descricao) {
        public Opcao {
            titulo = limitar(titulo, 24);
            descricao = descricao == null ? null : limitar(descricao, 72);
        }

        public Opcao(String id, String titulo) {
            this(id, titulo, null);
        }
    }

    record Texto(String corpo) implements MensagemSaida {
        public Texto {
            corpo = limitar(corpo, 4096);
        }

        @Override
        public String resumo() {
            return corpo;
        }
    }

    record Botoes(String corpo, List<Opcao> opcoes) implements MensagemSaida {
        public static final int MAXIMO = 3;

        public Botoes {
            exigirTamanho(opcoes, MAXIMO);
            if (opcoes.stream().anyMatch(o -> o.titulo().length() > 20)) {
                throw new IllegalArgumentException("Botão aceita até 20 caracteres");
            }
            corpo = limitar(corpo, 1024);
            opcoes = List.copyOf(opcoes);
        }

        public Botoes(String corpo, Opcao... opcoes) {
            this(corpo, List.of(opcoes));
        }

        @Override
        public String resumo() {
            return corpo + "\n" + titulos(opcoes);
        }
    }

    /** @param botao texto do botão que abre a lista */
    record Lista(String corpo, String botao, List<Opcao> opcoes) implements MensagemSaida {
        public static final int MAXIMO = 10;

        public Lista {
            exigirTamanho(opcoes, MAXIMO);
            corpo = limitar(corpo, 1024);
            botao = limitar(botao, 20);
            opcoes = List.copyOf(opcoes);
        }

        @Override
        public String resumo() {
            return corpo + "\n" + titulos(opcoes);
        }
    }

    /**
     * Modelo aprovado pela Meta, o único tipo aceito fora da janela de 24 h.
     *
     * @param parametros valores de {{1}}, {{2}}... do corpo
     * @param botoes     o id volta no webhook quando o cliente toca; os títulos são os cadastrados na Meta
     * @param previa     texto equivalente, para o histórico
     */
    record Template(String nome, List<String> parametros, List<Opcao> botoes, String previa) implements MensagemSaida {
        public Template {
            // A Meta recusa parâmetro vazio, com quebra de linha ou com vários espaços seguidos.
            parametros = parametros.stream().map(p -> p.replaceAll("\\s+", " ").strip())
                    .map(p -> p.isEmpty() ? "-" : p).toList();
            botoes = List.copyOf(botoes);
        }

        @Override
        public String resumo() {
            return previa + "\n" + titulos(botoes);
        }
    }

    private static String titulos(List<Opcao> opcoes) {
        return opcoes.stream().map(o -> "[" + o.titulo() + "]").collect(Collectors.joining(" "));
    }

    private static void exigirTamanho(List<Opcao> opcoes, int maximo) {
        if (opcoes.isEmpty() || opcoes.size() > maximo) {
            throw new IllegalArgumentException("São permitidas de 1 a " + maximo + " opções, não " + opcoes.size());
        }
    }

    private static String limitar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo - 1) + "…";
    }
}
