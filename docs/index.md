# Praxis Metadata Starter — Documentação Oficial

Bem-vindo à documentação pública do **`praxis-metadata-starter`**, a biblioteca Spring Boot canônica da **Praxis Platform** — uma **plataforma semanticamente orientada para aplicações corporativas *AI-native***, em que recursos, regras, ações, dados e políticas são descritos uma vez e podem ser operados por **interfaces tradicionais, interfaces generativas, agentes de IA e integrações**.

Em vez de construir IA ao lado da aplicação, o `praxis-metadata-starter` permite construir uma aplicação que, por definição, já nasce legível e operável por IA, publicando **contratos autodescritivos (*self-describing APIs*)**, enriquecimento OpenAPI com `x-ui`, descoberta semântica (`domain`, `surfaces`, `actions`, `capabilities`) e governança de metadados em tempo de execução.

- **Demonstração ao vivo (Zero Install):** [Abrir o Praxis Cockpit](https://praxis-api-quickstart.onrender.com/praxis/cockpit)
- **Visão do Ecossistema Completo:** [Ecossistema Praxis Platform & Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- **Repositório no GitHub:** [codexrodrigues/praxis-metadata-starter](https://github.com/codexrodrigues/praxis-metadata-starter)
- **Javadoc Público:** [Referência de API Java](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/)
- **Índice para LLMs & Buscadores:** [`llms.txt`](llms.txt)

---

## A Extensão da Plataforma Praxis (Do Metadado à Inteligência Estatística e IA Governada)

O `praxis-metadata-starter` é o repositório público central e ponto de entrada da **Praxis Platform**, conectando sete planos arquiteturais modulares e *opt-in*:

| Plano | Escopo na Plataforma | O Que Entrega |
| --- | --- | --- |
| **1. Semântica de Recursos** (`praxis-metadata-starter`) | Contratos OpenAPI/`x-ui`, `/schemas/*`, discovery, Bulk SDK e `/praxis/cockpit` | Aplicação Spring Boot autodescritiva para humanos, `@praxisui/*` e agentes |
| **2. Inteligência Estatística Poliglota** (`praxis.intelligence/v1`) | Inferência, anomalias, simulação QMC + `BigDecimal` e contrafactuais validados | Streaming `ndjson+gzip` zero-PII (`HMAC-SHA256`), controle BH FDR, Kleinman Empirical Bayes, revalidação exata de âncoras, taxonomia de 5 classes (`EpistemicKind`), *Model Cards* e *k*-anonimato |
| **3. Motor de Regras** (`praxis-rules-engine`) | Regras de negócio determinísticas (`decisionKind = BUSINESS`) | Avaliação JSON Logic + DAG em 5 estados sobre dados reais não mascarados |
| **4. Autorização & Privacidade** (`praxis-authz-*`) | Segurança *fail-closed* e LGPD (`decisionKind = AUTHORIZATION`) | PEP em 15 etapas, OPA Rego v1, pushdown do escopo de dados em SQL, mascaramento em 7 estratégias e introspecção Zero-Blueprint |
| **5. Controle & Agente Operacional** (`praxis-config-starter`) | Runtime UI, PAP 4-olhos e agentes LLM com MCP / A2UI | `ui_user_config`, `ai_registry`, `TurnScopedPiiVault`, `AgentSecurityGuard`, projeção `A2UI v1.0`, fachada MCP e propostas contrafactuais revisáveis |
| **6. Estúdio de Políticas** (`praxis-policy-studio`) | Autoria e aprovação 4-olhos | Estúdio visual para regras de negócio e proteção de dados |
| **7. Runtime Angular** (`@praxisui/*`) | UI declarativa em 4 níveis | Tabelas, formulários, gráficos, micro-visualizações, memória de cálculo, badges epistêmicos e assistente SSE |

Explore a explicação didática completa em [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.md) e o guia operacional em [Receitas Analíticas Verificadas e Inteligência Estatística](guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md).

---

## O que este starter publica

O baseline canônico atual da plataforma organiza cada recurso sobre cinco pilares (**`resource` + `surface` + `action` + `capability` + `HATEOAS`**):

- **`/schemas/filtered`** — contrato estrutural canônico consumido pelos runtimes para renderização de formulários, filtros, `@CustomFields`, `@FormLayout` e tabelas, com `properties.*.x-ui`, `idField`, `ETag` e `X-Schema-Hash`
- **`/schemas/catalog`** — catálogo documental com resumos, identidade visual, exemplos e links canônicos para os schemas estruturais
- **`/schemas/domain`** — catálogo semântico *AI-operable* (`praxis.domain-catalog/v0.2`) com ontologia de conceitos, `@ResourceFact`, determinações, regras, governança (`@DomainGovernance`, `@DomainLineage`) e `optionSources`
- **`/schemas/surfaces` e `/schemas/actions`** — descoberta semântica de experiências de UI (`@UiSurface`) e comandos explícitos de negócio (`@WorkflowAction`)
- **`/{resource}/capabilities` e `/{resource}/{id}/capabilities`** — snapshot agregado contextual que combina suporte estrutural (`canonicalOperations`) com disponibilidade real (`operations`, `surfaces`, `actions` e `stats.fields`)
- **`POST /{resource}/stats/*` e `GET /{resource}/stats/recipes`** — agregações analíticas governadas (`group-by`, `timeseries`, `distribution`, `comparison`), receitas analíticas verificadas (`@VerifiedAnalyticalRecipe`) e inteligência estatística opt-in *fail-closed* (`/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual`)
- **`POST /{resource}/export`** — operação canônica de exportação de coleção (CSV, JSON, XLSX inline com headers `X-Export-*` ou assíncrono `202 Accepted` com `status=deferred`, `downloadUrl` e `jobId`)
- **`GET /praxis/cockpit`** — cockpit automático empacotado pelo próprio starter para inspeção visual do domínio e auditoria dos contratos publicados

---

## Comece por Objetivo

### 1. Quero entender a arquitetura e os conceitos da plataforma

- [Apresentação Técnica da Plataforma Praxis (6 Módulos / 26 Slides)](overview/APRESENTACAO-PLATAFORMA-PRAXIS.md) · [Slides HTML Interativos](overview/apresentacao-plataforma-praxis-slides.html)
- [Ecossistema Completo da Praxis Platform e Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Visão Geral Funcional](overview/VISAO-GERAL.md)
- [Visão Arquitetural](architecture-overview.md)
- [Mapa de Pacotes Java](packages-overview.md)
- [Hub de Conceitos Fundamentais (17 Artigos)](concepts/index.md)
  - [Modelo Semântico de Recursos](concepts/semantic-resource-model.md) · [`@UISchema` e `x-ui`](concepts/ui-schema.md) · [Governança & Autorização Zero-Blueprint](concepts/domain-governance-lineage-and-authz.md)
  - [Ontologia AI-Native (MCP & A2UI)](concepts/ai-native-domain-ontology-and-grounding.md) · [Operações em Lote Governadas](concepts/governed-bulk-operations.md) · [Analytics & Inteligência Epistêmica](concepts/analytics-explainability-and-epistemic-intelligence.md) · [Verificação Estática de Contratos](concepts/semantic-contract-verification.md)
- [Conformidade da Especificação (`CONFORMANCE`)](spec/CONFORMANCE.md)
- [Índice Estruturado para Crawlers e LLMs (`llms.txt`)](llms.txt)

### 2. Quero criar uma aplicação nova ou modelar recursos no backend

0. [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares e 3 Fases)](guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
1. [Guia 01 — Backend: Aplicação Nova com Core Canônico](guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
2. [Guia 02 — Backend: Recurso Metadata-Driven](guides/GUIA-02-AI-BACKEND-CRUD-METADATA.md)
3. [Guia 04 — Quando usar Resource, Surface, Action e Capability](guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
4. [Guia 05 — Do Cadastro Básico ao Contrato Semântico](guides/GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
5. [Guia 06 — Redação Semântica de Annotations para IA](guides/GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
6. [Authoring Semântico de Metadata (`@UISchema` Presets e `@MicroVisualization`)](guides/SEMANTIC-METADATA-AUTHORING.md)
7. [Quick View 360° e Curadoria Executiva Inteligente](guides/QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md)
8. [Ontologia e Catálogo Semântico de Domínio](guides/DOMAIN-CATALOG-ONTOLOGY.md)
9. [Hub Completo de Guias](guides/index.md)

### 3. Quero adotar capacidades avançadas (Lookups, Exportação, Analytics, Bulk, Regras)

- [Core Resource Service, Exportação e Comandos Versionados](guides/CORE-RESOURCE-SERVICE.md)
- [Options e Option-Sources Governadas](guides/OPTIONS-ENDPOINT.md) · [RFC `x-ui.optionSource`](spec/x-ui-option-source-rfc.md)
- [Exportação Canônica de Coleções](guides/COLLECTION-EXPORT.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md)
- [Campos Customizados por Tenant e Fatos de Domínio](spec/custom-fields-and-resource-facts.md)
- [Disponibilidade Contextual Corporativa (Enterprise Availability)](guides/ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Adoção de Preparo de Rascunho (`duplicate-draft`)](guides/DUPLICATE-DRAFT-ADOPTION.md)
- [Admissão Contextual de Mutações de Recurso](guides/RESOURCE-MUTATION-ADMISSION.md)
- [Motor Declarativo de Operações em Lote (Bulk)](guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Ponte de Regras Governadas (`decisionKind = BUSINESS`)](guides/GOVERNED-RULE-BRIDGE.md)
- [Determinações Reativas de Formulário](spec/reactive-determinations.md)
- [Presença, Omissão e Null Explícito em PATCH Tipado](spec/PARTIAL-UPDATE-PRESENCE.md)
- [Filtros e Paginação](guides/FILTROS-E-PAGINACAO.md) · [Views Somente Leitura](guides/READ-ONLY-VIEWS.md) · [Erros e Respostas](guides/ERROS-E-RESPOSTAS.md)
- [RFC — GraphQL Support](technical/GRAPHQL-SUPPORT-RFC.md)

### 4. Quero integrar um runtime Angular

- [Guia 03 — Frontend: Runtime Angular de Recursos Completo](guides/GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)
- [Checklist de Validação Ponta a Ponta](guides/CHECKLIST-VALIDACAO-IA.md)

### 5. Quero referência técnica Java e especificações do SDK de Operações em Lote (Bulk)

- [Javadoc Público](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/) · [Índice Humano do Javadoc](api/index.md)
- [Hub de Documentação Técnica](technical/index.md)
- [Auto-Configuração Spring Boot](technical/AUTO-CONFIGURACAO.md)
- [Status Consolidado do SDK Bulk e Histórico de Releases](technical/BULK-AND-RELEASE-CANDIDATES-STATUS.md)
- [Guia de Composição de Lote (`BULK-COMPOSITION-GUIDE`)](technical/BULK-COMPOSITION-GUIDE.md)

#### Especificações Técnicas do Protocolo de Lote (Bulk SDK) e Lifecycle Governado

- **Protocolo, Binding e Contratos de Operações em Lote (Bulk)**:
  - [Entrada do protocolo de operações em lote](spec/BULK-PROTOCOL-INPUT.md)
  - [Propostas, resultados e fingerprint de intenção](spec/BULK-PROTOCOL-RESULTS.md)
  - [Binding canônico de operações](spec/CANONICAL-OPERATION-BINDING.md)
  - [Leitura estrita de request](spec/CANONICAL-REQUEST-SCHEMA.md)
  - [Campos editáveis em lote (`@BulkEditable`)](spec/BULK-EDITABLE-FIELDS.md)
  - [Composição estrutural de alterações em lote](spec/BULK-CRUD-STRUCTURE.md)
  - [Composição operacional em lote (`UNIFORM_UPDATE` / `PER_ITEM_UPDATE`)](spec/BULK-CRUD-OPERATIONS.md)
  - [Projeção de action bulk (`execution.bulk`)](spec/BULK-ACTION-PROJECTION.md)
- **Persistência, Execução Durável, Read Model e Lifecycle OpenAPI**:
  - [Infraestrutura transacional de lote](spec/BULK-EXECUTION-INFRASTRUCTURE.md)
  - [Persistência protegida de propostas (`EXPLICIT` e `QUERY`)](spec/BULK-PROPOSAL-STORAGE.md)
  - [Evidência protegida da avaliação](spec/BULK-EVALUATION-EVIDENCE.md)
  - [Núcleo durável de execução](spec/BULK-DURABLE-EXECUTION.md)
  - [Read model protegido de leitura e cursores autenticados AEAD](spec/BULK-H1B-READ-MODEL.md)
  - [Lifecycle governado de publicação OpenAPI](spec/BULK-OPERATION-LIFECYCLE.md)
- **Capacidade, Administração Local, Workers e Owner Gerenciado**:
  - [Autoridade de capacidade de execução em lote](spec/BULK-CAPACITY-AUTHORITY.md)
  - [Instalação local de capacidade](spec/BULK-CAPACITY-INSTALLATION.md)
  - [Ocupação local protegida e caracterização de clone](spec/BULK-CAPACITY-OCCUPANCY.md)
  - [Administração local de capacidade (`INSPECT` / `FENCE`)](spec/BULK-CAPACITY-LOCAL-ADMINISTRATION.md)
  - [Estado do worker durável de lote](technical/BULK-DURABLE-WORKER-B5B2-STATUS.md) · [Migração de owner e cutover do worker](technical/BULK-DURABLE-WORKER-OWNER-UPGRADE.md)
  - [Composição explícita do worker durável](technical/BULK-WORKER-EXPLICIT-COMPOSITION.md)
  - [Adoção de operações em lote por owner gerenciado (PostgreSQL 17+)](spec/BULK-MANAGED-OWNER-ADOPTION-PLAN.md)

---

## Regra de Leitura

Quando houver dúvida sobre a superfície publicada:
1. Priorize os guias principais desta home (`Guia 00` a `Guia 06`) e a [Visão Arquitetural](architecture-overview.md).
2. Trate `/schemas/filtered` como a única fonte estrutural de request/response e `/capabilities` como o snapshot agregado de disponibilidade.
3. Consulte o [Status Consolidado do SDK Bulk e Histórico de Releases](technical/BULK-AND-RELEASE-CANDIDATES-STATUS.md) para o histórico detalhado dos marcos técnicos do SDK Bulk.
