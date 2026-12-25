package org.praxisplatform.uischema.annotation;

import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.praxisplatform.uischema.surface.RelatedResourceChildOperation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marca uma operação HTTP real como surface semântica de UI.
 *
 * <p>
 * A anotação não define schema inline nem substitui o contrato OpenAPI da operação. Ela apenas
 * atribui metadados semânticos para discovery, sempre apontando para uma operação canonicamente
 * documentada e para o schema resolvível via {@code /schemas/filtered}.
 * </p>
 *
 * <p>
 * Use {@code @UiSurface} para expor experiências de leitura ou interação visual, como
 * {@code list}, {@code details}, {@code create-form}, {@code edit-form} ou dashboards
 * especializados. Não use esta anotação para modelar comando de negócio; nesses casos, a
 * superfície correta é {@link WorkflowAction}. Declare {@link #legalPurpose()} e
 * {@link #legalBasisRef()} sempre que a superfície projetar ou editar dados pessoais ou sensíveis.
 * </p>
 *
 * @see WorkflowAction
 * @see LegalTreatmentPurpose
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface UiSurface {

    /**
     * Identificador local da surface dentro do recurso.
     */
    String id();

    /**
     * Tipo semantico da surface.
     */
    SurfaceKind kind();

    /**
     * Escopo em que a surface faz sentido, como colecao ou item especifico.
     */
    SurfaceScope scope();

    /**
     * Titulo principal consumido pela UX e por clientes documentais.
     */
    String title();

    /**
     * Descricao opcional exibida em catalogos semanticos e consumidores documentais.
     */
    String description() default "";

    /**
     * Intencao semantica adicional da surface. Quando omitida, o runtime usa {@link #id()}.
     */
    String intent() default "";

    /**
     * Icone semantico opcional da surface. Quando omitido, herda o icone do {@link ApiResource} quando disponivel.
     */
    String icon() default "";

    /**
     * Ordem estavel para renderizacao, navegacao ou listagem.
     */
    int order() default 0;

    /**
     * Authorities ou roles canonicamente exigidas para a surface ficar disponivel.
     *
     * <p>
     * O starter nao impoe framework de seguranca especifico. Quando um principal com authorities
     * estiver disponivel no runtime, a avaliacao de availability pode bloquear a surface se
     * alguma authority declarada estiver ausente.
     * </p>
     */
    String[] requiredAuthorities() default {};

    /**
     * Estados canonicos do recurso em que a surface pode ficar disponivel.
     *
     * <p>
     * A avaliacao usa um {@code ResourceStateSnapshotProvider} plugavel para resolver o estado do
     * recurso uma vez por request item-level, sem custo N+1 por surface.
     * </p>
     */
    String[] allowedStates() default {};

    /**
     * Tags opcionais de organizacao semantica, navegacao e filtros documentais.
     */
    String[] tags() default {};

    /**
     * Resource key canonico da colecao filha projetada por uma surface relacionada.
     */
    String relatedChildResourceKey() default "";

    /**
     * Path canonico do recurso filho, quando a surface representa uma colecao relacionada.
     */
    String relatedChildResourcePath() default "";

    /**
     * Nome do path variable que carrega o identificador do item pai.
     */
    String relatedParentIdPathVariable() default "id";

    /**
     * Campo publico do recurso filho que referencia o item pai.
     */
    String relatedChildParentField() default "";

    /**
     * Indica se a surface relacionada suporta selecao de linhas pelo runtime.
     */
    boolean relatedSelectable() default false;

    /**
     * Campo publico usado como chave de selecao das linhas filhas.
     */
    String relatedSelectionKeyField() default "id";

    /**
     * Operacoes canonicas que o runtime pode oferecer sobre a colecao filha.
     */
    RelatedResourceChildOperation[] relatedChildOperations() default {};

    /**
     * Vinculos declarativos de filtragem entre campos do registro pai e o {@code FilterDTO}
     * do recurso relacionado. Omitido quando vazio.
     */
    FilterBinding[] relatedFilterBindings() default {};

    /**
     * Indica se esta surface deve ser tratada como primaria/destaque no contexto do recurso
     * (por exemplo, aba inicial em drawers ou superficie padrao de detalhe). Omitido quando {@code false}.
     */
    boolean primary() default false;

    /**
     * Canonical GET path of the authorized compact read for this item surface.
     * Empty when the host does not publish a compact read.
     */
    String contextualReadPath() default "";

    /**
     * Finalidade legal canonica de tratamento dos dados projetados ou manipulados nesta surface
     * (ex.: pericia oficial em saude, administracao funcional, transparencia publica ativa LAI).
     */
    LegalTreatmentPurpose legalPurpose() default LegalTreatmentPurpose.UNSPECIFIED;

    /**
     * Referencia normativa ou artigo legal que fundamenta a finalidade declarada
     * (ex.: {@code "LGPD Art. 11, II, 'a'; Lei 8.112/1990 Art. 202"}).
     */
    String legalBasisRef() default "";
}
