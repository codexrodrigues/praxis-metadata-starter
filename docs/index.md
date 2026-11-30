# Praxis Metadata Starter — Documentação Oficial

Bem-vindo à documentação pública do **`praxis-metadata-starter`**, a biblioteca Spring Boot canônica da **Praxis Platform** — uma **plataforma semanticamente orientada para aplicações corporativas *AI-native***, em que recursos, regras, ações, dados e políticas são descritos uma vez e podem ser operados por **interfaces tradicionais, interfaces generativas, agentes de IA e integrações**.

Em vez de construir IA ao lado da aplicação, o `praxis-metadata-starter` permite construir uma aplicação que, por definição, já nasce legível e operável por IA, publicando **contratos autodescritivos (*self-describing APIs*)**, enriquecimento OpenAPI com `x-ui`, descoberta semântica (`domain`, `surfaces`, `actions`, `capabilities`) e governança de metadados em tempo de execução.

- **Demonstração ao vivo (Zero Install):** [Abrir o Praxis Cockpit](https://praxis-api-quickstart.onrender.com/praxis/cockpit)
- **Visão do Ecossistema Completo:** [Ecossistema Praxis Platform & Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.html)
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
| **4. Autorização & Privacidade** (`praxis-authz-*`) | Segurança *fail-closed* e LGPD (`decisionKind = AUTHORIZATION`) | PEP em 15 etapas, OPA Rego v1, pushdown RLS SQL, mascaramento em 7 estratégias e introspecção Zero-Blueprint |
| **5. Controle & Agente Operacional** (`praxis-config-starter`) | Runtime UI, PAP 4-olhos e agentes LLM com MCP / A2UI | `ui_user_config`, `ai_registry`, `TurnScopedPiiVault`, `AgentSecurityGuard`, projeção `A2UI v1.0`, fachada MCP e propostas contrafactuais revisáveis |
| **6. Estúdio de Políticas** (`praxis-policy-studio`) | Autoria e aprovação 4-olhos | Estúdio visual para regras de negócio e proteção de dados |
| **7. Runtime Angular** (`@praxisui/*`) | UI declarativa em 4 níveis | Tabelas, formulários, gráficos, micro-visualizações, memória de cálculo, badges epistêmicos e assistente SSE |

Explore a explicação didática completa em [Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.html) e o guia operacional em [Receitas Analíticas Verificadas e Inteligência Estatística](guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.html).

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

- [Ecossistema Completo da Praxis Platform e Inteligência Estatística](overview/PRAXIS-PLATFORM-ECOSYSTEM.html)
- [Visão Geral Funcional](overview/VISAO-GERAL.html)
- [Visão Arquitetural](architecture-overview.html)
- [Mapa de Pacotes Java](packages-overview.html)
- [Conceito de `@UISchema` e `x-ui`](concepts/ui-schema.html)
- [Hub de Conceitos](concepts/index.html)
- [Conformidade da Especificação (`CONFORMANCE`)](spec/CONFORMANCE.html)
- [Índice Estruturado para Crawlers e LLMs (`llms.txt`)](llms.txt)

### 2. Quero criar uma aplicação nova ou modelar recursos no backend

0. [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares e 3 Fases)](guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.html)
1. [Guia 01 — Backend: Aplicação Nova com Core Canônico](guides/GUIA-01-AI-BACKEND-APLICACAO-NOVA.html)
2. [Guia 02 — Backend: Recurso Metadata-Driven](guides/GUIA-02-AI-BACKEND-CRUD-METADATA.html)
3. [Guia 04 — Quando usar Resource, Surface, Action e Capability](guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.html)
4. [Guia 05 — Do Cadastro Básico ao Contrato Semântico](guides/GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.html)
5. [Guia 06 — Redação Semântica de Annotations para IA](guides/GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.html)
6. [Authoring Semântico de Metadata (`@UISchema` Presets e `@MicroVisualization`)](guides/SEMANTIC-METADATA-AUTHORING.html)
7. [Quick View 360° e Curadoria Executiva Inteligente](guides/QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.html)
8. [Ontologia e Catálogo Semântico de Domínio](guides/DOMAIN-CATALOG-ONTOLOGY.html)
9. [Hub Completo de Guias](guides/index.html)

### 3. Quero adotar capacidades avançadas (Lookups, Exportação, Analytics, Bulk, Regras)

- [Core Resource Service, Exportação e Comandos Versionados](guides/CORE-RESOURCE-SERVICE.html)
- [Options e Option-Sources Governadas](guides/OPTIONS-ENDPOINT.html) · [RFC `x-ui.optionSource`](spec/x-ui-option-source-rfc.html)
- [Exportação Canônica de Coleções](guides/COLLECTION-EXPORT.html)
- [Receitas Analíticas Verificadas e Inteligência Estatística](guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.html)
- [Campos Customizados por Tenant e Fatos de Domínio](spec/custom-fields-and-resource-facts.html)
- [Disponibilidade Contextual Corporativa (Enterprise Availability)](guides/ENTERPRISE-AVAILABILITY-ADOPTION.html)
- [Adoção de Preparo de Rascunho (`duplicate-draft`)](guides/DUPLICATE-DRAFT-ADOPTION.html)
- [Admissão Contextual de Mutações de Recurso](guides/RESOURCE-MUTATION-ADMISSION.html)
- [Motor Declarativo de Operações em Lote (Bulk)](guides/BULK-DECLARATIVE-RESOURCE-ENGINE.html)
- [Ponte de Regras Governadas (`decisionKind = BUSINESS`)](guides/GOVERNED-RULE-BRIDGE.html)
- [Determinações Reativas de Formulário](spec/reactive-determinations.html)
- [Presença, Omissão e Null Explícito em PATCH Tipado](spec/PARTIAL-UPDATE-PRESENCE.html)
- [Filtros e Paginação](guides/FILTROS-E-PAGINACAO.html) · [Views Somente Leitura](guides/READ-ONLY-VIEWS.html) · [Erros e Respostas](guides/ERROS-E-RESPOSTAS.html)
- [RFC — GraphQL Support](technical/GRAPHQL-SUPPORT-RFC.html)

### 4. Quero integrar um runtime Angular

- [Guia 03 — Frontend: Runtime Angular de Recursos Completo](guides/GUIA-03-AI-FRONTEND-CRUD-ANGULAR.html)
- [Checklist de Validação Ponta a Ponta](guides/CHECKLIST-VALIDACAO-IA.html)

### 5. Quero referência técnica Java e especificações do SDK de Operações em Lote (Bulk)

- [Javadoc Público](https://codexrodrigues.github.io/praxis-metadata-starter/apidocs/) · [Índice Humano do Javadoc](api/index.html)
- [Hub de Documentação Técnica](technical/index.html)
- [Auto-Configuração Spring Boot](technical/AUTO-CONFIGURACAO.html)
- [Status Consolidado do SDK Bulk e Histórico de Releases](technical/BULK-AND-RELEASE-CANDIDATES-STATUS.html)
- [Guia de Composição de Lote (`BULK-COMPOSITION-GUIDE`)](technical/BULK-COMPOSITION-GUIDE.html)

#### Especificações Técnicas do Protocolo de Lote (Bulk SDK) e Lifecycle Governado

- **Protocolo, Binding e Contratos de Operações em Lote (Bulk)**:
  - [Entrada do protocolo de operações em lote](spec/BULK-PROTOCOL-INPUT.html)
  - [Propostas, resultados e fingerprint de intenção](spec/BULK-PROTOCOL-RESULTS.html)
  - [Binding canônico de operações](spec/CANONICAL-OPERATION-BINDING.html)
  - [Leitura estrita de request](spec/CANONICAL-REQUEST-SCHEMA.html)
  - [Campos editáveis em lote (`@BulkEditable`)](spec/BULK-EDITABLE-FIELDS.html)
  - [Composição estrutural de alterações em lote](spec/BULK-CRUD-STRUCTURE.html)
  - [Composição operacional em lote (`UNIFORM_UPDATE` / `PER_ITEM_UPDATE`)](spec/BULK-CRUD-OPERATIONS.html)
  - [Projeção de action bulk (`execution.bulk`)](spec/BULK-ACTION-PROJECTION.html)
- **Persistência, Execução Durável, Read Model e Lifecycle OpenAPI**:
  - [Infraestrutura transacional de lote](spec/BULK-EXECUTION-INFRASTRUCTURE.html)
  - [Persistência protegida de propostas (`EXPLICIT` e `QUERY`)](spec/BULK-PROPOSAL-STORAGE.html)
  - [Evidência protegida da avaliação](spec/BULK-EVALUATION-EVIDENCE.html)
  - [Núcleo durável de execução](spec/BULK-DURABLE-EXECUTION.html)
  - [Read model protegido de leitura e cursores autenticados AEAD](spec/BULK-H1B-READ-MODEL.html)
  - [Lifecycle governado de publicação OpenAPI](spec/BULK-OPERATION-LIFECYCLE.html)
- **Capacidade, Administração Local, Workers e Owner Gerenciado**:
  - [Autoridade de capacidade de execução em lote](spec/BULK-CAPACITY-AUTHORITY.html)
  - [Instalação local de capacidade](spec/BULK-CAPACITY-INSTALLATION.html)
  - [Ocupação local protegida e caracterização de clone](spec/BULK-CAPACITY-OCCUPANCY.html)
  - [Administração local de capacidade (`INSPECT` / `FENCE`)](spec/BULK-CAPACITY-LOCAL-ADMINISTRATION.html)
  - [Estado do worker durável de lote](technical/BULK-DURABLE-WORKER-B5B2-STATUS.html) · [Migração de owner e cutover do worker](technical/BULK-DURABLE-WORKER-OWNER-UPGRADE.html)
  - [Composição explícita do worker durável](technical/BULK-WORKER-EXPLICIT-COMPOSITION.html)
  - [Adoção de operações em lote por owner gerenciado (PostgreSQL 17+)](spec/BULK-MANAGED-OWNER-ADOPTION-PLAN.html)

---

## Regra de Leitura

Quando houver dúvida sobre a superfície publicada:
1. Priorize os guias principais desta home (`Guia 00` a `Guia 06`) e a [Visão Arquitetural](architecture-overview.html).
2. Trate `/schemas/filtered` como a única fonte estrutural de request/response e `/capabilities` como o snapshot agregado de disponibilidade.
3. Consulte o [Status Consolidado do SDK Bulk e Histórico de Releases](technical/BULK-AND-RELEASE-CANDIDATES-STATUS.html) para o histórico detalhado dos marcos técnicos do SDK Bulk.
