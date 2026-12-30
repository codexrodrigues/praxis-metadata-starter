# Ontologia e Catálogo Semântico de Domínio (`/schemas/domain`)

Este guia explica, do zero ao contrato completo, **o que é ontologia na Praxis Platform, por que ela existe, como os dados saem do backend Java até a tela do usuário, o Assistente de IA e o Policy Studio**, e como implementar e validar corretamente `GET /schemas/domain` no formato canônico **`praxis.domain-catalog/v0.2`**.

A palavra *ontologia* costuma assustar à primeira vista porque lembra teoria acadêmica. Aqui ela tem um significado 100% prático: é o **mapa vivo, tipado e auditável do seu domínio de negócio** — publicado diretamente a partir do código-fonte canônico — que evita que telas, humanos, o Policy Studio e agentes de IA precisem adivinhar regras, campos ou restrições LGPD.

O foco aqui é **a arquitetura da ontologia de domínio, os três tipos de fatos, os consumidores reais (Gaveta de Regras, IA e Policy Studio) e o contrato de publicação do `/schemas/domain`**. Para assuntos complementares, use os guias irmãos:

- [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md) — `@DomainGovernance`, `@DomainLineage`, `UISchemaPreset` e o trio de gates estáticos nos DTOs;
- [Ponte de Regras Governadas (*Governed Rule Bridge*)](GOVERNED-RULE-BRIDGE.md) — execução de `RuleSetDefinition` (`decisionKind = BUSINESS`) e `validationRules.jsonLogic`;
- [Adoção Corporativa de Disponibilidade](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `/capabilities`, `DecisionPointKind` e disponibilidade contextual em runtime;
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md) — vinculação de `OptionSourceDescriptor` ao `/schemas/filtered`;
- [Campos Customizados por Tenant e Fatos de Domínio](../spec/custom-fields-and-resource-facts.md) — especificação completa de `@CustomFields` e `@ResourceFact`;
- [Conceito: Ontologia de Domínio e Arquitetura AI-Native](../concepts/ai-native-domain-ontology-and-grounding.md) e [Conceito: Governança, Linhagem e Autorização Zero-Blueprint](../concepts/domain-governance-lineage-and-authz.md).

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender em português claro o que é ontologia na Praxis, por que ela existe e as **5 camadas** | [Parte I — O que é ontologia na Praxis Platform e por que ela existe](#parte-i--o-que-é-ontologia-na-praxis-platform-e-por-que-ela-existe) |
| Ver a anatomia do grafo `/schemas/domain` (`v0.2`) e acabar com a confusão entre os **3 tipos de Fatos** | [Parte II — Anatomia do grafo `/schemas/domain`, os 3 tipos de Fatos e as raízes](#parte-ii--anatomia-do-grafo-schemasdomain-os-3-tipos-de-fatos-e-as-raízes) |
| Entender como a ontologia aparece na **Gaveta de Regras (3 lentes)**, no **Assistente de IA** e no **Policy Studio** | [Parte III — Da ontologia à tela, à IA e ao Policy Studio](#parte-iii--da-ontologia-à-tela-à-ia-e-ao-policy-studio) |
| Guardar os princípios essenciais e ver o contraste *Antes vs. Depois* compilável | [Parte IV — Regras essenciais e antes vs. depois (`ConceptRootBinding`)](#parte-iv--regras-essenciais-e-antes-vs-depois-conceptrootbinding) |
| Implementar `/schemas/domain`, `DomainRuleSetDescriptor`, `ReactiveDeterminationCatalogSource` e validação | [Parte V — Referência prática de implementação e integridade no backend Java](#parte-v--referência-prática-de-implementação-e-integridade-no-backend-java) |
| Rodar a suíte focal e a prova de paridade com `praxis-domain-catalog-v0.2.schema.json` | [9. Validação focal e paridade de schema](#9-validação-focal-e-paridade-de-schema) |
| Decidir quando usar `/schemas/domain`, `/schemas/filtered`, `/schemas/catalog` ou `/capabilities` | [10. Quando usar vs. quando não usar](#10-quando-usar-vs-quando-não-usar) |
| Revisar um PR que altera RuleSets, determinações ou ontologia de domínio | [11. Lista de verificação para revisão](#11-lista-de-verificação-para-revisão) |

Os termos técnicos usados neste guia estão explicados no [Glossário](#12-glossário).

---

## Parte I — O que é ontologia na Praxis Platform e por que ela existe

### 1. O problema: sistemas corporativos opacos para quem usa, governa ou automatiza

Imagine um analista de RH abrindo a tela de **Designações de Chefia** (ou de **Vínculos** ou **Férias**) em uma aplicação corporativa. Antes mesmo de preencher o formulário, três atores diferentes precisam responder perguntas críticas sobre aquele recurso:

1. **O usuário final na tela:** *"Quais regras de negócio valem ao cadastrar uma designação? Qual é a base legal? Posso indicar o mesmo colaborador como titular e substituto? Quais campos são protegidos pela LGPD?"*
2. **O Assistente de IA da plataforma:** *"O usuário perguntou por que o sistema bloqueou a designação `WF-01151` e pediu para consultar o histórico do colaborador. Quais campos eu posso ler, quais precisam ser mascarados, e qual regra oficial devo citar sem alucinar?"*
3. **O gestor de regras no Policy Studio:** *"Quero ajustar o limite de dias de substituição para o nosso órgão sem quebrar as guardas legais obrigatórias do produto. Quais fatos estão disponíveis para essa operação e quais slots são parametrizáveis?"*

Sem uma ontologia operacional publicada pelo próprio backend, quatro problemas graves aparecem:

- **Regras presas no código-fonte:** a tela não consegue abrir uma **Gaveta de Regras de Negócio** legível com critérios, estágios e base legal — o usuário só descobre a regra depois de levar um erro genérico ao salvar.
- **Ambiguidade de conceitos e papéis:** quando uma regra compara dois registros do mesmo recurso (`titular` e `substituto`, ambos apontando para `workforce.employments`), um sistema sem identidade explícita confunde os papéis ou mistura definições locais com referências a outro serviço.
- **Assistente de IA "no escuro":** sem saber o significado dos campos, os fatos pré-calculados e a política `@DomainGovernance(aiUsage = @AiUsagePolicy(...))`, o modelo tenta recalcular regras por probabilidade (errando cálculos legais/financeiros) ou arrisca expor dados pessoais.
- **Governança LGPD fragmentada:** restrições declaradas numa entidade ou objeto aninhado (`$ref`, `allOf`, arrays) se perdem nas projeções de formulário, determinações reativas e catálogos.

#### O que significa "Ontologia" na Praxis Platform

Na Praxis, **ontologia não é um exercício acadêmico em RDF/OWL**. Ela é um **contrato JSON versionado (`praxis.domain-catalog/v0.2`)** gerado automaticamente a partir das fontes canônicas do seu backend Java (`@ApiResource`, OpenAPI, `@DomainGovernance`, `@DomainLineage`, `@UiSurface`, `@WorkflowAction`, `@ResourceFact`, `OptionSourceRegistry`, `DomainRuleSetDescriptor` e `ReactiveDeterminationCatalogSource`).

Ela responde cinco perguntas estruturais sobre o domínio — sem duplicar o JSON Schema inteiro de cada formulário:

1. **O que existe?** Conceitos (`workforce.employments`, `workforce.assignments`), campos, estados (`ACTIVE`, `SUSPENDED`), fatos executivos e operações.
2. **Como se relacionam?** Arestas tipadas (`uses_concept`, `governed_by`, `depends_on`, `has_state`, `allowed_in_state`, `same_as`, `materializes`).
3. **Quem é o dono?** Serviço proprietário (`ownerServiceKey`), contexto delimitado (`contextKey`) e distinção entre definição local (`DEFINITION`) e referência (`REFERENCE`).
4. **Quais regras e determinações atuam aqui?** `RuleSet`s (nos 5 estágios, com documentação didática, base legal, parâmetros ativos e `requiredControlDependencies`) e determinações reativas por formulário (`CREATE` vs. `EDIT`).
5. **O que é restrito por LGPD/segurança?** Classificação, `exportable`, tags de conformidade e política `aiUsage` (`@DomainGovernance(aiUsage = @AiUsagePolicy(...))`) propagadas de forma restritiva até cada campo folha.

Por isso a regra central deste guia é:

> **`GET /schemas/domain` projeta identidade semântica, fatos, regras, determinações e governança a partir de fontes canônicas — ele nunca executa regras, nunca substitui `/schemas/filtered` e nunca concede acesso operacional.**

---

### 2. As 5 camadas da ontologia na arquitetura Praxis

Boa parte da confusão sobre ontologia desaparece assim que separamos **cinco camadas com responsabilidades distintas** (o que é fotografia imutável, o que é vocabulário curado, o que é federação, o que é intenção de regra e o que realmente executa):

```mermaid
flowchart TB
    L1["1. Catálogo de Domínio (Produtor)\nGET /schemas/domain (praxis.domain-catalog/v0.2)\nImutável por releaseKey + sourceHash SHA-256"]
    L2["2. Camada de Conhecimento de Domínio\ndomain_knowledge_concept / alias / binding / relationship\n+ RAG derivado em pgvector (exclui aiUsage.visibility = deny)"]
    L3["3. Federação Multi-Serviço (v0.1)\ndomain_source · domain_context · domain_contract\nMapa de propriedade e contratos entre serviços"]
    L4["4. Definição de Regra / Política (Control Plane)\nDomainRuleDefinition (BUSINESS ou AUTHORIZATION)\nAutoria e aprovação 4-olhos no Policy Studio"]
    L5["5. Artefato Executável / Snapshot Ativo\nPublishedRuleSnapshot (praxis-rules-engine)\nou Bundle OPA/Rego v1 (praxis-authz-*)"]

    L1 -->|"ingestão idempotente\n(/api/praxis/config/domain-catalog/ingest)"| L2
    L2 -->|"consolidação read-only"| L3
    L2 -.->|"referenciada por (nunca vira regra)"| L4
    L4 -->|"compilação e promoção 4-olhos"| L5
    L5 -.->|"snapshot ativo + docs do tenant projetados\nde volta via MetadataDomainRuleSetCatalogBridgeSupport"| L1
```

| Camada | Onde mora | Mutável? | Regra de fronteira |
|---|---|---|---|
| **1. Catálogo de Domínio** | `praxis-metadata-starter` (`GET /schemas/domain`) → persistido em `domain_catalog_release` / `domain_catalog_item` no `praxis-config-starter` | **Não** (imutável por conteúdo no escopo tenant/env) | Fotografia objetiva gerada do código; nunca executa regras nem autoriza chamadas |
| **2. Camada de Conhecimento** | `praxis-config-starter` (`domain_knowledge_*` + RAG derivado) | Versionada por *change set* / curadoria | Vocabulário vivo (`semanticOwner`, `steward`, `businessGlossary`, sinônimos); o RAG é **materialização derivada** (`PENDING → PUBLISHING → PUBLISHED / FAILED`), nunca a fonte da verdade |
| **3. Federação Multi-Serviço** | `praxis-config-starter` (`domain-federation-v0.1`) | Governada / read-only para agentes | Resolve qual serviço é dono de cada *bounded context* e qual contrato liga contextos diferentes |
| **4. Definição de Regra / Política** | `praxis-config-starter` (`DomainRuleDefinition`) + Policy Studio | Versionada (rascunho → revisão → publicação) | Captura intenção reutilizável referenciando nós da ontologia — nós da ontologia **nunca** se tornam regras executáveis |
| **5. Artefato Executável** | `praxis-rules-engine` (`PublishedRuleSnapshot`) ou `praxis-authz-*` (OPA/Rego v1) | Imutável por versão ativa / rollout | Executa de fato em runtime (`422`/`409`, `403`, escopo de dados, mascaramento LGPD) e volta a alimentar `/schemas/domain` |

---

## Parte II — Anatomia do grafo `/schemas/domain`, os 3 tipos de Fatos e as raízes

### 3. Como o JSON `praxis.domain-catalog/v0.2` organiza o domínio em grafo

Em vez de devolver uma lista solta de endpoints, `GET /schemas/domain` retorna um `DomainCatalogResponse` com **11 propriedades de topo** — 4 de cabeçalho (`schemaVersion`, `service`, `release`, `resourceKey`) e **7 coleções de grafo**:

```mermaid
flowchart TB
    C["concept: workforce.assignments\n(projectionRole: DEFINITION)"]
    C -- "has_state / @ResourceFact" --> META["state: ACTIVE / CLOSED\nfact: hasActiveOverlap\n(clientOverridable: false · evidência + governance[])"]
    C -. "campo" .-> F1["field: draft.substituteId"]
    C -- "governed_by" --> PH["policy_hint (RuleSet)\nworkforce.assignments.validate\n+ ConceptRootBinding"]
    C -- "governed_by" --> OP["operation: reactive_determination\n(CREATE vs EDIT)"]
    F1 -- "governed_by (regra)" --> PH
    F1 -- "governed_by (output)" --> OP
    PH -- "uses_concept" --> R["concept: workforce.employments\n(projectionRole: REFERENCE)"]
    OP -- "depends_on (input)" --> F2["field: draft.startDate"]
```

| Bloco do JSON | O que contém na prática |
|---|---|
| **`contexts[]`** | *Bounded contexts* (ex.: `workforce`), com `semanticOwner`, `lifecycle` (`draft`, `candidate`, `active`, `deprecated`, `retired`) e `businessGlossary` |
| **`nodes[]`** | Os elementos do domínio (`nodeType`: `concept`, `field`, `state`, `operation`, `fact`, `policy_hint`), com `owner`, `semanticOwner`, `resolution`, `sourceEvidenceKeys` e `metadata` (onde vive `ownerServiceKey`) |
| **`edges[]`** | Relações tipadas e verificadas: `uses_concept`, `governed_by`, `depends_on`, `has_state`, `allowed_in_state`, `same_as`, `materializes` |
| **`bindings[]`** | Ligações técnicas para execução/configuração: `rule_definition`, `api_operation` e `form_config` (com `schemaLinks` apontando para `/schemas/filtered`) |
| **`aliases[]`** | Rótulos legíveis, nomes de campo, IDs de actions e surfaces — usados em busca semântica e pela IA |
| **`evidence[]`** | Provas rastreáveis de onde cada nó ou aresta foi extraído (OpenAPI, `@ApiResource`, `@ResourceFact`, `RuleSetDefinition`, compilador) |
| **`governance[]`** | Classificação (`public`/`internal`/`confidential`/`restricted`), `dataCategory`, `complianceTags`, `exportable`, `owner`/`steward`/`retentionPolicy` e `aiUsage` (`allow`/`mask`/`summarize_only`/`deny`) |

#### Envelope real de topo (`DomainCatalogResponse`)

```json
{
  "schemaVersion": "praxis.domain-catalog/v0.2",
  "service": {
    "serviceKey": "workforce-host",
    "name": "Workforce Service",
    "version": "1.0.0"
  },
  "release": {
    "releaseKey": "workforce-host:workforce.assignments:0123456789abcdef",
    "generatedAt": "2026-12-19T12:00:00Z",
    "sourceHash": "0123456789abcdef0123456789abcdef0123456789abcdef0123456789abcdef"
  },
  "resourceKey": "workforce.assignments",
  "contexts": [],
  "nodes": [],
  "edges": [],
  "bindings": [],
  "aliases": [],
  "evidence": [],
  "governance": []
}
```

> `resourceKey` é preenchido quando a consulta pede um recurso específico (`?resource=...`); em consultas por grupo (`?group=...`), pode vir como `null`. `release.sourceHash` é o fingerprint SHA-256 determinístico do conteúdo (excluindo `generatedAt`), permitindo ingestão idempotente no `praxis-config-starter`.

---

### 4. Desfazendo a maior confusão: os 3 tipos de "Fatos" e as raízes

Na Praxis Platform, a palavra **"fato"** aparece em **três papéis distintos e complementares**. Confundi-los é a principal causa de erro ao modelar um recurso:

```text
1) @ResourceFact (praxis-metadata-starter)
   └── "Fato executivo de domínio para leitura, Gaveta de Regras e IA"
       Publicado em GET /schemas/domain (nodeType = "fact", clientOverridable = false)
       Ex.: "Possui sobreposição ativa?", "Dias restantes de vigência"
       NÃO executa SQL nem substitui o motor de regras.

2) RuleFactContract / PraxisFactTreeBuilder (praxis-rules-engine + praxis-config-starter)
   └── "Árvore tipada de fatos para EXECUTAR e AUTORAR regras BUSINESS"
       Usada na avaliação (422/409) e no Policy Studio (/api/praxis/rules-studio/authoring/**)
       Organizada nas 5 raízes conceituais de execução:
         ├── draft          → dados propostos no request / candidato hidratado
         ├── current        → estado persistido atual do registro (null em CREATE)
         ├── <conceito>     → entidades pai em 1 salto (ex.: titular, substituto, cargo)
         │                    mapeadas via ConceptRootBinding!
         ├── neighborhood   → coleções vizinhas (ex.: vínculos concomitantes, afastamentos)
         └── context        → metadados confiáveis da execução (tenant, data de referência, operação)

3) FactContract / PapFact (praxis-authz-contracts / praxis-authz-starter)
   └── "Fato de AUTORIZAÇÃO e PRIVACIDADE (decisionKind = AUTHORIZATION / OPA)"
       Usado no pipeline PEP de 15 etapas (ACCESS, DATA_SCOPE, FIELD_USE, FIELD_WRITE, MASK)
       e na trilha PAP do Policy Studio (/api/praxis/config/authz/pap/**).
```

#### Tabela comparativa rápida dos 3 tipos de Fatos

| Dimensão | `@ResourceFact` | `RuleFactContract` (`PraxisFactTreeBuilder`) | `FactContract` (`praxis-authz-*`) |
|---|---|---|---|
| **Trilha** | Semântica / Leitura / IA | `decisionKind = BUSINESS` | `decisionKind = AUTHORIZATION` |
| **Onde aparece** | `/schemas/domain`, Gaveta do Inspetor (Lente 1) e Assistente de IA | Execução no `praxis-rules-engine` e autoria no Rules Studio | Compilação OPA Rego v1 e PAP do Policy Studio |
| **Propósito** | Explicar fatos certificados derivados sem o LLM tentar "adivinhar" | Alimentar expressões JSON Logic determinísticas sem I/O | Avaliar permissões, escopo de dados (`DataScopePlan`) e mascaramento LGPD |
| **Contrato-chave** | `authority`, `evaluationPhase`, `missingValuePolicy`, `scope`, `clientOverridable = false` | Raízes `draft`, `current`, `<conceito>` (via `ConceptRootBinding`), `neighborhood`, `context` | `factPath`, `valueType`, `searchQueryable`, `supportedOperators`, `attributeId` |

> **Atenção às 8 raízes estruturais reservadas:** na validação de `DomainRuleSetDescriptor`, o starter reserva **8 nomes estruturais** que **nunca** podem receber `ConceptRootBinding`: `draft`, `current`, `neighborhood`, `context`, `tenant`, `facts`, `derived` e `scope`. Qualquer outra raiz referenciada pela regra (como `titular`, `substituto`, `employee`, `department`) é tratada como **raiz de conceito** e exige `ConceptRootBinding` explícito.

---

## Parte III — Da ontologia à tela, à IA e ao Policy Studio

### 5. Como cada consumidor usa a ontologia na prática

O diagrama abaixo mostra o caminho **real e fiel ao código** que conecta o backend Java aos três grandes consumidores da plataforma — inclusive deixando transparente quais superfícies cada consumidor lê:

```mermaid
flowchart TB
    SRC["Host Java — Fontes Canônicas\n@ApiResource · OpenAPI · @DomainGovernance\n@DomainLineage · @ResourceFact · RuleSets"]
    SRC --> SURF["Superfícies de Leitura do Host\n• GET /schemas/domain (praxis.domain-catalog/v0.2)\n• GET /schemas/filtered (x-ui + fieldAccess)\n• GET /{resource}/capabilities (actions, surfaces)"]
    SRC --> AUTH["Superfícies de Autoria (praxis-config-starter)\n• /api/praxis/rules-studio/authoring/** (BUSINESS)\n• /api/praxis/config/authz/pap/** (AUTHORIZATION)"]
    SURF -- "ingestão" --> CFG["/api/praxis/config/domain-catalog/**\n(Release Store + Knowledge + RAG derivado)"]
    SURF --> DRAWER["Angular: Gaveta 'Regras de Negócio'\nPraxisDecisionInspectorService\n(3 Lentes: Business · Capabilities · Governance)"]
    CFG --> AI["Angular: Assistente de IA (@praxisui/ai)\nContext Pack + Knowledge + TurnScopedPiiVault"]
    AUTH --> STUDIO["Praxis Policy Studio (Workstation 4-Olhos)\n• Trilha BUSINESS (Rules Studio · sandbox · promoção)\n• Trilha AUTHORIZATION (PAP / OPA · escopo de dados · LGPD)"]
    DRAWER -. "deep-link contextual" .-> STUDIO
    STUDIO -- "PublishedRuleSnapshot" --> BRIDGE["MetadataDomainRuleSetCatalogBridgeSupport\n(funde RuleFamily + snapshot do tenant)"]
    BRIDGE -- "atualiza /schemas/domain" --> SURF
```

#### 5.1 Na tela do usuário: a Gaveta "Regras de Negócio" em 3 Lentes (`PraxisDecisionInspectorService`)

Quando o usuário entra em um recurso (por exemplo, Vínculos, Férias ou Designações) e clica no botão **"Regras de Negócio"**, o `@praxisui/core` (`PraxisDecisionInspectorService`) abre uma gaveta contextual unificada em **três lentes**, sem exigir texto hardcoded no frontend:

1. **Lente 1 — Regras de Negócio (`business`):**
   - Lê `GET /schemas/domain?resource=<resourceKey>` e extrai todos os `RuleSet`s publicados para aquele recurso (já contendo os **snapshots ativos e parâmetros customizados do tenant** graças ao `MetadataDomainRuleSetCatalogBridgeSupport` quando o `praxis-config-starter` está ativo).
   - Organiza as regras visualmente nos **5 estágios determinísticos (`DecisionStage`)**:
     - `01` `PROTECTED_GUARD` — *Pré-requisitos obrigatórios* (segurança e invariantes de produto);
     - `02` `DOMAIN_DECISION` — *Regras de negócio* (elegibilidade e limites centrais);
     - `03` `POST_DECISION` — *Validações cruzadas* (consistência entre campos, saldos e regras complementares);
     - `04` `TRANSFORMATION_INTENT` — *Ajustes automáticos* (preenchimentos e cálculos propostos);
     - `05` `EFFECT_INTENT` — *Consequências e registros* (notificações, auditoria e registros pós-decisão).
   - Mostra **título, resumo, quando se aplica, justificativa e base legal** (`RuleDocumentationDescriptor` + `RuleLegalBasisDescriptor`), os parâmetros efetivos (sinalizando quando o órgão customizou o valor padrão), os **`@ResourceFact`s** do recurso e o **Raio-X de falhas `422`/`409`** vinculando cada código de motivo ao campo exato do formulário.
   - **Tradução automática para português legível:** o backend usa `ConceptRootBinding` para gerar `targetFieldLabels` e `referencedFactPathLabels` no `/schemas/domain`, e o Angular cruza esses nomes com `/schemas/filtered` (`enrichRuleSetsWithFieldSchemas`) — assim o usuário lê *"Data de posse"* em vez de `draft.appointmentDate`.
2. **Lente 2 — Ciclo de Vida e Capacidades (`capabilities`):**
   - Lê `GET /{resource}/capabilities` para exibir as ações de fluxo (`@WorkflowAction`), superfícies (`@UiSurface`) e motivos de disponibilidade no contexto atual.
3. **Lente 3 — Governança e Privacidade (`governance`):**
   - Cruza `governance[]` de `/schemas/domain` com `x-ui.fieldAccess` de `/schemas/filtered` para mostrar transparência LGPD: quais campos são confidenciais/restritos, se podem ser exportados (`exportable`) e qual é a política `aiUsage` (`@DomainGovernance(aiUsage = @AiUsagePolicy(...))`).

Da própria gaveta, perfis autorizados podem acionar o ***handoff* (deep-link contextual)** diretamente para aquela família de regras no **Policy Studio**.

#### 5.2 No Assistente de IA (`@praxisui/ai` + `praxis-config-starter`)

O Assistente de IA **não lê seu código-fonte** nem tenta adivinhar regras por probabilidade. Ele usa a ontologia em três frentes coordenadas:

- **Contexto compacto e governado (`/api/praxis/config/domain-catalog/context` + `DOMAIN_CATALOG_COMPONENT_CONTEXT_PACK`):** recupera conceitos, aliases de negócio, relacionamentos e governança daquele `resourceKey` com `intent` explícito (`explain`, `validate`, `authoring` ou `ai-access-control`).
- **RAG derivado com respeito estrito a `aiUsage`:** a publicação assíncrona em `pgvector` **exclui automaticamente** qualquer item com `aiUsage.visibility = deny` (declarado via `@DomainGovernance(aiUsage = @AiUsagePolicy(...))`), enquanto `ConfigDomainRuleKnowledgeContributor` consulta definições governadas em transação isolada read-only para citar regras oficiais com fidelidade.
- **Proteção de PII em tempo de execução (`TurnScopedPiiVault`):** campos marcados como pessoais/confidenciais/restritos na governança da ontologia são tokenizados antes de sair para provedores LLM externos.

#### 5.3 No Policy Studio (Workstation 4-Olhos — `BUSINESS` vs. `AUTHORIZATION`)

O Policy Studio consome superfícies especializadas de autoria que nascem das **mesmas fontes canônicas Java** que alimentam `/schemas/domain`:

- **Trilha 1 — Regras de Negócio (`decisionKind = BUSINESS` → Rules Studio):**
  - Lê `/api/praxis/rules-studio/authoring/families` e `/authoring/families/{familyKey}/operations/{operationKey}/contract` (alimentados por `GovernedRuleFamilyRegistry` + `RuleFactContract` + `ConceptRootBinding` + `OverridePolicy` + `requiredControlDependencies`).
  - Permite editar parâmetros de slots `PARAMETERIZABLE`, restringir slots `RESTRICT_ONLY`, propor novas regras em slots `EXTENSIBLE`/`REPLACEABLE` (sem nunca poder remover guardas `FORBIDDEN` nem `requiredControlDependencies`), simular em sandbox com fatos tipados e promover um novo **`PublishedRuleSnapshot`** sob aprovação 4-olhos.
  - Assim que o snapshot é ativado para o tenant, `MetadataDomainRuleSetCatalogBridgeSupport` projeta o novo snapshot e sua documentação de volta em `GET /schemas/domain` — atualizando automaticamente a **Gaveta "Regras de Negócio"** na aplicação!
- **Trilha 2 — Autorização e Privacidade (`decisionKind = AUTHORIZATION` → PAP / OPA):**
  - Lê `/api/praxis/config/authz/pap/**` (`PapPoint`, `PapFact`, `PapResourceField` com `attributeId`, `upstreamAttributeRefs`, `classification` e `compatibleMaskStrategies`), derivados por introspecção zero-blueprint de `@ApiResource`, `@DomainGovernance` e `@DomainLineage`.

---

## Parte IV — Regras essenciais e antes vs. depois (`ConceptRootBinding`)

### 6. As quatro regras essenciais

Antes de registrar `DomainRuleSetDescriptor`, determinações reativas ou consumir `/schemas/domain`, guarde estes quatro princípios:

#### Regra 1: consulte `/schemas/domain` com exatamente um escopo (`resource`/`resourceKey` OU `group`)

`GET /schemas/domain` exige **exatamente um** entre `resource` (ou alias `resourceKey`) e `group` — omitir ambos, enviar ambos ou passar `resource` diferente de `resourceKey` falha com `400 Bad Request`. Use `strict=true` quando precisar de leitura estrita do grupo OpenAPI sem fallback (modo usado por pipelines de ingestão e validação).

#### Regra 2: declare `Map<String, ConceptRootBinding>` explícito em todo `DomainRuleSetDescriptor`

Não existe sobrecarga que preencha `conceptRootBindings` vazio silenciosamente: toda raiz de conceito presente em `definition.conceptRoots()` exige um `ConceptRootBinding` válido e com `role` único, e nenhuma das **8 raízes estruturais reservadas** (`draft`, `current`, `neighborhood`, `context`, `tenant`, `facts`, `derived`, `scope`) pode receber binding conceitual. Passe `Map.of()` explicitamente apenas quando a definição não possuir conceitos.

#### Regra 3: preserve `requiredControlDependencies`, `determinationId` e vínculos publicados

Editores e consumidores devem conservar `requiredControlDependencies` (originado de `DecisionSlot` no contrato do Engine) em substituições, parametrizações e prévias; selecionar determinações sempre por `determinationId` (nunca por índice de array); e consumir as chaves/vínculos publicados sem reconstruir identificadores manualmente.

#### Regra 4: combine governança de forma estritamente restritiva e corrija conflitos na origem

Restrições explícitas de governança do contêiner ancestral acompanham todas as folhas aninhadas (`$ref`, `allOf`, arrays e folhas escopadas do formulário). Uma folha **nunca** amplia a permissão do ancestral, a profundidade estrutural máxima é **32** (`MAX_LINEAGE_DEPTH = 8` para cadeias de `@DomainLineage`), e duas categorias explícitas distintas no mesmo caminho geram diagnóstico de conflito em vez de escolher uma arbitrariamente por ordem.

---

### 7. Antes e depois: raízes ambíguas vs. `ConceptRootBinding` explícito

Compare tentativas inválidas de publicar um `RuleSetDefinition` com a declaração explícita de dois papéis (`titular` e `substituto`) sobre o mesmo conceito (`workforce.employments`), acompanhada de documentação didática (`RuleDocumentationDescriptor`), base legal (`RuleLegalBasisDescriptor`) e registro modular (`DomainRuleSetDescriptorContributor`).

#### Antes (anti-padrão — rejeitado *fail-closed* na construção do `DomainRuleSetDescriptor`)

```java
// Anti-padrão ilustrativo — todos os 3 casos abaixo lançam exceção em DomainRuleSetDescriptor:
// 1) Conceito "titular" sem binding em Map.of() -> IllegalArgumentException("Missing concept root bindings: [titular]")
// DomainRuleSetDescriptor.of("workforce.assignments", definition, Map.of());

// 2) Tentar vincular raiz estrutural "draft" como conceito -> IllegalArgumentException("Invalid concept root binding: draft")
// DomainRuleSetDescriptor.of("workforce.assignments", definition, Map.of("draft", new ConceptRootBinding("draft", "workforce-host", "workforce", "workforce.assignments")));

// 3) Reutilizar o mesmo role para duas raízes distintas -> IllegalArgumentException("Ambiguous concept role: employment")
// Map.of("titular", new ConceptRootBinding("employment", ...), "substituto", new ConceptRootBinding("employment", ...));
```

#### Depois (compilável e validado contra `DomainRuleSetDescriptor`, `DomainRuleSetDescriptorContributor` e `DomainRuleSetCatalogProvider`)

```java
package com.example.workforce.assignment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ArrayNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.praxisplatform.rules.contract.DecisionAggregationPolicy;
import org.praxisplatform.rules.contract.DecisionBinding;
import org.praxisplatform.rules.contract.DecisionSlot;
import org.praxisplatform.rules.contract.DecisionSource;
import org.praxisplatform.rules.contract.DecisionStage;
import org.praxisplatform.rules.contract.OverridePolicy;
import org.praxisplatform.rules.contract.RuleDecision;
import org.praxisplatform.rules.contract.RuleExecutorRef;
import org.praxisplatform.rules.contract.RuleFailPolicy;
import org.praxisplatform.rules.contract.RuleRuntimeCompatibility;
import org.praxisplatform.rules.contract.RuleSetDefinition;
import org.praxisplatform.rules.contract.RuleSetRef;
import org.praxisplatform.rules.contract.SlotCardinality;
import org.praxisplatform.uischema.domain.ConceptRootBinding;
import org.praxisplatform.uischema.domain.DomainRuleSetCatalogProvider;
import org.praxisplatform.uischema.domain.DomainRuleSetDescriptor;
import org.praxisplatform.uischema.domain.DomainRuleSetDescriptorContributor;
import org.praxisplatform.uischema.domain.RuleDocumentationDescriptor;
import org.praxisplatform.uischema.domain.RuleLegalBasisDescriptor;

import java.util.List;
import java.util.Map;

public final class AssignmentRuleSetCatalogExample implements DomainRuleSetDescriptorContributor {

    private static final ObjectMapper MAPPER = new ObjectMapper();

    public DomainRuleSetDescriptor buildDescriptor() {
        ArrayNode args = MAPPER.createArrayNode();
        args.addObject().put("var", "titular.id");
        args.addObject().put("var", "substituto.id");
        ObjectNode logic = MAPPER.createObjectNode();
        logic.set("!=", args);

        RuleSetDefinition definition = RuleSetDefinition.withInferredRoots(
                new RuleSetRef("workforce", "workforce.assignments", "workforce.assignments.validate", "CREATE", 1),
                List.of(new DecisionSlot(
                        "assignment-guard",
                        DecisionStage.PROTECTED_GUARD,
                        SlotCardinality.SINGLE,
                        OverridePolicy.FORBIDDEN,
                        DecisionAggregationPolicy.SINGLE_RESULT,
                        null,
                        List.of("product.guard.active-employment")
                )),
                List.of(new DecisionBinding(
                        "distinct-holder-and-substitute",
                        "assignment-guard",
                        DecisionSource.PRODUCT,
                        null,
                        RuleExecutorRef.jsonLogic(logic),
                        List.of("product.guard.active-employment"),
                        1,
                        true,
                        RuleDecision.DENY,
                        "WF-01151",
                        List.of(),
                        null
                )),
                RuleRuntimeCompatibility.current(),
                RuleFailPolicy.FAIL_CLOSED
        );

        Map<String, ConceptRootBinding> bindings = Map.of(
                "titular", new ConceptRootBinding("titular", "workforce-host", "workforce", "workforce.employments"),
                "substituto", new ConceptRootBinding("substituto", "workforce-host", "workforce", "workforce.employments")
        );

        RuleLegalBasisDescriptor legalBasis = RuleLegalBasisDescriptor.of(
                "CLT Art. 450",
                "Consolidação das Leis do Trabalho",
                "Art. 450",
                "Federal",
                "Disciplina a substituição temporária em cargo de confiança ou chefia.",
                null
        );
        RuleDocumentationDescriptor ruleSetDoc = RuleDocumentationDescriptor.of(
                "Designação de substituto de chefia",
                "Impede que o próprio titular seja designado simultaneamente como substituto na mesma vigência.",
                "Ao cadastrar ou alterar uma designação de chefia.",
                "Garante segregação de funções e validade legal da substituição.",
                List.of(legalBasis),
                "Guarda estrutural de produto — não pode ser desativada."
        );

        return DomainRuleSetDescriptor.of("workforce.assignments", definition, bindings)
                .withDocumentation(Map.of(), Map.of(), ruleSetDoc);
    }

    @Override
    public List<DomainRuleSetDescriptor> getDomainRuleSetDescriptors() {
        return List.of(buildDescriptor());
    }

    public DomainRuleSetCatalogProvider buildProvider() {
        return DomainRuleSetCatalogProvider.ofDescriptors(getDomainRuleSetDescriptors());
    }
}
```

#### Wire-JSONs reais emitidos no catálogo

**1. `ConceptRootBinding` publicado em `policy_hint` e `rule_definition`:**

```json
{
  "role": "titular",
  "serviceKey": "workforce-host",
  "contextKey": "workforce",
  "resourceKey": "workforce.employments"
}
```

**2. `RuleDocumentationDescriptor` + `RuleLegalBasisDescriptor` exibidos na Gaveta "Regras de Negócio" (`url` nulo omitido automaticamente):**

```json
{
  "title": "Designação de substituto de chefia",
  "summary": "Impede que o próprio titular seja designado simultaneamente como substituto na mesma vigência.",
  "whenApplies": "Ao cadastrar ou alterar uma designação de chefia.",
  "rationale": "Garante segregação de funções e validade legal da substituição.",
  "legalBasis": [
    {
      "code": "CLT Art. 450",
      "title": "Consolidação das Leis do Trabalho",
      "article": "Art. 450",
      "jurisdiction": "Federal",
      "summary": "Disciplina a substituição temporária em cargo de confiança ou chefia."
    }
  ],
  "customizationGuidance": "Guarda estrutural de produto — não pode ser desativada."
}
```

| Aspecto | Antes (binding implícito ou ambíguo) | Depois (`ConceptRootBinding` + documentação didática) |
|---|---|---|
| **Dois papéis sobre o mesmo recurso** | Inferência por nome confunde `titular` e `substituto` | Papéis distintos (`"titular"` e `"substituto"`) apontando para `"workforce.employments"` |
| **Raiz estrutural (`draft`, `current`, `context`)** | Misturada com entidades de domínio | Rejeitada em `validateConceptBindings(...)` — nunca entra como conceito |
| **Exibição na Gaveta "Regras de Negócio"** | Apenas código técnico opaco | Título, resumo, quando se aplica, justificativa e base legal (`CLT Art. 450`) prontos |
| **Modularidade no host** | Catálogo central monolítico | Cada módulo registra um `@Component` implementando `DomainRuleSetDescriptorContributor` |
| **Operações duplicadas** | Sobrescrita silenciosa de regras | `DomainRuleSetCatalogProvider` rejeita com `Duplicate RuleSet operation descriptor` |

---

## Parte V — Referência prática de implementação e integridade no backend Java

### 8. Detalhes contratuais de cada subsistema do `/schemas/domain`

#### 8.1 Superfície HTTP, cabeçalhos de isolamento e `requiredControlDependencies`

- **Endpoint:** `GET /schemas/domain` (`SemanticDomainCatalogController`), aceitando `?resource=<key>` (ou alias `?resourceKey=<key>`), `?group=<group>` e `?strict=true|false` (`false` por padrão).
- **Cabeçalhos de cache e multitenancy:** responde sempre com `Cache-Control: no-cache, private` e `Vary: X-Tenant, X-Tenant-ID, X-Tenant-Realm, X-Organization-ID`. O catálogo **não** usa ETag nem `304` (seu contrato HTTP é independente de `/schemas/filtered`).
- **Cobertura analítica:** `SemanticDomainCatalogService` projeta no catálogo as **10 operações analíticas canônicas** (`/stats/group-by`, `timeseries`, `distribution`, `comparison`, `hierarchy`, `flow`, `inference`, `anomalies`, `simulation` e `counterfactual`).
- **`requiredControlDependencies`:** cada `DecisionSlot` (contrato 1.7 do `praxis-rules-engine`) publica a lista de identidades de guardas de produto que todo binding ativo do slot deve declarar em `dependsOn`. O catálogo apenas projeta essa lista: autoria, compilação, aprovação e snapshots permanecem no `praxis-config-starter` e no `praxis-rules-engine`. Editores e consumidores devem preservá-la (não podem torná-la opcional numa substituição, parametrização ou prévia); prévias de campos preservam o fechamento transitivo, e a validação da operação completa conserva suas decisões independentes.

#### 8.2 Bindings de conceitos (`DomainRuleSetDescriptor`, `DomainRuleSetDescriptorContributor` e ponte de snapshots)

- **Validação e ordenação determinística:** `DomainRuleSetDescriptor` exige `Map<String, ConceptRootBinding>` em todos os construtores e factories (`of(...)`). A chave deve casar com `[A-Za-z_][A-Za-z0-9_]*`, existir em `definition.availableRoots()`, não pertencer às **8 raízes estruturais reservadas** (`draft`, `current`, `neighborhood`, `context`, `tenant`, `facts`, `derived`, `scope`) e possuir `role` único. Os bindings aceitos são ordenados deterministicamente em um `TreeMap` imutável.
- **Dois modos de registro no host:**
  - **Host autônomo (somente `praxis-metadata-starter`):** a autoconfiguração padrão (`OpenApiUiSchemaAutoConfiguration.domainRuleSetCatalogProvider(...)`) agrega automaticamente beans `DomainRuleSetDescriptor`, **`DomainRuleSetDescriptorContributor`** (recomendado para manter cada módulo/slice desacoplado) e `RuleSetDefinition` (apenas para definições sem conceitos, via `DomainRuleSetCatalogProvider.ofDefinitions(...)`). Operações duplicadas (`ruleSetKey::operationKey`) falham na inicialização.
  - **Host com `praxis-config-starter` (Rules Studio / Policy Studio):** `MetadataDomainRuleSetCatalogBridgeSupport` fornece o `DomainRuleSetCatalogProvider` dinamicamente a partir de `GovernedRuleFamilyRegistry`, mesclando o snapshot ativo publicado do tenant (`PublishedRuleSnapshotHeadSetReader`) e a documentação customizada do órgão (`DomainRuleDefinitionRepository`), propagando documentação base mesmo quando um binding é renomeado pelo tenant.
- **Publicação e `projectionRole`:**
  - Os bindings completos aparecem no nó `policy_hint` e no target `rule_definition`. O resumo `conceptFactRootMap` omite raízes cujas identidades divergem entre operações — consulte sempre os bindings da operação para decidir seu significado.
  - Chaves de RuleSet incluem a tupla serviço/recurso/RuleSet/operação por hash estável; consumidores devem usar os vínculos publicados sem reconstruir identificadores.
  - O proprietário (`ownerServiceKey`) deve corresponder à identidade do serviço publicador (`spring.application.name` na autoconfiguração padrão). Definições locais recebem `projectionRole = "DEFINITION"`; referências (para o próprio recurso, para outro serviço ou para um conceito sem persistência local) recebem `projectionRole = "REFERENCE"` e `source = "concept-reference"`, sem capacidades operacionais presumidas. Uma referência não substitui uma definição, e conflitos de proprietário/contexto falham (a verificação federada de autoridade pertence ao `praxis-config-starter`).

#### 8.3 Determinações reativas por formulário (`ReactiveDeterminationCatalogSource`)

- **Resolução em lote sem heurística de URL:** `ReactiveDeterminationDefinitionRegistry` expõe `schemaOperationIds()` para enumerar escopos explicitamente. `ReactiveDeterminationCatalogSource` resolve os `operationId`s em lote pelo `BatchCanonicalOperationResolver#resolveMvcOperationsByIds` (ou `CanonicalOperationResolver#resolveByOperationId` em implementações customizadas), **sem inferência por prefixo de URL** e **sem acionar varreduras OpenAPI cross-group** para formulários fora do escopo ou operações `@BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)` de destino.
- **Identidade e compilação compartilhadas:** o recurso é resolvido pelo `ApiResourceIdentityResolver` diretamente a partir do `HandlerMethod` localizado (suportando proxies Spring AOP). Cada formulário escopado valida a preservação do `operationId` publicado no documento OpenAPI do seu próprio grupo. Schema e identidade estrutural usam `FilteredSchemaProjection` e `SchemaReferenceResolver`, preservando integralmente a saída de `ReactiveDeterminationMetadataCompiler` (que também agrupa resoluções de operações e documentos por grupo dentro da mesma compilação).
- **Nó e dois bindings obrigatórios:** cada tupla `serviço / recurso / schemaOperationId / formMode / id` produz um nó `operation` com `metadata.operationKind = "reactive_determination"` e `metadata.reactiveDetermination` (`trigger`, `scope`, `capability`, `inputs`, `outputs`, `provenance`) ligado a exatamente dois bindings:

| `bindingType` | `target` publicado |
|---|---|
| **`api_operation`** | `capability` compilada, incluindo URLs de request/response |
| **`form_config`** | `schemaOperationId`, `formMode`, `schemaUrl`, `configurationPath = "/x-ui/reactiveDeterminations"`, `determinationId` e `configuration` |

- **Invariantes de formulário e grafo:**
  - `determinationId` seleciona a configuração pelo ID — **nunca** por índice no array;
  - O link `form` identifica a variante completa do schema (dimensões de identidade e somente leitura); **`CREATE` e `EDIT` permanecem separados**;
  - O recurso e os campos de saída apontam para a determinação com `governed_by`; a determinação aponta para os campos de entrada com `depends_on`;
  - `sourcePaths` continua sendo a lista de gatilhos: uma entrada contextual não vira gatilho e `ON_INIT` não fabrica gatilhos de alteração. Não há produto cartesiano de causalidade entre inputs e outputs nem `edge.metadata`.

#### 8.4 Integridade de publicação, governança recursiva e `DomainCatalogSemanticValidator`

```text
GET /schemas/domain?resource=<key>&strict=false (padrão em cache)
   │  (nota: strict=true contorna catalogCache via buildCatalogUncached(...))
   │
   ├── 1) Cache LRU em SemanticDomainCatalogService (praxis.domain-catalog.cache.max-entries = 512)
   │      Chave isolada por recurso/grupo + fingerprint de 7 entradas:
   │      tenant, fields, facts, ruleSets, determinationForms, quickFilters e verifiedRecipes
   │      (sem hash do documento OpenAPI quando determinationForms está vazio)
   │
   ├── 2) Lock único de leitura (withSchemaCacheReadLock) em ReactiveDeterminationCatalogSource
   │      ├── Captura coerente por grupo sem deepCopy() por formulário
   │      └── Dois slots LRU genéricos por grupo (primary / secondary por groupDocumentCacheToken)
   │
   ├── 3) Propagação restritiva de governança ($ref, allOf, arrays, folhas escopadas)
   │      ├── Folha nunca amplia ancestral · conflito de categoria → diagnóstico explícito
   │      └── Tetos determinísticos: profundidade estrutural ≤ 32 · linhagem ≤ 8
   │
   └── 4) DomainCatalogSemanticValidator (fail-closed) + JSON Schema v0.2
          ├── Zero referências pendentes (edges, bindings, aliases, governance)
          ├── Tipos de endpoints: uses_concept → concept · depends_on (reactive-determination) → field · has_state / allowed_in_state → state
          ├── Exatamente 2 bindings por determinação alinhados ao compilador
          └── Nós resource_fact: nodeType="fact", clientOverridable=false, authority/phase/policy/scope
```

- **Fingerprint completo:** considera o formulário, as determinações compiladas e o documento OpenAPI do grupo (incluindo componentes referenciados que não são inputs/outputs). Operação inexistente/divergente, ponteiro inválido, escritores sobrepostos e ciclos impedem a publicação afetada com o diagnóstico do resolvedor/compilador.
- **Governança restritiva em modelos aninhados:** campos aninhados, referências locais (`$ref`), interseções `allOf` e itens de respostas array preservam seus caminhos. Classificação, uso por IA, exportação e tags são combinados de forma restritiva; categoria herdada não vira `none`, e duas categorias explícitas distintas no mesmo caminho exigem correção da declaração em vez de escolher uma por ordem. Recursão de modelos é limitada por ramo; profundidade superior a **32** é rejeitada com `IllegalStateException` no caminho principal de propagação (`SemanticDomainCatalogService`), enquanto um helper auxiliar interrompe a recursão silenciosamente ao exceder `32`.
- **Validação semântica além do JSON Schema:** `DomainCatalogSemanticValidator` garante integridade referencial e tipagem de arestas (`uses_concept` exige `concept`, dependência de determinação exige `field`, `has_state`/`allowed_in_state` exige `state`, políticas de option-source usam relações de política sem se passar por conceitos) e valida todos os campos obrigatórios de `resource_fact`.

---

## 9. Validação focal e paridade de schema

Para validar publicação, determinações e integridade ontológica no módulo `praxis-metadata-starter` com JDK 21:

```powershell
mvn '-Dtest=DomainRuleSetDescriptorTest,DomainCatalogIdentityTest,OntologyG2PublicationTest,OntologyG2SchemaParityTest,SemanticDomainCatalogServiceTest,ReactiveDeterminationMetadataCompilerTest,ReactiveDeterminationSpecContractTest,ApiDocsControllerTest,DomainCatalogControllerTest,ResourceFactAndCustomFieldDomainCatalogTest,OpenApiUiSchemaAutoConfigurationModelResolverTest' test
```

Para validar paridade contra uma cópia externa do contrato JSON Schema `praxis-domain-catalog-v0.2.schema.json`, passe a propriedade `-Dontology.g2.catalog-schema=<caminho-do-schema-v0.2>` ao `OntologyG2SchemaParityTest`. Sem essa propriedade, `OntologyG2PublicationTest` valida o contrato offline contra o schema de referência da suíte. As provas HTTP utilizam os controllers reais via MockMvc, o compilador de determinações e documentos OpenAPI locais.

---

## 10. Quando usar vs. quando não usar

| Necessidade do consumidor | Superfície / artefato canônico | Por quê |
|---|---|---|
| Abrir a **Gaveta "Regras de Negócio"** (regras nos 5 estágios, base legal, fatos e governança) | **`GET /schemas/domain` + `/capabilities` + `/schemas/filtered`** | Combina o grafo ontológico com disponibilidade em runtime e rótulos amigáveis dos campos |
| Alimentar **Assistente de IA**, Knowledge Layer ou RAG governado | **`GET /schemas/domain` → `/api/praxis/config/domain-catalog/**`** | Publica identidade imutável por `sourceHash` e filtra automaticamente `aiUsage.visibility = deny` |
| Renderizar um formulário ou tabela Angular com `x-ui` completo | **`GET /schemas/filtered`** | Fonte estrutural autoritativa de cada operação — `/schemas/domain` não a substitui |
| Navegar rapidamente endpoints, tags e links para schemas filtrados | **`GET /schemas/catalog`** | Catálogo operacional enxuto de rotas OpenAPI (`DomainCatalogController`) |
| Saber o que o principal atual pode executar agora em uma coleção ou item | **`GET /{resource}/capabilities`** | Disponibilidade contextual executável — `/schemas/domain` nunca concede acesso |
| Autorar, simular e promover regras de negócio ou políticas OPA | **Policy Studio (`/api/praxis/rules-studio/authoring/**` e `/api/praxis/config/authz/pap/**`)** | Superfícies de autoria com aprovação 4-olhos; o snapshot publicado volta a refletir em `/schemas/domain` |

---

## 11. Lista de verificação para revisão

Antes de aprovar um PR que altera RuleSets, fatos, determinações reativas ou projeções na ontologia de domínio:

1. Todo `DomainRuleSetDescriptor` declara `Map<String, ConceptRootBinding>` explícito para todas as raízes conceituais de `definition.conceptRoots()`, sem incluir nenhuma das 8 raízes estruturais e sem repetir `role`?
2. Regras de negócio incluem `RuleDocumentationDescriptor` e `RuleLegalBasisDescriptor` claros (para que a Gaveta "Regras de Negócio" e a IA expliquem o critério em linguagem humana)?
3. O módulo registra seus descritores de forma modular (`DomainRuleSetDescriptorContributor` ou `GovernedRuleFamilyRegistry`), usando `ofDefinitions(...)` apenas para definições sem conceitos e sem duplicar `ruleSetKey::operationKey`?
4. Guardas de produto declaradas em `requiredControlDependencies` do `DecisionSlot` são preservadas em todos os bindings ativos e prévias?
5. Fatos executivos de leitura (`@ResourceFact`) estão claramente separados de fatos de execução de regras (`RuleFactContract` / `PraxisFactTreeBuilder`) e de fatos de autorização (`FactContract`)?
6. Toda determinação reativa tem `schemaOperationId` válido, separa `CREATE` de `EDIT`, seleciona por `determinationId` e não cria ciclos nem escritores sobrepostos?
7. Campos aninhados, `$ref`, `allOf` e arrays preservam governança restritiva sem conflito de categoria e dentro da profundidade máxima (`32`)?
8. A suíte focal ontológica (incluindo `DomainRuleSetDescriptorTest` e `OntologyG2PublicationTest`) passa integralmente?

### O que o starter garante automaticamente vs. o que depende de revisão humana

| Garantido automaticamente pelo starter | Depende de revisão humana |
|---|---|
| Validação de `ConceptRootBinding` e rejeição das 8 raízes estruturais e de operações duplicadas, ordenação determinística em `TreeMap`, propagação restritiva de governança até profundidade 32, lock único `withSchemaCacheReadLock`, cache LRU isolado por tenant (`praxis.domain-catalog.cache.max-entries`), cabeçalhos `Cache-Control`/`Vary` e verificação de integridade referencial em `DomainCatalogSemanticValidator`. | Modelar papéis coerentes em `ConceptRootBinding`, escrever `RuleDocumentationDescriptor` e `RuleLegalBasisDescriptor` úteis para usuários e IA, alinhar `spring.application.name` ao proprietário declarado, resolver conflitos explícitos de categoria em DTOs e rodar a paridade contra `praxis-domain-catalog-v0.2.schema.json` ao evoluir o contrato. |

---

## 12. Glossário

| Termo | Significado neste guia |
|---|---|
| **Ontologia de domínio** | Mapa vivo, tipado e legível por máquina de conceitos, relações, fatos, regras, determinações e governança LGPD publicado em `GET /schemas/domain` |
| **`praxis.domain-catalog/v0.2`** | Versão canônica do contrato JSON retornado por `GET /schemas/domain` (`SemanticDomainCatalogService.SCHEMA_VERSION`) |
| **`ConceptRootBinding`** | Mapeamento explícito de uma raiz conceitual de um RuleSet para `(role, serviceKey, contextKey, resourceKey)` |
| **Raízes estruturais reservadas** | As 8 raízes (`draft`, `current`, `neighborhood`, `context`, `tenant`, `facts`, `derived`, `scope`) que nunca recebem `ConceptRootBinding` |
| **`@ResourceFact` vs. `RuleFactContract`** | `@ResourceFact` publica fatos executivos de leitura em `/schemas/domain`; `RuleFactContract` (`PraxisFactTreeBuilder`) tipa a árvore de 5 raízes usada para executar/autorar regras `BUSINESS` |
| **`projectionRole` (`DEFINITION` vs. `REFERENCE`)** | Distingue conceitos definidos localmente pelo serviço de referências externas (`source = "concept-reference"`, sem capacidades presumidas) |
| **`requiredControlDependencies`** | Lista de guardas de produto exigidas por um `DecisionSlot` que todo binding ativo precisa declarar em `dependsOn` |
| **Gaveta "Regras de Negócio"** | Inspetor contextual em 3 lentes (`PraxisDecisionInspectorService`) no Angular que combina `/schemas/domain`, `/capabilities` e `/schemas/filtered` |
| **`DomainCatalogSemanticValidator`** | Validador *fail-closed* que assegura integridade referencial, tipos de arestas, bindings de determinações e invariantes de `resource_fact` além do JSON Schema v0.2 |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md)
- [Ponte de Regras Governadas (*Governed Rule Bridge*)](GOVERNED-RULE-BRIDGE.md)
- [Adoção Corporativa de Disponibilidade](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [ApiPaths e Option Sources](API-PATHS-E-OPTION-SOURCES.md)
- [Campos Customizados por Tenant e Fatos de Domínio](../spec/custom-fields-and-resource-facts.md)
- [Conceito: Ontologia de Domínio e Arquitetura AI-Native](../concepts/ai-native-domain-ontology-and-grounding.md)
- [Conceito: Governança, Linhagem e Autorização Zero-Blueprint](../concepts/domain-governance-lineage-and-authz.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Schemas, APIs e Integridade:** [JSON Schema (Draft 2020-12)](https://json-schema.org/) · [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [RFC 8259 — JSON](https://datatracker.ietf.org/doc/html/rfc8259) · [NIST FIPS 180-4 — SHA-256 (`sourceHash`)](https://csrc.nist.gov/pubs/fips/180-4/upd1/final)
- **HTTP, Privacidade e Contraste Ontológico:** [RFC 9110 — HTTP Semantics (`Cache-Control`, `Vary`)](https://datatracker.ietf.org/doc/html/rfc9110) · [W3C OWL 2](https://www.w3.org/TR/owl2-overview/) / [W3C SKOS](https://www.w3.org/TR/skos-reference/) / [Schema.org](https://schema.org/) (referências conceituais — a Praxis adota propositalmente um grafo JSON versionado pragmático em vez de RDF/OWL) · LGPD (Lei nº 13.709/2018)
