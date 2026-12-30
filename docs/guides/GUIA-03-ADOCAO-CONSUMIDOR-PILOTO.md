# Guia 03 — Adoção do Consumidor Piloto

## Objetivo

Este guia descreve como adotar o baseline canônico do `praxis-metadata-starter` no primeiro consumidor externo real.

**Por que começar por um único recurso piloto controlado?** Em vez de reescrever um sistema inteiro de uma só vez (*Big-Bang*) ou manter APIs paralelas `v1`/`v2`, a adoção incremental — inspirada no padrão **[Strangler Fig Application (Martin Fowler)](https://martinfowler.com/bliki/StranglerFigApplication.html)** — permite provar em produção, com risco mínimo, o ciclo completo de geração de metadados, segurança, validação automática, observabilidade e rollback antes de escalar para os demais módulos.

O objetivo é publicar um recurso pequeno, observável e representativo apoiado em padrões abertos (**[OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3)**, **[JSON Schema](https://json-schema.org/)**, **[RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)** e **HATEOAS** do **[Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html)**), cobrindo os quatro eixos da plataforma:

- `resource-oriented` (operações canônicas, paginação, filtros e ordenação *fail-closed*)
- `surfaces` (`@UiSurface` para projeções de leitura, formulários parciais e detalhe)
- `actions` (`@WorkflowAction` para transições explícitas de negócio)
- `capabilities` (`/capabilities` agregando o que é permitido no contexto atual)

---

## Pré-requisitos mínimos

Antes de tocar o consumidor:

- piloto interno em `src/test` do starter verde;
- fixture E2E H2 do starter verde;
- QA independente recente concluído;
- guias e checklist do piloto publicados;
- se o host ficar atrás de proxy/gateway, `app.openapi.internal-base-url` decidido e validado.

Referências obrigatórias:

- [Visão Arquitetural](../architecture-overview.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md) · [Modelo Semântico de Recursos](../concepts/semantic-resource-model.md)
- [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 01 — Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — Recurso Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 03 — Frontend Angular](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md)
- [Guia 04 — Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) · [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Guia 06 — Redação Semântica de Annotations](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) · [Guia 07 — Sobrescrita de Endpoints Herdados](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md) · [Guia 08 — Determinações Reativas](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- [Checklist de Validação — Código Gerado por IA](CHECKLIST-VALIDACAO-IA.md)
- [Checklist de Prontidão do Piloto](../technical/PILOT-READINESS-CHECKLIST.md)
- [Rollback e Observabilidade do Piloto](../technical/ROLLBACK-E-OBSERVABILIDADE-DO-PILOTO.md)

---

## Como escolher o recurso piloto

Começar por um recurso delimitado e de baixo acoplamento maximiza a clareza do feedback no primeiro rollout, evitando que exceções históricas mascarem problemas reais de infraestrutura ou descoberta.

Escolha um recurso que seja:

- pequeno e isolado;
- importante o suficiente para provar o baseline ponta a ponta;
- com no máximo um patch por intenção e um workflow real;
- sem dependência de integração pesada para o primeiro corte.

Evite no primeiro piloto:

- módulo com muitas relações acopladas;
- recurso com regras de workflow altamente excepcionais;
- recurso que exija contratos paralelos.

---

## Modelagem canônica do recurso

Seguindo o padrão **[DTO (Martin Fowler, PoEAA)](https://martinfowler.com/eaaCatalog/dataTransferObject.html)** para proteger a API contra *Mass Assignment* / BOPLA (**[OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)**), use quatro DTOs separados por propósito:

- `ResponseDTO`
- `CreateDTO`
- `UpdateDTO`
- `FilterDTO`

Use a hierarquia *resource-oriented*:

- `AbstractResourceController` para recurso mutável;
- `AbstractReadOnlyResourceController` para recurso somente leitura;
- `AbstractBaseResourceService` ou `AbstractReadOnlyResourceService` no service;
- `ResourceMapper` para separar `ResponseDTO`, `CreateDTO` e `UpdateDTO`.

Modele intenções e comportamentos declarativos explicitamente no backend:

- **continua sendo manutenção parcial do recurso** → `@ResourceIntent` ([RFC 5789 — `PATCH`](https://datatracker.ietf.org/doc/html/rfc5789)) e, quando aplicável, `@UiSurface`;
- **vira transição explícita ou comando de negócio** → `@WorkflowAction`;
- **mudança de campo que apenas recarrega opções de outro select** → `x-ui.optionSource.dependsOn` e `dependencyFilterMap` (quando a chave de filtro diferir do campo observado);
- **preenchimento automático ou cálculo derivado em formulários (`CREATE`/`EDIT`/`PATCH`)** → `@ReactiveDetermination` ([Guia 08](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)).

Não crie eventos genéricos nem callbacks `onChange` ad hoc no frontend para decidir intenção ou recalcular regras de negócio. O runtime Angular pode observar campos dependentes para executar cascatas declaradas, mas a decisão autoritativa continua vindo de contratos canônicos publicados pelo backend: `optionSource` para recarga de opções, `@ReactiveDetermination` para derivações de formulário e `@WorkflowAction` para comando real.

---

## Sequência recomendada de adoção

```mermaid
flowchart LR
    S1["1. Congelar escopo do recurso piloto"] --> S2["2. Separar DTOs e criar ResourceMapper"]
    S2 --> S3["3. Implementar Service e Controller canônicos"]
    S3 --> S4["4. Declarar @ResourceIntent, @UiSurface e @WorkflowAction"]
    S4 --> S5["5. Validar /schemas/*, /capabilities e /praxis/cockpit"]
    S5 --> S6["6. Rodar Gate JUnit e Checklist de Prontidão"]
    S6 --> G{"Piloto aprovado?"}
    G -->|"Sim"| OK["Merge e rollout controlado no host"]
    G -->|"Não"| RB["Rollback operacional limpo (sem v2)"]
```

1. Congelar o escopo do recurso piloto.
2. Mapear os endpoints reais que pertencem ao recurso.
3. Separar os DTOs e criar o `ResourceMapper`.
4. Implementar `Service` e `Controller` na hierarquia *resource-oriented*.
5. Adicionar `@ResourceIntent`, `@UiSurface` e `@WorkflowAction` somente onde houver operação real correspondente.
6. Validar discovery, governança e contrato estático:
   - `/schemas/filtered`
   - `/schemas/catalog`
   - `/schemas/domain?strict=true` (com `@DomainGovernance` e `@DomainLineage`)
   - `/schemas/surfaces`
   - `/schemas/actions`
   - `GET /{resource}/capabilities`
   - `GET /{resource}/{id}/capabilities`
   - `GET /praxis/cockpit`
7. Rodar a suíte focal do host (incluindo `ResourceSortRegistry` *fail-closed* e o gate estático JUnit com `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry` e `FilterableIndexAdvisor`), o [Checklist de Validação — Código Gerado por IA](CHECKLIST-VALIDACAO-IA.md) e o [Checklist de Prontidão do Piloto](../technical/PILOT-READINESS-CHECKLIST.md).

---

## Semântica contextual de `availability`

Ao publicar o primeiro consumidor, não trate os catálogos estruturais (`/schemas/surfaces`, `/schemas/actions`) e o agregador contextual (`/capabilities`) como se tivessem a mesma semântica. Os catálogos dedicados são *fail-closed* para descoberta estática sem `resourceId` concreto, enquanto `/capabilities` entrega um retrato pronto para a UI decidir exibição de botões:

- em `/schemas/surfaces` e `/schemas/actions`, entradas de escopo `ITEM` são *discovery-only* (sem `resourceId` concreto) e podem sair com `availability.allowed=false`;
- `authorities`, tenant e estado do registro só são avaliados de fato nos endpoints contextuais, como `GET /{resource}/{id}/surfaces`, `GET /{resource}/{id}/actions` e `GET /{resource}/{id}/capabilities`;
- ausência de workflow explícito no recurso **não** gera lista vazia em `/schemas/actions`; o comportamento esperado é `404 Not Found`;
- `capabilities` representa ausência de `surfaces` ou `actions` como listas vazias `[]` no snapshot, sem redefinir o contrato dos catálogos dedicados.

---

## O que deve existir no host ao final

Para o recurso piloto escolhido:

- contrato canônico do recurso;
- modo *read-only* correto, se aplicável;
- patch por intenção (`@ResourceIntent`), se existir;
- workflow tipado real (`@WorkflowAction`), se existir;
- discovery estrutural (`/schemas/filtered`);
- discovery semântico (`/schemas/catalog`, `/schemas/domain`, `/schemas/surfaces`, `/schemas/actions`);
- snapshot contextual de capabilities (`/{resource}/capabilities` e `/{resource}/{id}/capabilities`).

---

## O que não fazer (e por quê)

- **Não criar `v2` paralela:** evita bifurcação permanente de manutenção e inconsistência entre telas novas e legadas.
- **Não manter DTO único por conveniência:** expõe campos internos e abre brecha para *Mass Assignment* (OWASP API3:2023).
- **Não criar endpoints espelho só para a UI:** quebra a fonte única de verdade em `/schemas/filtered` e impede governança centralizada.
- **Não criar dispatcher genérico para workflows:** destrói tipagem OpenAPI, autorização granular por comando e discovery semântico em `/schemas/actions`.
- **Não criar callback `onChange` local como fonte primária de evento de campo:** duplica regra de negócio no cliente em vez de usar `optionSource`, `@ReactiveDetermination` ou `@WorkflowAction`.
- **Não usar o consumidor como fonte canônica da semântica:** cria divergência entre frontend Angular, agentes de IA e contrato Java.
- **Não criar contratos paralelos permanentes:** inviabiliza a convergência do host para o baseline único da plataforma.

---

## Validação mínima antes do merge do piloto

- Suíte focal do host e gate JUnit nativo verdes;
- Verificação dos endpoints de discovery ([Checklist de Validação — Código Gerado por IA](CHECKLIST-VALIDACAO-IA.md)) e do [Checklist de Prontidão do Piloto](../technical/PILOT-READINESS-CHECKLIST.md);
- QA independente (funcional e visual na UI Angular);
- Estratégia de rollback definida e testada;
- Observabilidade mínima definida (`X-Correlation-ID`, logs estruturados e métricas HTTP).

---

## Estratégia de rollback

Se o piloto falhar:

- **antes do merge:** reverta a branch;
- **depois do merge/desdobramento:** reverta a entrega do host seguindo o guia [Rollback e Observabilidade do Piloto](../technical/ROLLBACK-E-OBSERVABILIDADE-DO-PILOTO.md).

O rollback deve ser reversão operacional limpa da mudança, sem introduzir contratos paralelos permanentes.

---

## Referências e Padrões Abertos

### Documentação Interna da Praxis Platform

- [Guia 00 — Blueprint Completo (20 Pilares)](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) · [Guia 01 — Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) · [Guia 02 — Recurso Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 03 — Frontend Angular](GUIA-03-AI-FRONTEND-CRUD-ANGULAR.md) · [Guia 04 — Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) · [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Checklist de Validação — Código Gerado por IA](CHECKLIST-VALIDACAO-IA.md) · [Checklist de Prontidão do Piloto](../technical/PILOT-READINESS-CHECKLIST.md) · [Rollback e Observabilidade do Piloto](../technical/ROLLBACK-E-OBSERVABILIDADE-DO-PILOTO.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/)
- **HTTP, PATCH e Hipermídia:** [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 5789 — HTTP `PATCH`](https://datatracker.ietf.org/doc/html/rfc5789) · [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html)
- **Evolução Incremental, Arquitetura e Segurança:** [Strangler Fig Application (Martin Fowler)](https://martinfowler.com/bliki/StranglerFigApplication.html) · [DTO — PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html) · [OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)
