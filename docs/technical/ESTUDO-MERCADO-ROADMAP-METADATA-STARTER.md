# Estudo de mercado e roadmap competitivo do Praxis Metadata Starter

Data original: 2026-04-25 | **Atualizado em:** 2026-12-16 (`praxis-metadata-starter 8.0.0-rc.225` / `@praxisui/* 10.0.0-rc.*`)

Classificacao da mudanca: `docs-apenas`.

- Visão do ecossistema (7 planos): [Ecossistema Praxis Platform](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- Arquitetura pública: [Visão Arquitetural](../architecture-overview.md)
- Hub conceitual: [Conceitos Fundamentais da Plataforma Praxis](../concepts/index.md)
- Estudo complementar de runtime: [Praxis UI Angular como runtime metadata-driven](ESTUDO-PRAXIS-UI-ANGULAR-METADATA-DRIVEN.md)
- Estudo complementar de viabilidade multi-backend: [Análise de viabilidade — Backend Praxis em Node.js](ANALISE-VIABILIDADE-BACKEND-NODE.md)

## Objetivo

Este estudo compara os recursos atuais do `praxis-metadata-starter` com plataformas
enterprise de referencia, especialmente SAP, para orientar novos recursos que
posicionem a Praxis como plataforma metadata-driven e AI-operable, nao apenas
como biblioteca de CRUD dinamico.

A tese central e simples: SAP, Salesforce, ServiceNow, Mendix e OutSystems ja
educaram o mercado para aceitar modelos, metadados e automacao como fonte de
produtividade. A oportunidade da Praxis e ir alem: publicar semantica de dominio,
governanca, actions, capabilities e evidencias para que IA possa authorar,
simular, explicar e materializar decisoes canonicas com menor drift entre backend,
runtime, configuracao e documentacao.

## Leitura executiva

Desde a primeira versão deste estudo, a plataforma Praxis consolidou uma arquitetura integrada de **7 planos AI-native** sobre contratos abertos (`OpenAPI 3.0` + `x-ui` + `x-domain-governance` + JSON Logic + OPA/Rego + `praxis.intelligence/v1`). O `praxis-metadata-starter` (`8.0.0-rc.225`) atua como o publicador canônico da camada estrutural e semântica da aplicação:

- **Contrato estrutural vivo:** `/schemas/filtered` com `ETag`, `X-Schema-Hash`, `schemaId`, 79 `FieldControlType`s (28 `INLINE_*`), 18 `UISchemaPreset`s, 10 `DomainGovernancePreset`s e annotations tipadas de campo (`@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`);
- **Layout, visualização e explicabilidade em DTOs:** `@TableView`, `@FormLayout`, `@MicroVisualization` + `@Threshold` (`emptyText` vs `fallbackText`) e memória de cálculo auditável (`@CalculationMemory` + `@CalculationTrail`);
- **Ontologia e Knowledge Graph (`praxis.domain-catalog/v0.2`):** `/schemas/domain` (com modo estrito `?strict=true`), `@DomainGovernance`, `@DomainLineage`, `LegalTreatmentPurpose` (17 finalidades LGPD/GDPR) e síntese automática de Data Products analíticos;
- **Discovery, capabilities e cockpit:** `/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`, `/{resource}/capabilities`, HATEOAS `_links`, Quick View 360° (`ContextualSurfaceSummaryProjector` + `@ResourceReference`) e `/praxis/cockpit`;
- **Queries, ordenação e bulking governados:** 27 `FilterOperation`s (busca ampla `Omnibox` em `relations`, subqueries `EXISTS`, temporal *SARGable*, `EFFECTIVE_ON_DATE`), `ResourceSortRegistry` (*fail-closed* + `LEFT JOIN` sort), operações em lote em duas fases (`AbstractBulkGovernedResourceController` + `BulkAuthorizationGuard`), determinações reativas (`@ReactiveDetermination`) e exportação `CSV`/`JSON`/`XLSX`;
- **Verificação estática nativa:** 5 validadores embarcados no JAR para gates JUnit em hosts (`SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics` e `FilterableIndexAdvisor`).

Comparado ao mercado, o Praxis deve ser analisado como solução integrada entre os seus 7 planos complementares:

1. **Motor de Regras (`praxis-rules-engine`):** executor determinístico de JSON Logic com ontologia de 5 raízes (`PraxisFactTreeBuilder`: `draft`, `current`, `<conceito>`, `neighborhood`, `context`), `DecisionSlot` / `RuleSetDefinition` e calculadores paramétricos (`EffectiveDatedBracketTable`, `ProgressiveBracketAndCapCalculator`, `TriStateOverrideResolver`).
2. **Autorização Declarativa e Enforcement (`praxis-authz-*`):** PEP de 15 etapas, compilação OPA/Rego v1, `DataScopePlan`, 7 estratégias de mascaramento LGPD, projeção `_fieldAccess` via `ResourceGovernanceInterceptor` e `BulkAuthorizationGuard`.
3. **Inteligência Estatística Poliglota (`praxis-intelligence-*` / `praxis.intelligence/v1`):** zero-PII por `HMAC-SHA256` efêmero, *k*-anonimato declarativo, 5 classes de `EpistemicKind`, `@VerifiedAnalyticalRecipe`, simulação estocástica em duas camadas com revalidação de âncoras `BigDecimal` e busca contrafactual validada por regras.
4. **Governança, Lifecycle e Workbench (`praxis-config-starter` + `Praxis Policy Studio`):** persistência de releases (`domain_catalog_release`, visão `/api/praxis/config/domain-360`), autoria e ciclo de vida de regras/políticas (`/api/praxis/config/domain-rules/**`), materializações derivadas (`domain_rule_materialization`) e authoring agêntico via SSE em `/api/praxis/config/ai/**` + `ai_registry`.
5. **Runtime Oficial (`praxis-ui-angular` — `@praxisui/* 10.0.0-rc.*`, 22 pacotes) e Prova Operacional (`praxis-api-quickstart`):** materialização automática de tabelas, formulários, CRUDs, charts, Quick View 360°, editores visuais (`visual-builder`, `table-rule-builder`, `page-builder`) e provas HTTP/Cockpit reais.

Portanto, os gaps atuais já não são "construir as peças de plataforma" (cockpit, motor de regras, autorizador, inteligência epistêmica, policy studio e runtime visual já existem). O foco estratégico agora é **empacotar a narrativa pública, certificar múltiplos backends/runtimes e transformar governança e diffs semânticos em relatórios autocontidos de produto**.

## Estado atual do starter

### Recursos canonicos ja existentes

| Eixo | Recurso atual (`8.0.0-rc.225`) | Valor para o mercado |
| --- | --- | --- |
| Contrato estrutural | `/schemas/filtered`, `ETag`, `X-Schema-Hash`, `schemaId`, `@TableView`, `@FormLayout` | Permite UI/runtime dinâmico com cache imutável, variando por contexto e validado por `XUiFieldSchemaRegistry` |
| Vocabulário UI tipado | `x-ui`, `@UISchema` (79 `FieldControlType`s, 18 presets), `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@MicroVisualization`, `@CalculationMemory` | Elimina strings ad hoc de UI e entrega apresentação, micro-gráficos e memória de cálculo explicável direto do contrato |
| Recurso & ciclo de vida | `@ApiResource(resourceKey)`, `@ResourceIdentity`, `@ResourceState`, `@ResourceIntent`, `If-Match` / `Idempotency-Key`, `@ReactiveDetermination` | Padroniza recursos, intents `PATCH`, concorrência otimista e determinações reativas sem código espaguete |
| Discovery & Cockpit | `/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`, `/{resource}/capabilities`, `/praxis/cockpit`, Quick View 360° (`@ResourceReference`) | Separa experiência, comando, disponibilidade contextual (`ResourceStateSnapshotProvider`) e inspeção imediata |
| Ontologia & Governança AI | `/schemas/domain` (`?strict=true`, `praxis.domain-catalog/v0.2`), `@DomainGovernance` (10 presets), `@DomainLineage`, `LegalTreatmentPurpose`, Data Products, `_fieldAccess` | Conecta Knowledge Graph, linhagem LGPD e enforcement em runtime à autoria e raciocínio por IA |
| Filtros, Sort & Bulking | 27 `FilterOperation`s (`Omnibox`, `EXISTS`, `EFFECTIVE_ON_DATE`), `ResourceSortRegistry` (*fail-closed* + `LEFT JOIN`), `AbstractBulkGovernedResourceController` + `BulkAuthorizationGuard` | Pesquisa corporativa densa, ordenação segura e operações em lote em 2 fases sem N+1 nem brechas de segurança |
| Options, Stats & Export | `x-ui.optionSource` (`EntityLookupDescriptor`), `@UiAnalytics`, `@VerifiedAnalyticalRecipe`, `/stats/*`, `POST /{resource}/export` (`CSV`/`JSON`/`XLSX`) | Lookups em cascata com reload por IDs, dashboards governados, inteligência poliglota e exportação auditável |
| Verificação estática | `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics`, `FilterableIndexAdvisor` | Certifica contratos DTO/OpenAPI/índices em tempo de teste JUnit antes de publicar o serviço |

### Forca diferencial atual

O starter ja e mais proximo de uma camada semantica de plataforma do que de um
gerador de UI. A separacao entre `resource`, `surface`, `action` e `capability`
e uma vantagem porque evita o erro comum de transformar a tela em fonte primaria
da regra de negocio.

Na narrativa comercial, isso deve ser vendido como:

- "contratos vivos para produtos internos";
- "metadata que a IA consegue entender e auditar";
- "UI dinamica com semantica de negocio, nao apenas schema";
- "governanca antes da materializacao";
- "menos lock-in que suites monoliticas, com padrao aberto OpenAPI + extensoes".

## Praxis integrada: os 7 planos da plataforma

O estudo competitivo não deve tratar o `praxis-metadata-starter` como produto isolado. Ele é o publicador canônico de grounding estrutural e semântico dentro de uma arquitetura de **7 planos complementares**:

| Concern / Plano | Dono canonico na Praxis | Cobertura atual observada |
| --- | --- | --- |
| **Plano 1 · Semântica & Grounding** | `praxis-metadata-starter` (`8.0.0-rc.225`) | `/schemas/filtered`, OpenAPI `x-ui`, `@TableView`/`@FormLayout`/`@MicroVisualization`, `/schemas/domain` (`praxis.domain-catalog/v0.2`), Knowledge Graph, Data Products, `/surfaces`, `/actions`, `/capabilities`, `/praxis/cockpit` e 5 gates JUnit |
| **Plano 2 · Inteligência Estatística** | `praxis-intelligence-*` (`contracts`, `starter`, `python`) | `praxis.intelligence/v1`, zero-PII `HMAC-SHA256`, *k*-anonimato, 5 `EpistemicKind`s, `@VerifiedAnalyticalRecipe`, simulação estocástica + `BigDecimal` e contrafactuais |
| **Plano 3 · Motor de Regras** | `praxis-rules-engine` | Executor JSON Logic + DAG, ontologia de 5 raízes (`PraxisFactTreeBuilder`), `DecisionSlot` / `RuleSetDefinition`, calculadores paramétricos |
| **Plano 4 · Autorização & LGPD** | `praxis-authz-*` (`contracts`, `enforcement-core`, `opa`, `starter`) | PEP de 15 etapas, Rego v1 / OPA, `DataScopePlan` SQL, 7 estratégias de mascaramento LGPD, `_fieldAccess`, `BulkAuthorizationGuard` |
| **Plano 5 · Control Plane & Agente IA** | `praxis-config-contracts`, `praxis-config-starter` | `domain_catalog_release`, `/api/praxis/config/domain-360`, PAP 4-olhos (`domain_rule_definition`/`materialization`), `ai_registry`, `TurnScopedPiiVault`, SSE agêntico, MCP e A2UI |
| **Plano 6 · Estúdio de Políticas** | `praxis-policy-studio` | Estúdio visual dedicado para autoria, simulação pré-publicação e aprovação 4-olhos de regras de negócio e proteção de dados |
| **Plano 7 · Runtime Angular** | `praxis-ui-angular` (`@praxisui/* 10.0.0-rc.*`, 22 pacotes) | Runtime em 4 níveis: CRUD, forms, table, charts, Quick View 360°, page-builder, visual-builder, cockpit/handoff e `@praxisui/ai` |
| **Transversal · Provas & Storage** | `praxis-api-quickstart`, `ui-quickstart`, `file-management`, `landing-page` | Smokes HTTP/SSE, Domain Catalog v2, custódia/upload de arquivos e provas E2E |

Essa divisao e competitivamente importante: a Praxis nao precisa colocar
authoring e rule lifecycle dentro do metadata starter. O metadata starter deve
continuar limpo como produtor de semantica confiavel; o config starter deve
absorver o ciclo de decisao governada.

### Recursos do config starter que cobrem gaps do estudo inicial

O `praxis-config-starter` ja cobre, ou documenta como fronteira canonica, varios
itens que pareciam lacunas:

- **Domain Catalog persistido**: ingestao e armazenamento de releases
  imutaveis publicados por `/schemas/domain`.
- **Domain Knowledge Layer**: conceitos, aliases, bindings, relationships,
  evidence, lifecycle, stewardship, AI visibility e change sets.
- **Shared Rule Definition**: `domain_rule_definition` captura intencao de regra
  reutilizavel, ownership, evidencias, governanca, status, aprovacao e versao.
- **Rule Materialization**: `domain_rule_materialization` separa a decisao
  canonica das projecoes concretas para `form_config`, `option_source`,
  `backend_validation`, workflow, policy engine e outros targets.
- **Simulacao/publicacao**: `/api/praxis/config/domain-rules/**` inclui intake,
  simulations, publications, materializations e status transitions.
- **Diagnostics de decisao**: responses incluem `decisionDiagnostics`,
  `publicationDiagnostics`, `sourceHash`, outcomes e explicabilidade para o host
  renderizar sem reconstruir heuristicas localmente.
- **Authoring agentico**: `ai_registry`, authoring manifests, patch orchestration,
  stream SSE, threads, turns, replay, probe e cancelamento.
- **Prova real de plataforma**: release decision do config starter registra
  smokes HTTP/SSE, Domain Catalog v2, materializacoes de procurement e Page
  Builder full E2E com provider real.

Em outras palavras: a Praxis ja esta mais perto de "semantic decision platform"
do que o estudo inicial sugeria. O trabalho agora e vender a composicao correta.

## Referencias de mercado

### SAP Fiori Elements, OData, CDS, RAP/CAP e SAP BDC Ontology

SAP Fiori Elements usa OData, metadata e annotations para gerar experiencias
como list reports e object pages em runtime, com menos codigo JavaScript. A
documentacao SAP afirma que Fiori Elements gera apps usando floorplan especifico,
service metadata e annotations em runtime. SAP CAP tambem modela dominio e
services em CDS e serve APIs OData/OpenAPI, incluindo actions/functions,
autorizacao, privacidade, extensibilidade e multitenancy. Mais recentemente, a
arquitetura SAP Business Data Cloud (BDC) popularizou a separação entre
**Ontology / Knowledge Graph + Data Products + restrições declarativas em estilo SHACL**.

Leitura para Praxis:

- SAP prova que metadata-driven e ontologia de domínio são altamente vendáveis em ambiente enterprise;
- OData annotations são o paralelo comercial mais direto para `x-ui` e `@MicroVisualization`;
- A Praxis já incorporou esse padrão ontológico de forma aberta: `/schemas/domain` sintetiza Knowledge Graph e Data Products analíticos (`@UiAnalytics` + `@ResourceFact`), enquanto `PraxisFactTreeBuilder` separa travessia de fatos em 5 raízes (`draft`, `current`, `<conceito>`, `neighborhood`, `context`) das restrições declarativas em JSON Logic (`praxis-rules-engine`);
- A vantagem estratégica da Praxis sobre a SAP é **composabilidade aberta** (OpenAPI 3.0 + Java/Spring + OPA/Rego + Angular + inteligência estatística Python) sem lock-in em stack proprietário.

### Salesforce Einstein 1

Salesforce posiciona o Einstein Copilot como assistente unificado, grounded em
dados da empresa e conectado ao metadata da plataforma, entendido como os dados
que descrevem configuracoes de negocio do cliente.

Leitura para Praxis:

- A mensagem "AI grounded in trusted data and metadata" ja esta validada no
  mercado.
- Praxis pode ser mais explicita: nao apenas "metadata da configuracao", mas
  "catalogo semantico, evidencias, governanca, actions e capabilities".
- O starter deve continuar enriquecendo `/schemas/domain` como base de RAG,
  explicacao, mascaramento e authoring governado.

### ServiceNow AI Platform

ServiceNow trata metadata como arquivos de aplicacao organizados por categorias
como AI, automation, data, integrations e UI. Em 2025, reforcou a narrativa de
Workflow Data Fabric e Workflow Data Network para conectar dados, contexto,
governanca e AI agents em workflows.

Leitura para Praxis:

- ServiceNow vende "workflow + data + AI" como tecido operacional.
- Praxis deve responder com "semantic decision fabric": recursos, actions,
  capabilities, surfaces, policies e materializacoes versionadas.
- A oportunidade esta em tornar cada endpoint e cada decisao authorada pela IA
  auditavel, simulavel e publicavel como artefato de plataforma.

### Mendix e OutSystems

Mendix vende model-driven development como fundamento de low-code: modelos
abstraem logica, dados e UI em um IDE visual. OutSystems se posiciona como
plataforma AI-powered low-code para apps e agents enterprise.

Leitura para Praxis:

- Low-code venceu a narrativa de produtividade, mas frequentemente concentra
  regra em builders visuais dificeis de auditar por codigo.
- Praxis pode se diferenciar mantendo fonte canonica em contratos e codigo de
  plataforma, enquanto oferece materializacao visual e AI-assisted authoring.
- O valor comercial nao deve ser "arrastar componentes"; deve ser "authorar
  decisoes semanticas governadas e materializar para varios runtimes".

## Comparacao competitiva

| Capacidade | SAP | Salesforce | ServiceNow | Mendix/OutSystems | Praxis hoje (`8.0.0-rc.225` / `@praxisui/* 10.0.0-rc.*`) | Onde Praxis pode liderar |
| --- | --- | --- | --- | --- | --- | --- |
| UI metadata-driven | Muito forte com Fiori Elements | Forte no CRM e builders | Forte em workspaces/forms | Forte visual low-code | 79 `FieldControlType`s, `@TableView`, `@FormLayout`, `@MicroVisualization`, Quick View 360°, 22 libs `@praxisui/*` | Runtime aberto + host-aware sem suite monolítica |
| Ontologia & Modelo de domínio | CDS/RAP/CAP + BDC Ontology | Metadata de objetos/config | Common data/workflow model | Modelos visuais | `/schemas/domain` (`v0.2`), `@DomainLineage`, `PraxisFactTreeBuilder` (5 raízes), Data Products analíticos | Grafo semântico AI-operable versionado e aberto |
| Actions, workflows & Bulk | Actions/functions e RAP | Flow/Actions | Flow/Playbooks | Process flows | `/schemas/actions`, `@ResourceState`, `@WorkflowAction`, `If-Match`, bulk em 2 fases + `BulkAuthorizationGuard` | Simulação, bulk governado e materialização auditável |
| Regras, Authz & Governanca AI | Joule + regras ABAP/CAP | Trust Layer e metadata grounding | Data fabric + governance | AI governance emergente | `praxis-rules-engine`, PEP 15 etapas + OPA/Rego, 10 `DomainGovernancePreset`s, `LegalTreatmentPurpose`, `Praxis Policy Studio`, `ai_registry` | Decision authoring + enforcement determinístico fail-closed |
| Inteligência & Explicabilidade | SAP Analytics / Joule | Einstein analytics | Predictive Intelligence | Conectores externos | `praxis.intelligence/v1` (HMAC zero-PII, *k*-anonimato, `@VerifiedAnalyticalRecipe`, simulação + contrafactuais, `@CalculationMemory`) | IA epistêmica auditável e protegida por regras |
| Interoperabilidade & Gates | Forte, mas SAP-centric | Forte dentro Salesforce | Forte dentro ServiceNow | Plataforma proprietaria | OpenAPI + `x-*` + Spring + 5 validadores JUnit nativos + `/praxis/cockpit` | Contrato aberto multi-backend e certificação automatizada |
| Prova operacional | Muito madura | Muito madura | Muito madura | Muito madura | `praxis-api-quickstart`, Blueprint 20 Pilares, showcase corporativo integrado | Demos verticais públicas com audit trail e IA explicável |

## Fronteira de categoria: por que frameworks web (NestJS, Spring Boot, FastAPI, ASP.NET Core) e stacks CRUD OSS não são concorrentes

Em apresentações técnicas, é comum surgir a objeção de que frameworks de aplicação como **NestJS** (ou seus pares **Spring Boot**, **ASP.NET Core** e **FastAPI**) "já fazem tudo isso" via geração de CRUD e OpenAPI/Swagger. Trata-se de um **erro de categoria arquitetural** que precisa ficar explícito na narrativa do produto.

### 1. Erro de categoria: substrato de aplicação (*host framework*) vs. plataforma semântica

O **NestJS** ocupa exatamente a mesma prateleira do **Spring Boot** (roteamento HTTP/GraphQL/gRPC, injeção de dependência, módulos, pipes, guards, interceptors e geração estrutural de OpenAPI via `@nestjs/swagger`, equivalente direto ao `springdoc-openapi`). O `praxis-metadata-starter` **não substitui o Spring Boot nem compete com o NestJS**: ele roda *acima* de um framework web para publicar um protocolo semântico vivo (`OpenAPI 3.0` + `x-ui` + `x-domain-governance` + discovery/capabilities + governança).

Comparar NestJS à Praxis equivale a comparar Express ou Spring Boot puro ao conjunto **SAP CAP + Fiori Elements + BDC Ontology**. Por isso, o NestJS **não** entra na matriz competitiva principal ao lado de SAP, Salesforce, ServiceNow e Mendix/OutSystems — misturar frameworks de infraestrutura HTTP com plataformas corporativas *metadata-driven* rebaixa o posicionamento e confunde camadas distintas.

### 2. Desmonte objetivo: NestJS oficial vs. Praxis (`Plano 1` e `Planos 2–7`)

Mesmo avaliando **isoladamente o Plano 1 (`praxis-metadata-starter`, público)** sem considerar os demais planos do ecossistema, o NestJS não oferece essa camada semântica de forma nativa:

| Eixo | NestJS oficial (`@nestjs/cli` + `@nestjs/swagger` + Guards) | Praxis (`Plano 1 · starter público` vs. `Ecossistema · Planos 2–7`) |
| --- | --- | --- |
| **Camada arquitetural** | Framework web modular de aplicação (HTTP/DI/transporte, par do Spring Boot) | **Plano 1:** protocolo semântico aberto sobre o host; **Planos 2–7:** plataforma corporativa *AI-native* completa |
| **Geração CRUD (`nest g resource`)** | *Scaffolding* estático de arquivos `.ts` na CLI (boilerplate inicial; toda evolução posterior exige manutenção manual em backend e frontend) | **Plano 1:** `/schemas/filtered` vivo (`ETag`, `X-Schema-Hash`, `schemaId`); **Plano 7 (`@praxisui/*`):** materialização em runtime sem *drift* entre API e tela |
| **OpenAPI (`@nestjs/swagger` + CLI Plugin)** | Infere tipos JSON básicos, restrições de `class-validator` (`classValidatorShim`) e comentários TSDoc (`introspectComments`) — equivalente ao `springdoc-openapi` | **Plano 1:** estende OpenAPI com vocabulário tipado (`x-ui`, 79 `FieldControlType`s, 18 presets, `@TableView`, `@FormLayout`, `@MicroVisualization`, `@CalculationMemory`, Quick View 360° via `@ResourceReference`) |
| **Discovery e ações contextuais** | Endpoints HTTP estáticos e guards binários (`200`/`403`) | **Plano 1:** separação canônica `Resource` / `Surface` / `Action` / `Capability` (`/{resource}/capabilities` + `ResourceStateSnapshotProvider` informam por instância o que pode ser executado *agora* e o motivo de bloqueio) |
| **Filtros, ordenação e operações em lote** | Implementação manual por endpoint ou pacotes isolados | **Plano 1:** 27 `FilterOperation`s (*Omnibox* multi-relação, `EXISTS`, temporal *SARGable*, `EFFECTIVE_ON_DATE`), `ResourceSortRegistry` *fail-closed* com `LEFT JOIN` e bulk em 2 fases (`evaluation → proposal → confirm → execution`) com `If-Match` e `Idempotency-Key` |
| **Autorização, RLS e LGPD** | Guards imperativos e integração manual com CASL na borda do controller (sem vínculo com schema, sem pushdown SQL declarativo nem mascaramento unificado) | **Plano 1:** `/schemas/domain` (`v0.2`), `@DomainGovernance`, `@DomainLineage`, 17 `LegalTreatmentPurpose` e `_fieldAccess`; **Plano 4 (`praxis-authz-*`):** PEP de 15 etapas + OPA/Rego v1 + `DataScopePlan` (pushdown SQL/RLS) + mascaramento LGPD em 7 estratégias + `BulkAuthorizationGuard` |
| **Regras, IA e Control Plane** | Inexistente nativamente (exige colar engine de regras, LLM e governança de forma ad hoc) | **Planos 2, 3, 5 e 6:** `praxis-rules-engine` (JSON Logic + DAG + 5 raízes), `praxis.intelligence/v1` (zero-PII HMAC + *k*-anonimato + `BigDecimal` + contrafactuais), `praxis-config-starter` (PAP 4-olhos, MCP, A2UI, SSE agêntico) e `Praxis Policy Studio` |
| **Certificação estática de contrato** | Checagem de tipos TypeScript em compilação (não audita semântica de UI, LGPD, expressões nem índices) | **Plano 1:** 5 validadores JUnit embarcados (`SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics`, `FilterableIndexAdvisor`) |

### 3. O contra-argumento avançado: "`@ApiExtension('x-...')` + Orval / OpenAPI Generator / tRPC"

Engenheiros seniores costumam refinar a objeção: *"O NestJS tem `@ApiExtension('x-...')` para emitir extensões OpenAPI customizadas, e com `Orval`, `OpenAPI Generator`, `openapi-typescript` ou `tRPC` eu gero um cliente frontend 100% tipado"*.

Esse argumento reforça a separação de camadas em vez de anulá-la:

- **`@ApiExtension('x-...', ...)` é apenas um gancho sem schema nem semântica:** equivalente a customizers do `springdoc-openapi`, ele permite anexar qualquer objeto arbitrário com prefixo `x-` a uma rota ou controller, mas não entrega vocabulário canônico (`79 FieldControlType`s, `x-ui.optionSource`, `x-ui.analytics`, `x-domain-governance`), especificações JSON Schema (`docs/spec/*.schema.json`), validadores estáticos, nem renderizador oficial. Construir tudo isso sobre `@ApiExtension` significa exatamente implementar um **produtor NestJS do protocolo Praxis**.
- **Codegen (`Orval` / `OpenAPI Generator` / `openapi-typescript`) e `tRPC` resolvem *type-safety* de transporte, não semântica de produto:** eles garantem que o cliente TypeScript chame os campos corretos do DTO no fio HTTP, mas não sabem dizer em runtime se uma ação está bloqueada para um registro específico, como mascarar um campo LGPD, qual lookup em cascata abrir, qual memória de cálculo explicar ou como rodar um bulk em duas fases com aprovação 4-olhos.

### 4. A terceira objeção: "e se eu empilhar NestJS + libs da comunidade (ou Directus / Refine / AdminJS / Amplication)?"

Mesmo combinando o NestJS com bibliotecas JS/TS populares de CRUD, paginação, painel admin ou *headless*, cada peça resolve apenas um recorte isolado e introduz limites estruturais claros em cenários corporativos:

| Stack / Ferramenta JS/TS | O que realmente entrega | Limite estrutural frente à arquitetura Praxis |
| --- | --- | --- |
| **`@nestjsx/crud` / `@dataui/crud`** | Geração rápida de rotas REST (`@Crud()`) e query parser sobre TypeORM | `@nestjsx/crud` foi abandonado e hoje sobrevive via fork comunitário (`@dataui/crud`) em modo manutenção, fortemente acoplado ao TypeORM; mesmo ativo, cobre apenas rotas/queries CRUD REST — sem ontologia, capabilities contextuais, contrato de UI, LGPD/`_fieldAccess`, OPA/RLS nem bulk governado em 2 fases |
| **`nestjs-paginate`** | Parsing ativo de paginação, filtros, busca e ordenação com whitelist para TypeORM/MikroORM | Cobre apenas leitura paginada de coleção; não entrega ontologia, contrato de UI/layout, lookups em cascata, ações contextuais, LGPD ou governança |
| **`@ptc-org/nestjs-query`** | Resolvers e serviços GraphQL/REST via decorators TypeScript | Metadados ficam presos ao código compilado (sem catálogo externo versionado); não traduz avaliação parcial OPA/Rego em `WHERE` SQL nem publica semântica de UI/LGPD |
| **`@adminjs/nestjs`** | Painel back-office automático plugado diretamente no ORM | Voltado a painel admin interno (e com cadência de evolução reduzida na linha `7.x`); não publica contrato OpenAPI semântico aberto para múltiplos runtimes, agentes de IA ou aprovação 4-olhos |
| **`Refine`** | Framework React *headless* para interfaces de dados conectadas a qualquer API | `accessControlProvider` atua apenas como UX no frontend (não substitui PEP backend) e sofre de *drift* sem contrato unificado com OPA/regras do servidor |
| **`Directus`** | Plataforma *headless* orientada a SQL com motor interno de permissões por coleção/campo/condição, Flows e Data Studio | Autorizador proprietário centrado em schema de banco, sem contrato aberto `x-ui`/ontologia interoperável; alta fricção para acoplar PDP externo OPA/Rego com pushdown SQL determinístico, motor de regras isolado com aprovação 4-olhos e inteligência estatística zero-PII/contrafactuais |
| **`Amplication`** | Gerador de código NestJS/Prisma orientado a modelos | Sofre de *code-generation drift* ao customizar ou ejetar código e não entrega PEP/OPA, motor de regras determinístico nem authoring agêntico governado |

Empilhar 5 ou 6 bibliotecas desconexas (`@nestjs/swagger` + `nestjs-paginate` + `CASL` + `AdminJS`/`Refine` + cliente LLM ad hoc) não produz uma fonte única de verdade semântica. Quando uma equipe sobre NestJS decide unificar schema de UI, capabilities por estado, mascaramento LGPD, RLS/OPA, bulk em 2 fases e grounding para IA sob um contrato aberto, ela acaba implementando exatamente um **produtor NestJS da especificação Praxis** — o que confirma que o NestJS é um **host compatível**, não um substituto.

### 5. Critério arquitetural honesto: quando NestJS / Spring Boot puro basta vs. quando a Praxis se paga

- **Quando frameworks web puros (+ OpenAPI / codegen) bastam:** APIs B2C/mobile com telas sob medida, microserviços *headless* de integração, webhooks, BFFs finos e serviços de baixa densidade cadastral sem matriz complexa de permissões, LGPD, workflows ou operações em lote.
- **Quando a Praxis entrega vantagem estrutural:** aplicações corporativas de alta densidade de domínio (ERP, RH/Folha, Financeiro, Compras, Contratos, Back-office regulado, Portais internos) com dezenas ou centenas de recursos, entidades ricas, regras mutáveis, conformidade LGPD/auditoria, bulk governado, analytics e agentes de IA operando sob limites determinísticos *fail-closed*.

## Status das frentes de evolução (Entregue vs. Roadmap Remanescente)

### Já materializado na plataforma desde o estudo inicial (Abr/2026 → Dez/2026)

- **Cockpit e inspeção semântica (`Semantic Host Cockpit`):** publicado em `/praxis/cockpit` pelo próprio `praxis-metadata-starter`, unificado com a visão `/api/praxis/config/domain-360` no `praxis-config-starter`.
- **Policy-aware capabilities e enforcement real (`praxis-authz-*` + `praxis-metadata-starter`):** PEP de 15 etapas, OPA/Rego v1, `_fieldAccess` via `ResourceGovernanceInterceptor`, `BulkAuthorizationGuard` e `ResourceSortRegistry` *fail-closed* alinhados entre descoberta e execução.
- **Transições de estado e comandos versionados:** `@ResourceState`, `@WorkflowAction`, `@ResourceIntent`, `If-Match`, `Idempotency-Key` e `AbstractBulkGovernedResourceController` fecham o ciclo transacional.
- **Workbench visual de decisões (`Praxis Policy Studio` + `@praxisui/visual-builder`):** substitui código/JSON manual por autoria, simulação, aprovação e materialização governadas.
- **Suite estática de conformidade em Java:** `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics` e `FilterableIndexAdvisor`, acompanhados do Blueprint de 20 Pilares (`GUIA-00` / `AI-RESOURCE-BLUEPRINT.md`).

### Gaps remanescentes da solução integrada (Foco atual)

1. **Publicação e abertura progressiva do ecossistema:** hoje apenas `praxis-metadata-starter` está aberto no GitHub público; consolidar o posicionamento na vitrine pública (docs + conceitos + landing) enquanto os demais módulos evoluem rumo à publicação reduz o atrito de adoção.
2. **Semantic Diff & Conformance Report como produto self-service:** transformar a comparação entre snapshots (`/schemas/domain`, `/schemas/filtered`, `/schemas/catalog`) em relatório legível por máquina de impacto (*non-breaking*, *additive*, *breaking*).
3. **Empacotamento comercial por verticais:** expor demonstrações verticais reproduzíveis no `praxis-api-quickstart` que atravessem os 7 planos (Metadata + Rules + Authz + Intelligence + Config + Angular) de ponta a ponta.
4. **Certificação multi-backend (`Node.js/NestJS` / `.NET/ASP.NET Core` / `Python/FastAPI`):** consolidar provas de conformidade agnósticas via JSON Schema (`docs/spec/*.schema.json`) para backends não-Java (ver [critérios de viabilidade e aceite para Node.js](ANALISE-VIABILIDADE-BACKEND-NODE.md)).

## Roadmap recomendado

### Horizonte 1: fortalecer venda e confianca tecnica

Prioridade alta para curto prazo.

1. **Metadata Capability Score**
   - Endpoint ou relatorio derivado que pontua cada recurso: schema, idField,
     surfaces, actions, capabilities, domain governance, options, stats, export,
     examples e links.
   - Valor comercial: mostrar maturidade e gaps de adocao para clientes.
   - Fonte canonica: metadata starter calcula maturidade de grounding; config
     starter acrescenta maturidade de ingestao, knowledge, regras e
     materializacoes.

2. **Semantic Diff**
   - Comparar dois payloads de `/schemas/domain`, `/schemas/filtered` ou
     `/schemas/catalog` e classificar impacto: non-breaking, additive, warning,
     breaking.
   - Valor comercial: "governanca de mudanca" para plataformas internas.
   - Melhor lugar: metadata starter pode definir diff de contrato publicado;
     config starter armazena releases, change sets, publicacoes e impacto de
     decisoes.

3. **AI Explain Contract**
   - Gerar uma explicacao estruturada por recurso: "o que e", "quais dados
     governa", "quais actions existem", "quais riscos AI", "quais links executar".
   - Valor comercial: RAG, onboarding e venda para lideranca.
   - Deve combinar `/schemas/domain`, `/schemas/actions`, `/schemas/surfaces`,
     `/capabilities`, `/schemas/catalog`, domain knowledge e domain rules.

4. **Conformance Report por recurso**
   - Hoje existe guia de conformidade. O proximo passo e um output machine-readable
     por recurso e por backend.
   - Valor comercial: certificacao "Praxis-compatible backend".
   - A certificacao deve cobrir os dois lados: produtor de metadata e consumidor
     de config/authoring quando a solucao vender decisao governada.

### Horizonte 2: avancar alem de SAP/Fiori em semantica operacional

Prioridade alta para diferenciar.

1. **Decision Readiness Manifest**
   - Manifesto que informa se um recurso tem grounding suficiente para IA authorar
     decisoes com seguranca.
   - Campos: required evidence, missing governance, risky fields, allowed AI modes,
     approval policy, executable actions, simulation endpoints.
   - Deve ser agregado pela solucao: metadata starter informa grounding; config
     starter informa knowledge/rules/materialization readiness.

2. **Action Simulation Contract**
   - Para `@WorkflowAction`, publicar metadados de simulacao: dry-run supported,
     input schema, side effects, required approvals, expected state transition,
     rollback hints.
   - Importante: nao transformar o metadata starter em rule engine. Ele publica
     contrato e discovery; a simulacao governada ja pertence ao config starter
     quando o assunto e decisao semantica compartilhada.

3. **State Transition Semantics**
   - Formalizar transicoes de estado associadas a actions e availability.
   - SAP/CAP tem status flows e actions; Praxis pode ter fluxo mais aberto e
     AI-operable, ligado a `ResourceStateSnapshot`.
   - Para regras e materializacoes, o config starter ja tem status transitions
     direcionais; o proximo passo e alinhar essa narrativa com actions do
     metadata starter e estados de recursos.

4. **Policy-Aware Capabilities**
   - Expandir availability com motivos estruturados, politica aplicada, evidencia
     e proxima acao recomendada.
   - Valor: UI explica por que uma action esta bloqueada; IA nao inventa execucao.
   - Deve consumir diagnostics do config starter quando o bloqueio vier de regra
     governada, e manter capabilities como snapshot agregado, nao segunda fonte
     estrutural de schema.

### Horizonte 3: plataforma de decisoes e ecossistema

Prioridade media, mas estrategica.

1. **Semantic Decision Registry como produto**
   - O registro tecnico ja existe no config starter por domain rules,
     materializacoes, diagnostics, AI turns e registry.
   - O roadmap deve transforma-lo em produto: busca, comparacao, explicacao,
     aprovacao, release notes, impacto e auditoria por dominio.
   - O metadata starter fornece grounding e links de verificacao.

2. **Marketplace interno de resource packs**
   - Pacotes por dominio: HR, financeiro, compras, eventos, contratos, compliance.
   - Cada pack traz recursos, actions, surfaces, governance, examples, prompts de
     IA e testes de conformidade.

3. **Multi-backend certification**
   - Java/Spring Boot starter como implementação de referência; backends em **Node.js/NestJS**, **.NET/ASP.NET Core** e **Python/FastAPI** certificados por JSON Schema (`docs/spec/*.schema.json`), HTTP smoke e *semantic conformance*, permitindo adotar o protocolo Praxis sem trocar a stack de backend.
   - Valor comercial: competir com suites proprietarias sem exigir replatforming.

4. **AI Governance Workbench**
   - Cockpit para revisar diffs, aprovar decisoes, publicar releases semanticos e
     acompanhar impacto em runtimes.
   - Donos: config-starter + ui-angular/landing; metadata starter continua como
     fonte de grounding.

## Narrativa comercial recomendada

### Para clientes SAP/Fiori

"Praxis entrega um modelo familiar a quem conhece Fiori Elements: o backend
publica metadados semanticos e o runtime materializa experiencias. A diferenca e
que Praxis usa OpenAPI + extensoes abertas, mantem a fronteira do host visivel e
leva a semantica alem da tela: actions, capabilities, dominio, governanca e IA."

### Para clientes Salesforce/ServiceNow

"Praxis traz o principio de metadata como sistema nervoso da plataforma, mas sem
prender a empresa a um CRM ou workflow suite. Cada recurso publica o que e, o que
pode fazer, quais dados governa, quais actions existem e como a IA pode raciocinar
com seguranca."

### Para clientes low-code

"Praxis nao troca codigo por telas opacas. Ela preserva contratos, testes e APIs
reais, enquanto permite que IA e runtime materializem experiencias dinamicas a
partir de decisoes governadas."

### Para lideranças técnicas e times de engenharia ("NestJS / Spring Boot já faz isso")

"NestJS e Spring Boot estão na camada de transporte, DI e OpenAPI estrutural —
eles são o substrato onde a aplicação roda, não concorrentes da Praxis. Enquanto
`@nestjs/swagger` e `springdoc-openapi` publicam tipos JSON estruturais (e
ganchos genéricos como `@ApiExtension`), a Praxis publica semântica tipada de
UI, capabilities contextuais por estado, bulk em duas fases, mascaramento LGPD
com OPA/RLS e grounding auditável para IA. Por ser um protocolo aberto em
OpenAPI e JSON Schema, qualquer backend em Node.js/NestJS, .NET ou Python pode
ser certificado como produtor Praxis."

## Plano de execucao sugerido

### Fase 1: estudo em prova vendavel

- Criar um exemplo vertical no quickstart com 2 ou 3 recursos ricos.
- Para cada recurso, publicar `/schemas/filtered`, `/schemas/domain`,
  `/schemas/surfaces`, `/schemas/actions`, `/capabilities`, stats e export.
- Ingerir o catalogo no config starter e demonstrar domain knowledge,
  domain rules, simulation, publication e materialization.
- Na landing, mostrar comparacao com mental model SAP/Fiori e diferenca Praxis.
- Entregar um "AI contract + decision explanation" em linguagem natural por
  recurso e por decisao publicada.

### Fase 2: produto de governanca

- Implementar ou expor Semantic Diff e Conformance Report como artefatos de
  produto, reaproveitando releases/change sets/diagnostics ja existentes no
  config starter.
- Criar manifest de readiness para IA agregando metadata readiness e decision
  readiness.
- Publicar guia "de metadata-driven CRUD para semantic decision platform".

### Fase 3: authoring governado

- Consolidar o config starter como registry de decisoes na narrativa publica.
- Expandir cockpit de aprovacao/publicacao sobre `/domain-rules/**` e
  diagnostics ja existentes.
- Materializar decisions no runtime Angular como projections derivadas, mantendo
  `domain_rule_definition` como fonte canonica da decisao.

## Mapa de impacto para futuras implementacoes

Subprojeto canonico afetado:

- `praxis-metadata-starter` para grounding, discovery, conformance, diff e
  readiness derivados.
- `praxis-config-starter` para authoring, persistencia, aprovacao e publicacao
  de decisoes.

Consumidores impactados:

- `praxis-ui-angular`, especialmente runtime de CRUD, dynamic-form, table, charts
  e clientes de schema/capability.
- `praxis-api-quickstart` como prova operacional por HTTP real.
- `praxis-ui-landing-page` como narrativa publica, examples e playground.

Docs publicas potencialmente afetadas:

- guias de `x-ui`, CRUD, resource/surface/action/capability;
- `LLM_SURFACE` e materiais publicos de RAG quando houver novos endpoints;
- docs de conformidade e exemplos oficiais.

Exemplos/playgrounds/recipes potencialmente afetados:

- examples de dynamic-page;
- AI recipes;
- corpus HTTP;
- quickstart pilots.

Validacoes minimas futuras:

- para mudancas em contrato publico do starter, rodar suite focal de docs/schema,
  capabilities/actions/surfaces conforme `AGENTS.md`;
- para mudancas em `/api/praxis/config/**`, domain rules, authoring ou SSE,
  rodar validacoes focais do config starter e smoke downstream conforme seu
  `AGENTS.md`;
- validar quickstart quando houver impacto em consumidor real;
- validar runtime Angular quando `capabilities`, `x-ui`, `schemaUrl`,
  `requestSchemaUrl`, `responseSchemaUrl`, `ETag` ou `X-Schema-Hash` mudarem.

Risco de breaking change:

- baixo para relatorios derivados novos;
- medio para novas chaves em capabilities/actions/surfaces se consumidores
  assumirem shape fechado;
- medio/alto para alteracoes em `/api/praxis/config/domain-rules/**`,
  diagnostics, materialization targets e authoring manifests, pois ja sao
  contrato publico de decisao governada;
- alto se `x-ui`, `/schemas/filtered`, headers ou semantics de `resourceKey`
  forem alterados sem compatibilidade.

## Recomendacao final

O proximo salto da solucao Praxis nao deve ser "mais controles de UI". Isso e
necessario, mas nao diferencia o produto.

O salto competitivo e vender a composicao correta:

- `praxis-metadata-starter` como **grounding semantico oficial**;
- `praxis-config-starter` como **fronteira de authoring, governanca, publicacao
  e materializacao de decisoes**;
- `praxis-ui-angular` como **cockpit/runtime de materializacoes derivadas**;
- `praxis-api-quickstart` como **prova operacional por HTTP real**.

Nessa composicao, o metadata starter diz:

- ele diz quais recursos existem;
- quais dados e politicas importam;
- quais surfaces e actions sao reais;
- quais capabilities estao disponiveis agora;
- quais evidencias sustentam o grounding;
- quais contratos devem ser usados por consumidores e authoring.

E o config starter governa:

- quais decisoes foram propostas;
- quais evidencias e diagnostics sustentam a decisao;
- quais simulacoes e aprovacoes ocorreram;
- quais materializacoes foram criadas, reutilizadas, bloqueadas ou aplicadas;
- qual `sourceHash` conecta a decisao canonica ao runtime derivado.

Com isso, Praxis fica comparavel a SAP no conforto enterprise do metadata-driven,
mas com uma historia mais moderna: aberta, AI-operable, governada, composavel e
centrada em decisoes semanticas.

## Fontes externas consultadas

- SAP Learning: Fiori Elements usa OData, service metadata e annotations em
  runtime para gerar apps com menos codigo JavaScript:
  https://learning.sap.com/courses/getting-started-with-creating-an-sap-fiori-elements-app-based-on-an-odata-v4-rap-service/getting-started-with-sap-fiori-elements-understanding-odata-and-annotations
- SAP CAP: documentacao de OData APIs, domain modeling, services, actions,
  authorization, privacy, extensibility e multitenancy:
  https://cap.cloud.sap/docs/advanced/odata.html
- Salesforce: Einstein Copilot grounded em dados da empresa e conectado ao
  Salesforce metadata:
  https://www.salesforce.com/news/press-releases/2024/04/25/einstein-copilot-general-availability/
- ServiceNow docs: Studio trabalha com metadata de automations, integrations,
  UI e AI Platform:
  https://www.servicenow.com/docs/r/application-development/servicenow-studio/sn-studio-working-with-metadata.html
- ServiceNow Newsroom: Workflow Data Fabric/Data Network para AI agents,
  workflows, governance e dados conectados:
  https://newsroom.servicenow.com/press-releases/details/2025/ServiceNow-Enhances-Its-Workflow-Data-Fabric-With-New-Ecosystem-to-Power-AI-agents-and-Workflows-With-Real-Time-Intelligence/default.aspx
- Mendix: model-driven development como fundamento de low-code:
  https://www.mendix.com/platform/model-driven-development/
- OutSystems: plataforma AI-powered low-code para apps e agents:
  https://www.outsystems.com/low-code-platform/
- NestJS Docs — OpenAPI (Swagger) Introduction (`@nestjs/swagger` e `@ApiExtension`):
  https://docs.nestjs.com/openapi/introduction
- NestJS Docs — OpenAPI CLI Plugin (`classValidatorShim` e `introspectComments`):
  https://docs.nestjs.com/openapi/cli-plugin
- NestJS Docs — CRUD Generator (`nest g resource`, scaffolding estático de módulos/controllers/DTOs):
  https://docs.nestjs.com/recipes/crud-generator
- NestJS Docs — Authorization (RBAC/Guards e integração manual com CASL):
  https://docs.nestjs.com/security/authorization

## Fontes internas consultadas

- [README principal](../../README.md)
- [Visão Arquitetural](../architecture-overview.md)
- [Ecossistema Praxis Platform (7 Planos)](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md)
- [Guia de Conformidade `x-ui`](../spec/CONFORMANCE.md)
- [Blueprint Completo (20 Pilares)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- Referências internas complementares nos módulos da plataforma (`praxis-config-starter`, `praxis-rules-engine`, `praxis-authz-*`, `praxis-intelligence-*`, `praxis-policy-studio`).
