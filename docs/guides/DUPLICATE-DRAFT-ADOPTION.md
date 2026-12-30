# Adoção de Preparo de Rascunho (`duplicate-draft`)

Este guia estabelece o padrão canônico de engenharia, domínio e validação para adotar a **duplicação assistida não persistente** (`POST /{resource}/{id}/duplicate-draft`) em recursos construídos sobre o `praxis-metadata-starter` e consumidos por `@praxisui/crud` + `@praxisui/dynamic-form`.

Ele trabalha em conjunto com os seguintes documentos complementares:

- [Nota Técnica: Suporte Estrutural de `duplicate-draft`](../technical/DUPLICATE-DRAFT-STRUCTURAL-SUPPORT.md) — derivação de `ResourceStructuralCapabilities.duplicateDraft()` e conflitos `409 DATA_INTEGRITY_VIOLATION`;
- [Nota Técnica: Disponibilidade de `duplicate-draft`](../technical/DUPLICATE-DRAFT-AVAILABILITY.md) — composição de 5 etapas em `ResourceOperationAvailabilityEvaluator` e wiring de `ActionCatalogService`;
- [Guia 02 — Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md) — hierarquia de controllers e contratos canônicos de criação;
- [Core Resource Service, Exportação e Comandos Versionados](CORE-RESOURCE-SERVICE.md) — hooks de serviço, autorização por linha e transações;
- [Adoção de Disponibilidade Corporativa](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `ResourceStateSnapshotScope` e regras contextuais de disponibilidade;
- [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md) — uso de `@DraftCleared` no `ResponseDTO`.

### Como ler este guia

| Perfil / Objetivo | Por onde começar |
|---|---|
| **Decidindo se o recurso deve usar `duplicate-draft` ou clonagem profunda** | Leia as [Seções 1, 2 e 7](#1-o-problema-real-por-que-clonar-no-frontend-ou-gravar-na-hora-gera-bugs-graves). |
| **Implementando o Controller, Service e `DraftDTO` no backend Java** | Vá à [Seção 3 (Antes vs. Depois compilável)](#3-antes-vs-depois-clonagem-ad-hoc-vs-preparo-de-rascunho-canônico) e às [Seções 4 e 5](#4-contrato-neutro-suporte-estrutural-disponibilidade-e-runtime-angular). |
| **Escrevendo os testes obrigatórios de aceite** | Siga a matriz completa da [Seção 6 (Provas exigidas)](#6-provas-exigidas-para-aceite-da-adoção). |
| **Revisando um PR de adoção** | Use o [Checklist da Seção 8](#8-checklist-de-revisão-de-pr-e-fronteira-de-responsabilidades). |

Se encontrar termos como *allowlist de cópia*, *seed efêmero single-use*, *suporte estrutural* ou *chave atribuída*, consulte o [Glossário](#9-glossário) ao final.

---

## 1. O problema real: por que clonar no frontend ou gravar na hora gera bugs graves

Em cadastros corporativos, catálogos, modelos ou escalas, é muito comum que um operador precise criar um novo registro muito parecido com outro já existente — alterando apenas código, vigência, titular ou uma opção de negócio.

Quando essa necessidade é resolvida sem contrato canônico, aparecem três falhas clássicas:

- **Clonar o `ResponseDTO` direto no frontend:** a tela copia `id`, `@Version`, códigos únicos, aprovações ou dados pessoais/protegidos para o formulário de criação, ou duplica a política de cópia do domínio em TypeScript (que logo diverge do backend).
- **Gravar uma cópia no banco logo no clique de "Duplicar":** se o usuário fecha o formulário sem confirmar, a base acumula registros órfãos, chaves únicas são reservadas antes da hora e efeitos colaterais de criação (notificações, auditoria, integrações) disparam prematuramente.
- **Confundir rascunho assistido com clonagem profunda (`1:N`):** tentar forçar a cópia imediata de um agregado inteiro com coleções filhas em um fluxo de rascunho mistura duas jornadas distintas e quebra as guardas transacionais de ambas.

```mermaid
sequenceDiagram
    participant UI as Angular<br/>Recurso + Form
    participant Ctrl as DuplicateDraft<br/>Controller
    participant Cap as Capability<br/>Service
    participant Svc as DuplicateDraft<br/>Service

    Note over UI: Descobre _links['duplicate-draft']<br/>e capability permitida no item
    UI->>Ctrl: POST /{resource}/{id}/duplicate-draft<br/>(sem payload de entrada)
    Ctrl->>Svc: supportsDuplicateDraft()
    alt Suporte estrutural = false
        Ctrl-->>UI: 404 Not Found
    else Suporte estrutural = true
        Ctrl->>Cap: create (COLLECTION) AND view (ITEM)<br/>AND duplicate-draft (ITEM)
        alt Decisão negada, nula ou erro
            Ctrl-->>UI: 403 Forbidden<br/>(duplicate-draft-unavailable)
        else Todas afirmativas
            Ctrl->>Svc: duplicateDraft(id)<br/>(leitura + allowlist, ZERO escrita)
            Ctrl->>Ctrl: clearAnnotatedDraftFields(draft)<br/>(zera @DraftCleared mutáveis)
            Ctrl-->>UI: 200 OK RestApiResponse<br/>(_links: self, create*, schemas<br/>+ X-Data-Version)
            Note over UI: Abre CREATE (POST /{resource})<br/>com seed efêmero single-use
            alt Usuário descarta
                Note over UI: Fecha sem chamar backend
            else Usuário confirma
                UI->>Ctrl: POST /{resource} (CreateDTO)
                Note over Ctrl,Svc: Revalida acesso, regras e unicidade<br/>(409 DATA_INTEGRITY_VIOLATION)
            end
        end
    end
```

> [!IMPORTANT]
> **Regra central:** `POST /{resource}/{id}/duplicate-draft` é uma **preparação `ITEM` não persistente e não mutante**. Ele retorna um `RestApiResponse<DraftDTO>` compatível com a criação, sem criar registro, reservar chave, alterar a origem ou disparar efeitos do `create`. A persistência só acontece se e quando o usuário confirmar o `POST /{resource}` subsequente.

---

## 2. As 4 regras essenciais do modelo mental

1. **Preparo não persiste e não muta:** `duplicateDraft(sourceId)` nunca executa `save`, `insert`, reserva de sequência, alteração de versão da origem ou *flush* acidental. Descartar o rascunho não exige endpoint mutante de `cancel`.
2. **Política de cópia por *allowlist* pertence ao backend:** o serviço copia apenas os campos explicitamente autorizados pelo domínio, limpando identidade, versão, campos únicos, dados pessoais/protegidos e estado de ciclo de vida. Não dependa de `DeepCloneUtils`, `DuplicateDraftUtils` nem de um atributo `copyOnDuplicate` — esses não são contratos deste fluxo.
3. **Suporte estrutural e disponibilidade contextual são *fail-closed*:** suporte estrutural exige opt-in do serviço (`supportsDuplicateDraft() == true`) **e** mapping `POST` publicado. Disponibilidade contextual exige decisões afirmativas simultâneas de `create` (`COLLECTION`), `view` (`ITEM` da origem), `duplicate-draft` (`ITEM`) e regras da `@WorkflowAction`. Qualquer ausência, `null` ou erro nega a operação.
4. **O rascunho alimenta o formulário de `CREATE`, não um formulário paralelo:** `DraftDTO` é independente de `CreateDTO` (podendo deixar campos obrigatórios da criação como `null` para escolha deliberada), mas o consumidor sempre abre o formulário usando o **schema de request do `CREATE`** com o draft apenas como *seed* inicial.

---

## 3. Antes vs. Depois: clonagem ad hoc vs. preparo de rascunho canônico

### Antes (anti-pattern)

```java
// ANTI-PATTERN: clona e persiste imediatamente no clique, reutiliza entidade da origem com merge
@PostMapping("/{id}/clone")
@Transactional
public ContractResponseDTO cloneImmediately(@PathVariable Long id) {
    Contract source = repository.findById(id).orElseThrow();
    // 1. Não verifica disponibilidade de create COLLECTION + view ITEM + duplicate-draft ITEM
    // 2. Copia tudo por reflexão/clone, arrastando campos únicos, aprovações ou dados sensíveis
    // 3. Persiste antes da revisão humana -> cria registros órfãos se o usuário desistir
    Contract copy = deepClone(source);
    copy.setId(null);
    return mapper.toResponse(repository.save(copy));
}
```

### Depois (exemplo canônico compilável Java 21)

O exemplo abaixo compila com Java 21 e mostra o contrato neutro: `ContractCreateDTO` (request obrigatório do `POST /{resource}`), `ContractDraftDTO` (classe mutável explícita com `@DraftCleared` e `@Schema(nullable = true)` nos campos deixados em aberto) e a implementação da porta `DuplicateDraftResourceCommandService` por *allowlist*:

```java
package com.example.workforce.duplicatedraft;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.annotation.DraftCleared;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.service.base.DuplicateDraftResourceCommandService;

import java.math.BigDecimal;
import java.util.Map;

public final class DuplicateDraftAdoptionExample {

    private DuplicateDraftAdoptionExample() {
    }

    /** Origem persistida simplificada (entidade ou leitura autorizada). */
    public record ContractSource(
            Long id,
            String code,
            String title,
            Long departmentId,
            BigDecimal monthlyCeiling,
            boolean autoRenew,
            String approvalToken,
            String status
    ) {
    }

    /** Contrato do POST /{resource}: campos obrigatórios na confirmação final. */
    public record ContractCreateDTO(
            @NotBlank
            @Schema(description = "Código único do contrato no exercício vigente.")
            @UISchema(label = "Código do contrato")
            String code,

            @NotBlank
            @Schema(description = "Título executivo do contrato.")
            @UISchema(label = "Título")
            String title,

            @NotNull
            @Schema(description = "Unidade organizacional responsável.")
            @UISchema(label = "Unidade")
            Long departmentId,

            @NotNull
            @Schema(description = "Teto mensal autorizado.")
            @UISchema(label = "Teto mensal", controlType = FieldControlType.CURRENCY_INPUT)
            BigDecimal monthlyCeiling,

            @NotNull
            @Schema(description = "Indica se o contrato renova automaticamente ao término.")
            @UISchema(label = "Renovação automática")
            Boolean autoRenew
    ) {
    }

    /**
     * DraftDTO independente de CreateDTO: campos em aberto publicam nullable = true,
     * sem afrouxar a obrigatoriedade do POST final.
     */
    public static final class ContractDraftDTO {

        @DraftCleared
        @Schema(description = "Código único limpo para preenchimento manual no novo contrato.", nullable = true)
        @UISchema(label = "Código do contrato")
        private String code;

        @Schema(description = "Título sugerido a partir do contrato de origem.")
        @UISchema(label = "Título")
        private String title;

        @Schema(description = "Unidade organizacional copiada pela allowlist.")
        @UISchema(label = "Unidade")
        private Long departmentId;

        @Schema(description = "Teto mensal sugerido a partir da origem.")
        @UISchema(label = "Teto mensal", controlType = FieldControlType.CURRENCY_INPUT)
        private BigDecimal monthlyCeiling;

        @Schema(description = "Escolha booleana deixada em aberto para decisão explícita (null = não respondido; false = não renova).", nullable = true)
        @UISchema(label = "Renovação automática")
        private Boolean autoRenew;

        public String getCode() { return code; }
        public void setCode(String code) { this.code = code; }
        public String getTitle() { return title; }
        public void setTitle(String title) { this.title = title; }
        public Long getDepartmentId() { return departmentId; }
        public void setDepartmentId(Long departmentId) { this.departmentId = departmentId; }
        public BigDecimal getMonthlyCeiling() { return monthlyCeiling; }
        public void setMonthlyCeiling(BigDecimal monthlyCeiling) { this.monthlyCeiling = monthlyCeiling; }
        public Boolean getAutoRenew() { return autoRenew; }
        public void setAutoRenew(Boolean autoRenew) { this.autoRenew = autoRenew; }
    }

    /** Implementação da porta neutra por allowlist (sem persistência nem efeito colateral). */
    public static final class ContractDuplicateDraftCommand
            implements DuplicateDraftResourceCommandService<Long, ContractDraftDTO> {

        private final Map<Long, ContractSource> authorizedSources;

        public ContractDuplicateDraftCommand(Map<Long, ContractSource> authorizedSources) {
            this.authorizedSources = Map.copyOf(authorizedSources);
        }

        @Override
        public ContractDraftDTO duplicateDraft(Long sourceId) {
            ContractSource source = authorizedSources.get(sourceId);
            if (source == null || !"ACTIVE".equals(source.status())) {
                throw new IllegalArgumentException("Origem indisponível para preparo de rascunho.");
            }
            // Allowlist explícita: copia apenas campos de negócio elegíveis;
            // id, code, approvalToken e status nunca são copiados; autoRenew exige escolha deliberada.
            ContractDraftDTO draft = new ContractDraftDTO();
            draft.setCode(null);
            draft.setTitle(source.title());
            draft.setDepartmentId(source.departmentId());
            draft.setMonthlyCeiling(source.monthlyCeiling());
            draft.setAutoRenew(null);
            return draft;
        }
    }
}
```

> [!TIP]
> **Detalhe importante sobre `@DraftCleared` em runtime:** no servidor, `DuplicateDraftEndpointSupport.clearAnnotatedDraftFields(draft)` zera por reflexão apenas campos **não `static`, não `final` e não primitivos** anotados com `@DraftCleared`. Se você optar por um Java `record` imutável como `DraftDTO`, seus campos são `final` — portanto o serviço **deve** passar `null` explicitamente na *allowlist* (enquanto `@DraftCleared` continua publicando `x-ui.draftCleared = true` no schema OpenAPI para o runtime Angular `stripDraftClearedValues`).

### Wire-JSON real emitido por `POST /{resource}/{id}/duplicate-draft`

Quando o controller (`AbstractDuplicateDraftResourceController` ou `AbstractBulkGovernedDuplicateDraftResourceController`) prepara o rascunho com sucesso, retorna `HTTP 200 OK`, header `X-Data-Version` (quando disponível) e `RestApiResponse<DraftDTO>` (o link `_links.create` é incluído condicionalmente apenas quando `createAvailable(controller)` retorna `true` em `DuplicateDraftEndpointSupport`):

```json
{
  "status": "success",
  "message": "Request processed successfully.",
  "data": {
    "code": null,
    "title": "Serviços de sustentação em nuvem",
    "departmentId": 14,
    "monthlyCeiling": 45000.00,
    "autoRenew": null
  },
  "_links": {
    "self": {
      "href": "/api/workforce/contracts/1042"
    },
    "create": {
      "href": "/api/workforce/contracts"
    },
    "schema": [
      {
        "href": "/schemas/filtered?path=/api/workforce/contracts/{id}/duplicate-draft&operation=post&schemaType=request&idField=id&readOnly=false",
        "templated": true
      },
      {
        "href": "/schemas/filtered?path=/api/workforce/contracts/{id}/duplicate-draft&operation=post&schemaType=response&idField=id&readOnly=false",
        "templated": true
      }
    ]
  },
  "timestamp": "2026-12-19T14:30:00"
}
```

| Aspecto | Antes (clonagem ad hoc) | Depois (`duplicate-draft` canônico) |
|---|---|---|
| **Persistência no clique** | Cria registro órfão e reserva chave antes da hora | Zero escrita; descarte sem endpoint de cancelamento |
| **Política de cópia** | Reflexão/clone ou lógica duplicada no frontend | *Allowlist* explícita no backend + `@DraftCleared` |
| **Disponibilidade** | Checagem parcial ou inferida de botão | 3 decisões afirmativas (`create` + `view` + `duplicate-draft`) *fail-closed* |
| **Formulário de criação** | Diverge do `CREATE` ou ignora nulabilidade | Usa schema de request do `POST /{resource}` com *seed* efêmero *single-use* |
| **Corrida de unicidade** | Consulta prévia com *race condition* ou `merge` | Persistência de entidade nova + `409 DATA_INTEGRITY_VIOLATION` |

---

## 4. Contrato neutro, suporte estrutural, disponibilidade e runtime Angular

### Hierarquia opt-in no backend

- **`AbstractDuplicateDraftResourceController<ResponseDTO, ID, FD, CreateDTO, UpdateDTO, DraftDTO>`** estende `AbstractResourceController` e publica `POST /{id}/duplicate-draft`.
- **`AbstractBulkGovernedDuplicateDraftResourceController<ResponseDTO, ID, FD, CreateDTO, UpdateDTO, DraftDTO>`** estende `AbstractBulkGovernedResourceController`, combinando operações em lote governadas com o preparo de rascunho.
- **`DuplicateDraftResourceService<ResponseDTO, ID, FD, CreateDTO, UpdateDTO, DraftDTO>`** agrega `BaseResourceService` e `DuplicateDraftResourceCommandService<ID, DraftDTO>`. O serviço pode usar JPA ou delegar para um adaptador externo sem herdar JPA.
- **Por que manter `@WorkflowAction(id = "duplicate-draft")`:** a base declara `@WorkflowAction(id = "duplicate-draft", scope = ActionScope.ITEM, ...)` para discovery unificado em `/schemas/actions` e `/{id}/actions`. Essa annotation **não** torna o preparo persistente e **não** deve ser removida por confusão terminológica com *deep clone* transacional (`1:N`), que deve ser modelado como outra `@WorkflowAction` própria.

### Suporte estrutural vs. disponibilidade contextual

- **Suporte estrutural:** exige simultaneamente `POST /{resource}/{id}/duplicate-draft` publicado no OpenAPI **e** `ResourceStructuralCapabilities.duplicateDraft() == true` (derivado de `DuplicateDraftResourceCommandService.supportsDuplicateDraft()`). Se `supportsDuplicateDraft()` retornar `false`, o endpoint responde `HTTP 404 Not Found` antes de preparar qualquer rascunho. Consulte [suporte estrutural](../technical/DUPLICATE-DRAFT-STRUCTURAL-SUPPORT.md).
- **Disponibilidade contextual (*fail-closed*):** exige decisões afirmativas de:
  1. `create` no escopo `COLLECTION`;
  2. `view` no escopo `ITEM` para a origem;
  3. `duplicate-draft` no escopo `ITEM` para a origem;
  4. regras declaradas na `@WorkflowAction`.
- Ausência de `CapabilityService`, resposta `null` do provider ou exceção na composição **jamais** autorizam a duplicação — o link `_links['duplicate-draft']` é omitido e a chamada direta retorna `HTTP 403 Forbidden` com razão pública genérica `duplicate-draft-unavailable`.
- `capabilities`, catálogo contextual (`/{id}/actions`), `_links` e execução concordam sob o mesmo `ResourceStateSnapshotScope`, **sem** transformar o discovery em substituto da autorização efetiva do host. Consulte [disponibilidade](../technical/DUPLICATE-DRAFT-AVAILABILITY.md).

### Comportamento canônico no Angular (`@praxisui/crud` + `@praxisui/dynamic-form`)

- O owner no frontend é `@praxisui/crud`: ele segue `_links['duplicate-draft']`, prepara uma única abertura e repassa um *seed* independente ao `@praxisui/dynamic-form`.
- Um objeto `initialValue` em modo `CREATE` — inclusive `{}` — suprime defaults omitidos mesmo em *rebuild*; sem objeto *seed*, o `CREATE` ordinário mantém seus defaults normais.
- A UI **não** copia a política de limpeza do backend para o TypeScript nem abre formulário vazio quando o preparo falha.
- `CREATE` com *seed* em modo rota exige `createCrudFormRoute` (`edit`/`view` do host mantêm seu fluxo normal de leitura).
- O handoff privado entre preparo do rascunho e formulário é **efêmero e *single-use***, sem nunca serializar o payload em URL, `history` ou `localStorage`/`sessionStorage`.

---

## 5. Decisão de domínio, schema do rascunho e criação final (`POST`)

O dono do contrato é o `praxis-metadata-starter`, mas **uma capacidade estrutural ou um botão legado não substitui a decisão de domínio**. Antes de adotar `duplicate-draft` em um recurso, documente e aprove:

1. Quais campos entram na *allowlist* de sugestão;
2. Quais campos são limpos (identidade, versão, chaves únicas, aprovações, dados pessoais/sensíveis);
3. Quais defaults deliberados se aplicam;
4. Quais estados de origem permitem duplicação;
5. Qual escopo/tenant e quais authorities autorizam leitura da origem e criação do novo item.

### Regras de schema (`DraftDTO` vs. `CreateDTO`)

- **Nulabilidade independente:** `DraftDTO` não precisa se chamar `DuplicateDraftDTO` nem reutilizar o `CreateDTO` obrigatório. Quando o preparo deixa campos em aberto, publique `@Schema(nullable = true)` no `DraftDTO` **sem** tornar opcional o que é obrigatório no `CreateDTO` do `POST` final.
- **Escolha booleana deliberada:** `null` pode representar ausência de resposta enquanto `false` explícito continua sendo resposta válida — mas não universalize esse default; ele depende da decisão de domínio.
- **Sem marcador privado de origem:** nunca inclua um campo oculto de origem no draft para afrouxar regras de validação no `POST` final.
- **Apresentação como contrato público:** metadados de apresentação no schema de resposta do `DraftDTO` também fazem parte do contrato público (controles, fontes e tipos deliberados). Compare o schema materializado do draft com o do `CREATE` para detectar inferências incorretas preservando a diferença de nulabilidade — e continue renderizando o formulário a partir do schema de **request do `CREATE`**, nunca gerando um segundo formulário a partir do schema de resposta do draft.
- **Validação de entrada na fronteira HTTP:** valide contexto malformado na fronteira HTTP apropriada sem reinterpretá-lo como decisão de negócio.

### Criação final (`POST /{resource}`) e conflitos de unicidade

- Como o preparo **não** reserva identidade, duas requisições concorrentes podem submeter a mesma chave única no `POST` final. Deixe a constraint de unicidade do banco decidir a corrida: o tratamento canônico devolve `HTTP 409 Conflict`, envelope `failure` e código `DATA_INTEGRITY_VIOLATION` (sem vazar SQL, valores ou nome de constraint).
- Para recursos com **chave atribuída** e `@Version` nullable em JPA, preserve a versão inicial nula para que o Spring Data reconheça a entidade como nova — **nunca** use `merge` de uma cópia da origem como inclusão. Uma consulta prévia de existência não elimina corrida nem substitui a detecção determinística de entidade nova.

---

## 6. Provas exigidas para aceite da adoção

Nenhuma adoção de `duplicate-draft` deve ser considerada pronta sem cobrir estes quatro grupos de testes:

| Grupo de prova | O que deve ser provado de forma determinística | Armadilhas que invalidam o teste |
|---|---|---|
| **1. *Allowlist*, negações e sigilo de estado** | Compare campos sugeridos, limpos e não autorizados a partir de uma origem rica; prove negações para origem inexistente, inacessível, estado proibido e escopo negado sem vazar dados. | Em discovery, verificar negação sem antes validar status HTTP e estrutura JSON (campo ausente ≠ `false`; envelope de erro não prova ausência de link). Testar sigilo de estado buscando uma palavra que a fixture nem contém em vez de inspecionar os metadados reais da decisão. |
| **2. Ausência absoluta de persistência e *flush*** | Demonstre ausência de escrita, reserva de chave, mudança de versão e registros de auditoria/ledger — **incluindo** o cenário em que o contexto de persistência chamador já possui alterações pendentes. | Assumir que `@Transactional(readOnly = true)` ou ausência de `save(...)` no método, isoladamente, provam ausência de *flush*. |
| **3. Revalidação integral no `POST` final e entidade nova** | Revalide autorização, identidade, invariantes e campos protegidos no `POST /{resource}`. Derive as expectativas da configuração real de desserialização e do catálogo contextual; teste cada propriedade desconhecida separadamente e isole campos ignorados pelo DTO. Com chave atribuída, combine prova determinística de detecção de entidade nova + concorrência HTTP + `409` estruturado + leitura posterior sem *overwrite*. | Preparar fixture inválida que falha na validação obrigatória antes de alcançar a guarda de domínio (e acreditar que a guarda de domínio foi testada), ou relaxar configuração/catálogo para satisfazer a fixture. |
| **4. Concordância entre discovery e execução** | Prove que `capabilities`, `_links['duplicate-draft']`, catálogo `/{id}/actions` e guardas efetivas do serviço concordam no contexto autenticado. | Afrouxar validação ou catalogação nos testes para fazer dados de exemplo passarem. |

---

## 7. Quando usar `duplicate-draft` vs. Deep Clone vs. Create ordinário

| Cenário | Mecanismo canônico | Motivo |
|---|---|---|
| **Usuário quer abrir um formulário pré-preenchido a partir de um registro existente, revisar e só então salvar** | **`duplicate-draft`** (`AbstractDuplicateDraftResourceController` + `POST /{id}/duplicate-draft`) | Fluxo não persistente, descarte limpo, *allowlist* no backend e revalidação integral no `POST` final. |
| **Recurso precisa de operações em lote governadas E duplicação assistida** | **`AbstractBulkGovernedDuplicateDraftResourceController`** | Combina a hierarquia bulk governada com o endpoint opt-in `duplicate-draft`. |
| **Operação de negócio precisa clonar atomicamente um agregado inteiro e coleções filhas `1:N` no banco** | **`@WorkflowAction` dedicada** (comando transacional próprio, ex.: `POST /{id}/actions/clone-structure`) | Envolve escrita transacional, `If-Match`/`Idempotency-Key` e guardas próprias de clonagem profunda. |
| **Criação padrão a partir de defaults limpos** | **`POST /{resource}` ordinário** (sem `initialValue` de seed) | Mantém os defaults nativos do schema de criação sem etapa prévia. |

---

## 8. Checklist de revisão de PR e fronteira de responsabilidades

### Checklist objetivo para revisão de PR

- [ ] A decisão de domínio (allowlist, campos limpos, defaults, estados permitidos, escopo e autorização) está registrada antes do código?
- [ ] O Controller estende `AbstractDuplicateDraftResourceController` (ou `AbstractBulkGovernedDuplicateDraftResourceController`) e o serviço implementa `DuplicateDraftResourceService`?
- [ ] `DraftDTO` é explícito, independente de `CreateDTO`, publica `@Schema(nullable = true)` nos campos em aberto e limpa campos `@DraftCleared` (manualmente na allowlist caso seja `record` imutável)?
- [ ] A annotation `@WorkflowAction(id = "duplicate-draft")` da base foi preservada sem confundir o fluxo com deep clone?
- [ ] `duplicateDraft(sourceId)` não persiste, não reserva chave, não altera a origem e não dispara *flush* mesmo com contexto chamador sujo?
- [ ] O `POST /{resource}` final revalida autorização, regras e unicidade (`409 DATA_INTEGRITY_VIOLATION`), sem `merge` de cópia da origem?
- [ ] `capabilities`, `/{id}/actions`, `_links['duplicate-draft']` e as guardas do serviço concordam no contexto autenticado?

### O que o starter garante automaticamente vs. o que depende do host

| Responsabilidade | Starter (`praxis-metadata-starter` / `@praxisui/crud`) | Host (aplicação corporativa) |
|---|---|---|
| **Publicação opt-in do endpoint `POST /{id}/duplicate-draft` e `@WorkflowAction` de discovery** | Garante em `AbstractDuplicateDraftResourceController` e `AbstractBulkGovernedDuplicateDraftResourceController`. | Escolher o controller opt-in somente nos recursos que realmente adotam o fluxo. |
| **Composição *fail-closed* de `create` + `view` + `duplicate-draft` (`404`/`403`)** | Garante em `DuplicateDraftEndpointSupport` e `ResourceOperationAvailabilityEvaluator`. | Configurar `CapabilityService`, providers reais e regras de estado sem fallbacks permissivos. |
| **Limpeza automática de campos `@DraftCleared` não-`final`/não-primitivos e publicação de `x-ui.draftCleared`** | Garante em `DuplicateDraftEndpointSupport` + `stripDraftClearedValues` no Angular. | Implementar a *allowlist* em `duplicateDraft(sourceId)` (e zerar campos explicitamente em `record`s). |
| **Handoff efêmero *single-use* do seed para o formulário de `CREATE` no Angular** | Garante em `@praxisui/crud` + `@praxisui/dynamic-form`. | Usar `createCrudFormRoute` em rotas de criação com seed e não replicar política de cópia na UI. |
| **Não persistência, isolamento de origem/escopo e revalidação no `POST` final** | Trata `409 DATA_INTEGRITY_VIOLATION` no `GlobalExceptionHandler`. | **Obrigatório no host:** provar ausência de escrita/flush, sigilo de origem/estado e revalidação completa no `POST`. |

---

## 9. Glossário

| Termo | Definição prática |
|---|---|
| **Allowlist de cópia** | Lista explícita no serviço Java dos poucos campos de negócio elegíveis para sugestão no `DraftDTO`; tudo o que fica fora (identidade, versão, chaves únicas, aprovações, dados protegidos) é excluído por padrão. |
| **Suporte estrutural (`duplicateDraft()`)** | Capacidade estática derivada do opt-in do serviço (`supportsDuplicateDraft() == true`) combinado com a presença do mapping `POST /{resource}/{id}/duplicate-draft` no OpenAPI. |
| **Seed efêmero *single-use*** | Objeto `initialValue` passado em memória por `@praxisui/crud` ao formulário de `CREATE` apenas para aquela abertura, sem gravar payload em URL, `history` ou `localStorage`. |
| **Chave atribuída (*assigned ID*)** | Identificador definido pelo domínio ou cliente em vez de gerado pelo banco, exigindo atenção extra para que o JPA trate o novo registro como `INSERT` (e nunca `merge` sobre a origem). |
| **Deep clone transacional** | Comando de negócio separado (`@WorkflowAction`) que persiste atomicamente uma cópia de um agregado inteiro com suas coleções filhas `1:N` — distinto de `duplicate-draft`. |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Nota Técnica: Suporte Estrutural de `duplicate-draft`](../technical/DUPLICATE-DRAFT-STRUCTURAL-SUPPORT.md) — derivação de `ResourceStructuralCapabilities` e conflitos `409`;
- [Nota Técnica: Disponibilidade de `duplicate-draft`](../technical/DUPLICATE-DRAFT-AVAILABILITY.md) — composição de disponibilidade e wiring do `ActionCatalogService`;
- [Guia 02 — Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md) — hierarquia de controllers e contratos canônicos;
- [Core Resource Service, Exportação e Comandos Versionados](CORE-RESOURCE-SERVICE.md) — ciclo de serviço, autorização e comandos versionados;
- [Adoção de Disponibilidade Corporativa](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `ResourceStateSnapshotScope` e avaliação contextual;
- [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md) · [Hub de Conceitos Fundamentais](../concepts/index.md).

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **HTTP, Contratos e Hipermídia:** [RFC 9110 — HTTP Semantics (`POST`, `200`, `403`, `404`, `409`)](https://datatracker.ietf.org/doc/html/rfc9110) · [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) (nota: `@Schema(nullable = true)` segue OpenAPI 3.0.x; em OpenAPI 3.1 o equivalente é `types = {"string", "null"}`) · [Richardson Maturity Model / HATEOAS (`_links`, `templated`)](https://martinfowler.com/articles/richardsonMaturityModel.html)
- **Validação e Segurança:** [Jakarta Bean Validation 3.0](https://jakarta.ee/specifications/bean-validation/) · [CWE-209 — Generation of Error Message Containing Sensitive Information](https://cwe.mitre.org/data/definitions/209.html) / [OWASP API Security Top 10](https://owasp.org/API-Security/)
