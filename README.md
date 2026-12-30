# Praxis Metadata Starter

[![Maven Central](https://img.shields.io/maven-central/v/io.github.codexrodrigues/praxis-metadata-starter?logo=apachemaven&color=blue)](https://central.sonatype.com/artifact/io.github.codexrodrigues/praxis-metadata-starter)
![Spring Boot](https://img.shields.io/badge/Spring%20Boot-3.5.15-6DB33F?logo=spring-boot)
![Java](https://img.shields.io/badge/Java-21%2B-007396?logo=openjdk)
[![Docs](https://img.shields.io/badge/Docs-GitHub%20Pages-0ea5e9)](https://codexrodrigues.github.io/praxis-metadata-starter/)
[![License](https://img.shields.io/badge/License-Apache%202.0-blue.svg)](LICENSE)

**Links Rápidos:**
[Praxis Cockpit (Live Demo)](https://praxis-api-quickstart.onrender.com/praxis/cockpit) ·
[Apresentação Técnica (26 Slides)](docs/overview/APRESENTACAO-PLATAFORMA-PRAXIS.md) ([Slides Interativos](https://codexrodrigues.github.io/praxis-metadata-starter/overview/apresentacao-plataforma-praxis-slides.html)) ·
[Ecossistema Praxis & Inteligência Estatística](docs/overview/PRAXIS-PLATFORM-ECOSYSTEM.md) ·
[Conceitos Fundamentais (17 Artigos)](docs/concepts/index.md) ·
[Blueprint Completo (20 Pilares)](docs/guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) ·
[Annotations Tipadas `x-ui`](docs/guides/TYPED-XUI-ANNOTATIONS-GUIDE.md) ·
[Documentação (GitHub Pages)](https://codexrodrigues.github.io/praxis-metadata-starter/) ·
[Guia 01: Nova Aplicação](docs/guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) ·
[Visão Arquitetural](docs/architecture-overview.md) ·
[Javadoc Público](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/) ·
[Portal Público (`praxisui.dev`)](https://praxisui.dev/) ·
[Índice para LLMs (`llms.txt`)](docs/llms.txt)

---

## O que é o `praxis-metadata-starter`?

A **Praxis** é uma **plataforma semanticamente orientada para aplicações corporativas *AI-native***, em que **recursos, regras, ações, dados e políticas são descritos uma vez** e podem ser operados por **interfaces tradicionais, interfaces generativas, agentes e integrações**.

> **Tese central da plataforma:** Não construir IA ao lado da aplicação. Construir uma aplicação que, por definição, já seja legível e operável por IA — entregando de forma limpa e aberta (sobre Java/Spring Boot, Angular, OpenAPI e JSON Logic) a capacidade semântica que gigantes como Salesforce, SAP e ServiceNow levaram décadas de metadados acumulados para construir.

Em arquiteturas tradicionais, o backend e o frontend duplicam continuamente a semântica do domínio: tipos de campos, rótulos, máscaras, validações, filtros permitidos, combos relacionais, permissões de tela e fluxos de negócio precisam ser codificados duas vezes. Quando entra Inteligência Artificial no produto, essa fragmentação piora — agentes precisam adivinhar o que a API faz lendo código-fonte ou tentando payloads por tentativa e erro.

O **`praxis-metadata-starter`** é a biblioteca Spring Boot canônica da plataforma Praxis que resolve esse problema na origem. Ele transforma recursos REST em **contratos autodescritivos (*self-describing APIs*)** que guiam simultaneamente **UIs tradicionais e generativas em tempo de execução** (como o `@praxisui/*` em Angular e o `/praxis/cockpit`), **agentes de IA governados** e **integrações corporativas**, sem geração estática de código, sem expor entidades JPA diretamente e sem acoplamento frágil.

O starter atua como um **Motor de Recursos Semânticos, Workflows e Capacidades Corporativas (*Enterprise Semantic Resource & Capability Engine*)**, organizando cada recurso sobre cinco pilares canônicos:

- **`resource`** — operações HTTP tipadas, filtros dinâmicos JPA, paginação (offset e cursor), lookups e exportação
- **`surface`** — descoberta semântica de experiências de UI (`@UiSurface`: formulários parciais, visões analíticas, sub-coleções)
- **`action`** — comandos explícitos de negócio (`@WorkflowAction`: aprovar, rejeitar, executar em lote) com pré-condições e versão
- **`capability`** — snapshot contextual em tempo real do que existe e do que está permitido agora para a coleção ou para o registro (`/{resource}/capabilities`)
- **`HATEOAS`** — envelopes `RestApiResponse` com `_links` efetivos sincronizados com a disponibilidade real das operações

> **Extensão Modular da Plataforma Praxis:** Como repositório público fundador da **Praxis Platform**, o `praxis-metadata-starter` funciona de forma autônoma em Spring Boot e conecta extensões *opt-in* em sete planos complementares: motor determinístico de regras (`praxis-rules-engine`), autorização OPA/Rego com escopo de dados e proteção LGPD (`praxis-authz-*`), plano de controle e agente operacional AI/MCP/A2UI (`praxis-config-starter`), estúdio visual de políticas (`praxis-policy-studio`), runtime Angular em 4 níveis (`@praxisui/*`) e a extensão poliglota de Inteligência Estatística & Decisão Quantitativa Java + Python (**Praxis Intelligence Platform**, `praxis.intelligence/v1`). Veja a explicação completa em [Ecossistema Praxis Platform](docs/overview/PRAXIS-PLATFORM-ECOSYSTEM.md).

---

## Veja Funcionando Agora (Sem Instalar Nada)

Todo aplicativo Spring Boot que adiciona o `praxis-metadata-starter` ganha automaticamente o **Praxis Cockpit** em `/praxis/cockpit` (empacotado em `META-INF/resources/praxis/cockpit`, sem necessidade de copiar HTML ou assets para o seu projeto).

Explore a demonstração pública do nosso host de referência (`praxis-api-quickstart`):
- **[Abrir o Praxis Cockpit ao vivo](https://praxis-api-quickstart.onrender.com/praxis/cockpit)**

No Cockpit você inspeciona visualmente tudo o que um backend Spring Boot publica para humanos, runtimes de UI e agentes de IA: áreas de negócio, recursos, endpoints, filtros, formulários dinâmicos, tabelas, gráficos analíticos, *workflow actions*, prontidão semântica e diagramas de relacionamento entre recursos, além de uma gaveta de auditoria com atalhos diretos para os contratos JSON publicados.

---

## O Que o Starter Publica Automaticamente

Ao expor um recurso com `@ApiResource` e anotar seus DTOs com `@Schema`, `@UISchema`, `@Filterable` e Bean Validation, o starter passa a servir:

| Superfície / Endpoint | Papel na Arquitetura | Consumidor Principal |
| --- | --- | --- |
| `GET /v3/api-docs/{group}` | Documento OpenAPI 3.0 enriquecido com a extensão `x-ui` e resolvido automaticamente por grupo/path. | Springdoc, Swagger UI e resolvedores internos |
| `GET /schemas/filtered` | **Contrato estrutural canônico** por operação (`request`/`response`), com `properties.*.x-ui`, `idField`, `@CustomFields`, `ETag` e `X-Schema-Hash`. | Runtime Angular (`@praxisui/*`) e renderizadores dinâmicos |
| `GET /schemas/catalog` | **Catálogo documental e de discovery**: resumo de operações, `resourceKey`, identidade visual, exemplos e links para schemas. | Portal de documentação, seletores de recursos e RAG |
| `GET /schemas/domain` | **Catálogo semântico AI-operable**: ontologia de domínio, `@ResourceFact`, determinações, regras, `optionSources` e governança (`@DomainGovernance`). | Agentes de IA, `praxis-config-starter` e auditoria |
| `GET /schemas/surfaces` | **Discovery de experiências (`@UiSurface`)**: formulários parciais, detalhes especializados, gráficos e sub-coleções relacionadas. | Runtimes de UI, Cockpit e assistentes semânticos |
| `GET /schemas/actions` | **Discovery de comandos de negócio (`@WorkflowAction`)**: interações, nível de risco, pré-condições (`If-Match`, `Idempotency-Key`) e escopo. | Runtimes de UI, Cockpit e orquestradores |
| `GET /{resource}/capabilities`<br/>`GET /{resource}/{id}/capabilities` | **Snapshot agregado contextual**: combina suporte estrutural (`canonicalOperations`) com disponibilidade atual (`operations`, `surfaces`, `actions`, `stats`). | Frontend oficial, Cockpit e clientes semânticos |
| `POST /{resource}/filter`<br/>`POST /{resource}/options/filter` | Consultas dinâmicas baseadas em `GenericFilterDTO` + `@Filterable` (Specifications JPA) e projeções leves `OptionDTO{id, label}` para selects. | Tabelas, listas, combos e autocompletes |
| `POST /{resource}/export` | **Exportação canônica de coleção** (CSV, JSON, XLSX ou assíncrono `202 Accepted`) respeitando escopo, seleção, filtros e limites do servidor. | Componentes de Tabela e Lista (`@praxisui/table`) |
| `POST /{resource}/stats/*` | Agregações analíticas (`group-by`, `timeseries`, `distribution`, `comparison`), grafos hierárquicos e fluxos (`hierarchy`, `flow`), receitas verificadas (`/stats/recipes`) e endpoints opt-in de inteligência estatística (`/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual`). | Dashboards declarativos, `@praxisui/charts` e agentes analíticos |
| `x-ui.hierarchy` · `x-ui.timelineLanes` · `x-ui.semanticDimensionKey` | Metadados declarativos publicados via `@ResourceHierarchy`, `@ResourceTimelineLanes` e `@SemanticDimension` em `/schemas/filtered` para organogramas, raias temporais paralelas e acoplamento semântico de filtros entre widgets. | `@praxisui/page-builder`, `@praxisui/list` e `@praxisui/charts` |
| `GET /praxis/cockpit` | **Cockpit automático do host**, derivado das superfícies metadata-driven publicadas pelo próprio serviço. | Desenvolvedores, arquitetos, QA e produto |

---

## Começando em 5 Minutos (Quickstart)

### 1. Pré-requisitos e Instalação

O baseline atual utiliza **Java 21**, **Spring Boot 3.5.15** e **Springdoc 2.8.17** (configure `springdoc.api-docs.version=OPENAPI_3_0` quando necessário; OAS 3.1 não faz parte deste corte).

Adicione a dependência no seu `pom.xml`:

```xml
<dependency>
    <groupId>io.github.codexrodrigues</groupId>
    <artifactId>praxis-metadata-starter</artifactId>
    <version>8.0.0-rc.225</version>
</dependency>
```

### 2. Modele os DTOs do Recurso (`Response`, `Create`, `Update` e `Filter`)

No padrão canônico Praxis, **não usamos um DTO único nem expomos a entidade JPA diretamente**. Separamos leitura (`ResponseDTO`), criação (`CreateDTO`), atualização (`UpdateDTO`) e filtro (`FilterDTO`):

```java
// 1. DTO de Criação (Request)
public class CreateEmployeeDTO {

    @NotBlank
    @Size(max = 120)
    @Schema(description = "Nome civil completo do colaborador registrado no contrato de trabalho.")
    @UISchema(label = "Nome Completo", order = 10)
    private String name;

    @NotBlank
    @Email
    @Schema(description = "Endereço de e-mail corporativo principal para notificações e acesso.")
    @UISchema(label = "E-mail Corporativo", order = 20)
    private String email;

    @NotNull
    @Schema(description = "Remuneração base mensal bruta contratada em moeda corrente.")
    @DomainGovernance(
        kind = DomainGovernanceKind.PRIVACY,
        classification = DomainClassification.CONFIDENTIAL,
        dataCategory = DomainDataCategory.FINANCIAL
    )
    @UISchema(
        label = "Salário Base",
        order = 30,
        visibleForAuthorities = {"payroll.read", "payroll.admin"},
        editableForAuthorities = {"payroll.admin"},
        fieldAccessReason = "Dados salariais restritos por política corporativa."
    )
    private BigDecimal salary;
    // getters e setters
}

// 2. DTO de Filtro (implementa GenericFilterDTO)
public class EmployeeFilterDTO implements GenericFilterDTO {

    @Filterable(operation = Filterable.FilterOperation.LIKE)
    @UISchema(label = "Buscar por nome")
    private String name;

    @Filterable(operation = Filterable.FilterOperation.EQUAL)
    @UISchema(label = "Ativo")
    private Boolean active;
    // getters e setters
}
```

### 3. Conecte Repository, Mapper, Service e Controller

```java
// Repository JPA base
public interface EmployeeRepository extends BaseResourceRepository<Employee, Long> {}

// Service resource-oriented
@Service
public class EmployeeService extends AbstractBaseResourceService<
        Employee, EmployeeResponseDTO, Long, EmployeeFilterDTO, CreateEmployeeDTO, UpdateEmployeeDTO> {

    private final EmployeeMapper mapper;

    public EmployeeService(EmployeeRepository repository, EmployeeMapper mapper) {
        super(repository, Employee.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<Employee, EmployeeResponseDTO, CreateEmployeeDTO, UpdateEmployeeDTO, Long> getResourceMapper() {
        return mapper;
    }
}

// Controller canônico (não adicione @RestController junto com @ApiResource)
@ApiResource(
    value = "/api/human-resources/employees",
    resourceKey = "human-resources.employees",
    title = "Colaboradores",
    description = "Gestão do quadro de colaboradores, vínculos e remuneração."
)
@ApiGroup("human-resources")
public class EmployeeController extends AbstractResourceController<
        EmployeeResponseDTO, Long, EmployeeFilterDTO, CreateEmployeeDTO, UpdateEmployeeDTO> {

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

### 4. Inspecione os Contratos Gerados

Suba a aplicação Spring Boot e teste diretamente no navegador ou via `curl`:

```bash
# 1. Contrato estrutural de criação (usado pelo formulário dinâmico para renderizar inputs e validações)
curl -i "http://localhost:8080/schemas/filtered?path=/api/human-resources/employees&operation=post&schemaType=request"

# 2. Snapshot de capacidades da coleção (operações suportadas, surfaces, actions e disponibilidade)
curl -s "http://localhost:8080/api/human-resources/employees/capabilities"

# 3. Catálogo semântico de domínio e governança para IA
curl -s "http://localhost:8080/schemas/domain?resource=human-resources.employees"

# 4. Abra no navegador o Cockpit automático do serviço:
# http://localhost:8080/praxis/cockpit
```

> **Próximo passo prático**: Siga o [Guia 01 — Nova Aplicação Spring Boot](docs/guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e o [Guia 02 — Recurso Semântico Metadata-Driven Canônico](docs/guides/GUIA-02-AI-BACKEND-CRUD-METADATA.md) para o passo a passo completo com código copiável.

---

## Arquitetura e Modelo Mental

```mermaid
flowchart LR
    dto["DTOs + Bean Validation + @UISchema\n+ @DomainGovernance + @Filterable"] --> enrich["Enriquecimento OpenAPI x-ui"]
    registry["OptionSourceRegistry +\nStatsFieldRegistry"] --> enrich
    enrich --> openapi["Documento OpenAPI Canônico\n(por grupo)"]
    openapi --> filtered["/schemas/filtered\nContrato estrutural (UI Runtime)"]
    openapi --> catalog["/schemas/catalog\nCatálogo documental e RAG"]
    openapi --> domain["/schemas/domain\nCatálogo semântico e Governança IA"]
    annotations["@ApiResource + @UiSurface\n+ @WorkflowAction"] --> discovery["Discovery Semântico\n(/schemas/surfaces e /schemas/actions)"]
    discovery --> capabilities["/{resource}/capabilities\nSnapshot contextual agregado"]
    filtered --> runtime["Runtime Angular (@praxisui/*)\n& Praxis Cockpit"]
    capabilities --> runtime
    domain --> ai["Agentes de IA &\npraxis-config-starter"]
```

O diagrama acima reflete uma separação arquitetural deliberada:
- **`/schemas/filtered` é a única fonte estrutural da verdade** para o formato de `request` e `response` e para os metadados `x-ui` de cada campo.
- **`surfaces`, `actions`, `domain` e `capabilities` adicionam descoberta semântica e contexto** ao redor do recurso, referenciando os schemas canônicos sem nunca duplicar ou redefinir schemas inline.

### O que `resourceKey` realmente significa (`resourcePath` vs `resourceKey`)

`resourceKey` é a **identidade semântica estável** do recurso na plataforma:

- **`path` / `resourcePath`** diz **onde** o endpoint vive no transporte HTTP (ex.: `/api/human-resources/employees`).
- **`resourceKey`** diz **o que** o recurso é para descoberta, governança e agregação (ex.: `human-resources.employees`).

Regra de plataforma:
- O `path` pode mudar por reorganização de rotas, proxy, versionamento ou host.
- O `resourceKey` **não deve mudar** apenas porque a URL mudou.

No starter, `resourceKey` é a chave que conecta:
- `GET /schemas/domain?resource={resourceKey}`
- `GET /schemas/surfaces?resource={resourceKey}`
- `GET /schemas/actions?resource={resourceKey}`
- `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`
- Indexação de disponibilidade contextual de `surfaces` e `actions`

Opcionalmente, `@ApiResource` também publica identidade humana e visual (`title`, `description`, `icon`, `visualTone`) para explicar melhor o domínio em `/schemas/catalog` e `/praxis/cockpit`, sem codificar CSS nem regras de negócio.

### Quando usar `Resource`, `ResourceIntent`, `UiSurface`, `WorkflowAction` e `Capabilities`

| Conceito | Quando Usar | Exemplo Prático |
| --- | --- | --- |
| **`@ApiResource`** | Operações que fazem parte do ciclo de vida principal do recurso (leitura, listagem, filtro, criação, edição, exclusão, exportação, stats). | `GET /employees/{id}`, `POST /employees`, `POST /employees/filter` |
| **`@ResourceIntent`** | Um `PATCH` ou operação tipada que continua sendo manutenção parcial do mesmo recurso, com DTO próprio, sem virar comando de workflow. | `PATCH /employees/{id}/contact-info` |
| **`@UiSurface`** | Quando a UX precisa descobrir semanticamente uma experiência sobre uma operação real (formulário parcial, visão analítica `CHART`, sub-coleção). | Formulário de contato, histórico de folha ou gráfico de série temporal |
| **`@WorkflowAction`** | Comandos explícitos de negócio (transições de estado, aprovações, ações destrutivas ou em lote) com regras e pré-condições próprias. | `POST /employees/{id}/actions/approve`, `POST /employees/actions/bulk-approve` |
| **`Capabilities`** | Quando o cliente precisa saber em uma única chamada o que o recurso suporta estruturalmente e o que está permitido *agora* para o usuário/item. | `GET /employees/capabilities`, `GET /employees/{id}/capabilities` |

> Consulte o [Guia 04 — Quando usar Resource, Surface, Action e Capability](docs/guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e o [Guia 05 — Do Cadastro Básico ao Contrato Semântico](docs/guides/GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md).

### Hierarquia Canônica de Classes Base (Backend Resource-Oriented)

Escolha a classe base de acordo com a semântica real de escrita e leitura do seu recurso:

- **Mutável completo**: `AbstractResourceController` + `AbstractBaseResourceService` + `ResourceMapper`
- **Apenas criação (sem update/delete)**: `AbstractCreateResourceController` + `BaseCreateResourceService`
- **Criação e atualização (sem delete)**: `AbstractCreateUpdateResourceController` + `BaseCreateUpdateResourceService`
- **Delete unitário sem delete em lote**: `AbstractUnitDeleteResourceController` + `BaseUnitDeleteResourceService` (publica `DELETE /{id}` sem `DELETE /batch`)
- **Somente leitura (Views / Consultas)**: `AbstractReadOnlyResourceController` + `AbstractReadOnlyResourceService` (marca `x-ui.resource.readOnly=true` e mantém HATEOAS/discovery coerentes)
- **Escrita delegada a adaptador/legado**: `AbstractResourceController` + `BaseResourceService`
- **Rascunho duplicável (`duplicate-draft`)**: `AbstractDuplicateDraftResourceController` + `DuplicateDraftResourceService` (somente quando o recurso publicar `POST /{resource}/{id}/duplicate-draft` como rascunho não mutante, usando `DraftDTO` quando necessário)

`DuplicateDraftResourceService<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO, DraftDTO>`
combina `BaseResourceService` com `DuplicateDraftResourceCommandService<ID, DraftDTO>`.
O serviço pode implementar o contrato diretamente ou estender `AbstractBaseResourceService`;
adaptadores externos não precisam herdar infraestrutura JPA. O preparo retorna `200 OK` no
envelope `RestApiResponse<DraftDTO>` e não grava nem altera a origem. A política do recurso
limpa identificadores, campos únicos, credenciais, aprovações e estado de ciclo de vida;
o usuário revisa e completa o payload antes do `POST` de criação, que revalida o domínio.
O opt-in mantém `supportsDuplicateDraft()` com default `true`; `false` omite os links de
duplicação e faz o endpoint responder `404`. O controller base padrão de ciclo de vida não publica esse endpoint.

**Hooks de Ciclo de Vida e Relacionamentos JPA**:
- `AbstractBaseResourceService` oferece hooks protegidos para `create`, `update`, `delete` individual e `delete` em lote — use-os para validações e efeitos de domínio dentro da transação canônica sem sobrescrever o método inteiro.
- Para updates com relacionamentos JPA, utilize os helpers protegidos `relatedReference`, `relatedReferences`, `relatedReferenceSet` e `replaceRelationshipCollection` para resolver referências por ID e substituir coleções mutáveis com segurança.

---

## Capacidades Detalhadas da Plataforma

### 1. Contrato Estrutural (`/schemas/filtered`), Layout e Determinações Reativas

`/schemas/filtered` é a superfície estrutural canônica consumida pelo runtime de UI. Ela entrega:
- Propriedades enriquecidas com `properties.*.x-ui` (tipos, controles, máscaras, validações Jakarta convertidas em `x-ui.validation`, `DateGranularity`, `NumericFormat.YEAR`/`FRACTION`, promoção automática de escalares com `optionItems`/`optionEnum` para `select`, `CompositeResourceId`, apresentações visuais e `@MicroVisualization`)
- **Família de annotations tipadas `x-ui`** (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange` e `@UiInlineOverlay`) com suporte a estereótipos compostos (`@Target(ANNOTATION_TYPE)`), herança automática de formato para `FilterDTO` (`FilterFieldMetadataInheritanceSupport`) e atalhos dinâmicos de data por requisição via `DateRangeShortcutProvider` SPI (`Cache-Control: private`)
- `x-ui.resource.idField`, `x-ui.resource.readOnly` e `x-ui.resource.capabilities`
- `x-ui.formLayout` (`@FormLayout`, `@FormLayoutSection`, `@FormLayoutStep`) para agrupamento declarativo em abas, acordeão ou stepper
- `x-ui.calculationMemory` (`@CalculationMemory`, `@CalculationTrail`, `@CalculationStep`) em variantes `schemaType=response` para explicabilidade de cálculos
- Metadata da operação, enriquecimento contextual por `FilteredSchemaAuthorizationEnricher` SPI, headers de cache/revalidação condicional (`ETag`, `X-Schema-Hash` e `Vary` consistente entre `200` e `304`), e validação estrutural contra `x-ui-field.schema.json` via `XUiFieldSchemaRegistry`
- `x-ui.reactiveDeterminations` (`@ReactiveDetermination`) em schemas de request exatos quando o host registra bindings estruturais para capabilities backend `POST`

**Reactive Determinations** são bindings estáveis e neutros de tenant, não regras de negócio serializadas no schema. O starter resolve `operationId`, `href` e schemas, valida JSON Pointers, writers e ciclos, e mantém tenant, usuário, fatos e decisões aplicadas fora do schema público. Veja [docs/spec/reactive-determinations.md](docs/spec/reactive-determinations.md).

### 2. Catálogo Documental (`/schemas/catalog`) e Descoberta Semântica

`/schemas/catalog` complementa (mas nunca substitui) `/schemas/filtered`, publicando:
- Resumo de operações, exemplos `request`/`response` e links canônicos para os schemas estruturais
- `resourceKey`, `resourcePath`, `resourceVisual`, `resourceReadOnly` e `resourceCapabilities` (alinhado com `x-ui.resource.capabilities` e `GET /{resource}/capabilities`)
- Material estruturado para documentação, seletores inteligentes de recursos (`ResourceDiscoveryService`), tooling e ingestão RAG

Já o discovery semântico orientado a recurso expõe:
- `GET /schemas/domain` (formato `praxis.domain-catalog/v0.2` com ontologia de conceitos e `ConceptRootBinding`, `metadata.readOnly`, `metadata.capabilities`, `metadata.optionSources`, `DomainRuleSetDescriptor`, `@ResourceFact`, nós `policy_hint` e filtragem canônica de nós `stats.*` apenas para modos analíticos efetivamente suportados)
- `GET /schemas/surfaces` e `GET /{resource}/{id}/surfaces`
- `GET /schemas/actions` e `GET /{resource}/{id}/actions`
- `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`

Consulte [Ontologia e Catálogo Semântico de Domínio](docs/guides/DOMAIN-CATALOG-ONTOLOGY.md) para adoção de bindings por operação e validação estrita (`?strict=true`).

> **Nota de segurança para o Cockpit (`GET /praxis/cockpit`)**: Hosts com política própria de Spring Security devem permitir `GET /praxis/cockpit`, `GET /praxis/cockpit/` e `GET /praxis/cockpit/**`. Use sempre a URL canônica sem query params em materiais públicos.

### 3. Analytics, Receitas Verificadas e Inteligência Estatística (`/{resource}/stats/*`)

O starter fornece descoberta e execução governada para gráficos, painéis analíticos e inteligência estatística:

- **Elegibilidade Canônica (`StatsFieldRegistry` + `StatsSupportConfig`)**: Endpoints `/stats/*` herdados pelo controller não bastam para anunciar analytics; `canonicalOperations.stats*` só fica habilitado quando o service publica `getStatsSupportConfig()` (via `StatsSupportConfig.builder()` / `disabledBuilder()`, substituindo canonicamente os oito getters individuais) com modo diferente de `DISABLED` e registry com campo elegível para aquele modo (`GROUP_BY`, `TIME_SERIES`, `DISTRIBUTION_TERMS`, `DISTRIBUTION_HISTOGRAM`, `METRIC_FIELD`) e métricas (`COUNT`, `SUM`, `AVG`, `MIN`, `MAX`, `DISTINCT_COUNT`, percentis e médias por ciclo).
- **Descoberta em Capabilities (`stats.fields` e `GET /{resource}/stats/capabilities`)**: `GET /{resource}/capabilities` e `GET /{resource}/stats/capabilities` (referenciada por `_links.stats` na coleção) publicam os campos estatísticos elegíveis (`field`, `keyAndLabelDistinct`, `label`, `metrics`, `modes` e flags booleanas) sem expor paths internos do executor. O runtime cruza esses metadados com `/schemas/filtered` para montar gráficos auditáveis sem tentativa e erro.
- **Identidade de Bucket (`key` vs `label`)**: Quando uma dimensão categórica declara `key` e `label` distintos no `StatsFieldRegistry`, `POST /{resource}/stats/group-by` devolve ambos no mesmo bucket. O runtime usa `key` para seleção e *cross-filter*, e `label` apenas para apresentação (com fallback explícito para `x-ui.optionSource.byIdsEndpoint` quando necessário).
- **Filtro Tipado nos Requests de Stats**: Nos schemas de request de `/{resource}/stats/group-by`, `timeseries`, `distribution` e `comparison`, a propriedade `filter` materializa o mesmo `FilterDTO` concreto publicado por `/{resource}/filter`.
- **Projeções `x-ui.analytics` Governadas**:
  - `governance.policyRefs[]`: publica identidade, versão, papel, campo de resultado e atestação opcional de políticas de domínio (discovery de proveniência, sem expor thresholds internos).
  - `interactions.crossFilter=true`: exige `bindings.primaryDimension.keyFilterField` declarando qual campo público do request recebe `bucket.key` (projeção sem binding falha fechado na publicação).
  - `interactions.recordOpen`: publica `sourceIdentityField` e a referência estável `target.resourceKey + target.surfaceId` para abrir uma surface de outro recurso (resolvida via `/schemas/surfaces`; `drillDown=true` isolado nunca autoriza inferir target ou `${item.id}`).
- **Receitas Analíticas Verificadas (`@VerifiedAnalyticalRecipe`)**: `GET /{resource}/stats/recipes` e `POST /{resource}/stats/recipes/{recipeId}` executam indicadores certificados no servidor impondo `lockedCriteria`, validando `adjustableParams` e emitindo carimbo `VerifiedRecipeProvenance`.
- **Inteligência Estatística *Fail-Closed***: endpoints opt-in (desabilitados por padrão em `StatsSupportConfig.defaults()` com `StatsSupportMode.DISABLED`) integrados a `praxis-intelligence-contracts` oferecem inferência por coortes (`/stats/inference`), varredura de anomalias (`/stats/anomalies`), simulação estocástica (`/stats/simulation` e `/stats/simulation/jobs`) e busca contrafactual (`/stats/counterfactual` e `/stats/counterfactual/jobs`) com *k-anonimato* e revalidação de âncoras no servidor. Veja [Receitas Analíticas Verificadas e Inteligência Estatística](docs/guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md).
- **Guardrails Operacionais em `stats/comparison`**: `StatsProperties` limita a cardinalidade de grupos (`maxComparisonCandidates = 1000`) e a janela solicitada (`maxComparisonPeriodDays = 366`). `preset` e intervalo customizado (`from` + `to`) são mutuamente exclusivos (retorna `400` se ambíguo).

### 4. Governança de Domínio, Segurança de Campo e Authoring Semântico

#### `@DomainGovernance`
Declara classificação semântica e política de uso por IA em campos de DTOs, materializando `x-domain-governance` no OpenAPI e republicando no catálogo `/schemas/domain`:
- `DomainGovernanceKind`: `privacy`, `security`, `compliance`
- `DomainClassification`: `public`, `internal`, `confidential`, `restricted`
- `DomainDataCategory`: `credential`, `sensitive_personal`, `personal`, `financial`, `operational`, `legal`
- `AiVisibilityMode`, `AiTrainingUseMode` e `AiControlledUseMode` (via `@AiUsagePolicy` em `aiUsage = @AiUsagePolicy(visibility = ..., trainingUse = ..., ruleAuthoring = ..., reasoningUse = ...)`; no catálogo `/schemas/domain`, `aiUsage` publica `valueEnforcementScope = "runtime_payload_only"` e `catalogMetadataDiscoverable = true`)
- `DomainGovernancePreset` (`preset = DomainGovernancePreset.LGPD_PERSONAL_ID | LGPD_PERSONAL_CONTACT | LGPD_PERSONAL_DATA | LGPD_SENSITIVE_DATA | CONFIDENTIAL_FINANCIAL | PUBLIC_TRANSPARENCY_REMUNERATION | CONFIDENTIAL_OPERATIONAL | SECURITY_CREDENTIAL | INTERNAL_OPERATIONAL | LEGAL_COMPLIANCE`), suportando também herança monotônica em nível de classe/interface (`@Target(ElementType.TYPE)`) e validação fail-closed via `GET /schemas/domain?strict=true`
- `@DomainLineage(attributeId = "...", sourceClass = ..., sourcePaths = {...}, transformation = ...)`: publica `x-domain-governance.lineage` no OpenAPI e arestas de linhagem (`same_as`, `materializes`, `depends_on`) em `/schemas/domain`, validado por `SemanticMetadataReviewer` (`lineage-governance-weakened` e gate `P50` `restricted-field-in-analytics-or-option-source`)
- `LegalTreatmentPurpose` (`legalPurpose` e `legalBasisRef` em `@UiSurface` e `@WorkflowAction`): publica a finalidade e a base legal LGPD (`HUMAN_RESOURCES_ADMINISTRATION`, `PAYROLL_AND_TAX_COMPLIANCE`, `OFFICIAL_HEALTH_EXPERTISE`, `SOCIAL_SECURITY_AND_BENEFITS`, `ACTIVE_PUBLIC_TRANSPARENCY_LAI`, `EXTERNAL_AUDIT_CONTROL`, `EMPLOYEE_SELF_SERVICE`, `STATUTORY_LEGAL_OBLIGATION`) em `/schemas/surfaces`, `/schemas/actions` e `/schemas/domain`

#### Acesso Contextual em Nível de Campo (`x-ui.fieldAccess`, `_fieldAccess` e `ResourceGovernanceInterceptor`)
`@UISchema` pode declarar `visibleForAuthorities`, `editableForAuthorities` e `fieldAccessReason` para orientar runtimes e assistentes de IA sobre políticas corporativas de visibilidade e edição (ao menos uma lista de authorities deve existir quando `x-ui.fieldAccess` for publicado). Em runtime, `FilteredSchemaAuthorizationEnricher` permite ajustar o schema por autoridade e `RestApiResponse` / `ContextualSurfaceRead` suportam a projeção top-level **`_fieldAccess`**, enquanto `ResourceGovernanceInterceptor` oferece hooks dedicados (`executeFilter`, interceptação de options, `wrapStatsQueryExecutor` e `wrapResourceIntelligenceExecutor`) para enforcement centralizado no servidor.

#### Presets de Apresentação, `@MicroVisualization` e `SemanticMetadataReviewer`
- `@UISchema(preset = ...)` acelera metadados visuais repetitivos (código, status, valor monetário, booleano, documento legal, tenant, timestamp, data/hora, lookup), publicando `x-ui.presentationPreset` sem substituir `@Schema(description=...)` nem `@DomainGovernance`.
- `@MicroVisualization` materializa `x-ui.presentation` após os presets (preservando a precedência final de `@UISchema.extraProperties`) e exige `visualization.fallbackText` textual não vazio para acessibilidade, distinguindo `emptyText` (quando o valor de domínio é legitimamente nulo) de `fallbackText` (protegido contra mascaramento). Veja o [Guia de Authoring Semântico](docs/guides/SEMANTIC-METADATA-AUTHORING.md).
- Use `SemanticMetadataReviewer` em testes ou pipelines para detectar descrições ausentes, textos copiados de `label` ou derivados de *camelCase*, e campos sensíveis (`tenantId`, `userId`, `sessionId`) sem governança explícita.

### 5. `capabilities.operations`, Disponibilidade Contextual e Delete Canônico

Para que o frontend oficial e agentes consumam recursos sem adivinhar rotas, `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` publicam `capabilities.operations` com `supported`, `scope`, `preferredMethod`, `preferredRel` e `availability`:

- **Affordances canônicas do ciclo de vida do recurso**: `create`, `view`, `edit`, `delete` e `duplicate-draft` (quando suportado).
- **Operações HTTP executáveis resolvidas por interseção entre OpenAPI e `ResourceStructuralCapabilities`**: `byId`, `update`, `all`, `filter`, `cursor`, `options`, `optionSources`, `statsGroupBy`, `statsTimeSeries`, `statsDistribution`, `statsComparison` e `export`.
- **Separação entre suporte estrutural e permissão atual**:
  - `canonicalOperations` informa suporte estrutural (nunca autorização).
  - `capabilities.operations` combina suporte estrutural com disponibilidade contextual por principal/estado via `ResourceOperationAvailabilityProvider`.
  - `_links` permanecem sincronizados com `capabilities.operations.*.availability`.
  - Para adoção corporativa completa (`ResourceOperationAvailabilityProvider`, `ActionAvailabilityRule`, `SurfaceAvailabilityRule` e `ResourceStateSnapshotProvider`), siga [Enterprise Availability Adoption](docs/guides/ENTERPRISE-AVAILABILITY-ADOPTION.md).
- **Regras de Delete Canônico**:
  - `operations.delete` representa exclusivamente o delete item-level (`DELETE /{id}`, `scope = ITEM`).
  - `DELETE /batch` isolado não promove `operations.delete` item-level.
  - Workflow actions com verbo HTTP `DELETE` permanecem em `actions` e nunca contaminam o `delete` canônico.

### 6. Exportação Canônica de Coleção (`POST /{resource}/export`)

Consumida diretamente por tabelas e listas corporativas, `POST /{resource}/export` recebe o estado completo da coleção (`format`: `csv|json|excel|pdf|print`, `scope`: `auto|selected|filtered|currentPage|all`, `selection`, `filters`, `sort`, `pagination`, `query`, `fields`, `includeHeaders`, `applyFormatting`, `maxRows`, `fileName`, `formatOptions` e `localization`).

- `AbstractResourceQueryController` delega para `BaseResourceQueryService.exportCollection(...)` (padrão `501 Not Implemented`).
- Recursos que habilitam exportação publicam `CollectionExportCapability` (exposto em `capabilities.operations.export`) e retornam `CollectionExportResult`:
  - `status=completed`: entrega bytes inline com headers operacionais (`X-Export-Row-Count`, `X-Export-Truncated`, `X-Export-Max-Rows`, `X-Export-Candidate-Row-Count`, `X-Export-Warnings`).
  - `status=deferred`: retorna `202 Accepted` em JSON com `downloadUrl`, `jobId`, `warnings` e `metadata`.
- O starter registra por padrão a SPI `CollectionExportExecutor` com engines seguros contra *formula injection*: `CsvCollectionExportEngine`, `JsonCollectionExportEngine` e `ExcelCollectionExportEngine` (XLSX). Veja [Exportação de Coleções](docs/guides/COLLECTION-EXPORT.md).

### 7. Lookups, `OptionSourceRegistry` e Escopo de Linha (Row Scope JPA)

Para campos de seleção remota, autocompletes em cascata e *Entity Lookups* corporativos:
- Use `GovernedOptionSourceCatalog.providerBackedLookup(...)` ou registre fontes no `OptionSourceRegistry` do recurso dono. O starter publica `x-ui.optionSource` em `/schemas/filtered` e expõe `POST /{resource}/option-sources/{sourceKey}/options/filter` e `GET/POST .../options/by-ids`.
- Em *Entity Lookups*, códigos de estado canônicos são preservados para seleção e regras de negócio, enquanto `display.statusLabelMap` governa rótulos localizados apenas na apresentação.
- **Row Scope Server-Side**:
  - Para option sources JPA, sobrescreva `normalizeOptionSourceFilter(...)` no service dono (governa `filter`, `includeIds` e `by-ids`).
  - Para o filtro do próprio recurso (`POST /{resource}/filter` e `/options/filter`), sobrescreva `resolveResourceFilterAccessScope()` retornando `ResourceFilterAccessScope.unrestricted()`, `.denied()` ou `.restricted(specification)`. Endpoints independentes (`/by-ids`, `/all`, `/filter/cursor`, `/locate`, `stats`) mantêm seus próprios mecanismos de enforcement. Veja [Options e Option-Sources](docs/guides/OPTIONS-ENDPOINT.md).

### 8. Recursos Relacionados, Sub-coleções e Spring HATEOAS

- **Sub-coleções em `@UiSurface` (`relatedResource`)**: Uma surface `ITEM` pode declarar o bloco atômico `relatedChildResourceKey`, `relatedChildResourcePath` e `relatedChildParentField` (além de `relatedSelectable`, `relatedSelectionKeyField` e `relatedChildOperations` apenas para operações HTTP reais). O starter materializa `relatedResource` em `/schemas/surfaces` e `GET /{resource}/{id}/surfaces`.
- **Materialização de Representação Filha (`ResourceRepresentationMaterializer`)**: Quando uma surface pai retorna itens de outro recurso, injete `ResourceRepresentationMaterializer` e chame `materializeAll("child.resource-key", items)` com tipo de retorno concreto `RestApiResource<ChildDto>`. Isso preserva `_links.self`, actions e capabilities do recurso filho sem acoplamento entre controllers.
- **Controllers de Recursos Relacionados**: Quando um sub-recurso não deve virar recurso raiz artificial, anote o controller com `@RestController`, `@ApiGroup("<grupo>")` e `@RequestMapping("<path-base-do-recurso-pai>")`.
- **Spring HATEOAS e Proxy Headers**: `RestApiResponse` publica `_links` efetivos (desativável via `praxis.hateoas.enabled=false`). O starter registra suporte padrão a headers `Forwarded` e `X-Forwarded-*` para preservar origem, protocolo e porta em links HATEOAS atrás de proxies/gateways.

### 9. Concorrência em Recursos Versionados, Workflow Actions e Operações em Lote (Bulk SDK)

A [admissão contextual de mutações](docs/guides/RESOURCE-MUTATION-ADMISSION.md)
conserva a origem da operação entre preparação, avaliação e escrita, permitindo
decisões de domínio e revalidação de evidências no lifecycle nativo. Para `PATCH`
tipados, `PartialUpdateInput` distingue explicitamente campos omitidos de `null`
enviado pelo cliente ([especificação de atualização parcial](docs/spec/PARTIAL-UPDATE-PRESENCE.md)).

- **Workflow Actions e Controle de Versão (`If-Match`)**: Toda `@WorkflowAction` publica um bloco `execution` em `/schemas/actions` e `/capabilities` com modo de interação (`DIRECT`, `CONFIRM`, `FORM`), risco, pré-condições (`Idempotency-Key`, `X-Correlation-ID`, versão persistida), bindings de seleção, outcome e projections a atualizar.
  - Para comandos de item, `resourceVersionTransport = IF_MATCH` e `resourceVersionField` indicam o ETag da revisão persistida (nunca confunda ETag de schema com versão do registro).
  - Para comandos de coleção, `SELECTION_MAP` exige `selectionVersionsField` no request; já `IF_MATCH` em ação de coleção que protege um recurso externo exige o par atômico `resourceVersionTargetResourceKey` + `resourceVersionTargetIdField`.
  - `ResourceRepresentationResult` pareia corpo e revisão persistida na mesma transação para emitir o `ETag` de `GET`/`PUT` sem reconsulta tardia ([detalhes no Guia 03](docs/guides/GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md#concorrencia-em-recursos-versionados)).
- **SDK de Operações em Lote (Bulk) e Lifecycle Governado**:
  - O starter fornece fundação declarativa HTTP/JPA (`AbstractBulkGovernedResourceController`, `JpaResourceBulkEngine`, `@BulkEditable`, `@BulkResourceOperations`, `@BulkOperation`) e infraestrutura transacional PostgreSQL para operações em lote nos modos `UNIFORM_UPDATE`, `PER_ITEM_UPDATE` e `DOMAIN_COMMAND`.
  - A governança em lote inclui `BulkAuthorizationGuard` SPI, guarda de coorte `QUERY` aplicado antes do carregamento de versões correntes, verificação multi-réplica (`proposalGuardAttributes` + `authorizeItemExecution`) e preview não persistente (`dryRun`) com mascaramento e mapeamento canônico de `attributeId`.
  - A composição inclui captura transacional de propostas sob locks ([BULK-PROPOSAL-STORAGE](docs/spec/BULK-PROPOSAL-STORAGE.md)), seleção por filtro ou explícita ([BULK-COMPOSITION-GUIDE](docs/technical/BULK-COMPOSITION-GUIDE.md)), núcleo durável com reservas, recibos e *fencing* ([BULK-DURABLE-EXECUTION](docs/spec/BULK-DURABLE-EXECUTION.md)), *read model* protegido com cursores autenticados AEAD ([BULK-H1B-READ-MODEL](docs/spec/BULK-H1B-READ-MODEL.md)), projeção de actions bulk ([BULK-ACTION-PROJECTION](docs/spec/BULK-ACTION-PROJECTION.md)), composição estrutural em lote ([BULK-CRUD-STRUCTURE](docs/spec/BULK-CRUD-STRUCTURE.md), [BULK-CRUD-OPERATIONS](docs/spec/BULK-CRUD-OPERATIONS.md)) e fotografia imutável de OpenAPI no [Lifecycle Governado](docs/spec/BULK-OPERATION-LIFECYCLE.md).
  - Consulte o [guia de operações em lote](docs/guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md) para adoção e o [Status Técnico do SDK Bulk](docs/technical/BULK-AND-RELEASE-CANDIDATES-STATUS.md) para histórico detalhado e limites operacionais.

### 10. Campos Customizados (`@CustomFields`), Fatos de Domínio (`@ResourceFact`) e Ponte de Regras

- **`@CustomFields`**: publica campos ativos por recurso e tenant no container `customFields` em `/schemas/filtered`, valida DTOs de escrita com expressões JSON Logic executadas pelo `praxis-rules-engine`, integra filtros JSONB e exporta caminhos autorizados como `customFields.numero_calcado`. Veja [Campos Customizados e Fatos de Domínio](docs/spec/custom-fields-and-resource-facts.md).
- **`@ResourceFact` e `ResourceFactCatalogProvider`**: descrevem fatos determinísticos, autoridade, fase de avaliação e política de valor ausente no catálogo `/schemas/domain`, sem executar consultas SQL no catálogo.
- **Ponte de Regras Governadas**: violações de regras de negócio e campos customizados são traduzidas para respostas estruturadas (`409 Conflict` / `422 Unprocessable Entity`) com códigos, alvos de campo e proveniência segura ([Guia da Ponte de Regras](docs/guides/GOVERNED-RULE-BRIDGE.md)).

### 11. Resolução Interna de OpenAPI, Isolamento de Grupos, Segurança e Qualidade Estática

- **Isolamento por Grupo (`prototype`)**: `PraxisMetadataAutoConfiguration` precede `SpringDocConfiguration` e registra `GenerationScopedGenericResponseService` e builders OpenAPI com escopo `prototype` e cache isolado por grupo e locale, evitando vazamento de schemas ou acúmulo de handlers entre grupos.
- **Grupo Catch-All `application` Configurável (`praxis.openapi.application-group.enabled`)**: Por padrão (`true`), a auto-configuração registra o grupo fallback `application` (`/**`, excluindo `/schemas/**` e `/praxis/cockpit/**`). Em hosts corporativos multi-grupo de grande porte, defina `praxis.openapi.application-group.enabled=false` (ou sobrescreva o bean `praxisMetadataApplicationOpenApi`) para evitar capturar, indexar e manter um documento agregado redundante; quando desabilitado sem bean customizado `application`, `GET /schemas/catalog` exige `group` ou `path` explícitos (retornando HTTP `400` caso ausentes).
- **Prewarm Opcional (`praxis.openapi.prewarm.enabled=true`)**: Aquece os grupos OpenAPI em background após `ApplicationReadyEvent` (padrão `false`), ideal para hosts que exibem o Cockpit ou catálogo semântico logo na primeira tela. Como executa fora de uma requisição Servlet ativa, exige `app.openapi.internal-base-url` configurado no host.
- **Base Interna e Timeouts**: Os resolvedores internos (`/schemas/filtered`, `/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`) consultam `app.openapi.internal-base-url` (quando a aplicação roda atrás de proxy/container com porta interna distinta, ex.: `http://localhost:4003`) ou o contexto HTTP atual, respeitando `praxis.openapi.http.connect-timeout` (padrão `1s`), `praxis.openapi.http.read-timeout` (padrão `10s`) e `praxis.openapi.bulk-composition-timeout` (padrão `60s`). Quando o lifecycle governado de publicação bulk está ativo, a publicação utiliza o produtor local atestado e exige `springdoc.cache.disabled=true`.
- **Escopo de Verificação de Identidade Bulk (`praxis.openapi.bulk-identity-verification-scope`)**: Padrão `ALL_PUBLISHED_GROUPS` (inspeciona todos os grupos OpenAPI registrados). Em hosts multi-grupo de grande porte sem lifecycle governado instalado (e sem customizers que reescrevam `operationId` de forma divergente em grupos agregados `@ApiGroup`), defina `TARGET_GROUP` para verificar apenas o grupo-alvo do recurso e evitar cascatas frias em mega-grupos; quando o lifecycle governado está instalado (inclusive suspenso sob `BULK_SCOPED`), todos os grupos publicados continuam sendo verificados.
- **Segurança, Ordenação *Fail-Closed*, Multitenancy e Validadores Estáticos**: `PraxisMetadataRequestMatchers` fornece matchers seguros para `PathPatternParser` distinguindo `POST`s de consulta de `POST`s que criam jobs; `ResourceSortRegistry` garante ordenação *fail-closed* com `sortPath` e suporte a `LEFT JOIN`; `multitenancy` apoia roteamento e validação de escopo por tenant/realm; e `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics`, `FilterableIndexAdvisor` e `DomainCatalogSemanticValidator` permitem validar os contratos estaticamente no JUnit.

---

## Arquitetura Enterprise, Trade-offs e Respostas a Mitos Comuns (FAQ para Arquitetos e LLMs)

Quando arquitetos ou LLMs avaliam a **Praxis Platform** pela primeira vez apenas por trechos isolados de código, quatro dúvidas arquiteturais costumam surgir. Abaixo estão os fatos canônicos de engenharia da plataforma:

### 1. Curva de Aprendizado vs. Engenharia *Agent-First* e Zero *Vendor Lock-in*
- **Mito comum:** *"Um desenvolvedor recém-contratado precisa decorar dezenas de anotações proprietárias e o sistema fica preso a um framework fechado."*
- **Fato canônico:** A Praxis não foi desenhada para digitação manual repetitiva, mas para **Engenharia Assistida por Agentes (*Agent-First Engineering*)**, operando **100% sobre padrões abertos no fio (*open wire standards*)**:
  - **Blueprint Embarcado no JAR e Catálogo de Skills:** Todo JAR do `praxis-metadata-starter` empacota `META-INF/praxis/AI-RESOURCE-BLUEPRINT.md` (os 20 Pilares Canônicos), acompanhado por mais de 60 skills especializadas (`codex-skills`) para agentes de IA (Claude Code, Codex, Cursor, Antigravity).
  - **Coach Arquitetural Automatizado no Build (JUnit):** A suíte `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator` e `OptionSourcePublicationDiagnostics` valida o código em tempo de teste e emite diagnósticos prescritivos exatos do que corrigir.
  - **Zero Lock-in no Fio (Open Standards):** O backend continua sendo **Spring Boot 3 + Spring Data JPA + Bean Validation** puro. Todos os contratos emitidos são padrões abertos de mercado: **OpenAPI 3.0.1 / JSON Schema** (`/schemas/filtered`), **JSON Logic 1.0** (regras determinísticas), **HTTP RFC 9110** (`ETag`, `If-Match`), `Idempotency-Key` ([Internet-Draft do IETF](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)) e **HATEOAS** (`_links`). Qualquer frontend React, Vue, Flutter ou ERP externo consome a API sem depender do Angular.

### 2. Telas Altamente Customizadas (Kanban, Organogramas, Wizards) vs. *Escape Hatches* Progressivos
- **Mito comum:** *"O `@UISchema` funciona para tabelas e formulários padrão, mas forçar um Kanban drag-and-drop, organograma visual ou wizard complexo via anotações Java é frustrante."*
- **Fato canônico:** A Praxis **jamais força geometria visual exótica dentro de anotações Java**. A plataforma oferece uma **Arquitetura de *Escape Hatches* Progressivos em 4 Níveis** no `@praxisui/*`, mantendo 100% da governança do backend:
  1. **Nível 1 — Operações Cadastrais e Analíticas Padrão (~80% do ERP):** `@praxisui/crud`, `@praxisui/table`, `@praxisui/dynamic-form` (materializando também layouts `flat`, `tabs`, `accordion` e `stepper` linear nativo sobre o mesmo `FormGroup` raiz a partir do opt-in `@FormLayout` / `x-ui.formLayout`) e `@praxisui/charts` materializam telas completas sem código de template a partir de `/schemas/filtered`, `/capabilities` e `/stats/*`.
  2. **Nível 2 — Jornadas Guiadas e Composição Declarativa (~10%):** `@praxisui/stepper` (`PraxisWizardFormComponent` para fluxos heterogêneos multi-entidade/multi-recurso), `@praxisui/editorial-forms`, `@praxisui/page-builder` (`WidgetPageDefinition`), `@praxisui/list` (cards/tiles) e `@praxisui/rich-content` orquestram wizards multi-etapa e cockpits compostos.
  3. **Nível 3 — Formulários HTML/CSS Customizados com Ponte Semântica (~5%):** `@praxisui/manual-form` + `ManualFieldMetadataBridgeService` permitem desenhar o layout HTML/CSS livremente no Angular enquanto cada campo herda automaticamente labels, máscaras, validações e `optionSources` do `@UISchema`.
  4. **Nível 4 — Canvas Interativo Sob Medida (~5% — Kanban Drag-and-Drop, Organograma Dinâmico, Mapas):** Componentes Angular 100% customizados injetam `GenericCrudService` e `ResourceDiscoveryService` para consultar `POST /{resource}/filter`, verificar permissões contextuais em `GET /{resource}/{id}/capabilities` e disparar transições de estado (ex.: soltar um card no Kanban) via `@WorkflowAction` (`POST /{resource}/{id}/actions/{action}`) com `If-Match` e `Idempotency-Key`, preservando RBAC, mascaramento LGPD e motor de regras.

### 3. Performance SQL e Escalabilidade de Banco de Dados no `@Filterable` e `/stats`
- **Mito comum:** *"Como o `@Filterable` permite combinar 25+ filtros (incluindo `LIKE` em múltiplos campos na `buscaAmpla`), o banco sofrerá com Full Table Scans e explosão de JOINs."*
- **Fato canônico:** O `GenericSpecificationsBuilder` e o `JpaStatsQueryExecutor` implementam otimizações explícitas de banco de dados:
  - **Compilação *Lazy* de Predicados:** Apenas os campos efetivamente enviados (não nulos) no payload JSON geram cláusulas no `WHERE`.
  - **Deduplicação de `LEFT JOIN` (`reuseLeftJoins = true`):** Múltiplos filtros sobre o mesmo relacionamento (`relation = "departamento.nome"`, `relation = "departamento.codigo"`) reutilizam o mesmo `Join` JPA na query.
  - **Subqueries Correlacionadas `EXISTS (SELECT 1 ...)` para Coleções `@OneToMany`:** Quando uma busca ampla (`@Filterable(relations = {...})`) ou filtro relacional atravessa uma coleção plural (`@OneToMany` / `@ManyToMany`, ex.: `dependentes.nome`), o builder compila um predicado **`EXISTS (SELECT 1 ...)` correlacionado** em vez de fazer `LEFT JOIN` na raiz com `SELECT DISTINCT`. Isso elimina a multiplicação cartesiana de linhas e evita *sort/hash* caro de deduplicação no banco, além de ignorar automaticamente caminhos numéricos quando o termo buscado é puramente textual.
  - **Predicados Temporais 100% SARGable (Sem `CAST` na Coluna):** Filtros de data (`BETWEEN`, `ON_DATE`, `IN_LAST_DAYS`, `IN_NEXT_DAYS`) inspecionam o tipo Java real do atributo (`LocalDate`, `LocalDateTime`, `OffsetDateTime`, `Instant`) e comparam diretamente no tipo nativo da coluna, sem embrulhar a coluna em `CAST(col AS timestamp)`, preservando o uso integral de índices B-Tree.
  - **Prefixo Multi-Tenant Obrigatório e Paginação por Cursor (*Keyset Pagination*):** `ResourceFilterAccessScope` injeta o predicado de tenant/organização na raiz da query, e `POST /{resource}/filter/cursor` oferece paginação *keyset* determinística sem `OFFSET` e sem `COUNT(*)` para tabelas de milhões de registros.
  - **Pushdown SQL de `GROUP BY` em Analytics:** `JpaStatsQueryExecutor` executa agregações multi-dimensionais (`COUNT`, `DISTINCT_COUNT`, `SUM`, `AVG`, `MIN`, `MAX`) diretamente via `GROUP BY` no SQL quando as dimensões são caminhos JPA diretos.

### 4. Co-localização Semântica Intencional, Presets e Meta-Anotações (Contra *"Annotation Hell"*)
- **Mito comum:** *"Um atributo de DTO chega a ter 10 a 15 linhas de anotações acima dele, poluindo visualmente a classe."*
- **Fato canônico:** A densidade de um DTO Praxis é **co-localização semântica intencional** que substitui a fragmentação em **7 arquivos separados** (OpenAPI manual, HTML do form, TypeScript do `FormBuilder`/colunas, JSON de i18n, política RBAC/LGPD, allowlist de edição em lote e catálogo RAG de IA) e entrega **100% do contexto em uma única leitura** para agentes de IA (evitando alucinações entre camadas). Além disso, o starter oferece compressão nativa:
  - **`@DomainGovernance(preset = ...)` (`DomainGovernancePreset`):** Comprime 8 linhas de classificação LGPD/segurança e política de IA em 1 linha (`LGPD_PERSONAL_ID`, `LGPD_PERSONAL_CONTACT`, `LGPD_PERSONAL_DATA`, `LGPD_SENSITIVE_DATA`, `CONFIDENTIAL_FINANCIAL`, `PUBLIC_TRANSPARENCY_REMUNERATION`, `CONFIDENTIAL_OPERATIONAL`, `SECURITY_CREDENTIAL`, `INTERNAL_OPERATIONAL`, `LEGAL_COMPLIANCE`).
  - **`@UISchema(preset = ...)` (`UISchemaPreset`):** Preenche automaticamente `type`, `controlType`, `numericFormat`, `mask` e alinhamento nos 18 presets corporativos (`MONETARY_AMOUNT`, `PERCENTAGE_RATE`, `CPF_CNPJ`, `EMAIL_CONTACT`, `PHONE_CONTACT`, `INTEGER_COUNTER`, `ENTERPRISE_ID`, `ENTERPRISE_CODE`, `ENTERPRISE_NAME`, `ENTERPRISE_STATUS`, `DATE_RANGE`, `BOOLEAN_FLAG`, `LEGAL_DOCUMENT_REFERENCE`, `TENANT_LABEL`, `AUDIT_TIMESTAMP`, `LOCAL_DATE`, `LOCAL_DATE_TIME` e `ENTITY_LOOKUP`).
  - **Meta-Anotações Compostas (`ResolverUtils`):** Como `@UISchema`, `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@DomainGovernance` e `@MicroVisualization` suportam `@Target({..., ANNOTATION_TYPE})`, o projeto pode criar anotações de domínio de 1 linha (ex.: `@CampoCpfPessoal`, `@BrlCurrency`) que são resolvidas com merge atributo a atributo pelo starter.

### 5. Por que a Praxis NÃO é um "Gerador de Telas Básicas" ou Scaffold Estático (Diferença para Grandes Sistemas Corporativos)
- **Mito comum:** *"Frameworks orientados a metadados servem apenas para gerar tabelas e formulários cadastrais simples."*
- **Fato canônico:** Geradores estáticos (*scaffolding*) e ferramentas *low-code* tradicionais falham justamente quando o sistema sai do cadastro simples para regras corporativas reais, porque geram código descartável ou escondem decisões críticas em scripts de UI sem trilha de auditoria. A Praxis opera em um patamar arquitetural distinto:
  - **Transições de Estado e Intenções Explícitas:** Comandos de negócio (`@WorkflowAction`) e manutenções parciais segregadas (`@ResourceIntent`) carregam pré-condições contextuais, controle de concorrência otimista (`If-Match`) e idempotência (`Idempotency-Key`), evitando endpoints monolíticos de atualização.
  - **Reatividade e Memória de Cálculo Auditável:** `@ReactiveDetermination` executa prévias, projeções *cross-entity* e encadeamentos antes de persistir, enquanto `@CalculationMemory` e `@CalculationTrail` expõem parcelas, fórmulas e fundamentações diretamente no contrato estrutural.
  - **Operações em Lote Transacionais em 3 Modos:** O protocolo `@BulkOperation` suporta atualização uniforme (`UNIFORM_UPDATE`), revisão individualizada em grade (`PER_ITEM_UPDATE`) e comandos coletivos de domínio (`DOMAIN_COMMAND`) com proposta destacada, locks transacionais e cursores autenticados.
  - **Visão 360° e Descoberta Semântica Contínua:** `@UiSurface`, `@ResourceReference`, `@ResourceFact`, `@UiAnalytics` e `@MicroVisualization` descrevem cockpits analíticos, painéis 360° e coleções relacionadas consultáveis em tempo real por humanos, UIs generativas e agentes de IA.
  - **Governança de Regras e Segurança em Camadas:** Toda semântica do recurso integra-se nativamente ao motor determinístico de 5 estados (`praxis-rules-engine`) e ao pipeline PEP/OPA/LGPD em 15 etapas (`praxis-authz-starter`), algo impossível de alcançar em geradores de telas comuns.

## A Extensão Completa da Praxis Platform (Incluindo Inteligência Estatística e IA Governada)

O `praxis-metadata-starter` é a vitrine e fundação semântica pública de uma plataforma modular em sete planos complementares e *opt-in* (você pode usar apenas o starter de metadados em Spring Boot e ativar os demais módulos progressivamente):

```mermaid
flowchart TB
    host["Host Corporativo Spring Boot (Java 21)"] --> meta["Plano 1: praxis-metadata-starter\nContratos x-ui, /schemas/*, Discovery, Bulk, /stats/*, Cockpit"]
    meta --> ui["Plano 7: @praxisui/* (Runtime Angular em 4 Níveis)\nRecursos, Charts, Drawer 360°, Memória de Cálculo, Badges Epistêmicos"]
    meta -->|"Introspecção Zero-Blueprint"| authz["Plano 4: praxis-authz-* (OPA Rego v1 + PEP 15 Etapas)\nRLS SQL, FIELD_WRITE, Mascaramento LGPD em 7 Estratégias"]
    meta --> rules["Plano 3: praxis-rules-engine\nMotor Determinístico de 5 Estados (JSON Logic + DAG)"]
    meta --> cfg["Plano 5: praxis-config-starter & praxis-config-contracts\nPAP 4-Olhos, Agente IA, PII Vault, Model Armor, A2UI v1.0, MCP"]
    cfg --> studio["Plano 6: praxis-policy-studio\nEstúdio Visual de Regras de Negócio e Proteção de Dados"]
    meta -->|"Streaming tabular allowlist + HMAC-SHA256"| intel["Plano 2: Praxis Intelligence Platform (praxis.intelligence/v1)\npraxis-intelligence-contracts + starter JVM + sidecar Python 3.12"]
    intel -->|"Validação fail-closed de contrafactuais"| rules
    intel -->|"Propostas com confirmação humana"| cfg
```

| Plano Arquitetural / Responsabilidade | Módulos Canônicos | Papel no Ecossistema |
| --- | --- | --- |
| **Plano 1 — Semântica de Recursos & Descoberta** | **`praxis-metadata-starter`** *(este repositório)* | Vocabulário `x-ui`, `/schemas/filtered`, `/schemas/catalog`, `/schemas/domain`, discovery (`surfaces`/`actions`), `capabilities`, filtros, exportação, Bulk SDK e `/praxis/cockpit` |
| **Plano 2 — Inteligência Estatística & Decisão Quantitativa Poliglota** | `praxis-intelligence-contracts` · `praxis-intelligence-starter` · `praxis-intelligence-python` | Inferência estatística calibrada (7 testes + BH FDR), anomalias robustas (5 detectores + Empirical Bayes), simulação QMC Sobol + Iman-Conover revalidada em `BigDecimal` na JVM e busca contrafactual validada por regras (`praxis.intelligence/v1`) |
| **Plano 3 — Motor Determinístico de Regras de Negócio** | `praxis-rules-engine` | Avaliação determinística em 5 estados (`decisionKind = BUSINESS`, JSON Logic + DAG, `RuleSet`, `DecisionBinding`, `RuleParameterTemplate`) executada sobre estado real não mascarado |
| **Plano 4 — Autorização, Escopo de Dados e Proteção LGPD** | `praxis-authz-contracts` · `praxis-authz-enforcement-core` · `praxis-authz-opa` · `praxis-authz-starter` | Pipeline PEP em 15 etapas, escopo relacional Kleene 3VL (`DATA_SCOPE`), bloqueio pré-hidratação (`FIELD_WRITE`/`FIELD_USE`), mascaramento em 7 estratégias (`MASK`), OPA Rego v1 e introspecção Zero-Blueprint (`decisionKind = AUTHORIZATION`) |
| **Plano 5 — Plano de Controle (PAP) & Agente Operacional de IA** | `praxis-config-contracts` · `praxis-config-starter` | Persistência `ui_user_config`, `ai_registry`, `api_metadata`, plano de controle com aprovação `SINGLE_OWNER` ou `FOUR_EYES`, orquestrador multi-provedor soberano (Gemini context cache, OpenAI-compatible), `TurnScopedPiiVault`, `AgentSecurityGuard`, projeção `A2UI v1.0` e fachada **MCP (Model Context Protocol)** |
| **Plano 6 — Estação de Autoria e Governança** | `praxis-policy-studio` | Estúdio dedicado para autoria visual, simulação pré-publicação, aprovação 4-olhos (*maker-checker*) e publicação com **Lente de Regras de Negócio** e **Lente de Acesso e Proteção de Dados** |
| **Plano 7 — Frontend Metadata-Driven (4 Níveis)** | `praxis-ui-angular` (`@praxisui/*`) | Renderização de tabelas, formulários, gráficos, editores visuais, gaveta analítica, memória de cálculo, badges epistêmicos e assistente SSE |
| **Host de Referência & Portal Público** | `praxis-api-quickstart` · [praxisui.dev](https://praxisui.dev/) | Aplicação Spring Boot operacional completa com PostgreSQL, segurança e provas HTTP ponta a ponta + site oficial público |

### Extensão de Inteligência Estatística e Decisão Quantitativa (`praxis.intelligence/v1`)

Em vez de pedir que um LLM "calcule" estatísticas ou invente cenários financeiros, a plataforma acopla (de modo **estritamente *opt-in*** e desabilitado por padrão) uma arquitetura poliglota **Java 21 ↔ Python 3.12 (`Polars` + `NumPy` + `SciPy` + `Statsmodels`)** ancorada em contratos JSON Schema Draft 2020-12:

- **Minimização de Dados e Integridade Criptográfica:** A JVM filtra o acesso por tenant/escopo (`ResourceFilterAccessScope`). Em inferência e anomalias, transmite apenas colunas de *allowlist* via streaming `ndjson+gzip` (sem Netty/WebFlux/Apache Arrow), pseudonimiza chaves de entidade com **`HMAC-SHA256`** (chave efêmera de 256 bits, zerada ao final, e tokens truncados em 128 bits) e compara o digest `dataSnapshotSha256` devolvido pelo runtime Python. Simulação e busca contrafactual enviam somente agregados, premissas e alavancas. As demais colunas permitidas trafegam com seus valores, e sua seleção é responsabilidade do host.
- **4 Motores Especializados sob `POST /{resource}/stats/*`:**
  1. **Inferência Estatística (`/stats/inference`):** 7 famílias de testes (`WILCOXON_SIGNED_RANK`, `MANN_WHITNEY_U`, `KOLMOGOROV_SMIRNOV_2SAMP`, `WELCH_T` com correção *Hedges' g*, `ONE_WAY_ANOVA`, `CHI_SQUARE_INDEPENDENCE`, `BENFORD_NIGRINI_MAD`) com ajuste de multiplicidade **Benjamini-Hochberg FDR (`qValueFdr`)** por família.
  2. **Detecção Robusta de Anomalias (`/stats/anomalies`):** 5 detectores (`PAIRED_RESIDUAL_SHIFT`, `ROBUST_MAD_ZSCORE` com fallback contra `MAD = 0`, `GRUBBS_ESD` de Rosner, `NIGRINI_BENFORD` e `EMPIRICAL_BAYES_SHRINKAGE` de Kleinman protegendo coortes pequenas) + passos explicáveis (`AnomalyDecompositionStep`).
  3. **Simulação Estocástica em 2 Camadas — Praxis Compass (`/stats/simulation` e `/stats/simulation/jobs`):** Camada 1 vetorial com QMC Sobol (*Owen scrambling*) ou PCG64 + correlação de postos por Iman-Conover (*fan charts* `P05`–`P95`, `CVaR95`, Wilson 95%, drivers Tornado); Camada 2 determinística na JVM (`AnchorScenarioRevalidator`) recalcula âncoras em **`BigDecimal` exato**, marca desvios acima da tolerância relativa padrão (`0.02` = `2%`) como `REVALIDATED_DRIFT_EXCEEDED` e abre o disjuntor *fail-closed* (`409 DRIFT_CIRCUIT_OPEN`) quando `praxis.intelligence.fail-on-anchor-drift-exceeded=true` (*opt-in*) ou via `StochasticRevalidationPolicy`.
  4. **Busca Contrafactual Validada por Regras (`/stats/counterfactual` e `/stats/counterfactual/jobs`):** Otimizador esparso emite apenas `CANDIDATE_UNVERIFIED`, sendo obrigatoriamente filtrado pelo `praxis-rules-engine` na JVM (`RuleValidatedCounterfactualService`) antes de originar propostas sujeitas a confirmação humana, com `FOUR_EYES` quando o risco (padrão: `CRITICAL`) ou a política publicada exigir.
- **Taxonomia Epistêmica & *k*-Anonimato *Fail-Closed*:** Todo resultado declara `EpistemicKind` (`DETERMINISTIC_LAW`, `CALIBRATED_PROBABILITY`, `STOCHASTIC_SIMULATION`, `CAUSAL_HYPOTHESIS`, `OPTIMIZATION_RESULT`), `ModelCardDescriptor`, `AnalyticalProvenance` e supressão primária/secundária *k*-anônima (`SuppressionStatus`).

> **Leitura completa e didática:** [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](docs/overview/PRAXIS-PLATFORM-ECOSYSTEM.md).

### Fechando o Ciclo: Dos Metadados à Blindagem Authz (Introspecção Zero-Blueprint)

Em arquiteturas convencionais, mesmo quando uma equipe constrói ou gera rapidamente as rotas básicas de cadastro, surgem brechas e retrabalho na camada de segurança: proteger `@PreAuthorize` no controller esquece `/export`, `/stats/*`, buscas avançadas e ações de workflow; filtros `Specification` feitos à mão erram lógica de `NULL`; e o mascaramento no serializer deixa vazar dados em projeções ou quebra o ORM.

Ao parear o `praxis-metadata-starter` com a família **`praxis-authz-*`**, a mesma semântica já declarada no recurso (`@ApiResource`, `@Filterable`, `@DomainGovernance`, `@DomainLineage`, `@WorkflowAction`, `@UiSurface`) passa a alimentar automaticamente o runtime de segurança via **Introspecção Zero-Blueprint**:

- **Zero Duplicação de Segurança por Entidade:** `AuthzResourceGovernanceSpec.fromAnnotatedResource(...)` no `praxis-authz-starter` transforma o recurso em ~10 linhas de configuração governada (em vez de centenas de linhas de mapeamento repetitivo), protegendo ciclo de vida do recurso, estatísticas, exportação, *option sources*, lote e tools de IA sob o mesmo PEP de 15 etapas;
- **Economia Máxima de Tokens e Qualidade Determinística:** Para times e agentes de IA em grandes sistemas corporativos, toda a semântica de UI, domínio, regras de negócio (`praxis-rules-engine`) e proteção de dados (`praxis-authz-*`) nasce co-localizada e é verificada automaticamente por `AuthzHostReadinessReviewer`.

---

## Mapa da Documentação (Comece por Objetivo)

### Quero entender a arquitetura e os conceitos
- [Ecossistema Completo da Praxis Platform e Inteligência Estatística (`docs/overview/PRAXIS-PLATFORM-ECOSYSTEM.md`)](docs/overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Hub de Conceitos Fundamentais — 17 Artigos (`docs/concepts/index.md`)](docs/concepts/index.md)
  - [Modelo Semântico de Recursos](docs/concepts/semantic-resource-model.md) · [`@UISchema` e `x-ui`](docs/concepts/ui-schema.md) · [Governança & Autorização Zero-Blueprint](docs/concepts/domain-governance-lineage-and-authz.md) · [Ontologia AI-Native (MCP & A2UI)](docs/concepts/ai-native-domain-ontology-and-grounding.md) · [Bulk Governado](docs/concepts/governed-bulk-operations.md) · [Inteligência Epistêmica](docs/concepts/analytics-explainability-and-epistemic-intelligence.md)
- [Home da Documentação (`docs/index.md`)](docs/index.md)
- [Visão Geral Funcional (`docs/overview/VISAO-GERAL.md`)](docs/overview/VISAO-GERAL.md)
- [Visão Arquitetural (`docs/architecture-overview.md`)](docs/architecture-overview.md)
- [Mapa de Pacotes Java (`docs/packages-overview.md`)](docs/packages-overview.md)
- [Guia de Annotations Tipadas `x-ui` (`docs/guides/TYPED-XUI-ANNOTATIONS-GUIDE.md`)](docs/guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Índice Estruturado para Crawlers e LLMs (`docs/llms.txt`)](docs/llms.txt)

### Quero criar ou evoluir um backend Spring Boot
0. [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares e 3 Fases)](docs/guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
1. [Guia 01 — Criar Aplicação Nova do Zero](docs/guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
2. [Guia 02 — Adicionar Recurso Metadata-Driven Canônico](docs/guides/GUIA-02-AI-BACKEND-CRUD-METADATA.md)
3. [Guia 04 — Quando usar Resource, Surface, Action e Capability](docs/guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
4. [Guia 05 — Do Cadastro Básico ao Contrato Semântico](docs/guides/GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
5. [Guia 06 — Redação Semântica de Annotations para IA](docs/guides/GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
6. [Authoring Semântico, Presets e Microvisualizações](docs/guides/SEMANTIC-METADATA-AUTHORING.md)
7. [Quick View 360° e Curadoria Executiva Inteligente](docs/guides/QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
8. [Core Resource Service, Exportação e Comandos Versionados](docs/guides/CORE-RESOURCE-SERVICE.md)

### Quero recursos avançados de plataforma
- [Ontologia e Catálogo Semântico de Domínio (`/schemas/domain`)](docs/guides/DOMAIN-CATALOG-ONTOLOGY.md)
- [Options e Option-Sources Governadas](docs/guides/OPTIONS-ENDPOINT.md)
- [Exportação de Coleções (CSV, JSON, XLSX, Async)](docs/guides/COLLECTION-EXPORT.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](docs/guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Disponibilidade Contextual Corporativa (Enterprise Availability)](docs/guides/ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Adoção de Preparo de Rascunho (`duplicate-draft`)](docs/guides/DUPLICATE-DRAFT-ADOPTION.md)
- [Admissão Contextual de Mutações de Recurso](docs/guides/RESOURCE-MUTATION-ADMISSION.md)
- [Motor Declarativo de Operações em Lote (Bulk)](docs/guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Ponte de Regras Governadas (`decisionKind = BUSINESS`)](docs/guides/GOVERNED-RULE-BRIDGE.md)
- [Campos Customizados por Tenant e Fatos de Domínio](docs/spec/custom-fields-and-resource-facts.md)
- [Determinações Reativas de Formulário](docs/spec/reactive-determinations.md)
- [Guia de Composição de Operações em Lote (Bulk)](docs/technical/BULK-COMPOSITION-GUIDE.md)
- [Status Técnico do SDK Bulk e Histórico de Releases](docs/technical/BULK-AND-RELEASE-CANDIDATES-STATUS.md)

### Quero integrar o Frontend Angular e validar conformidade
- [Guia 03 — Frontend Angular: Runtime de Recursos Completo](docs/guides/GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)
- [Checklist de Validação](docs/guides/CHECKLIST-VALIDACAO-IA.md)
- [Especificação e Conformidade (`CONFORMANCE.md`)](docs/spec/CONFORMANCE.md)
- [Javadoc Público](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/) · [Exploração complementar no CodeWiki](https://codewiki.google/github.com/codexrodrigues/praxis-metadata-starter/)

---

## Checklist de Endpoints Públicos para Validação

Ao publicar ou validar um recurso mutável no baseline atual, confira no mínimo:

1. **Superfícies Base**:
   - `GET /v3/api-docs/{group}`
   - `GET /schemas/filtered` (`ETag`, `X-Schema-Hash`, `x-ui.resource.idField`)
   - `GET /schemas/catalog`
   - `GET /schemas/domain?resource={resourceKey}`
   - `GET /schemas/surfaces?resource={resourceKey}` e `GET /{resource}/{id}/surfaces` (incluindo `responseCardinality` e `relatedResource` quando houver sub-coleção)
   - `GET /schemas/actions?resource={resourceKey}` e `GET /{resource}/{id}/actions` (quando houver `@WorkflowAction`)
   - `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`
   - `POST /{resource}/export` (quando o recurso declarar suporte a exportação)
2. **Bloco `capabilities.operations` (para consumo pelo runtime Angular)**:
   - `operations.create` (`supported`, `scope`, `preferredMethod`, `preferredRel`)
   - `operations.view.supported` e `operations.edit.supported`
   - `operations.delete` (`supported`, `scope = ITEM`, `preferredMethod = DELETE`, garantindo que `DELETE /batch` ou workflows `DELETE` não contaminem o delete item-level)
3. **Fontes de Opções (`OptionSourceRegistry`)**:
   - `POST /{resource}/option-sources/{sourceKey}/options/filter`
   - `GET /{resource}/option-sources/{sourceKey}/options/by-ids` e `POST .../by-ids` (para reload contextual com `filter`)
   - Presença de `x-ui.optionSource` em `/schemas/filtered` (`filterEndpoint`, `byIdsEndpoint`, `selectedReloadPolicy`, `invalidSortPolicy` e `sourceKey` URL-safe) e ausência de detalhes privados (`executionMode`, SQL, datasource)

---

## Política de CI e Publicação

Durante o desenvolvimento, execute validações focais localmente com Maven (`mvn test`); os workflows do GitHub Actions são reservados exclusivamente para o fechamento autorizado de versões e publicação no Maven Central. Consulte [ACTIONS-RELEASE-POLICY.md](ACTIONS-RELEASE-POLICY.md) e [RELEASING.md](RELEASING.md) para os gates de release, assinatura e verificação.
