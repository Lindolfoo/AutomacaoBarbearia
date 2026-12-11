package com.henrique.barbearia.core.seguranca;

import com.henrique.barbearia.core.usuario.UsuarioRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import jakarta.servlet.DispatcherType;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.authentication.session.NullAuthenticatedSessionStrategy;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy;

@Configuration
public class SegurancaConfig {

    /** {@code style-src-attr}: a agenda posiciona cada bloco pelo atributo style. Folhas e scripts só do próprio site. */
    private static final String POLITICA_DE_CONTEUDO = "default-src 'self'; img-src 'self' data:; "
            + "style-src 'self'; style-src-attr 'unsafe-inline'; script-src 'self'; frame-ancestors 'none'; form-action 'self'; base-uri 'self'";

    /** API REST: só aceita o token no cabeçalho Authorization, por isso dispensa CSRF. */
    @Bean
    @Order(1)
    SecurityFilterChain api(HttpSecurity http) throws Exception {
        return http.securityMatcher("/api/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/auth/login").permitAll()
                        .anyRequest().hasRole("DONO")) // a resposta traz telefone e preço de todos os atendimentos
                .oauth2ResourceServer(o -> o.jwt(j -> j.jwtAuthenticationConverter(conversor())))
                .addFilterAfter(new TenantFilter(), BearerTokenAuthenticationFilter.class)
                .build();
    }

    /** O webhook é aberto porque a Meta não faz login: quem autentica é a assinatura, no controller. */
    @Bean
    @Order(2)
    SecurityFilterChain webhook(HttpSecurity http) throws Exception {
        return http.securityMatcher("/webhook/**")
                .csrf(AbstractHttpConfigurer::disable)
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a.anyRequest().permitAll())
                .build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain painel(HttpSecurity http, JwtDecoder decodificador, TokenService tokens,
                               UsuarioRepository usuarios, SegurancaProperties propriedades, Clock clock)
            throws Exception {
        var csrf = CookieCsrfTokenRepository.withHttpOnlyFalse();
        csrf.setCookieCustomizer(c -> c.httpOnly(true).secure(propriedades.cookieSeguro()).sameSite("Lax"));
        return http
                // Sem sessão, o Spring veria cada requisição como um login novo e trocaria o token CSRF, invalidando
                // os formulários da página já aberta.
                .csrf(c -> c.csrfTokenRepository(csrf)
                        .sessionAuthenticationStrategy(new NullAuthenticatedSessionStrategy()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .requestCache(AbstractHttpConfigurer::disable)
                .logout(AbstractHttpConfigurer::disable)
                .headers(h -> h.contentSecurityPolicy(p -> p.policyDirectives(POLITICA_DE_CONTEUDO))
                        // O painel usa o Referer para voltar à tela anterior; outros sites nunca o recebem.
                        .referrerPolicy(r -> r.policy(ReferrerPolicy.SAME_ORIGIN)))
                .authorizeHttpRequests(a -> a
                        .dispatcherTypeMatchers(DispatcherType.ERROR, DispatcherType.FORWARD).permitAll()
                        .requestMatchers("/login", "/esqueci-senha", "/nova-senha", "/tema", "/privacidade", "/css/**", "/fonts/**", "/img/**", "/js/**", "/webjars/**", "/error",
                                "/actuator/health", "/favicon.ico").permitAll()
                        // Só existem no perfil dev ou com SWAGGER_ATIVO=true.
                        .requestMatchers("/dev/**", "/swagger-ui/**", "/swagger-ui.html", "/v3/api-docs/**").permitAll()
                        .requestMatchers("/painel/servicos/**", "/painel/profissionais/**", "/painel/ajustes/**",
                                "/painel/clientes/**", "/painel/resumo/**").hasRole("DONO")
                        .anyRequest().authenticated())
                .exceptionHandling(e -> e.authenticationEntryPoint((requisicao, resposta, erro) -> {
                    if (requisicao.getHeader("HX-Request") != null) {
                        resposta.setHeader("HX-Redirect", "/login");
                        resposta.setStatus(401);
                    } else {
                        resposta.sendRedirect("/login");
                    }
                }))
                .addFilterBefore(new CookieJwtFilter(decodificador, tokens, usuarios, propriedades, clock),
                        UsernamePasswordAuthenticationFilter.class)
                .addFilterAfter(new TenantFilter(), CookieJwtFilter.class)
                .build();
    }

    @Bean
    FilterRegistrationBean<LimiteDeRequisicoesFilter> limiteLogin(SegurancaProperties propriedades) {
        return limite("limiteLogin", propriedades.limiteLoginPorMinuto(), "/login", "/api/auth/login",
                "/esqueci-senha", "/nova-senha");
    }

    @Bean
    FilterRegistrationBean<LimiteDeRequisicoesFilter> limiteWebhook(SegurancaProperties propriedades) {
        return limite("limiteWebhook", propriedades.limiteWebhookPorMinuto(), "/webhook/*");
    }

    private static FilterRegistrationBean<LimiteDeRequisicoesFilter> limite(String nome, int limite, String... urls) {
        var registro = new FilterRegistrationBean<>(new LimiteDeRequisicoesFilter(limite));
        registro.setName(nome);
        registro.setUrlPatterns(List.of(urls));
        registro.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        return registro;
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    JwtEncoder jwtEncoder(SegurancaProperties propriedades) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(chave(propriedades)));
    }

    @Bean
    JwtDecoder jwtDecoder(SegurancaProperties propriedades, UsuarioRepository usuarios, Clock clock) {
        var decodificador = NimbusJwtDecoder.withSecretKey(chave(propriedades)).macAlgorithm(MacAlgorithm.HS256).build();
        var validade = new JwtTimestampValidator(Duration.ZERO);
        validade.setClock(clock);
        decodificador.setJwtValidator(new DelegatingOAuth2TokenValidator<>(validade, token -> sessaoAtiva(token, usuarios)));
        return decodificador;
    }

    private static OAuth2TokenValidatorResult sessaoAtiva(Jwt token, UsuarioRepository usuarios) {
        var logado = UsuarioLogado.de(token);
        return usuarios.sessaoValida(logado.id(), logado.barbeariaId(), token.getIssuedAt())
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(new OAuth2Error("invalid_token", "Sessão encerrada", null));
    }

    private static SecretKey chave(SegurancaProperties propriedades) {
        return new SecretKeySpec(propriedades.jwtSegredo().getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    private static JwtAuthenticationConverter conversor() {
        var conversor = new JwtAuthenticationConverter();
        conversor.setJwtGrantedAuthoritiesConverter(
                token -> List.of(new SimpleGrantedAuthority("ROLE_" + token.getClaimAsString(UsuarioLogado.PAPEL))));
        return conversor;
    }
}
