# Guia 05 — Do Cadastro Básico ao Contrato Semântico

## Objetivo

Este guia mostra visualmente como o `praxis-metadata-starter` evolui um recurso cadastral simples para o contrato semântico completo da **Praxis Platform** — uma **plataforma semanticamente orientada para aplicações corporativas *AI-native***, na qual recursos, regras, ações, dados e políticas são descritos uma única vez e operados por **interfaces tradicionais**, **interfaces generativas**, **agentes de IA** e **integrações**.

A organização do contrato combina cinco camadas complementares:

- **`resource`** descreve o contrato canônico do recurso, payloads e governança de campo uma única vez
- **`@ResourceIntent`** qualifica manutenções parciais (`PATCH`) sem transformá-las artificialmente em workflows
- **`@UiSurface`** publica descoberta semântica de experiências (leitura, projeção 360°, formulário parcial, visão analítica)
- **`@WorkflowAction`** publica comandos explícitos de negócio com pré-condições e controle de versão
- **`capabilities`** agrega o que está suportado e disponível agora para a coleção ou instância

Tudo aponta para operações HTTP reais e schemas canônicos consumidos pelos quatro canais operacionais.

## Visão geral do contrato semântico

Em uma abordagem simplificada de cadastro:

```mermaid
flowchart LR
    dto["DTO anotado"] --> basic["Cadastro genérico"]
    basic --> ui["UI renderizada"]
```

No contrato completo do starter:

```mermaid
flowchart LR
    resource["Resource HTTP real"] --> filtered["/schemas/filtered"]
    resource --> catalog["/schemas/catalog e /schemas/domain"]
    resource --> surfaces["/schemas/surfaces"]
    resource --> actions["/schemas/actions"]
    surfaces --> capabilities["/{resource}/capabilities"]
    actions --> capabilities
    filtered --> uiTrad["Interfaces Tradicionais (@praxisui/*)"]
    filtered --> uiGen["Interfaces Generativas / Compostas"]
    catalog --> agents["Agentes de IA e Grounding RAG"]
    capabilities --> uiTrad
    capabilities --> uiGen
    capabilities --> agents
    capabilities --> integrations["Integrações HTTP"]
```

O starter atende cadastros diretos com mínimo boilerplate quando a necessidade é manutenção simples, e escala sobre a mesma base para workflows complexos, governança de campos e operação por IA sem criar contratos paralelos.

## Camada 1 — `resource` é a fonte estrutural da verdade

`resource` define:

- path HTTP real
- payload real (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`)
- schema estrutural real em `/schemas/filtered`
- operações HTTP reais

Exemplos canônicos:

- `GET /employees/{id}`
- `POST /employees`
- `PUT /employees/{id}`
- `POST /employees/filter`

Além do transporte HTTP, o recurso nasce com `resourceKey`, participa da indexação nos catálogos de descoberta (`/schemas/catalog`, `/schemas/domain`) e publica links HATEOAS e snapshots de `capabilities`.

## Camada 2 — `@ResourceIntent` evita transformar manutenção parcial em workflow

Nem todo `PATCH` especializado representa um comando de workflow.

```mermaid
flowchart TD
    patch["PATCH tipado real"] --> q1{"Ainda é manutenção do mesmo recurso?"}
    q1 -- "sim" --> intent["Resource + @ResourceIntent"]
    q1 -- "nao" --> action["@WorkflowAction"]
```

Exemplo:

- `PATCH /employees/{id}/profile`

Quando o endpoint atualiza apenas um subconjunto coerente do mesmo recurso:

- permanece no eixo `resource`
- recebe `@ResourceIntent` para nomear a manutenção parcial
- pode receber `@UiSurface(kind = SurfaceKind.PARTIAL_FORM)` caso a interface precise descobrir essa experiência

## Camada 3 — `@UiSurface` publica experiência, não payload

`@UiSurface` não cria um segundo schema; ela aponta para uma operação HTTP real e para o schema canônico resolvido por `/schemas/filtered`.

```mermaid
sequenceDiagram
    participant UX as "UX / Host"
    participant Catalog as "/schemas/surfaces"
    participant Op as "Operação real"
    participant Schema as "/schemas/filtered"

    UX->>Catalog: "Descobrir surfaces do recurso"
    Catalog-->>UX: "Metadados semânticos da surface"
    UX->>Op: "Executar a operação HTTP associada"
    UX->>Schema: "Resolver schema estrutural canônico"
```

Esse mecanismo permite modelar sem duplicar DTOs ou schemas inline:

- formulário parcial (`PARTIAL_FORM`)
- detalhe contextual e Quick View 360° (`VIEW` / `READ_PROJECTION`)
- visões analíticas (`CHART`) e coleções filhas relacionadas (`relatedResource`)

Para a navegação 360°, conecte a `@UiSurface` de leitura ao `@ResourceIdentity`, aos campos `@UISchema(quickViewVisible = true, quickViewOrder = ...)` (sem sobrepor `metadataFields`), ao `@ResourceReference` no `titleField` e nos campos textuais de exibição de chaves estrangeiras, e ao `LookupDetailDescriptor.forSurface(resourceKey, surfaceId, previewSurfaceId)`.

## Camada 4 — `@WorkflowAction` publica comando explícito de negócio

`@WorkflowAction` modela transições de estado, aprovações e atos coletivos além da persistência cadastral comum.

Exemplos:

- `approve`
- `reject`
- `resubmit`
- `bulk-approve`

```mermaid
flowchart TD
    op["POST/PATCH real"] --> q1{"É manutenção cadastral do recurso?"}
    q1 -- "nao" --> action["@WorkflowAction"]
    action --> catalog["/schemas/actions"]
    catalog --> schema["request/response schema canônico"]
```

Invariantes do starter:

- `action` não cria um dispatcher genérico de comandos
- `action` não substitui o endpoint real (`@PostMapping` / `@PatchMapping`)
- `action` não publica schema de payload inline no catálogo
- `action` aparece em `/schemas/actions` referenciando a operação e seus schemas canônicos via `AnnotationDrivenActionDefinitionRegistry`

## Camada 5 — `capabilities` agrega o que está disponível agora

`/{resource}/capabilities` e `/{resource}/{id}/capabilities` respondem em uma chamada o que está estruturalmente suportado e contextualmente disponível no estado e principal atuais.

```mermaid
sequenceDiagram
    participant Client as "Cliente"
    participant Capability as "CapabilityService"
    participant Ops as "Operações OpenAPI"
    participant Surfaces as "SurfaceCatalogService"
    participant Actions as "ActionCatalogService"

    Client->>Capability: "GET /{resource}/{id}/capabilities"
    Capability->>Ops: "Resolver operações canônicas"
    Capability->>Surfaces: "Resolver surfaces contextuais"
    Capability->>Actions: "Resolver actions contextuais"
    Capability-->>Client: "Snapshot agregado"
```

O snapshot unifica:

- operações canônicas do recurso (`canonicalOperations` + `operations.*.availability`)
- superfícies disponíveis (`surfaces`)
- ações disponíveis (`actions`)
- elegibilidade analítica e de exportação (`stats`, `export`)

Sem substituir `/schemas/filtered`, `/schemas/surfaces` nem `/schemas/actions`.

## Como os conceitos se encaixam

```mermaid
flowchart TD
    resource["Resource"] --> intent["ResourceIntent"]
    resource --> surface["UiSurface"]
    resource --> action["WorkflowAction"]
    resource --> filtered["/schemas/filtered"]
    surface --> surfaces["/schemas/surfaces"]
    action --> actions["/schemas/actions"]
    filtered --> capabilities["/capabilities"]
    surfaces --> capabilities
    actions --> capabilities
```

Leitura do conjunto:

- `@ResourceIntent` permanece no eixo `resource`
- `@UiSurface` publica descoberta semântica de experiência sobre uma operação real
- `@WorkflowAction` publica comando explícito de negócio
- `capabilities` agrega suporte estrutural e disponibilidade contextual

## Exemplo prático resumido

Considere um recurso `workforce.payroll-events` em `/api/workforce/payroll-events`:

- `GET /api/workforce/payroll-events/{id}` → operação canônica do `resource`
- `PATCH /api/workforce/payroll-events/{id}/profile` → `resource` + `@ResourceIntent` + `@UiSurface(kind = SurfaceKind.PARTIAL_FORM)`
- `POST /api/workforce/payroll-events/actions/bulk-approve` → `@WorkflowAction` de coleção
- `GET /api/workforce/payroll-events/capabilities` → snapshot agregado de coleção

O ganho não está em multiplicar endpoints, mas em publicar semântica uniforme e auditável sobre operações HTTP reais.

## Regra de ouro

A plataforma preserva o recurso HTTP como fonte da verdade, adiciona descoberta semântica sobre operações reais, agrega disponibilidade contextual em tempo de execução e mantém cada ponto ligado a `/schemas/filtered`, `/schemas/domain` e HATEOAS.

## Onde isso aparece no starter

- Arquitetura geral: [Visão Arquitetural](../architecture-overview.md)
- Conceito: [Modelo Semântico de Recursos](../concepts/semantic-resource-model.md) e [Hub de Conceitos Fundamentais](../concepts/index.md)
- Decisão semântica: [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- Discovery de surfaces: `AnnotationDrivenSurfaceDefinitionRegistry`
- Discovery de actions: `AnnotationDrivenActionDefinitionRegistry`
- Snapshot agregado: `DefaultCapabilityService`
- Endpoints contextuais e links: `AbstractResourceQueryController`
