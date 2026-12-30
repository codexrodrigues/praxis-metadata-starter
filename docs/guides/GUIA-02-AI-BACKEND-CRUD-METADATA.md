# Guia 02 — IA Backend: Recurso Semântico Metadata-Driven no Core Atual

> **Autoria de caminhos:** centralize caminhos reutilizados em constantes de compilação do `ApiPaths` do host (controllers, DTOs/FilterDTOs, comandos e registro de fontes); não espalhe URLs de lookup pelo código. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).

## Por que este guia existe (e o que muda em relação a um CRUD comum)

Em uma API REST tradicional, o backend entrega endpoints JSON simples e deixa que cada tela Angular, integração externa ou agente de IA descubra por conta própria — ou duplique no código — rótulos, máscaras, filtros disponíveis, regras de permissão, ações válidas por estado e controle de edição simultânea.

Na **Praxis Platform**, um recurso backend é **semanticamente orientado (*resource-oriented*) e dirigido a metadados (*metadata-driven*)**: você descreve o recurso, suas regras, ações, dados e políticas **uma única vez** no backend Java sobre padrões abertos da indústria ([OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3) e [JSON Schema](https://json-schema.org/)), e o `praxis-metadata-starter` publica automaticamente tudo o que é necessário para que **interfaces tradicionais (`@praxisui/*`)**, **interfaces generativas**, **agentes de IA** e **integrações corporativas** operem o recurso com segurança e previsibilidade.

| Dimensão | CRUD Spring Boot tradicional | Recurso Semântico na Praxis Platform |
| --- | --- | --- |
| **Fonte da verdade** | Backend cuida só do banco; UI reescreve labels, validações e filtros no TypeScript | Backend publica **OpenAPI + `x-ui` + catálogos** como fonte única da verdade |
| **Descoberta de tela e ações** | Frontend assume rotas e botões fixos (`hardcoded`) | `/schemas/filtered`, `/schemas/surfaces`, `/schemas/actions` e `/capabilities` informam o que renderizar e o que o usuário pode executar agora |
| **Evolução de URLs e regras** | Renomear uma URL quebra permissões, favoritos e prompts de IA | `resourceKey` lógico estável desacopla a identidade do recurso da rota HTTP |
| **Uso por LLMs e Agentes** | IA precisa adivinhar payloads e fluxos a partir de código ou texto solto | IA lê contratos autodescritivos, fatos computados (`/schemas/domain`) e pré-condições declaradas |

```mermaid
flowchart LR
    A["Entidade JPA + 4 DTOs + Annotations Java"] --> B["praxis-metadata-starter"]
    B --> C["OpenAPI 3.0 + x-ui + /schemas/* + /capabilities"]
    C --> D["Frontend Angular (@praxisui/*)"]
    C --> E["Praxis Cockpit (/praxis/cockpit)"]
    C --> F["Agentes de IA e LLMs (MCP / A2UI)"]
    C --> G["Integrações HTTP Corporativas"]
```

Este guia foca o cenário mais frequente do dia a dia: a aplicação Spring Boot já existe (ver [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)) e você — ou uma LLM — precisa adicionar um novo recurso completo no baseline atual sem gerar código esquelético ou fora do padrão. Para entender a filosofia de padrões abertos por trás da arquitetura, veja também [Metadata-driven e Backend-agnostic](../concepts/metadata-driven-backend-agnostic.md).

## Como ler este guia

| Se você precisa... | Vá direto para |
| --- | --- |
| Preparar as 7 informações iniciais e entender a ordem das camadas | [1. Entrada mínima e protocolo de geração](#1-entrada-mínima-e-protocolo-de-geração) |
| Entender a diferença entre rota HTTP (`resourcePath`) e identidade lógica (`resourceKey`) | [2. Semântica obrigatória de `resourceKey`](#2-semântica-obrigatória-de-resourcekey) |
| Separar os 4 DTOs canônicos (segurança, validação) e planejar os 20 Pilares | [3. Estrutura de arquivos e DTOs canônicos](#3-estrutura-de-arquivos-e-dtos-canônicos) |
| Criar o repository e escolher entre ID simples e `@EmbeddedId` (`CompositeResourceId`) | [4. Repository e chaves primárias (simples vs. composta)](#4-repository-e-chaves-primárias-simples-vs-composta) |
| Implementar `ResourceMapper`, `Service` (mutável ou read-only) e `Controller` | [5. Mapper, Service e Controller canônicos](#5-mapper-service-e-controller-canônicos) |
| Saber quando ir além das operações canônicas com `@ResourceIntent`, `@UiSurface` e `@WorkflowAction` | [6. Evoluindo com `@ResourceIntent`, `@UiSurface` e `@WorkflowAction`](#6-evoluindo-com-resourceintent-uisurface-e-workflowaction) |
| Conferir e entender os ~30 endpoints herdados automaticamente | [7. Endpoints expostos pelo recurso](#7-endpoints-expostos-pelo-recurso) |
| Evitar perda de alterações simultâneas com `@Version`, `ETag` e `If-Match` | [8. Concorrência otimista (`@Version` e `VersionedCreateUpdateResourceService`)](#8-concorrência-otimista-version-e-versionedcreateupdateresourceservice) |
| Adicionar campos por cliente (`@CustomFields`), fatos (`/schemas/domain`) e simulações reativas | [9. Extensibilidade multi-tenant, fatos e determinações reativas](#9-extensibilidade-multi-tenant-fatos-e-determinações-reativas) |
| Evitar antipadrões, copiar o prompt pronto, revisar o checklist e consultar RFCs | [10. Antipadrões, prompt recomendado e checklist](#10-antipadrões-prompt-recomendado-e-checklist) |

---

## 1. Entrada mínima e protocolo de geração

### O que é e por que importa

Antes de escrever a primeira classe — ou antes de pedir para uma LLM gerar o recurso — você precisa definir o **contrato mínimo de partida**. Sem essas definições iniciais, tanto desenvolvedores quanto LLMs costumam improvisar nomes de pacotes, misturar rotas de API com identidades semânticas ou gerar DTOs incompletos que não compilam entre si.

### As 7 informações mínimas antes de começar

1. **Entidade JPA (ou estrutura equivalente):** a classe que representa a tabela ou visão no banco de dados (ela ancora tipos, relacionamentos e nomes reais de domínio).
2. **Tipo do ID (`Long`, `UUID`, `String` ou `@EmbeddedId` implementando `CompositeResourceId`):** define como o registro é endereçado em URLs, queries e seleções na interface (`CompositeResourceId` é a interface do starter para chave primária composta por múltiplas colunas — ver [Seção 4](#4-repository-e-chaves-primárias-simples-vs-composta)).
3. **`resourcePath` (centralizado no `ApiPaths` do host):** a rota HTTP operacional onde o recurso responde (ex.: `/api/human-resources/employees`).
4. **`resourceKey` semântico:** a identidade lógica estável do recurso na plataforma (ex.: `human-resources.employees`).
5. **Grupo OpenAPI (`@ApiGroup`):** o nome do agrupamento lógico usado pelo Springdoc OpenAPI (Swagger) para organizar endpoints e gerar documentação filtrada por módulo.
6. **Pacote base do módulo:** o namespace Java que garante organização modular (*Separation of Concerns*).
7. **Perfil de mutabilidade:** define se o recurso permite **ciclo de vida completo** (criar, consultar, atualizar e excluir), **criação/edição sem exclusão** ou se é **somente leitura** (*read-only*, ideal para views analíticas e relatórios).

Exemplo de entrada:

```text
Gere um recurso metadata-driven canônico.

Entrada:
- Entidade: src/main/java/com/example/hr/entity/Employee.java
- ID: Long
- Resource path: /api/human-resources/employees (ApiPaths.HumanResources.EMPLOYEES)
- Resource key: human-resources.employees
- Api group: human-resources
- Pacote base: com.example.hr.employee
- Recurso mutável: sim
```

### Protocolo ordenado de geração (e por que a ordem importa)

A Praxis segue a arquitetura clássica em camadas (*Layered Architecture*): cada camada depende apenas das camadas imediatamente abaixo dela. Peça explicitamente para a LLM (ou siga manualmente) gerar os artefatos nesta ordem:

```text
1. DTOs (contrato externo)
   └── 2. Repository (acesso a dados)
          └── 3. Mapper (tradução Entidade <-> DTO)
                 └── 4. Service (regras, stats, concorrência)
                        └── 5. Controller (borda HTTP e discovery)
                               └── 6. Camada Semântica (@ResourceIntent, @UiSurface, @WorkflowAction, determinações)
```

1. **DTOs** (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`).
2. **Repository** (`extends BaseResourceRepository<E, ID>`).
3. **Mapper** (`implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`).
4. **Service** (`extends AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>` ou `AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>`).
5. **Controller** (`extends AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>`, `AbstractCreateUpdateResourceController` ou `AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>`).
6. Somente depois, **`@ResourceIntent`**, **`@UiSurface`**, **`@WorkflowAction`** e determinações reativas.

**Por que seguir essa ordem?** Ela evita os dois erros de compilação mais comuns: controllers referenciando tipos ainda inexistentes e services gerados com ordem trocada de parâmetros genéricos ou sem um `ResourceMapper` compatível.

---

## 2. Semântica obrigatória de `resourceKey`

### O que é e qual problema resolve

Um erro clássico em APIs REST é usar a URL HTTP como identificador eterno do recurso. Na vida real de uma aplicação corporativa, URLs mudam (por exemplo, ao padronizar `/api/v1/funcionarios` para `/api/human-resources/employees`). Se regras, permissões, preferências salvas de tela do usuário (persistidas pelo `praxis-config-starter` na tabela `ui_user_config`) e ferramentas de agentes de IA estiverem amarradas à URL antiga, tudo quebra na refatoração.

Na arquitetura web ([RFC 3986 — Uniform Resource Identifier](https://datatracker.ietf.org/doc/html/rfc3986)), existe uma separação clara entre **localização de transporte** e **identidade lógica**:

- **`resourcePath`** é o **endereço HTTP operacional** (ex.: `/api/human-resources/employees`) — onde o cliente envia a requisição hoje.
- **`resourceKey`** é a **identidade semântica estável** do recurso (ex.: `human-resources.employees`) — o nome lógico pelo qual a plataforma reconhece aquele conceito de negócio ao longo do tempo.

> **Regra de ouro:** não trate `resourceKey` como espelho cosmético da URL. Se o recurso continua semanticamente o mesmo, **preserve o `resourceKey`** mesmo que a URL operacional mude.

### Onde o `resourceKey` conecta toda a plataforma

| Superfície publicada | Papel no fluxo da aplicação e papel do `resourceKey` |
| --- | --- |
| `/schemas/filtered` | Contrato estrutural canônico dos campos (`x-ui`), usado por formulários, tabelas e filtros do `@praxisui/*`. |
| `/schemas/catalog` | Catálogo documental de recursos para descoberta geral (não substitui `/schemas/filtered`). |
| `/schemas/domain` | Catálogo semântico de negócio: ancora conceitos, governança LGPD e herda o dono em `@ResourceFact`. |
| `/schemas/surfaces` | Indexa por `resourceKey` as experiências declaradas com `@UiSurface` (formulários parciais, visões 360°, coleções filhas). |
| `/schemas/actions` | Indexa por `resourceKey` os comandos explícitos de negócio anotados com `@WorkflowAction`. |
| `/{resource}/capabilities` e `/{resource}/{id}/capabilities` | Compõe snapshots contextuais informando o que pode ser executado no recurso ou em um item específico naquele instante. |

**Aprofundamento:** [Self-describing APIs](../concepts/self-describing-apis.md).

---

## 3. Estrutura de arquivos e DTOs canônicos

### Arquivos mínimos do recurso

```text
src/main/java/{base-package}/
|-- dto/
|   |-- {Resource}ResponseDTO.java
|   |-- Create{Resource}DTO.java
|   |-- Update{Resource}DTO.java
|   `-- filter/
|       `-- {Resource}FilterDTO.java
|-- mapper/
|   `-- {Resource}Mapper.java
|-- repository/
|   `-- {Resource}Repository.java
|-- service/
|   `-- {Resource}Service.java
`-- controller/
    `-- {Resource}Controller.java
```

Para recursos *read-only*, remova `Create{Resource}DTO` e `Update{Resource}DTO`.

### Por que nunca reutilizar um único DTO para leitura e escrita?

O uso de **DTOs (*Data Transfer Objects*)**, padrão clássico catalogado por [Martin Fowler em PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html) combinado à separação entre consulta e comando ([CQRS / CQS](https://martinfowler.com/bliki/CQRS.html)), resolve três riscos críticos na Praxis Platform:

1. **Segurança (*Mass Assignment* / BOPLA):** na [OWASP API Security Top 10 (API3:2023 — Broken Object Property Level Authorization)](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/), uma das falhas mais graves ocorre quando o mesmo objeto exibido na tela é aceito no `PUT` ou `POST`, permitindo que um atacante envie campos como `status = "APPROVED"` ou `salary` no JSON. Separar `ResponseDTO` de `CreateDTO`/`UpdateDTO` fecha essa porta na compilação.
2. **Validações distintas por momento de vida:** um campo obrigatório no cadastro inicial (`CreateDTO`, ex.: `cpf`) pode ser imutável na edição (`UpdateDTO`), e uma busca (`FilterDTO`) precisa de faixas (`BETWEEN`) e listas (`IN`) em vez de um valor escalar único.
3. **Desacoplamento da entidade JPA:** a estrutura da tabela no banco pode evoluir sem vazar colunas internas ou quebrar clientes HTTP existentes.

### Papel de cada um dos quatro DTOs canônicos

- **`{Resource}ResponseDTO` (Leitura):** contrato devolvido em consultas e respostas de gravação. Carrega `@Schema` de negócio em PT-BR ([OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)), `@UISchema` (grupos visuais, ícones Material em `snake_case` minúsculo, presets, `optionItems`/`optionEnum`), `@DomainGovernance` (classificação LGPD/sensibilidade e regras de exportação/IA) e exposição explícita do campo `id`.
- **`Create{Resource}DTO` (Criação — `POST`):** declara `@JsonIgnoreProperties({"id"})` (impede que o cliente tente injetar ou forjar um ID na criação) e restrições reais de [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/) (`@NotBlank`, `@NotNull`, `@Size`, `@Positive` e `@Valid` em objetos/coleções aninhados; o `@RequestBody` herdado no controller base já aplica `@Valid` automaticamente).
- **`Update{Resource}DTO` (Atualização geral — `PUT`):** declara `@JsonIgnoreProperties({"id"})` e contém **apenas** os atributos editáveis via atualização cadastral comum. Atributos controlados por transições de estado (como `status`, `approvedAt`, `canceledBy`) ficam fora do `UpdateDTO` genérico e mudam apenas por `@ResourceIntent` ou `@WorkflowAction`.
- **`{Resource}FilterDTO` (Pesquisa — `POST /filter`):** implementa `GenericFilterDTO` e declara predicados reais de consulta com `@Filterable` (`LIKE`, `EQUAL`, `IN`, `BETWEEN`, `IN_LAST_DAYS`, etc.), `@UISchema` e `@Schema`.

A entidade JPA orienta nomes, tipos e relacionamentos, mas não deve ser copiada mecanicamente para o contrato público: resolva primeiro o que pertence a leitura, criação, atualização, filtros e discovery, e materialize a fronteira via `ResourceMapper` (manual ou MapStruct).

### Profundidade funcional e entrega progressiva (Blueprint de 20 Pilares em 3 Fases)

Um erro comum ao usar IA para gerar recursos corporativos é receber **telas esqueléticas**: o sistema amputa 70%–80% das colunas da entidade e entrega filtros com 2 ou 3 campos, forçando retrabalho manual depois. Ao mesmo tempo, tentar gerar todas as regras avançadas de uma só vez gera código superficial.

A solução canônica da Praxis é dividir o recurso em **3 fases verticais de profundidade 100%** (detalhadas no [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md), também embarcado no `.jar` em `META-INF/praxis/AI-RESOURCE-BLUEPRINT.md`):

- Organizar os campos por grupos de UX (`@UISchema(group = ...)`), mantendo **5 a 10 colunas visíveis** na grade principal e ocultando as secundárias apenas da tabela com `tableHidden = true` (sem removê-las do formulário ou da ficha 360°);
- Proteger atributos controlados por estado com `readOnly = true` no `ResponseDTO` (e fora do `UpdateDTO` genérico) e aplicar `@DomainGovernance`.

| Fase | Objetivo de negócio e UX | Foco principal |
| --- | --- | --- |
| **Fase 1 — Fundação completa e UX rica** | Expor 100% das colunas de negócio com legibilidade editorial, cartões Quick View 360°, lookups completos, filtros ricos e governança LGPD | Dados, DTOs, `@UISchema`, governança, identidade, lookups e matriz de filtros |
| **Fase 2 — Fluxos, lote, fatos e analytics** | Habilitar ciclo de vida com concorrência, edição parcial, edição em lote segura, fatos derivados, gráficos/KPIs e exportação governada | `@UiSurface`, `@ResourceIntent`, `@WorkflowAction`, bulking, `@ResourceFact`, analytics e exportação |
| **Fase 3 — Regras, reatividade e prova estática** | Garantir regras determinísticas no servidor, simulações em tempo real no formulário e blindagem automatizada contra regressões | Invariantes, `@ReactiveDetermination`, `praxis-rules-engine`, ordenação, cockpit e gates JUnit |

Detalhamento dos mecanismos Praxis por fase:

- **Fase 1:**
  - *UX e apresentação:* 100% das colunas de negócio nos DTOs; `@UISchema` com `label` curto (≤ 36 caracteres, sem ponto final); annotations tipadas (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`); `@TableView` e `@FormLayout`; `@MicroVisualization` + `@Threshold`.
  - *Governança:* `@DomainGovernance` + `_fieldAccess` / `ResourceGovernanceInterceptor`.
  - *Identidade & Quick View 360°:* `@ResourceIdentity` completo (`subtitleField`, `metadataFields`); Quick View 360° (`quickViewVisible`/`quickViewOrder` em 4 a 8 campos + `@ResourceReference` com `previewSurfaceId` no título e nas FKs).
  - *Lookups & Filtros:* `EntityLookupDescriptor` rico (`LookupSelectionPolicy`, `LookupDetailDescriptor`, `LookupDisplayDescriptor`, `LookupFilteringDescriptor`, `dependsOn`/`dependencyFilterMap`); `FilterDTO` exaustivo + `@QuickFilter` (mínimo 2 por `@ApiResource` com `@FilterCriterion` tipado) + `ResourceFilterAccessScope`.
- **Fase 2:**
  - *Superfícies & Intents:* `@UiSurface` (`READ_PROJECTION` para Quick View 360° e coleções filhas com `relatedChildResourceKey`, `PARTIAL_FORM` e `VIEW`); `@ResourceIntent` (`PATCH`).
  - *Ações & Lote:* `@WorkflowAction` com `If-Match`/`Idempotency-Key`; operações em lote governadas (`@BulkEditable`, `@BulkResourceOperations`, `@BulkOperation` para `UNIFORM_UPDATE`, `PER_ITEM_UPDATE` e `DOMAIN_COMMAND`, com guarda *fail-closed* via `BulkAuthorizationGuard`).
  - *Fatos, Analytics & Exportação:* `@ResourceFact`; analytics (`StatsFieldRegistry` + `@UiAnalytics`/`@AnalyticsProjection`) e `CollectionExport` (`CSV`/`JSON`/`EXCEL` com `CollectionExportFieldPresentation`).
- **Fase 3:**
  - *Regras & Reatividade:* invariantes de negócio transacionais (`409`/`422`); determinações reativas (`@ReactiveDetermination` / `ReactiveDeterminationDefinitionProvider` com `ReactiveDeterminationTriggerMode` e `ReactiveDeterminationFormMode`); integração com `praxis-rules-engine`.
  - *Ordenação, Cockpit & Gates:* `ResourceSortRegistry` (*fail-closed* para `?sort=`); `/praxis/cockpit`; orçamento N+1; e Gate JUnit Nativo (`SemanticMetadataReviewer` incluindo `reviewSortContract`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `FilterableIndexAdvisor` e `OptionSourcePublicationInventory`).

**Aprofundamento:** [Data, Governance & UI Schema](../concepts/ui-schema-vs-data-schema.md) e [`@UISchema`, Annotations Tipadas e `x-ui`](../concepts/ui-schema.md).

---

## 4. Repository e chaves primárias (simples vs. composta)

### O que é e por que existe

O **Repository** (padrão *Repository* de [Martin Fowler, PoEAA](https://martinfowler.com/eaaCatalog/repository.html)) isola a lógica de acesso ao banco de dados. Na Praxis, estender `BaseResourceRepository<E, ID>` sobre o [Spring Data JPA](https://docs.spring.io/spring-data/jpa/reference/) fornece automaticamente suporte a consultas tipadas dinâmicas (`JpaSpecificationExecutor`), ordenação segura e paginação compatível com `AbstractBaseResourceService` e `AbstractReadOnlyResourceService`.

### Repository mínimo

```java
public interface EmployeeRepository extends BaseResourceRepository<Employee, Long> {
}
```

Estender `BaseResourceRepository<E, ID>` é obrigatório para encaixar no `AbstractBaseResourceService` / `AbstractReadOnlyResourceService`.

### Chave primária simples (`Long`/`UUID`/`String`) vs. composta (`@EmbeddedId` / `CompositeResourceId`)

Em modelagem de dados corporativa existem duas estratégias principais para identificar uma linha no banco:

- **Chave substituta (*surrogate key*):** um identificador técnico único (`Long`, `UUID`, `String`) que não carrega significado de negócio e nunca muda.
- **Chave natural composta (`@EmbeddedId`):** muito comum em sistemas legados e bancos relacionais, onde a identidade nasce da combinação de duas ou mais colunas (ex.: `employeeId + assignmentNumber` ou `orderId + itemSequence`).

O desafio prático em APIs web é que uma URL REST ([RFC 3986](https://datatracker.ietf.org/doc/html/rfc3986)) espera **um único segmento identificador** em `GET /{resource}/{id}` e componentes de tabela/seleção precisam de uma chave escalar serializável.

O `praxis-metadata-starter` resolve isso nativamente para chaves simples e chaves compostas JPA (`@EmbeddedId` com `@Embeddable` `record` ou classe implementando `CompositeResourceId`):

- **Quando usar `@EmbeddedId` (`CompositeResourceId`):** quando a chave composta de domínio for **imutável após a criação** (ex.: `EmployeeAssignmentId(Long employeeId, Integer assignmentNumber)` ou `OrderItemId(Long orderId, Integer itemSequence)`).
  - **Como funciona na borda HTTP/JSON/OpenAPI:** o starter converte automaticamente o `@Embeddable` para uma string canônica separada por `:` (ex.: `"1001:1"`) em `@PathVariable`, `includeIds`, `options/by-ids`, `OptionDTO<ID>`, option-sources `RESOURCE_ENTITY`, `@Filterable(relation = "id.employeeId")`, ordenação (`sort=id,desc` expandido para os componentes), exportação tabular, HATEOAS e `/schemas/filtered` (`type: "string"`, `format: "composite-id"`, `x-ui.compositeIdComponents`, `x-ui.compositeIdSeparator: ":"`).
- **Distinção entre `@EmbeddedId` e Value Objects `@Embedded`:** no *Domain-Driven Design (DDD)*, um **Value Object** (ex.: `AddressEmbeddable`, `CostAllocationEmbeddable`) é um agrupamento de atributos sem identidade própria. Enquanto classes de chave composta (`CompositeResourceId`, `@EmbeddedId` ou `@IdClass`) são serializadas como `format: "composite-id"`, Value Objects `@Embeddable` comuns permanecem **objetos JSON estruturados** nos DTOs e OpenAPI, com navegação segura via `.get(part)` no Criteria JPA (sem `LEFT JOIN` indevido).
  - **Atenção ao nome:** **evite** nomear Value Objects `@Embeddable` com sufixos reservados de chave (`Id`, `ID`, `Pk`, `PK`, `Key`, `Chave`), pois `CompositeIdSupport` também classifica classes `@Embeddable` com esses sufixos como identificadores compostos.
- **Contrato UX nos DTOs para chaves compostas:**
  - `ResponseDTO`: exponha `EmployeeAssignmentId id` (identidade canônica para seleção, roteamento, edição, exclusão e HATEOAS) **e** mantenha as colunas de negócio individuais (`Long employeeId`, `Integer assignmentNumber`) visíveis e formatadas para leitura/ordenação humana.
  - `CreateDTO`: exponha os campos de negócio separados e editáveis (`@NotNull Long employeeId`, `@NotNull Integer assignmentNumber`) para suportar controles ricos (como lookup `RESOURCE_ENTITY` para `employeeId`) e instancie `new EmployeeAssignmentId(...)` em `ResourceMapper.newEntity(dto)`.
  - `UpdateDTO`: omita os campos da chave primária composta (ou marque-os como `readOnly = true` apenas para contexto) e **nunca** altere `entity.setId(...)` em `applyUpdate`.
- **Quando preferir chave substituta (`Long id`) + constraint `UNIQUE`:** quando as colunas que identificam o registro no negócio forem **editáveis pelo usuário** em `PUT /{id}` (ex.: apontamentos em que a data ou o código podem ser corrigidos na tela), pois a especificação [Jakarta Persistence (JPA)](https://jakarta.ee/specifications/persistence/) / Hibernate proíbe mutar atributos de um `@EmbeddedId` gerenciado.

---

## 5. Mapper, Service e Controller canônicos

### Como as três peças trabalham juntas (Padrão *Template Method*)

Em vez de fazer você reescrever paginação, filtros dinâmicos, exportação, links HATEOAS, estatísticas e cabeçalhos HTTP em todo recurso, `AbstractBaseResourceService` e `AbstractResourceController` aplicam o clássico **Template Method Pattern** (GoF): a superclasse orquestra todo o ciclo de vida padrão e chama métodos protegidos/abstratos (`getResourceMapper()`, `getService()`, `getResponseId()`, `getStatsFieldRegistry()`) para obter exatamente o que pertence ao seu domínio.

```mermaid
flowchart LR
    HTTP["Requisicao HTTP"] --> CTRL["Controller (@ApiResource)"]
    CTRL --> SVC["Service (Regras, Specs, Stats, ETag)"]
    SVC --> MAP["ResourceMapper (Fronteira Entity ↔ DTO)"]
    SVC --> REPO["BaseResourceRepository (Spring Data JPA)"]
    REPO --> DB["Banco de Dados"]
```

### 1. Mapper canônico (`ResourceMapper`)

**Por que não usar `BeanUtils.copyProperties`?** Utilitários genéricos baseados em reflexão copiam campos às cegas, podendo sobrescrever o `id` da entidade, violar campos imutáveis e esconder erros de tipagem até o runtime. O `ResourceMapper` explícito torna a fronteira entre persistência e contrato HTTP verificável em tempo de compilação.

```java
@Component
public class EmployeeMapper implements ResourceMapper<
        Employee,
        EmployeeResponseDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO,
        Long> {

    @Override
    public EmployeeResponseDTO toResponse(Employee entity) {
        // Mapeie todos os campos públicos do ResponseDTO
        ...
    }

    @Override
    public Employee newEntity(CreateEmployeeDTO dto) {
        ...
    }

    @Override
    public void applyUpdate(Employee entity, UpdateEmployeeDTO dto) {
        // Atenção: entity é o 1º parâmetro! Nunca sobrescreva entity.setId(...) nem chaves da rota.
        ...
    }

    @Override
    public Long extractId(Employee entity) {
        return entity.getId();
    }
}
```

Métodos obrigatórios de `ResourceMapper<E, R, C, U, ID>`: `toResponse(E)`, `newEntity(C)`, `applyUpdate(E entity, U dto)` (note que **`entity` é o primeiro parâmetro**, evitando o erro comum de inverter argumentos) e `extractId(E)`.

### 2. Service canônico mutável (com Analytics e `getDatasetVersion()`)

No `Service` ficam as configurações de versão de conjunto de dados, métricas analíticas, escopos multi-tenant e hooks transacionais de validação:

- **`getDatasetVersion()`:** fornece um carimbo lógico indicando se a coleção mudou — publicado automaticamente pelo controller base no header HTTP **`X-Data-Version`** (`AbstractResourceQueryController`) — permitindo que caches de lookups/option-sources e clientes invalidem ou revalidem listas sem baixar todos os dados à toa. *Nota prática:* `"Employee:" + getRepository().count()` é uma heurística didática mínima; se sua tabela sofre `UPDATE` sem alterar a contagem de linhas, prefira combinar com `MAX(updatedAt)` ou uma sequência/versão dedicada.
- **`getStatsFieldRegistry()` e `getStatsSupportConfig()`:** apenas declarando esses dois métodos, você habilita automaticamente endpoints de análise (`/stats/group-by`, `/stats/timeseries`, `/stats/distribution`, `/stats/comparison`) que alimentam gráficos e KPIs no `@praxisui/charts` sem escrever queries SQL manuais:
  - `categoricalGroupByBucket` — agrupamentos por categoria (gráficos de barras, pizza, distribuição por status/departamento);
  - `temporalTimeSeriesField` — evolução temporal ao longo de dias/meses/anos;
  - `numericHistogramMeasureField` — distribuição estatística e faixas de valores numéricos (ex.: faixas salariais).

```java
@Service
public class EmployeeService extends AbstractBaseResourceService<
        Employee,
        EmployeeResponseDTO,
        Long,
        EmployeeFilterDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO> {

    private static final StatsFieldRegistry STATS_FIELDS = StatsFieldRegistry.builder()
            .categoricalGroupByBucket("active", "active")
            .temporalTimeSeriesField("hireDate", "hireDate")
            .numericHistogramMeasureField("salary", "salary")
            .build();

    private final EmployeeMapper mapper;

    public EmployeeService(EmployeeRepository repository, EmployeeMapper mapper) {
        super(repository, Employee.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<Employee, EmployeeResponseDTO, CreateEmployeeDTO, UpdateEmployeeDTO, Long> getResourceMapper() {
        return mapper;
    }

    @Override
    public Optional<String> getDatasetVersion() {
        return Optional.of("Employee:" + getRepository().count());
    }

    @Override
    public StatsFieldRegistry getStatsFieldRegistry() {
        return STATS_FIELDS;
    }

    @Override
    public StatsSupportConfig getStatsSupportConfig() {
        return StatsSupportConfig.builder()
                .groupBy(StatsSupportMode.AUTO)
                .timeSeries(StatsSupportMode.AUTO)
                .distribution(StatsSupportMode.AUTO)
                .comparison(StatsSupportMode.AUTO)
                .build();
    }
}
```

### 3. Service canônico *read-only*

Quando o recurso aponta para uma view consolidada de banco ou projeção analítica sem escrita, estenda `AbstractReadOnlyResourceService`:

```java
@Service
public class PayrollViewService extends AbstractReadOnlyResourceService<
        PayrollView,
        PayrollViewResponseDTO,
        Long,
        PayrollViewFilterDTO> {

    private final PayrollViewMapper mapper;

    public PayrollViewService(PayrollViewRepository repository, PayrollViewMapper mapper) {
        super(repository, PayrollView.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<PayrollView, PayrollViewResponseDTO, ?, ?, Long> getResourceMapper() {
        return mapper;
    }
}
```

### 4. Controller canônico mutável (com `@ResourceIdentity` e `@QuickFilter`)

O `Controller` expõe o recurso na borda HTTP e declara metadados de alto nível que o frontend e os agentes consomem imediatamente:

- **`@ResourceIdentity`:** define qual campo é a chave (`keyField`), o título principal (`titleField`), o subtítulo (`subtitleField`) e 2 a 3 metadados de destaque (`metadataFields`), alimentando cartões de busca, autocompletes e a abertura do **Quick View 360°**.
- **`@QuickFilter`:** declara filtros rápidos pré-configurados (ex.: "Ativos", "Inativos") que aparecem como *chips* clicáveis logo acima da tabela sem exigir código Angular extra.

```java
@ApiResource(
    value = ApiPaths.HumanResources.EMPLOYEES,
    resourceKey = "human-resources.employees",
    title = "Colaboradores",
    description = "Gestão cadastral, remuneração base e situação operacional de colaboradores.",
    icon = "groups",
    visualTone = "human-resources",
    identity = @ResourceIdentity(
        keyField = "id",
        titleField = "name",
        subtitleField = "email",
        metadataFields = {"departmentName", "hireDate"},
        displayLabelField = "name"
    ),
    quickFilters = {
        @QuickFilter(
            id = "active",
            label = "Ativos",
            icon = "check_circle",
            tone = QuickFilterTone.SUCCESS,
            description = "Colaboradores com vínculo ativo.",
            criteria = @FilterCriterion(field = "active", bool = true)
        ),
        @QuickFilter(
            id = "inactive",
            label = "Inativos",
            icon = "remove_circle_outline",
            tone = QuickFilterTone.NEUTRAL,
            description = "Colaboradores desligados ou com vínculo encerrado.",
            criteria = @FilterCriterion(field = "active", bool = false)
        )
    }
)
@ApiGroup("human-resources")
public class EmployeeController extends AbstractResourceController<
        EmployeeResponseDTO,
        Long,
        EmployeeFilterDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO> {

    private final EmployeeService service;

    public EmployeeController(EmployeeService service) {
        this.service = service;
    }

    @Override
    protected EmployeeService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(EmployeeResponseDTO dto) {
        return dto.getId();
    }
}
```

**Regras obrigatórias no controller:**

- Declare `@ApiResource(value = ..., resourceKey = ...)` — **nunca** combine `@RestController` com `@ApiResource` (ela já é meta-anotada com `@RestController` e `@RequestMapping`).
- Declare `@ResourceIdentity` no `ResponseDTO` (fonte única verificada por `SemanticMetadataReviewer` — auditor estático JUnit do starter que valida os metadados antes do deploy —, com 2 a 3 campos em `metadataFields` quando disponíveis); quando também presente em `@ApiResource(identity = ...)`, mantenha os atributos idênticos.
- Use `@ApiGroup(...)` para agrupamento OpenAPI explícito.
- Sobrescreva `getService()` e `getResponseId(ResponseDTO)`.

### Qual controller base escolher para o ciclo de vida do recurso?

| Classe base do Controller | Operações HTTP publicadas | Quando escolher |
| --- | --- | --- |
| `AbstractResourceController` | Consultas + `POST`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch` | Ciclo de vida completo com exclusão unitária e em lote. |
| `AbstractDuplicateDraftResourceController` | Tudo de `AbstractResourceController` + `POST /{id}/duplicate-draft` | Quando o usuário precisa clonar um registro existente como rascunho no formulário (compatível com `@DraftCleared` para zerar campos únicos antes de confirmar o `POST`). |
| `AbstractBulkGovernedResourceController` e `AbstractBulkGovernedDuplicateDraftResourceController` | Estendem as bases acima com o protocolo completo de operações em lote governadas (`@BulkResourceOperations`) | Recursos corporativos com alteração em lote em 2 fases (`evaluation → proposal → confirm → execution`: primeiro avalia e congela os itens afetados em uma proposta; só depois o usuário confirma a gravação em lote). |
| `AbstractUnitDeleteResourceController` | Consultas + `POST` + `PUT /{id}` + `DELETE /{id}` (sem `DELETE /batch`) | Quando a exclusão deve ser permitida apenas item a item, bloqueando exclusões em massa. |
| `AbstractCreateUpdateResourceController` | Consultas + `POST` e `PUT /{id}` (sem endpoints nem links de `DELETE`) | Cadastros auditáveis que podem ser editados, mas nunca excluídos (apenas inativados ou cancelados via `@WorkflowAction`). |
| `AbstractCreateResourceController` | Consultas + `POST` de criação (sem `PUT` nem `DELETE`) | Registros imutáveis após criação (ex.: lançamentos ou protocolos). |
| `AbstractReadOnlyResourceController` | Estritamente consulta, filtros, options, stats, exportação e discovery | Views consolidadas, relatórios e projeções analíticas sem escrita. |
| `AbstractCollectionCommandResourceController` | Apenas `@WorkflowAction` de coleção (sem manutenção de registros nem consultas por ID) | Endpoints executores de processos/comandos em nível de coleção. |

### 5. Controller canônico *read-only*

```java
@ApiResource(
    value = ApiPaths.HumanResources.PAYROLL_VIEW,
    resourceKey = "human-resources.payroll-view"
)
@ApiGroup("human-resources")
public class PayrollViewController extends AbstractReadOnlyResourceController<
        PayrollViewResponseDTO,
        Long,
        PayrollViewFilterDTO> {

    private final PayrollViewService service;

    public PayrollViewController(PayrollViewService service) {
        this.service = service;
    }

    @Override
    protected PayrollViewService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(PayrollViewResponseDTO dto) {
        return dto.getId();
    }
}
```

**Aprofundamento:** [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md), [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md) e [Operações em Lote Governadas](../concepts/governed-bulk-operations.md).

---

## 6. Evoluindo com `@ResourceIntent`, `@UiSurface` e `@WorkflowAction`

### O que é e qual problema resolve (UI orientada a tarefas vs. atualização genérica)

Em sistemas corporativos reais, nem toda mudança de dados deveria ser um `PUT` gigante sobrescrevendo o cadastro inteiro. Pense em duas situações comuns:
1. O usuário quer atualizar apenas **endereço e telefone** sem ter permissão ou risco de mexer em remuneração ou cargo.
2. O usuário quer **aprovar**, **cancelar** ou **reabrir** uma solicitação — o que não é "editar um campo `status`", mas disparar uma transição de estado com regras de elegibilidade, auditoria e proteção contra clique duplo.

Na literatura de arquitetura ([Task-Based UI / CQRS](https://martinfowler.com/bliki/CQRS.html)) e nos padrões HTTP ([RFC 5789 — `PATCH`](https://datatracker.ietf.org/doc/html/rfc5789) e [IETF Draft — `Idempotency-Key`](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)), separar **edição cadastral**, **atualização parcial intencional**, **superfície visual descobrível** e **comando de negócio** evita erros de segurança e torna a intenção explícita para humanos e para agentes de IA.

| Mecanismo | Verbo / Rota típica | Papel semântico | Quando usar |
| --- | --- | --- | --- |
| **Atualização completa (`UpdateDTO`)** | `PUT /{id}` | Atualização cadastral geral | Edição padrão dos dados mutáveis da ficha do recurso. |
| **`@ResourceIntent`** | `PATCH /{id}/{intent}` | Manutenção parcial com intenção própria ([RFC 5789](https://datatracker.ietf.org/doc/html/rfc5789)) | Alterar um subbloco específico (ex.: perfil, dados bancários) com DTO menor e validação focada. |
| **`@UiSurface`** | `GET` ou junto com `PATCH` | Declaração de experiência visual descobrível em `/schemas/surfaces` | Para que `@praxisui/*` ou agentes descubram formulários parciais, visões 360°, gráficos ou coleções filhas. |
| **`@WorkflowAction`** | `POST /{id}/actions/{action}` | Comando explícito de negócio / transição de estado | Ações como `approve`, `cancel`, `submit`, `reopen`, com estado permitido, controle de versão (`If-Match`) e idempotência. |

### `@ResourceIntent` e `@UiSurface` (escrita parcial e descoberta semântica)

Use `@ResourceIntent` quando a operação continua sendo manutenção do mesmo recurso, mas com DTO parcial e intenção própria (ex.: edição de perfil ou dados bancários via `PATCH`), e combine-o com `@UiSurface` (mantendo o mesmo `intent` / `id`) quando a UX ou assistentes precisarem descobrir essa experiência:

```java
@PatchMapping("/{id}/profile")
@ResourceIntent(id = "profile", title = "Editar perfil")
@UiSurface(
    id = "profile",
    kind = SurfaceKind.PARTIAL_FORM,
    scope = SurfaceScope.ITEM,
    title = "Editar perfil",
    intent = "profile"
)
public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> updateProfile(
        @PathVariable Long id,
        @Valid @RequestBody UpdateEmployeeProfileDTO dto) {
    ...
}
```

Use `@UiSurface` isoladamente em endpoints `GET` para expor experiências de leitura (`VIEW`, `READ_PROJECTION` para Quick View 360° ou coleções filhas com `relatedChildResourceKey` — ex.: listar dependentes ou históricos vinculados a um colaborador —, `CHART` e `HIERARCHY_TREE`).

### `@WorkflowAction` (comando explícito de negócio)

Use exclusivamente para transições de estado ou comandos explícitos de negócio (`approve`, `cancel`, `submit`, `reopen`), com suporte a:
- **`allowedStates`:** restringe em quais estados a ação aparece habilitada nas `/capabilities` (e bloqueia execução indevida no backend).
- **`idempotencyKey`:** garante **idempotência** — ou seja, se a rede oscilar ou o usuário clicar duas vezes enviando a mesma `Idempotency-Key` ([IETF Draft `Idempotency-Key`](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)), o comando não aprova ou cobra duas vezes; ele retorna o resultado já consolidado.
- **`resourceVersion`:** exige que o cliente comprove via `If-Match` que está operando sobre a versão mais recente do registro (ver [Item 8](#8-concorrência-otimista-version-e-versionedcreateupdateresourceservice)). Sempre que `resourceVersion` for diferente de `ActionRequirement.NONE`, declare também `resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH` (caso contrário, o validador de inicialização `ActionPreconditionPolicy` rejeita a configuração na subida da aplicação):

```java
@PostMapping("/{id}/actions/approve")
@WorkflowAction(
    id = "approve",
    title = "Aprovar",
    scope = ActionScope.ITEM,
    resourceVersion = ActionRequirement.REQUIRED,
    resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH
)
```

**Aprofundamento:** [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e [Modelo Semântico de Recursos](../concepts/semantic-resource-model.md).

---

## 7. Endpoints expostos pelo recurso

### O que você herda sem escrever nenhuma rota manual

Para um recurso mutável estendendo `AbstractResourceController` (com `StatsFieldRegistry` e `OptionSourceRegistry` configurados quando aplicável), o baseline herda automaticamente todo este conjunto de operações:

| Grupo | Operações HTTP | Para que servem na aplicação e nos padrões web |
| --- | --- | --- |
| **Leitura e pesquisa** | `GET /{resource}/all`, `GET /{resource}/{id}`, `GET /{resource}/by-ids`, `POST /{resource}/filter`, `POST /{resource}/filter/cursor`, `POST /{resource}/locate` | Listagem, detalhe por ID, hidratação em lote, busca estruturada (`POST /filter`), navegação contínua por cursor (`keyset`) e localização de página (`/locate`). |
| **Escrita** *(somente mutáveis)* | `POST /{resource}`, `PUT /{resource}/{id}`, `DELETE /{resource}/{id}`, `DELETE /{resource}/batch` | Criação, substituição controlada, exclusão unitária e exclusão em lote. |
| **Options e Option-Sources** | `POST /{resource}/options/filter`, `GET /{resource}/options/by-ids`, `POST /{resource}/option-sources/{sourceKey}/options/filter`, `GET /{resource}/option-sources/{sourceKey}/options/by-ids`, `POST /{resource}/option-sources/{sourceKey}/options/by-ids` | Alimentação paginada de combos/autocompletes e resolução rápida de rótulos para IDs já selecionados sem baixar tabelas inteiras. |
| **Exportação** | `POST /{resource}/export` | Geração governada de `CSV`, `JSON` ou `EXCEL` respeitando filtros, campos permitidos e mascaramento LGPD. |
| **Analytics e receitas** *(quando habilitados)* | `POST /{resource}/stats/group-by`, `POST /{resource}/stats/timeseries`, `POST /{resource}/stats/distribution`, `POST /{resource}/stats/comparison`, `GET /{resource}/stats/capabilities`, `GET /{resource}/stats/recipes`, `POST /{resource}/stats/recipes/{recipeId}` *(e, quando configurados, `/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/simulation/jobs`, `/stats/counterfactual`, `/stats/counterfactual/jobs`)* | Agregações dinâmicas para gráficos, KPIs, comparação entre períodos e receitas analíticas verificadas. |
| **Discovery e Capabilities** | `GET /{resource}/capabilities`, `GET /{resource}/{id}/capabilities`, `GET /{resource}/actions`, `GET /{resource}/{id}/actions`, `GET /{resource}/{id}/surfaces`, `GET /{resource}/{id}/surfaces/{surfaceId}/summary`, `GET /{resource}/schemas` *(redireciona `302 Found` para `/schemas/filtered`)* | Descoberta dinâmica em runtime (**HATEOAS / hipermídia**): informa ao frontend e aos agentes o que existe e o que pode ser executado agora. |

Recursos *read-only* (`AbstractReadOnlyResourceController`) **não** expõem `POST /{resource}`, `PUT /{resource}/{id}`, `DELETE /{resource}/{id}` nem `DELETE /{resource}/batch`.

### Por que essas rotas funcionam assim? (Decisões de arquitetura)

- **Por que `POST /filter` em vez de `GET /filter?...`?** Filtros corporativos complexos (intervalos, múltiplos `IN`, buscas em relacionamentos e JSONB) ultrapassam facilmente o limite de tamanho de URLs de navegadores/proxies e ainda exporiam termos pessoais (LGPD, como CPF ou nome) em logs de acesso HTTP. Enviar o filtro estruturado no corpo JSON via `POST` resolve ambos os problemas (mesma motivação do [IETF HTTP `QUERY` Method Draft](https://datatracker.ietf.org/doc/draft-ietf-httpbis-safe-method-w-body/)).
- **Por que `/filter/cursor` além de `/filter`?** Paginação tradicional por número de página (`OFFSET / LIMIT`) fica lenta em páginas profundas (`O(N)`) e pode pular ou duplicar linhas se registros forem inseridos durante a rolagem. A paginação por cursor (*keyset pagination*, explicada em [Use The Index, Luke — No Offset](https://use-the-index-luke.com/no-offset)) mantém tempo constante usando um ponteiro determinístico.
- **Para que serve `POST /locate`?** Quando o usuário cria um registro ou abre um *deep-link*, `/locate` calcula em qual página e posição aquele ID aparece dentro do filtro e ordenação atuais.
- **Como `/capabilities` e `GET /{resource}/schemas` (`302 Found`) aplicam HATEOAS?** Em vez de o frontend repetir `if (user.isAdmin && status === 'OPEN')` no TypeScript, o servidor publica a disponibilidade real por estado e permissão (Nível 3 do [Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html) sobre [RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)). E `GET /{resource}/schemas` redireciona (`302 Found`) para `/schemas/filtered` com os parâmetros exatos daquela operação, mantendo a descoberta unificada.

---

## 8. Concorrência otimista (`@Version` e `VersionedCreateUpdateResourceService`)

### O problema real: a "Atualização Perdida" (*Lost Update*)

Imagine que dois usuários — **Ana** e **Bruno** — (ou um usuário humano e um agente de IA) abrem ao mesmo tempo a ficha do colaborador `João Silva` (que está na **`versão 1`**):

1. **Ana** nota que o telefone está errado, corrige o campo e clica em **Salvar**. O banco grava o novo telefone e avança o registro para a **`versão 2`**.
2. **Bruno**, que ainda está com a tela carregada da **`versão 1`** (com o telefone antigo), altera o salário de João e clica em **Salvar**.
3. Sem controle de concorrência, o `PUT` de Bruno sobrescreve **toda a linha** com os dados da tela dele — e **apaga silenciosamente** a correção de telefone que Ana acabou de fazer.

Esse defeito clássico de sistemas web concorrentes é conhecido na literatura como **Lost Update Problem** (atualização perdida).

### O que significa "concorrência otimista" (e por que existe *lock* dentro da transação)?

Existem duas estratégias na engenharia de banco de dados para evitar que duas edições colidam:

- **Concorrência Pessimista (trava na leitura):** trava a linha no banco no momento em que Ana abre a tela para edição, impedindo Bruno de salvar até ela fechar. Em aplicações web sobre HTTP (*stateless*), isso é inviável: se Ana for almoçar com a aba aberta ou fechar o navegador, o registro ficaria travado para a empresa inteira.
- **Concorrência Otimista (validação na gravação):** assume-se de forma "otimista" que colisões são raras, então **ninguém trava o banco enquanto o usuário lê ou digita**. Em vez disso, cada registro carrega um número de versão (`@Version`), e o servidor só aceita gravar uma alteração se o cliente comprovar que a versão que ele leu ainda é a versão atual no banco.

> **Desfazendo uma dúvida comum — por que o starter usa `LockModeType.PESSIMISTIC_WRITE` dentro do `update`?**
> Não há contradição: são **duas escalas de tempo diferentes**.
> - **Entre a tela do usuário e o servidor** (segundos ou minutos de digitação): o controle é **otimista** via `ETag` / `If-Match`.
> - **Dentro dos milissegundos da transação SQL de escrita (`PUT`)**: o starter adquire um lock curto de banco (`SELECT ... FOR UPDATE` via `LockModeType.PESSIMISTIC_WRITE`) para evitar que duas requisições concorrentes passem ao mesmo tempo pela verificação de `If-Match`, regras de estado (`@ResourceState`), `validateUpdate` e preservação de `customFields` antes do `UPDATE` final.

### Padrão aberto de mercado (não é invenção da Praxis)

A Praxis implementa exatamente a pilha padrão da Web e do ecossistema Java corporativo:

- **[RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110):** define os cabeçalhos **`ETag`** (§8.8.3), **`If-Match`** (§13.1.1) e o código **`412 Precondition Failed`** (§15.5.13).
- **[RFC 9111 — HTTP Caching](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6):** define a diretiva **`Cache-Control: no-transform`** (§5.2.2.6), que impede proxies e CDNs de transformar o corpo da resposta e rebaixar um `ETag` forte para fraco (`W/`).
- **[RFC 6585 — Additional HTTP Status Codes](https://datatracker.ietf.org/doc/html/rfc6585#section-3):** define o código **`428 Precondition Required`** (§3), criado explicitamente pela IETF para obrigar clientes a enviar `If-Match` e impedir *Lost Updates*.
- **[Jakarta Persistence (`@Version`)](https://jakarta.ee/specifications/persistence/):** mecanismo padrão do JPA para incrementar automaticamente a coluna de versão no banco a cada alteração.
- **[Optimistic Offline Lock (Martin Fowler, PoEAA)](https://martinfowler.com/eaaCatalog/optimisticOfflineLock.html):** o padrão arquitetural subjacente ao uso de versões em transações de negócio desconectadas.

### Como funciona no fluxo ponta-a-ponta (Host, Rede HTTP e `@praxisui/*`)

```mermaid
sequenceDiagram
    autonumber
    participant UI as "Cliente / @praxisui / Agente"
    participant CTRL as "Controller (Host Spring)"
    participant SVC as "Service + ETag HMAC"
    participant DB as "Banco (JPA @Version)"

    UI->>CTRL: GET /employees/42
    CTRL->>SVC: findById(42)
    SVC->>DB: SELECT ... (version = 1)
    SVC-->>CTRL: DTO + version = 1
    CTRL-->>UI: 200 OK | ETag: "assinatura-v1" | Cache-Control: no-transform

    Note over UI,DB: Enquanto o usuário edita na tela, o banco NÃO fica travado

    UI->>CTRL: PUT /employees/42 (com ou sem If-Match)
    CTRL->>SVC: update(42, dto, precondition)

    alt Header If-Match ausente
        SVC-->>UI: 428 Precondition Required (rejeita antes de travar o banco)
    else Header If-Match presente
        SVC->>DB: Lock curto (PESSIMISTIC_WRITE) + lê version atual
        alt Alguém já gravou version = 2
            SVC-->>UI: 412 Precondition Failed (conflito detectado)
        else Ainda está na version = 1
            SVC->>DB: Validações + UPDATE (JPA sobe para version = 2)
            CTRL-->>UI: 200 OK | novo ETag: "assinatura-v2"
        end
    end
```

**Dois detalhes de protocolo e segurança que explicam o restante da configuração:**

1. **Por que configurar `praxis.resource-version.etag.secret`?**
   O `ResourceVersionEtagService` não devolve apenas `"1"` no `ETag`; ele assina criptograficamente (`HmacSHA256`) a combinação **`scope + resourceKey + id + version`** (onde `scope` representa o escopo global ou isolado por tenant via `ResourceVersionScopeProvider`) usando esse segredo. Assim, nenhum cliente ou atacante consegue forjar manualmente uma versão futura nem reaproveitar o `ETag` de outro registro, recurso ou tenant.
2. **Por que o starter envia `Cache-Control: no-transform` (o mistério do `W/`)?**
   Na RFC 9110 (§8.8.3), existem **ETags fortes** (`"abc"`) e **ETags fracos** (`W/"abc"`). Proxies reversos ou CDNs (como Nginx/Cloudflare) que aplicam compressão gzip/brotli no caminho costumam rebaixar ETags fortes adicionando o prefixo `W/` porque os bytes comprimidos mudaram. Só que a regra da RFC 9110 exige **comparação forte** no header `If-Match` — se o `ETag` virar `W/`, o `PUT` subsequente falha! O header `Cache-Control: no-transform` ([RFC 9111 §5.2.2.6](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6)) instrui proxies intermediários a preservar o `ETag` forte intacto.

### Como ativar no seu recurso

Quando a entidade possuir controle de versão otimista (`@Version private Long version = 0L;`) e `praxis.resource-version.etag.secret` estiver configurado no `application.yml`, ative `ETag` assinado no `GET /{id}` e precondição obrigatória `If-Match` no `PUT /{id}` implementando `VersionedCreateUpdateResourceService` no service:

```java
@Service
public class EmployeeService
        extends AbstractBaseResourceService<
                Employee, EmployeeResponseDTO, Long,
                EmployeeFilterDTO, CreateEmployeeDTO, UpdateEmployeeDTO>
        implements VersionedCreateUpdateResourceService<
                EmployeeResponseDTO, Long,
                EmployeeFilterDTO, CreateEmployeeDTO, UpdateEmployeeDTO> {

    // Construtor, getResourceMapper() ...

    @Override
    protected OptionalLong getEntityResourceVersion(Employee entity) {
        return entity != null && entity.getVersion() != null
                ? OptionalLong.of(entity.getVersion())
                : OptionalLong.empty();
    }
}
```

### Por que você não deve reescrever `update(id, dto, precondition)` manualmente?

`AbstractBaseResourceService` **já implementa** `@Transactional public ResourceRepresentationResult<ResponseDTO> update(ID id, UpdateDTO dto, ResourceVersionUpdatePrecondition<ID> precondition)` com todo o protocolo corporativo garantido:

- verifica a precondição obrigatória (`428 Precondition Required` quando `If-Match` falta / `412 Precondition Failed` quando a versão já mudou no banco);
- lê e trava a entidade na mesma transação (`LockModeType.PESSIMISTIC_WRITE` ativo por padrão via `usePessimisticLockOnVersionedWrite()`);
- valida `enforcePutMutableState` (via `@ResourceState`), `beforeUpdate`, `validateUpdate` e os hooks de `ResourceGovernanceInterceptor`;
- preserva campos customizados `readOnly` (`CustomFieldSupport.snapshotReadOnlyValues` / `restoreReadOnlyValues`);
- persiste, executa `afterUpdate` com *refresh* de estado sujo e certifica a nova revisão persistida com `result.requirePersistedVersion()` antes de encerrar a transação.

### Mutações customizadas versionadas (`@WorkflowAction` / `@ResourceIntent`)

Quando precisar de uma mutação de domínio própria protegida por `If-Match` (por exemplo, aprovar um colaborador somente se ninguém o tiver editado desde a última leitura), delegue para o helper nativo **`executeVersionedMutation(id, precondition, entity -> { ... })`** herdado de `AbstractBaseResourceService`:

```java
@Transactional
public ResourceRepresentationResult<EmployeeResponseDTO> approve(
        Long id,
        ResourceVersionUpdatePrecondition<Long> precondition) {
    return executeVersionedMutation(id, precondition, entity -> {
        entity.setStatus(EmployeeStatus.APPROVED);
    });
}
```

No controller, utilize os helpers nativos (`executeVersionedItemCommand` / `executeVersionedItemPatch`) ou passe `resourceVersionUpdatePrecondition(id, ifMatch)` ao serviço e devolva a resposta via `withResourceVersion(ResponseEntity.ok(), id, ...)` preservando `result.persistedVersion()` para emitir o novo `ETag` forte (incluindo `Cache-Control: no-transform` para que proxies de compressão não degradem o token para `W/`).

> **Observações operacionais:**
> - **Em hosts com múltiplos datasources:** o `@Transactional` herdado de `AbstractBaseResourceService` usa o `PlatformTransactionManager` padrão (`@Primary`); se o recurso pertencer a outro transaction manager, especifique-o explicitamente.
> - **Se precisar de um override customizado de `update(id, dto, precondition)`:** nunca acesse `entityManager` diretamente (o campo é `private` em `AbstractBaseQueryResourceService` — use `getEntityManager()`), e sempre chame `result.requirePersistedVersion()` antes de sair do método `@Transactional` para que uma revisão ausente dispare *rollback*.

**Aprofundamento:** [Admissão de Mutações de Recurso](RESOURCE-MUTATION-ADMISSION.md) e [Erros e Respostas](ERROS-E-RESPOSTAS.md).

---

## 9. Extensibilidade multi-tenant, fatos e determinações reativas

Esta seção cobre três recursos avançados para aplicações corporativas que precisam adaptar dados por cliente, expor indicadores confiáveis para IA/regras e simular cálculos em tempo real antes de salvar.

### 1. Campos customizados multi-tenant (`@CustomFields` + `CustomFieldDefinitionProvider`)

**O que é e qual problema resolve:** em plataformas **multi-tenant** (uma única aplicação atendendo diversos clientes ou órgãos isolados — os *tenants*), cada cliente costuma exigir campos adicionais específicos (ex.: "código sindical interno", "matrícula legada") sem que a equipe de engenharia precise alterar o esquema SQL (`ALTER TABLE`) para todo mundo.

**Como funciona na prática:** em vez de criar tabelas *EAV (Entity-Attribute-Value)* (tabelas genéricas chave-valor que exigem múltiplos `JOIN`s lentos), o PostgreSQL armazena esses campos extras em uma coluna **[JSONB](https://www.postgresql.org/docs/current/datatype-json.html)** (JSON binário indexável e consultável via SQL), e o `praxis-metadata-starter` injeta dinamicamente as definições do tenant ativo no `/schemas/filtered`, nas validações, nos filtros e no `/schemas/domain`:

- **Na entidade JPA (PostgreSQL):** mapeie a coluna JSONB com `@JdbcTypeCode(SqlTypes.JSON)`, `@Column(name = "custom_fields", columnDefinition = "jsonb")` **e** `@CustomFields(resourceKey = "human-resources.employees") private Map<String, Object> customFields = new LinkedHashMap<>();` (a anotação na entidade é necessária para que `GenericSpecificationsBuilder` construa predicados JSONB em `/filter`).
- **Nos DTOs (`ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`):** declare `@CustomFields(resourceKey = "human-resources.employees") private Map<String, Object> customFields = new LinkedHashMap<>();`, mantendo `customFields` como objeto aninhado no JSON (sem `@JsonAnyGetter`/`@JsonAnySetter`).
- **No host (e atenção à segurança de tenant):** registre um bean `@Component` implementando `CustomFieldDefinitionProvider` para que `/schemas/filtered`, validação server-side, filtros JSONB em `/filter`, exportação e `/schemas/domain` projetem automaticamente os campos ativos do tenant. Em hosts multi-tenant em produção, **substitua também o bean `ResourceTenantContextResolver`** para derivar o tenant do principal autenticado (JWT/sessão): o fallback padrão (`RequestHeaderResourceTenantContextResolver`) lê os headers crus `X-Tenant`/`X-Tenant-ID`, que podem ser forjados pelo cliente se não houver validação ou derivação segura no host.

**Aprofundamento:** [Configuration-driven Development & Clean Core](../concepts/configuration-driven-development.md) e [Spec: Custom Fields e Resource Facts](../spec/custom-fields-and-resource-facts.md).

### 2. Catálogo de fatos de domínio (`@ResourceFact` + `ResourceFactCatalogProvider`)

**O que é e qual problema resolve:** há uma diferença crucial entre um **dado bruto armazenado** (ex.: `hireDate = 2020-03-01`) e um **fato de domínio derivado** (ex.: `tenureDays = tempo de serviço em dias`). Se cada tela ou prompt de IA calcular "tempo de serviço" do seu jeito (dias úteis vs. corridos, fuso horário diferente, assumindo `0` quando a data falta), surgem decisões contraditórias.

Ao declarar `@ResourceFact`, o backend publica no catálogo semântico `/schemas/domain` o significado oficial do fato, sua unidade (`days`), quem tem autoridade para calculá-lo (`server_computed`), quando ele é avaliado (`post_read`) e sua política **`fail_closed`** (ou seja: se o dado base estiver ausente ou inválido, **não inventar nem assumir um valor padrão silencioso** — falhar ou bloquear de forma segura):

- Declare `@ResourceFact` no controller `@ApiResource` (ou no seu `ResponseDTO`) para publicar indicadores derivados determinísticos em `/schemas/domain`:

```java
@ResourceFact(
    key = "tenureDays",
    label = "Tempo de serviço",
    description = "Quantidade de dias corridos desde a data de admissão do colaborador.",
    dataType = "integer",
    unit = "days",
    sourceKind = "computed",
    icon = "schedule",
    tone = "info",
    authority = "server_computed",
    evaluationPhase = "post_read",
    missingValuePolicy = "fail_closed",
    scope = "item"
)
```

- Quando `@ResourceFact` está em um controller `@ApiResource` ou no seu `<R>` `ResponseDTO`, o `resourceKey` é herdado automaticamente e deve ser omitido. Em beans *standalone* ou classes de serviço sem `@ApiResource`, informe `resourceKey = "..."` explicitamente (ou implemente um bean `ResourceFactCatalogProvider`).

**Aprofundamento:** [Ontologia de Domínio e Arquitetura AI-Native](../concepts/ai-native-domain-ontology-and-grounding.md).

### 3. Determinações reativas em tempo de formulário (`@ReactiveDetermination`)

**O que é e qual problema resolve:** imagine o usuário preenchendo o formulário de admissão. Assim que ele escolhe o **Cargo** (`positionId`), a tela precisa exibir automaticamente o **piso salarial** (`baseSalaryFloor`) e preencher a **carga horária padrão** (`weeklyHours`) **antes mesmo de clicar em Salvar** — sem persistir nada no banco e **sem duplicar regras salariais no JavaScript do frontend**.

**Padrões abertos por trás do mecanismo:**
- **[RFC 6901 — JSON Pointer](https://datatracker.ietf.org/doc/html/rfc6901):** a sintaxe iniciada por barra (`"/positionId"`, `"/weeklyHours"`) é o padrão da IETF para apontar campos específicos dentro de documentos JSON de requisição, resposta e formulário.
- **Isolamento SQL `REPEATABLE_READ`** (padrão ANSI SQL / ACID): garante que toda a simulação leia um snapshot consistente do banco de dados, em modo somente leitura (`readOnly = true`), sem gravar alterações.
- **`operationId` estável ([OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)):** o frontend vincula a determinação reativa às operações de criação e edição pelo `operationId` publicado no OpenAPI. Sem sobrescrever `create` e `update` com `@Operation(operationId = ...)`, o SpringDoc gera nomes instáveis como `create_1` e `create_2` entre múltiplos controllers.

**Passo a passo de implementação:**

1. Declare os campos de saída (inclusive prévias calculadas com `@UISchema(readOnly = true)`) em `CreateDTO` e `UpdateDTO`.
2. No controller do recurso, sobrescreva `create` (`@PostMapping`) com `@Operation(operationId = "createEmployee", ...)` e `update` (`@PutMapping("/{id}")`) com `@Operation(operationId = "updateEmployee", ...)` para estabilizar os `operationId`s no OpenAPI. Exponha um endpoint não persistente `@PostMapping("/determinations/compensation-preview")` (sem variáveis de caminho `{id}`) com `@Operation(operationId = "determineEmployeeCompensationPreview", ...)` que receba `@RequestBody` JSON, execute sob `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` validando existência de FKs (`404`) e escopo do tenant (`403`), e retorne `200 OK` JSON.
3. Prefira declarar `@ReactiveDetermination` diretamente sobre esse endpoint `POST` (descoberto automaticamente por `AnnotationDrivenReactiveDeterminationDefinitionProvider`). Quando os nomes das propriedades de request/response coincidem 1:1 com o DTO do formulário e o controller expõe `@PostMapping` (raiz) e `@PutMapping("/{id}")`, basta `@ReactiveDetermination(id = "...")` — `inputs`, `outputs`, `createOperationId`, `updateOperationId` e `scopes` são auto-inferidos. Quando houver nomes divergentes ou modo de disparo específico, declare os bindings explicitamente:

```java
@PostMapping("/determinations/compensation-preview")
@Operation(operationId = "determineEmployeeCompensationPreview", summary = "Simular remuneração base")
@ReactiveDetermination(
    id = "human-resources.employees.compensation-preview",
    createOperationId = "createEmployee",
    updateOperationId = "updateEmployee",
    triggerMode = ReactiveDeterminationTriggerMode.ON_CHANGE,
    inputs = { @DeterminationInput("/positionId") },
    outputs = {
        @DeterminationOutput("/baseSalaryFloor"),
        @DeterminationOutput(response = "/defaultWeeklyHours", field = "/weeklyHours")
    }
)
public ResponseEntity<CompensationPreviewResponseDTO> previewCompensation(
        @Valid @RequestBody CompensationPreviewRequestDTO request) {
    ...
}
```

Use `@DeterminationOutput("campo")` (ou `"/campo"`) sempre que o caminho do response coincidir com o campo do formulário. `@ReactiveDetermination` já suporta escopos exclusivos de `EDIT`/`PATCH` (`scopes = { @DeterminationScope(schemaOperationId = ..., formMode = EDIT) }`), entradas contextuais que não disparam recálculo (`triggerSource = false`) e encadeamento DAG entre múltiplas determinações. Recorra a um `@Bean ReactiveDeterminationDefinitionProvider` programático quando precisar montar definições dinamicamente no bootstrap ou compartilhar um único endpoint avaliador entre `CREATE` (sem `/id`) e `EDIT` (com `/id`), já que `@ReactiveDetermination` não é `@Repeatable`; a proveniência declarada no contrato identifica apenas **quem definiu a estrutura** (`PLATFORM` ou `HOST`), enquanto a resolução da versão exata das regras de negócio vigentes (*snapshots* governados em runtime) acontece dentro do endpoint avaliador.

Para exemplos completos e compiláveis de consulta de CEP, fórmulas encadeadas, campos informativos com `@JsonProperty(access = JsonProperty.Access.READ_ONLY)` e comportamento automático no Angular, consulte o [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md).

**Aprofundamento:** [Spec: Determinações Reativas](../spec/reactive-determinations.md) e [Motores de Regras, Especificações e Determinações](../concepts/rules-engines-and-specifications.md).

---

## 10. Antipadrões, prompt recomendado e checklist

### O que não deve ser gerado (e o porquê técnico)

| Antipadrão | Por que quebra a arquitetura ou gera risco | Alternativa canônica |
| --- | --- | --- |
| **Schema inline em catálogos (`/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`)** | Infla respostas de descoberta, quebra o caching por `ETag`/`X-Schema-Hash` e gera divergência entre catálogo e contrato real. | Manter referências canônicas apontando para `/schemas/filtered`. |
| **Roteador genérico de ações ou payload genérico por string** | Destrói validação estática, tipagem OpenAPI, autorização granular e segurança para agentes de IA (que passam a depender de strings opacas). | Endpoints tipados com `@WorkflowAction` ou `@ResourceIntent` e DTOs próprios. |
| **Duplicação preventiva de rotas `v1`/`v2`** | Fragmenta descoberta, permissões e UI sem necessidade operacional real, criando débito de manutenção dupla. | Evoluir o contrato canônico preservando `resourceKey` estável. |
| **DTO único para leitura e escrita** | Expõe risco de *Mass Assignment* (OWASP API3:2023), acopla tabela JPA ao contrato público e impede validações distintas entre `POST`, `PUT` e busca. | Separar `ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`. |
| **DTO derivado mecanicamente da entidade JPA sem curadoria** | Expõe chaves técnicas internas, omite grupos visuais, deixa tabelas ilegíveis ou amputa colunas importantes do negócio. | Mapear 100% das colunas de negócio com curadoria de `@UISchema`, `tableHidden` e `@DomainGovernance`. |
| **Classes fora do baseline *resource-oriented* atual** | Reintroduzir `AbstractCrudController` / `BaseCrudService` ignora discovery de superfícies, ações, capabilities e concorrência versionada. | Estender `AbstractResourceController` / `AbstractBaseResourceService` (ou variantes `*ReadOnly*`, `*CreateUpdate*`, `*DuplicateDraft*`). |
| **Combinar `@RestController` com `@ApiResource`** | `@ApiResource` já é meta-anotada com `@RestController` e `@RequestMapping`; duplicar gera ambiguidade ou erro de mapeamento Spring MVC. | Declarar apenas `@ApiResource(value = ..., resourceKey = ...)` + `@ApiGroup`. |

### Prompt recomendado para adicionar um recurso novo

```text
Adicione um novo recurso metadata-driven completo e rico em metadados de negócio ao projeto Spring Boot existente.

Use obrigatoriamente:
- Constantes de caminho no ApiPaths do host
- @ApiResource(value = ..., resourceKey = ..., title = ..., description = ..., icon = ..., identity = @ResourceIdentity(...), quickFilters = {@QuickFilter(id = ..., label = ..., criteria = @FilterCriterion(...), icon = ..., tone = ...)})
- @ApiGroup
- Entidade com @OptionLabel e @DefaultSortColumn
- BaseResourceRepository<E, ID>
- ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>
- AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO> ou AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>
- AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>, AbstractCreateUpdateResourceController ou AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>

Gere, nesta ordem:
1. DTOs (ResponseDTO com @ResourceIdentity de 2 a 3 metadataFields, CreateDTO, UpdateDTO, FilterDTO com @Schema de negócio em PT-BR, @UISchema com grupos/ícones em snake_case minúsculo/presets/optionItems = {@UiOption(...)} ou optionEnum sem options JSON legado, @DomainGovernance e @Filterable rico)
2. repository (extends BaseResourceRepository<E, ID>)
3. mapper (implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>)
4. service (com getResourceMapper(), getDatasetVersion(), getStatsFieldRegistry(), getStatsSupportConfig() e, se a entidade tiver @Version, implements VersionedCreateUpdateResourceService + getEntityResourceVersion())
5. controller (com getService() e getResponseId())

Regras:
- não use @RestController junto com @ApiResource
- não derive DTO público mecanicamente da entidade JPA; use a entidade como grounding e organize grupos/visibilidade/governança sem amputar colunas de negócio
- FilterDTO deve implementar GenericFilterDTO e usar @Filterable (LIKE, EQUAL, IN, BETWEEN, IN_LAST_DAYS) + @UISchema
- mapper deve implementar toResponse, newEntity, applyUpdate(E entity, UpdateDTO dto) (sem sobrescrever id) e extractId
- service deve sobrescrever getResourceMapper(), getDatasetVersion(), getStatsFieldRegistry() e getStatsSupportConfig() com StatsSupportMode.AUTO
- em serviços versionados, herde update(id, dto, precondition) de AbstractBaseResourceService em vez de reescrever o fluxo manualmente
- controller deve sobrescrever getService() e getResponseId()
- não gere classes fora do baseline resource-oriented atual
- entregue código compilável na primeira tentativa, sem stubs
```

### Checklist final do recurso

- [ ] Controller declara `@ApiResource(value = ..., resourceKey = ...)` + `@ApiGroup` (sem `@RestController` duplicado).
- [ ] `resourceKey` representa a identidade semântica estável do recurso (e caminhos estão no `ApiPaths`).
- [ ] DTOs separados (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`), sem amputar atributos de negócio da entidade.
- [ ] `FilterDTO implements GenericFilterDTO` com `@Filterable` e `@UISchema`.
- [ ] Entidade declara `@OptionLabel` para alimentar `/options/filter` e `/options/by-ids`.
- [ ] Repository estende `BaseResourceRepository<E, ID>` e Mapper implementa `ResourceMapper<E, R, C, U, ID>` com `applyUpdate(entity, dto)`.
- [ ] Service sobrescreve `getResourceMapper()`, `getDatasetVersion()` e `getStatsFieldRegistry()` / `getStatsSupportConfig()` (quando houver dimensões/métricas analíticas), além de `VersionedCreateUpdateResourceService` + `getEntityResourceVersion()` quando a entidade possuir `@Version`.
- [ ] Controller sobrescreve `getService()` e `getResponseId()`.
- [ ] `/schemas/filtered` resolve request e response; `/schemas/catalog` e `/schemas/domain` mantêm discovery sem duplicar schema inline; `/schemas/surfaces`, `/schemas/actions` e `GET /{resource}/capabilities` expõem apenas referências canônicas.

### Referências

#### Documentação Interna da Praxis Platform

- [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- [Options e Option-Sources](OPTIONS-ENDPOINT.md)
- [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md)
- [Admissão de Mutações de Recurso](RESOURCE-MUTATION-ADMISSION.md)
- [Erros e Respostas](ERROS-E-RESPOSTAS.md)
- [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
- [Guia de Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md)
- [Self-describing APIs](../concepts/self-describing-apis.md) · [Modelo Semântico](../concepts/semantic-resource-model.md) · [Data vs Domain vs UI Schema](../concepts/ui-schema-vs-data-schema.md) · [`@UISchema` e `x-ui`](../concepts/ui-schema.md) · [Metadata-driven & Backend-agnostic](../concepts/metadata-driven-backend-agnostic.md)
- [Spec: Custom Fields e Resource Facts](../spec/custom-fields-and-resource-facts.md) · [Spec: Determinações Reativas](../spec/reactive-determinations.md)
- [Visão Arquitetural](../architecture-overview.md)

#### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 6901 — JSON Pointer](https://datatracker.ietf.org/doc/html/rfc6901)
- **HTTP, Concorrência, PATCH e Idempotência:** [RFC 9110 — HTTP Semantics (`ETag`, `If-Match`, `412`, `302`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching (`Cache-Control: no-transform`)](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6) · [RFC 6585 — `428 Precondition Required`](https://datatracker.ietf.org/doc/html/rfc6585#section-3) · [RFC 5789 — HTTP `PATCH`](https://datatracker.ietf.org/doc/html/rfc5789) · [RFC 3986 — URI](https://datatracker.ietf.org/doc/html/rfc3986) · [IETF Draft — `Idempotency-Key` HTTP Header](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/) · [IETF Draft — HTTP `QUERY` Method](https://datatracker.ietf.org/doc/draft-ietf-httpbis-safe-method-w-body/)
- **Arquitetura, Segurança e Persistência:** [Richardson Maturity Model / HATEOAS (Martin Fowler)](https://martinfowler.com/articles/richardsonMaturityModel.html) · [DTO — PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html) · [Repository — PoEAA](https://martinfowler.com/eaaCatalog/repository.html) · [Optimistic Offline Lock — PoEAA](https://martinfowler.com/eaaCatalog/optimisticOfflineLock.html) · [CQRS](https://martinfowler.com/bliki/CQRS.html) · [OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/) · [Jakarta Persistence](https://jakarta.ee/specifications/persistence/) · [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/) · [Spring Data JPA](https://docs.spring.io/spring-data/jpa/reference/) · [PostgreSQL JSON/JSONB](https://www.postgresql.org/docs/current/datatype-json.html) · [Keyset Pagination (Use The Index, Luke)](https://use-the-index-luke.com/no-offset)
