package com.sentinel.audit.dto;

import com.sentinel.audit.model.SourceType;
import com.sentinel.audit.model.Stack;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.hibernate.validator.messageinterpolation.ParameterMessageInterpolator;
import org.junit.jupiter.api.Test;

import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Limites de description e team no cadastro (e na edição, que reusa o mesmo DTO). As colunas têm 1000 e 255
 * caracteres: sem a validação, texto maior estoura no banco e a API devolve 500 em vez de 400.
 */
class CreateSystemRequestValidationTest {

    /** Colunas do banco: AuditedSystem.description (length = 1000) e AuditedSystem.team (length = 255). */
    private static final int DESCRIPTION_MAX = 1000;
    private static final int TEAM_MAX = 255;

    // ParameterMessageInterpolator dispensa a implementação de Expression Language no classpath do teste unitário.
    private static final Validator VALIDATOR;

    static {
        try (ValidatorFactory factory = Validation.byDefaultProvider().configure()
                .messageInterpolator(new ParameterMessageInterpolator()).buildValidatorFactory()) {
            VALIDATOR = factory.getValidator();
        }
    }

    /** Pedido válido em tudo, menos o que o teste variar. */
    private static CreateSystemRequest request(String description, String team) {
        return new CreateSystemRequest("Pagamentos", description, "https://github.com/acme/pagamentos",
                SourceType.GIT_URL, null, null, Stack.JAVA, team, null, null, null, null, null, null, null,
                null, null, null, null, null, null);
    }

    private static Set<ConstraintViolation<CreateSystemRequest>> violations(String description, String team) {
        return VALIDATOR.validate(request(description, team));
    }

    private static boolean violaCampo(Set<ConstraintViolation<CreateSystemRequest>> v, String campo) {
        return v.stream().anyMatch(c -> campo.equals(c.getPropertyPath().toString()));
    }

    @Test
    void pedidoValidoSemDescricaoENemEquipeNaoTemViolacao() {
        assertTrue(violations(null, null).isEmpty());
    }

    @Test
    void descricaoAcimaDoLimiteDaColunaViolaESoElaViola() {
        Set<ConstraintViolation<CreateSystemRequest>> v = violations("d".repeat(DESCRIPTION_MAX + 1), "Time");
        assertTrue(violaCampo(v, "description"));
        assertEquals(1, v.size());
    }

    @Test
    void descricaoComExatamenteOLimiteDaColunaEhAceita() {
        assertTrue(violations("d".repeat(DESCRIPTION_MAX), "Time").isEmpty());
    }

    @Test
    void descricaoNulaOuVaziaEhAceita() {
        assertTrue(violations(null, "Time").isEmpty());
        assertTrue(violations("", "Time").isEmpty());
    }

    @Test
    void equipeAcimaDoLimiteDaColunaViolaESoElaViola() {
        Set<ConstraintViolation<CreateSystemRequest>> v = violations("texto", "t".repeat(TEAM_MAX + 1));
        assertTrue(violaCampo(v, "team"));
        assertEquals(1, v.size());
    }

    @Test
    void equipeComExatamenteOLimiteDaColunaEhAceita() {
        assertTrue(violations("texto", "t".repeat(TEAM_MAX)).isEmpty());
    }

    @Test
    void equipeNulaOuVaziaEhAceita() {
        assertTrue(violations("texto", null).isEmpty());
        assertTrue(violations("texto", "").isEmpty());
    }

    @Test
    void asDuasViolacoesAparecemJuntasParaOClienteCorrigirDeUmaVez() {
        Set<ConstraintViolation<CreateSystemRequest>> v =
                violations("d".repeat(DESCRIPTION_MAX + 1), "t".repeat(TEAM_MAX + 1));
        assertTrue(violaCampo(v, "description"));
        assertTrue(violaCampo(v, "team"));
    }
}
