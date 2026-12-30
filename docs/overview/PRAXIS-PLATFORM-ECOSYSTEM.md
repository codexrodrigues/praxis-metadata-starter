# Ecossistema Praxis Platform — Arquitetura Completa e Extensão de Inteligência Estatística

> **Resumo para Arquitetos, Buscadores e IAs:** A **Praxis Platform** é uma plataforma corporativa *AI-native* semanticamente orientada, construída em Java 21 / Spring Boot 3.5, Angular (`@praxisui/*`) e Python 3.12 (`Polars` / `NumPy` / `SciPy` / `Statsmodels`). O **`praxis-metadata-starter`** é sua fundação pública de contratos autodescritivos (*self-describing APIs*), em torno da qual se organizam seis planos complementares e *opt-in*: inteligência estatística (`praxis.intelligence/v1`), motor determinístico de regras, autorização OPA/Rego com proteção de dados pessoais (LGPD), plano de controle com agente operacional (MCP + A2UI), estúdio de políticas e runtime Angular.

**Demonstração ao vivo:** [Abrir o Praxis Cockpit](https://praxis-api-quickstart.onrender.com/praxis/cockpit) ·
**Portal Público:** [praxisui.dev](https://praxisui.dev/) ·
**Visão Arquitetural Base:** [architecture-overview.md](../architecture-overview.md) ·
**Índice para IAs:** [llms.txt](../llms.txt)

---

## Escopo e organização

Este documento descreve a decomposição da plataforma em planos, os contratos que os conectam e as garantias que cada fronteira oferece. A Seção 1 apresenta o problema estrutural e a Seção 2, o mapa de responsabilidades. As Seções 3 a 8 detalham cada plano na ordem em que ele participa de uma requisição, partindo do problema e de sua causa até a decisão arquitetural, o contrato e os limites conhecidos. A Seção 9 consolida o fluxo de ponta a ponta.

Os exemplos usam um único recurso de referência, `budget.payroll-ceilings`, que representa o teto mensal de despesa de pessoal de uma unidade organizacional. Os dados são fictícios, mas os resultados numéricos das Seções 7.5 e 7.6 foram produzidos pelo `praxis-intelligence-python` com as entradas do [Apêndice A](#apendice-a).

| Interesse | Seções |
| :------------------------------- | :---------------------------- |
| Decomposição arquitetural e adoção | 1, 2, 9 e 10 |
| Modelagem de recursos e runtime de UI | 3 e 4 |
| Autorização, privacidade e auditoria | 5, 7.2, 7.7 e 8 |
| Regras de negócio | 6 e 7.6 |
| Métodos estatísticos | 7 e Apêndice A |

---

## 1. Problema estrutural

### 1.1 Semântica ausente do contrato

Considere a resposta de uma API convencional para um teto de despesa:

```json
{ "id": 17, "vl_dsp": 4780000.00, "vl_tt": 5000000.00, "st": "R" }
```

O payload é válido e o OpenAPI correspondente provavelmente também, mas nenhum dos dois informa que `vl_dsp` é um valor confidencial em reais, que ele resulta da soma de duas parcelas, que `st` restringe as operações disponíveis ou que existe um comando de negócio capaz de alterar esses valores. Esse conhecimento fica distribuído entre serviços, componentes de tela, prompts e documentação externa, e cada consumidor o reconstrói por conta própria.

A tabela relaciona as falhas recorrentes dessa omissão às suas causas e à decisão adotada pela plataforma.

| Falha observada | Causa estrutural | Decisão arquitetural |
| :------------------------ | :------------------------------ | :------------------------------ |
| Rótulos, máscaras, validações e permissões divergem entre backend, frontend e agente | A semântica é reimplementada em cada consumidor | Publicar a semântica no contrato do recurso (Plano 1) e materializá-la a partir dele (Plano 7) |
| Um LLM produz cálculos ou conclusões normativas incorretas | Um componente probabilístico assume uma responsabilidade determinística | Delegar cálculo e decisão a motores dedicados (Planos 2 e 3) |
| Dados pessoais chegam a prompts e serviços analíticos | A serialização parte da entidade, sem projeção por finalidade | Aplicar escopo, máscara, lista de colunas e supressão antes da fronteira (Planos 2, 4 e 5) |
| Estimativas são consumidas como fatos | O resultado não declara seu método nem sua incerteza | Classificar todo resultado analítico e anexar proveniência (Plano 2) |
| Mutações sugeridas por agentes não têm responsável identificável | Sugestão e execução compartilham o mesmo caminho | Persistir propostas e exigir confirmação autorizada (Plano 5) |

### 1.2 Modelo semântico

O contrato publicado pelo Plano 1 combina cinco elementos:

| Elemento | Responsabilidade | No recurso de referência |
| :------------ | :-------------------------------------- | :---------------------------------- |
| `resource` | Estrutura, identidade e operações HTTP canônicas | `/api/budget/payroll-ceilings` |
| `surface` | Experiência de leitura ou edição ancorada em uma operação real | Visão 360° da unidade |
| `action` | Comando de negócio com pré-condições, risco e efeitos declarados | `ajustar-escala` |
| `capability` | Disponibilidade contextual para o principal e o estado atuais | `ajustar-escala` indisponível em mês fechado |
| `HATEOAS` | Navegação entre os elementos por `_links` | Link para o schema da ação |

A distinção entre `resource` e `action` evita que transições de negócio sejam reduzidas a atualizações genéricas de atributos. Ajustar a escala de uma unidade envolve estado elegível, risco, concorrência e responsabilização, e essas informações se perdem quando a operação é exposta apenas como um `PUT`. O [Guia 04](../guides/GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) traz os critérios de escolha entre os elementos.

### 1.3 Padrões de borda

| Aspecto | Padrão adotado |
| :------------------------- | :------------------------------------------------------ |
| Estrutura | OpenAPI 3.0 com a extensão `x-ui`; JSON Schema Draft 2020-12 |
| Regras declarativas | JSON Logic |
| Concorrência otimista | `ETag` e `If-Match`, conforme a [RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110) |
| Idempotência | Cabeçalho `Idempotency-Key`, definido em um [Internet-Draft do IETF](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/) |
| Erros | Problem Details, conforme a [RFC 9457](https://datatracker.ietf.org/doc/html/rfc9457), que tornou obsoleta a RFC 7807 ainda citada em partes do código e da documentação |
| Políticas de acesso | OPA com Rego v1 |
| Interoperabilidade com agentes | Model Context Protocol (MCP) e A2UI |

---

## 2. Decomposição em sete planos

Cada plano concentra uma responsabilidade e tem um dono canônico, o que impede que a mesma decisão seja implementada em dois lugares. A numeração é estável e referenciada por outros documentos do repositório.

| Plano | Responsabilidade | Projeto(s) canônico(s) |
| :---: | :------------------------------------------ | :-------------------------------- |
| **1** | Contrato semântico de recursos, discovery, agregações, lote e exportação | **`praxis-metadata-starter`** *(este repositório público)* |
| **2** | Inferência, detecção de anomalias, simulação e busca contrafactual | `praxis-intelligence-contracts` · `praxis-intelligence-starter` · `praxis-intelligence-python` |
| **3** | Avaliação determinística de regras de negócio | `praxis-rules-engine` |
| **4** | Autorização, escopo de dados e mascaramento | `praxis-authz-contracts` · `praxis-authz-enforcement-core` · `praxis-authz-opa` · `praxis-authz-starter` |
| **5** | Configuração, versionamento, aprovação e agente operacional | `praxis-config-contracts` · `praxis-config-starter` |
| **6** | Autoria, simulação e revisão de regras e políticas | `praxis-policy-studio` |
| **7** | Materialização do contrato em interfaces Angular | `praxis-ui-angular` (`@praxisui/*`) |

Dois projetos dão suporte a esses planos: o `praxis-bulk-starter`, que executa operações em lote nas fases de avaliação e confirmação, e o `praxis-host-testkit`, que fornece testes de conformidade às aplicações consumidoras, denominadas *hosts* neste documento.

```mermaid
flowchart TB
    host["Host Spring Boot (Java 21)"] --> meta["Plano 1 · praxis-metadata-starter<br/>Contrato semântico e discovery"]
    meta -->|"schemas, x-ui, capabilities"| ui["Plano 7 · @praxisui/*<br/>Runtime Angular"]
    meta -->|"annotations de governança"| authz["Plano 4 · praxis-authz-*<br/>PEP, OPA, escopo e máscara"]
    meta -->|"fatos e bindings"| rules["Plano 3 · praxis-rules-engine<br/>RuleSets e JSON Logic"]
    meta -->|"catálogo semântico"| cfg["Plano 5 · praxis-config-*<br/>PAP e agente operacional"]
    studio["Plano 6 · praxis-policy-studio<br/>Autoria e simulação"] --> cfg
    meta -->|"linhas autorizadas ou agregados"| intelJava["Plano 2 (JVM) · praxis-intelligence-starter<br/>Privacidade, integridade, revalidação"]
    intelJava <-->|"HTTP interno · 11 JSON Schemas"| intelPy["Plano 2 (Python) · praxis-intelligence-python<br/>Motores estatísticos sem estado"]
    intelJava -->|"candidatos contrafactuais"| rules
    intelJava -->|"evidência verificada"| cfg
```

O Plano 1 opera de forma autônoma em uma aplicação Spring Boot, e os demais são habilitados conforme a necessidade. Em toda a plataforma prevalece o comportamento *fail-closed*: a ausência de motor, validador ou decisão autorizativa produz uma recusa explícita, sem resultado substituto.

---

## 3. Plano 1 — Contrato semântico do recurso

### 3.1 Problema e decisão

Quando a tela, a exportação e o agente mantêm descrições próprias do mesmo campo, qualquer mudança normativa exige alterações coordenadas em vários repositórios. A plataforma concentra essa descrição no DTO e no controller, por meio de annotations tipadas, e a publica em endpoints que os consumidores leem em tempo de execução.

### 3.2 Declaração no DTO

O trecho declara a composição da despesa, sua formatação, sua classificação de governança e as faixas de ocupação do teto:

```java
@CalculationMemory(
    title = "Composição da despesa mensal",
    trails = @CalculationTrail(
        id = "despesa-mensal",
        title = "Despesa mensal da unidade",
        resultLabel = "Despesa do mês",
        resultExpr = "row.despesaMensal",
        resultFormat = "currency:BRL",
        steps = {
            @CalculationStep(label = "Folha de efetivos", expr = "row.folhaEfetivos",
                             kind = StepKind.BASE, format = "currency:BRL"),
            @CalculationStep(label = "Plantões e horas extras", expr = "row.plantoes",
                             kind = StepKind.ADDITION, format = "currency:BRL")
        }
    )
)
public class TetoDespesaResponseDTO {

    private BigDecimal folhaEfetivos;

    private BigDecimal plantoes;

    @Schema(description = "Despesa total de pessoal da unidade no mês de referência.")
    @UISchema(label = "Despesa do mês", type = FieldDataType.NUMBER,
              controlType = FieldControlType.CURRENCY_INPUT)
    @UiFormat(currency = "BRL", decimalPlaces = 2)
    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL,
                      reason = "Valor consolidado de folha, de circulação restrita.")
    private BigDecimal despesaMensal;

    @MicroVisualization(
        kind = MicroVisualizationKind.BULLET,
        valueExpr = "row.ocupacaoTeto",
        target = 100,
        valueSuffix = "%",
        fallbackText = "Ocupação do teto mensal",
        thresholds = {
            @Threshold(max = 90, tone = "success", label = "Regular"),
            @Threshold(min = 90, max = 100, tone = "warning", label = "Atenção"),
            @Threshold(min = 100, tone = "danger", label = "Teto atingido")
        }
    )
    private BigDecimal ocupacaoTeto;

    // getters e demais campos omitidos
}
```

Cada consumidor extrai dessa declaração a parte que lhe cabe:

| Consumidor | Informação utilizada | Efeito |
| :------------------ | :----------------------------- | :--------------------------------------- |
| Runtime Angular | `@UISchema`, `@UiFormat`, `@MicroVisualization`, `@CalculationMemory` | Formata a célula, renderiza o indicador e decompõe o valor na gaveta analítica |
| Exportação | `exportable = false`, herdado do preset | Exclui o campo dos arquivos gerados |
| Agente de IA | `AiVisibilityMode.MASK`, herdado do preset | Trata o valor como mascarado para uso por IA |
| Autorização | `@DomainGovernance`, `@DomainLineage` | Deriva a governança sem um segundo inventário de campos |

### 3.3 Declaração do comando de negócio

```java
@PostMapping("/{id}/actions/ajustar-escala")
@WorkflowAction(
    id = "ajustar-escala",
    title = "Ajustar escala de plantões",
    description = "Altera horas extras e postos temporários da unidade no mês em revisão.",
    scope = ActionScope.ITEM,
    allowedStates = {"EM_REVISAO"},
    disallowedStateReason = "A escala só pode ser ajustada enquanto o mês está em revisão.",
    riskLevel = ActionRiskLevel.CRITICAL,
    confirmationRequired = true,
    idempotencyKey = ActionRequirement.REQUIRED,
    resourceVersion = ActionRequirement.REQUIRED,
    resourceVersionTransport = ActionResourceVersionTransport.IF_MATCH,
    resourceVersionField = "resourceVersion"
)
```

A annotation publica o contrato de execução, enquanto o serviço do host permanece responsável por aplicá-lo. A avaliação contextual aparece em `GET /api/budget/payroll-ceilings/17/capabilities`; para um registro no estado `FECHADO`, o item correspondente contém:

```json
{
  "id": "ajustar-escala",
  "availability": {
    "allowed": false,
    "reason": "A escala só pode ser ajustada enquanto o mês está em revisão.",
    "metadata": { "allowedStates": ["EM_REVISAO"], "resourceState": "FECHADO" }
  }
}
```

Como a indisponibilidade acompanha seu motivo, a interface pode desabilitar o controle com uma justificativa e o agente pode descartar a ação antes de propô-la.

### 3.4 Endpoints publicados

| Endpoint | Conteúdo |
| :-------------------------------------- | :--------------------------------------------- |
| `/schemas/filtered` | Schema de request ou response por operação, com `x-ui`, `ETag` e `X-Schema-Hash` |
| `/schemas/catalog` | Operações documentadas e exemplos |
| `/schemas/domain` | Conceitos, fatos, determinações, regras e governança |
| `/schemas/surfaces` · `/schemas/actions` | Experiências e comandos descobertos |
| `/{resource}/capabilities` · `/{resource}/{id}/capabilities` | Disponibilidade na coleção ou no registro |
| `/{resource}/stats/*` | Agregações, receitas verificadas e motores do Plano 2 |
| `/praxis/cockpit` | Inspeção visual dos contratos |

### 3.5 Demais responsabilidades

- **Validação do vocabulário:** `XUiFieldSchemaRegistry` confere o `x-ui` contra o schema oficial. As annotations tipadas `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange` e `@UiInlineOverlay` substituem propriedades livres.
- **Acesso por campo:** `FilteredSchemaAuthorizationEnricher` incorpora decisões autorizativas ao schema, e as respostas podem trazer a projeção `_fieldAccess`.
- **Consulta:** os filtros JPA são construídos para preservar o uso de índices (*SARGable*), e `ResourceSortRegistry` recusa ordenação por campos não declarados.
- **Lote:** `UNIFORM_UPDATE` aplica os mesmos valores a todos os alvos, `PER_ITEM_UPDATE` aceita valores por item e `DOMAIN_COMMAND` executa um comando de negócio sobre a seleção, sob `BulkAuthorizationGuard`.
- **Indicadores homologados:** `@VerifiedAnalyticalRecipe` fixa critérios no servidor (`lockedCriteria`) e restringe os parâmetros ajustáveis pelo cliente.

---

## 4. Plano 7 — Runtime Angular em quatro níveis

Runtimes dirigidos por metadados costumam forçar uma escolha entre a tela inteiramente gerada e o abandono do contrato quando o layout exige customização. O `praxis-ui-angular` trata a customização como um gradiente, no qual o controle sobre a renderização aumenta sem que descoberta, disponibilidade e execução de comandos deixem de vir do backend.

| Nível | Aplicação | Renderização | Obtido do contrato |
| :---: | :------------------------- | :--------------------- | :------------------------------ |
| **1** | Tabelas, filtros, formulários, drawers 360° e gráficos | Integralmente pela plataforma | Colunas, controles, máscaras, validações, ações e exportação |
| **2** | Jornadas compostas com `Page Builder`, `Stepper` e `Editorial Forms` | Composição declarativa de blocos | Schemas parciais e validação por etapa |
| **3** | Formulários com HTML e CSS próprios (`@praxisui/manual-form`) | Pela aplicação, com controles da plataforma | Rótulos, máscaras, validações e visibilidade |
| **4** | Kanban, organogramas e mapas | Integralmente pela aplicação | Discovery, `capabilities` e execução de `@WorkflowAction` |

O contrato pode ser consumido por outras stacks, que nesse caso implementam a própria camada de renderização.

---

## 5. Plano 4 — Autorização e proteção de dados

### 5.1 Problema e decisão

Ocultar um campo na resposta é insuficiente quando ele continua utilizável em filtros e ordenações. Um principal que não visualiza `despesaMensal`, mas pode consultar `despesaMensal > x`, obtém o valor por busca binária a partir da presença ou ausência do registro. O mesmo ocorre com registros fora do escopo quando totais e agregações são calculados antes da filtragem.

A plataforma separa, por isso, cinco tipos de contribuição de política:

| Contribuição | Controle exercido | Momento |
| :------------- | :------------------------------------------ | :--------------------------- |
| `ACCESS` | Admissão à operação e ao registro | Antes da execução |
| `DATA_SCOPE` | Conjunto de linhas acessíveis | Na construção da consulta |
| `FIELD_USE` | Uso do campo como valor, filtro, ordenação, agrupamento, agregação ou junção | Na validação da consulta |
| `FIELD_WRITE` | Escrita de atributos | Antes da hidratação da entidade |
| `MASK` | Forma de divulgação do valor | Na projeção de saída |

### 5.2 Pipeline de aplicação

As políticas são compiladas para Rego v1 e avaliadas pelo OPA. O PEP (*Policy Enforcement Point*) executa a sequência invariante definida em `EnforcementPipelineStep`:

| Etapas | Responsabilidade |
| :----: | :--------------------------------------------------------------- |
| 1–6 | Resolver o ponto de decisão, extrair a intenção de escrita, validar `FIELD_USE`, avaliar a admissão e cumprir obrigações prévias |
| 7–9 | Injetar o `DATA_SCOPE`, resolver o registro dentro do escopo e compor o contexto do alvo |
| 10–11 | Avaliar o alvo e aplicar `ACCESS` e `FIELD_WRITE` |
| 12 | Hidratar o estado no servidor e executar as regras de negócio do Plano 3 |
| 13–14 | Persistir a mutação e registrar obrigações no *outbox* transacional |
| 15 | Mascarar uma projeção desconectada e divulgar a resposta |

As regras de negócio, na etapa 12, operam sobre o estado íntegro, e o mascaramento ocorre apenas na divulgação. A ordem impede que uma restrição de visibilidade altere o resultado de um cálculo.

### 5.3 Semântica de escopo com valores nulos

O `DATA_SCOPE` adota a lógica trivalente de Kleene, alinhada à semântica do SQL, e admite uma linha somente quando o predicado resulta em `TRUE`:

| `unidade` | `unidade = 'EDUCACAO'` | `NOT (unidade = 'EDUCACAO')` |
| :----------- | :---------------------: | :-------------------------: |
| `'EDUCACAO'` | `TRUE` | `FALSE` |
| `'SAUDE'` | `FALSE` | `TRUE` |
| `NULL` | `UNKNOWN` | `UNKNOWN` |

Uma linha sem unidade fica fora do escopo tanto na política afirmativa quanto em sua negação, o que evita a exposição de registros com dados incompletos.

O `DATA_SCOPE` atua por predicados na consulta e difere da *Row-Level Security* (RLS), aplicada pelo PostgreSQL. Para hosts que utilizam ambos, `JdbcSessionContextIsolationGuard` isola as variáveis de sessão da RLS em conexões reaproveitadas pelo pool.

### 5.4 Resolução de máscaras

| Severidade | Estratégia | Projeção resultante |
| ----------: | :----------------------- | :---------------------------------------- |
| 100 | `OMIT` | Propriedade ausente |
| 90 | `NULLIFY` | `null` |
| 80 | `REDACT_CONSTANT` | Constante, por padrão `***` |
| 70 | `HASH_TOKEN_KEYED` | Token determinístico com chave |
| 60 | `SUMMARY_ONLY` | Resumo não sensível |
| 50 | `CPF_CNPJ_PARTIAL` | Documento parcialmente mascarado |
| 50 | `PARTIAL_MASK` | Prefixo e sufixo configuráveis |

Entre diretivas distintas para o mesmo atributo prevalece a de maior severidade. Estratégias diferentes de mesma severidade, ou a mesma estratégia com parâmetros divergentes, produzem `MASK_CONFLICT`, pois não existe ordem definida entre elas. Hosts podem registrar estratégias adicionais por meio de `CUSTOM`.

### 5.5 Introspecção Zero-Blueprint

`AuthzResourceGovernanceSpec.fromAnnotatedResource(...)` deriva pontos de decisão, contratos de fatos, projeções consultáveis e bindings JPA a partir de `@ApiResource`, `@Filterable`, `@WorkflowAction`, `@UiSurface`, `@DomainGovernance` e `@DomainLineage`. O recurso deixa de exigir um inventário de segurança paralelo, sujeito a divergir do código.

---

## 6. Plano 3 — Regras de negócio determinísticas

### 6.1 Problema e decisão

Regras implementadas como condicionais dispersas em serviços são difíceis de versionar, simular e explicar, além de tenderem a misturar elegibilidade de negócio com permissão de acesso. O `praxis-rules-engine` isola a categoria `decisionKind = BUSINESS` em um motor Java puro, sem dependência de Spring ou de banco, e mantém `decisionKind = AUTHORIZATION` sob responsabilidade do Plano 4.

### 6.2 Contrato de avaliação

A condição é representada em JSON Logic sobre uma árvore de fatos preparada pelo host. No exemplo, `draft` contém o estado proposto e a regra exige escala mínima de postos e horas:

```json
{
  "and": [
    { ">=": [ { "var": "draft.postosTemporarios" }, 22 ] },
    { ">=": [ { "var": "draft.horasExtras" }, 7000 ] }
  ]
}
```

O resultado pertence a uma taxonomia fechada de cinco estados (`RuleDecision`):

| Estado | Condição | Tratamento esperado no consumidor |
| :----------------- | :---------------------------------- | :------------------------------------ |
| `ALLOW` | As decisões aplicáveis permitem a operação | Prosseguir |
| `DENY` | Uma regra ou guarda nega explicitamente | Apresentar o motivo e o campo relacionado |
| `NOT_APPLICABLE` | A regra não se aplica aos fatos fornecidos | Seguir a política do ponto de decisão |
| `INCONCLUSIVE` | Fatos obrigatórios ausentes, desatualizados ou não autorizados | Obter os fatos e reavaliar |
| `TECHNICAL_ERROR` | Falha de contrato, limite ou execução | Interromper e registrar o incidente |

Um retorno booleano agruparia os quatro últimos estados e impediria o consumidor de distinguir uma proibição de uma falha técnica ou de um dado ausente.

### 6.3 Invariantes

- O `RuleSet` é compilado em um DAG, e dependências circulares são rejeitadas com `PLAN_CYCLE`.
- Versões publicadas são imutáveis (`PublishedRuleSnapshot`) e identificadas por hash de conteúdo.
- Operadores temporais exigem instante e fuso explícitos, o que mantém a avaliação reprodutível.
- O host controla a obtenção dos fatos, a transação e os efeitos. A tradução para HTTP está documentada na [Ponte de Regras Governadas](../guides/GOVERNED-RULE-BRIDGE.md).

---

## 7. Plano 2 — Inteligência estatística (`praxis.intelligence/v1`)

### 7.1 Divisão entre JVM e Python

As permissões, os dados transacionais e as fórmulas oficiais residem na JVM, ao passo que as bibliotecas científicas mais consolidadas estão no ecossistema Python. A arquitetura mantém os dois ambientes e atribui à JVM o controle da entrada e da validação final.

| Responsabilidade | Componente | Justificativa |
| :-------------------------- | :----------------------------------- | :---------------------------------- |
| Autorização, projeção e pseudonimização | `praxis-metadata-starter` + `praxis-intelligence-starter`, com `praxis-authz-starter` quando adotado | Os dados e o contexto do principal já estão na JVM |
| Inferência, simulação e otimização | `praxis-intelligence-python` | Processamento vetorial com Polars, NumPy, SciPy e Statsmodels |
| Integridade, revalidação e regras | `praxis-intelligence-starter` + `praxis-rules-engine` | Aritmética `BigDecimal` e decisão determinística |

O serviço Python não mantém banco nem estado entre requisições. Os dois lados compartilham 11 JSON Schemas publicados em `praxis-intelligence-contracts`.

### 7.2 Dados que atravessam a fronteira

O volume e a natureza dos dados enviados variam por motor, distinção relevante para a análise de privacidade:

| Motor | Conteúdo enviado ao Python | Controle anterior ao envio |
| :------------- | :------------------------------------ | :----------------------------------- |
| Inferência | Linhas, limitadas às colunas declaradas | Escopo de acesso e lista de colunas |
| Anomalias | Linhas, limitadas às colunas declaradas, e chave de entidade | Os anteriores, com pseudonimização da chave |
| Simulação | Agregados (*model points*), fatores e correlações | Supressão de células abaixo do piso |
| Contrafactual | Métrica, meta e alavancas | Definição de alavancas e limites pelo host |

```mermaid
sequenceDiagram
    participant C as UI ou agente
    participant Host as Host + metadata-starter
    participant Bridge as intelligence-starter (JVM)
    participant Py as intelligence-python
    participant Rules as rules-engine

    C->>Host: POST /{resource}/stats/{motor}
    Host->>Host: Verifica habilitação e escopo de acesso

    alt Inferência ou anomalias
        Host->>Bridge: Colunas permitidas, em streaming
        Bridge->>Bridge: Pseudonimiza chaves e calcula SHA-256
        Bridge->>Py: ndjson+gzip
        Py-->>Bridge: Resultado e SHA-256 do conteúdo recebido
        Bridge->>Bridge: Compara hashes e aplica k-anonimato
        Bridge->>Bridge: Reidrata entidades (anomalias) e descarta a chave
    else Simulação
        Host->>Bridge: Model points e premissas
        Bridge->>Bridge: Suprime células abaixo do piso
        Bridge->>Py: JSON
        Py-->>Bridge: Distribuição e cenários-âncora
        Bridge->>Bridge: Revalida âncoras em BigDecimal
    else Contrafactual
        Host->>Bridge: Métrica, meta e alavancas
        Bridge->>Py: JSON
        Py-->>Bridge: Candidatos CANDIDATE_UNVERIFIED
        Bridge->>Rules: Avalia cada candidato
        Rules-->>Bridge: RuleDecision
    end

    Bridge-->>Host: Resultado, proveniência e model card
    Host-->>C: Envelope HTTP
```

### 7.3 Habilitação

`AbstractBaseQueryResourceService` mantém os quatro motores em `StatsSupportMode.DISABLED`, condição em que os endpoints respondem `501 Not Implemented`. A habilitação é declarada por recurso:

```java
@Override
public StatsSupportConfig getStatsSupportConfig() {
    return StatsSupportConfig.disabledBuilder()
        .simulation(StatsSupportMode.AUTO)
        .counterfactual(StatsSupportMode.AUTO)
        .build();
}
```

O host também precisa ativar `praxis.intelligence.enabled=true` e configurar o executor. Em simulações, convém que o serviço sobrescreva `resolveSimulationModelPoints(...)` para derivar os agregados no servidor: a implementação padrão retorna `null`, caso em que são utilizados os `modelPoints` enviados pelo cliente.

### 7.4 Inferência e detecção de anomalias

#### Inferência — `POST /{resource}/stats/inference`

A execução simultânea de muitos testes eleva a ocorrência de falsos positivos. Em 20 testes independentes com α = 0,05 e nenhuma diferença real, a probabilidade de ao menos um resultado significativo é de aproximadamente 64% (1 − 0,95²⁰). O motor aplica a correção de Benjamini-Hochberg, que controla a taxa de falsas descobertas (FDR), e publica o valor ajustado em `qValueFdr`. A correção é feita separadamente por família de teste.

| *p*-valor | 0,001 | 0,012 | 0,031 | 0,040 | 0,200 |
| :-------------- | ------: | ------: | ------: | ------: | ------: |
| `qValueFdr` | 0,005 | 0,030 | 0,050 | 0,050 | 0,200 |

| `InferenceTestKind` | Aplicação |
| :--------------------------- | :------------------------------------------------------ |
| `WILCOXON_SIGNED_RANK` | Diferenças pareadas, sem pressupor normalidade |
| `MANN_WHITNEY_U` | Dois grupos independentes, sem pressupor normalidade |
| `KOLMOGOROV_SMIRNOV_2SAMP` | Diferença entre distribuições completas |
| `WELCH_T` | Duas médias com variâncias distintas; efeito em *Hedges' g*, com correção para amostras pequenas |
| `ONE_WAY_ANOVA` | Médias de múltiplos grupos |
| `CHI_SQUARE_INDEPENDENCE` | Associação entre variáveis categóricas |
| `BENFORD_NIGRINI_MAD` | Conformidade do primeiro dígito com a Lei de Benford |

O resultado mede evidência de diferença entre grupos e não sustenta, isoladamente, atribuição causal.

#### Anomalias — `POST /{resource}/stats/anomalies`

Média e desvio-padrão são sensíveis aos próprios valores extremos que se deseja identificar. Para a amostra `[10, 11, 10, 12, 90]`, a média é 26,6 e a mediana, 11. Os detectores usam estimadores robustos ou condições mínimas de validade para limitar esse efeito:

| `AnomalyMethod` | Objeto da detecção | Salvaguarda |
| :---------------------------- | :---------------------------- | :-------------------------------------- |
| `PAIRED_RESIDUAL_SHIFT` | Deslocamento coletivo entre esperado e observado | Mínimo de diferenças não nulas e verificação auxiliar por KS |
| `ROBUST_MAD_ZSCORE` | Distância da mediana em escala de MAD | Alternativas `IQR / 1,349` e MAD dos valores não nulos quando a escala é zero |
| `GRUBBS_ESD` | Múltiplos valores extremos simultâneos | ESD generalizado de Rosner |
| `NIGRINI_BENFORD` | Desvio na distribuição do primeiro dígito | Mínimo de amostras (`minBenfordSamples`, padrão 500) e amplitude de duas ordens de grandeza |
| `EMPIRICAL_BAYES_SHRINKAGE` | Taxas atípicas em unidades de tamanhos distintos | Encolhimento em direção à média global, com momentos de Kleinman e guarda contra subdispersão |

O encolhimento bayesiano corrige a instabilidade de denominadores pequenos: uma taxa de 1/3 recebe menos peso que uma de 45/300, embora seja nominalmente maior. Cada `AnomalyFinding` traz severidade, escopo, impacto, `qValueFdr` quando aplicável e a sequência de `AnomalyDecompositionStep` que fundamenta o alerta.

### 7.5 Simulação estocástica em duas camadas (Praxis Compass)

`POST /{resource}/stats/simulation` · execução assíncrona em `/stats/simulation/jobs`

#### Camada 1: distribuição aproximada

Uma projeção pontual omite a probabilidade de violação de um limite. O motor recebe distribuições para os fatores incertos, gera cenários correlacionados e calcula a distribuição resultante. No recurso de referência, a despesa-base de R$ 4.780.000 está sujeita a reajuste entre 0% e 6% (moda de 3%) e a variação de plantões entre −5% e 30% (moda de 5%), com correlação de postos de 0,4. Os 8.192 cenários produzem:

| Métrica terminal | Valor |
| :---------------------------------------- | --------------------: |
| `P05` | R$ 4.825.368 |
| `P50` | R$ 4.959.345 |
| `P95` | R$ 5.113.289 |
| `CVaR95` (média dos 5% piores cenários) | R$ 5.145.828 |
| Probabilidade de superar R$ 5.000.000 | 33,4% |
| Intervalo de Wilson de 95% | 32,3% a 34,4% |

Embora a mediana permaneça abaixo do teto, um terço dos cenários o ultrapassa. A análise de sensibilidade (`tornadoDrivers`) aponta a variação de plantões como o fator de maior impacto. O intervalo de Wilson quantifica o erro de amostragem da simulação e não cobre incertezas nas premissas.

#### Camada 2: revalidação determinística

O modelo vetorial, denominado *surrogate*, aproxima a fórmula de domínio em ponto flutuante. Para detectar divergências, o motor retorna cenários-âncora com os valores sorteados, e a JVM os recalcula em `BigDecimal` por meio de um `AnchorScenarioRevalidator`. O desvio relativo é definido por:

```text
|exato − surrogate| / max(|exato|, |surrogate|, 1e-9)
```

Se a fórmula oficial incluísse um adicional não modelado e resultasse em R$ 5.210.000 para uma âncora de R$ 5.080.514, o desvio seria de 2,49%, acima da tolerância padrão de 2%, e a âncora receberia `REVALIDATED_DRIFT_EXCEEDED`. O mecanismo identifica erro de especificação do modelo, categoria que o aumento do número de cenários não corrige.

#### Propriedades e limites

- **Amostragem:** Quasi-Monte Carlo com sequência de Sobol e embaralhamento por padrão, ou `PCG64`. A semente torna a execução reprodutível para a mesma entrada e as mesmas versões.
- **Marginais:** `NORMAL`, `LOGNORMAL`, `TRIANGULAR`, `PERT`, `UNIFORM` e `EMPIRICAL_QUANTILES`.
- **Dependência:** Iman-Conover induz a correlação de postos por reordenação com escores normais e preserva as marginais. Matrizes que não são positivas definidas geram `SINGULAR_MATRIX`.
- **Disjuntor:** por padrão, o desvio excedente apenas marca a âncora. A interrupção com `409 DRIFT_CIRCUIT_OPEN` requer `praxis.intelligence.fail-on-anchor-drift-exceeded=true` ou configuração por recurso em `getFailOnAnchorDriftExceeded()`.
- **Dependência do host:** sem `AnchorScenarioRevalidator`, as âncoras permanecem `NOT_REVALIDATED`, estado que a interface deve explicitar.

### 7.6 Busca contrafactual validada por regras

`POST /{resource}/stats/counterfactual` · execução assíncrona em `/stats/counterfactual/jobs`

A busca contrafactual determina quais alterações mínimas nas variáveis controláveis levam a métrica a uma meta. Como o otimizador desconhece as restrições normativas do domínio, a viabilidade matemática de um candidato é insuficiente para expô-lo como recomendação. A plataforma separa, portanto, a geração, no Python, da validação, na JVM.

No exemplo, a métrica parte de R$ 5.090.000 e deve atingir no máximo R$ 5.000.000:

| Alavanca | Atual | Intervalo permitido | Sensibilidade linear |
| :----------------------- | ------: | :---------------: | ---------------: |
| `horasExtras` | 9.000 | 6.000 a 9.000 | R$ 45 |
| `postosTemporarios` | 24 | 10 a 24 | R$ 9.000 |

Para uma solicitação de três propostas, o serviço pede seis ao motor, compensando antecipadamente as recusas, e submete os candidatos à regra da Seção 6.2:

| Candidato | `horasExtras` | `postosTemporarios` | Métrica prevista | Resultado |
| :--------- | -----------: | -----------------: | ---------------: | :------------------------------ |
| `cf-001` | 7.000 | 24 | R$ 5.000.000 | Aprovado |
| `cf-002` | 6.900 | 24 | R$ 4.995.500 | Rejeitado: horas abaixo do mínimo |
| `cf-003` | 7.200 | 23 | R$ 5.000.000 | Aprovado |
| `cf-004` | 6.800 | 24 | R$ 4.991.000 | Rejeitado: horas abaixo do mínimo |
| `cf-005` | 7.100 | 23 | R$ 4.995.500 | Aprovado |
| `cf-006` | 9.000 | 14 | R$ 5.000.000 | Não avaliado: cota atingida |

As garantias desse fluxo são:

- Candidatos saem do Python como `CANDIDATE_UNVERIFIED` e são promovidos a `VALIDATED_BY_RULES_ENGINE` após aprovação pelo `CounterfactualRuleValidator`. A ponte com o `praxis-rules-engine` admite somente `ALLOW`.
- `RuleValidatedCounterfactualService` rejeita alavancas não declaradas, e `AbstractBaseQueryResourceService` recusa qualquer resposta que ainda contenha candidatos não validados.
- Sem validador, a configuração padrão (`praxis.intelligence.require-rule-validator=true`) responde `503`.
- `rejectedCount` contabiliza as rejeições observadas até o preenchimento da cota, que são duas no exemplo.
- A qualidade das propostas depende das sensibilidades informadas pelo host, pois as alavancas numéricas usam aproximação linear.

### 7.7 Garantias transversais

#### Classificação epistêmica

`EpistemicKind` declara a natureza do resultado e orienta sua apresentação na interface e na linguagem do agente:

| Classe | Natureza | Emissor atual |
| :------------------------- | :--------------------------------- | :-------------------------------------- |
| `DETERMINISTIC_LAW` | Cálculo ou regra exata | Rotulagem no agente operacional para fatos e regras determinísticas |
| `CALIBRATED_PROBABILITY` | Estimativa empírica com erro controlado | Inferência e anomalias |
| `STOCHASTIC_SIMULATION` | Projeção condicionada a premissas | Simulação |
| `CAUSAL_HYPOTHESIS` | Hipótese pendente de corroboração | Rotulagem no agente operacional; nenhum dos quatro motores a emite |
| `OPTIMIZATION_RESULT` | Solução sob restrições | Busca contrafactual |

#### Proveniência

`AnalyticalProvenance` registra motor, versões, semente, *model card* e os hashes do conjunto de dados, das premissas e do `uv.lock`. O `ModelCardDescriptor` documenta uso pretendido, usos proibidos, amostra mínima e supervisão exigida, enquanto `ClosedLoopOutcomeRecord` permite associar o resultado observado à previsão.

O alcance de `dataSnapshotSha256` depende do motor. Em inferência e anomalias, a JVM calcula o hash do fluxo não comprimido e descarta a resposta se o valor devolvido divergir. Na simulação e na busca contrafactual, o Python calcula o hash sobre os agregados ou as premissas recebidas, sem comparação equivalente na JVM.

#### Supressão por *k*-anonimato

O piso padrão do `praxis-intelligence-starter` é de 10 indivíduos por célula, e a requisição pode elevá-lo, mas não reduzi-lo. A supressão isolada de uma célula pequena é reversível quando o total é conhecido, razão pela qual o `KAnonymitySuppressionGuard` aplica também a supressão complementar:

| Grupo | Indivíduos | Somente primária | Primária e complementar |
| :--------------- | ----------: | :------------------------- | :------------------------- |
| Efetivos | 820 | Divulgado | Divulgado |
| Plantonistas | 310 | Divulgado | Suprimido |
| Cedidos | 4 | Suprimido | Suprimido |
| Total | 1.134 | Permite obter 1.134 − 820 − 310 = 4 | Não isola o grupo de cedidos |

Em simulações, a supressão altera o resultado, pois as células suprimidas deixam de compor a projeção. Com a inclusão do grupo de cedidos no exemplo da Seção 7.5, o motor suprime também os plantonistas e a probabilidade estimada de violação cai de 33,4% para 0%, por exclusão de parte da despesa. Consumidores devem verificar `suppressedModelPoints` e `suppressionStatus` antes de interpretar o risco, e o host deve consolidar células pequenas antes da simulação.

A extensão do *k*-anonimato às leituras comuns de *views* agregadas está em estado `proposed` na RFC [`PLAT-EVO-D`](../technical/READ-ONLY-K-ANONYMITY-RFC.md).

#### Transporte e privacidade

- `TabularFrameSource.columns()` delimita as colunas transmitidas, e as linhas são codificadas em `ndjson+gzip` por streaming.
- As chaves de entidade são substituídas por tokens HMAC-SHA256 truncados em 128 bits. A chave aleatória de 256 bits existe durante a execução e é zerada ao final, com o descarte dos mapas de correspondência.
- As demais colunas permitidas trafegam com seus valores originais. A pseudonimização da chave não torna o conjunto anônimo, e a seleção de campos analíticos permanece uma decisão de privacidade do host.
- A comunicação interna exige `X-Praxis-Intelligence-Token`. O serviço Python limita os tamanhos comprimido e descomprimido e recusa valores não finitos.
- Os jobs assíncronos usam armazenamento em memória por padrão. Ambientes com múltiplas instâncias devem configurar o modo `JDBC`.

#### Taxonomia de erros

| HTTP | `IntelligenceErrorCode` | Ação recomendada |
| -----: | :----------------------------------- | :------------------------------------------------ |
| `401` | `INTERNAL_AUTH_FAILED` | Conferir o token compartilhado entre JVM e Python |
| `409` | `DRIFT_CIRCUIT_OPEN` | Revisar a especificação do *surrogate* |
| `413` | `PAYLOAD_TOO_LARGE` | Reduzir o escopo ou usar execução assíncrona |
| `422` | `INVALID_REQUEST` | Corrigir a requisição |
| `422` | `INSUFFICIENT_SAMPLE_SIZE` | Ampliar a amostra |
| `422` | `K_ANONYMITY_SUPPRESSED` | Consolidar células |
| `422` | `NON_CONVERGENT_OPTIMIZER` | Rever metas e limites |
| `422` | `SINGULAR_MATRIX` | Corrigir a matriz de correlação |
| `503` | `INTELLIGENCE_ENGINE_UNAVAILABLE` | Verificar o motor ou o validador |
| `503` | `CONTRACT_VERSION_MISMATCH` | Alinhar as versões implantadas |
| `504` | `JOB_TIMEOUT` | Reduzir o volume ou ajustar o tempo limite |

Quando a falha ocorre dentro de um comando executado por `GovernedResourceCommandExecutor`, o código específico é atualmente convertido em um erro genérico `500`. A preservação do código e a conversão de `INTERNAL_AUTH_FAILED` em `503` na borda pública estão em estado `proposed` na RFC [`PLAT-EVO-A`](../technical/INTELLIGENCE-EXCEPTION-COMMAND-PRESERVATION-RFC.md).

---

## 8. Planos 5 e 6 — Controle, agente operacional e autoria

### 8.1 Separação entre proposta e execução

Um agente com acesso direto a comandos de mutação combina interpretação probabilística e efeito persistente em uma única etapa. O `praxis-config-starter` interpõe uma proposta persistida entre as duas: o agente prepara a ação, o servidor registra evidências e política de aprovação, e um principal autorizado confirma a execução.

| Política | Confirmação | Aplicação |
| :--------------- | :------------------------------- | :--------------------------------------------- |
| `SINGLE_OWNER` | Pelo próprio solicitante | Ações sem exigência adicional |
| `FOUR_EYES` | Por principal distinto do solicitante | Nível de risco configurado (padrão: `CRITICAL`), política publicada ou exigência de verificação documental |

A resolução é monotônica, de modo que uma contribuição pode elevar a exigência para `FOUR_EYES`, mas não reduzi-la. A ação `ajustar-escala`, declarada como `CRITICAL`, recai nessa política pela configuração padrão. Organizações que exijam dupla aprovação para toda recomendação contrafactual devem publicar uma política específica.

### 8.2 Controles do agente

- **Origem da evidência:** `OperationalAgentProposalService` aceita somente candidatos `VALIDATED_BY_RULES_ENGINE` e os confronta com os eventos persistidos do turno. Valores de alavancas divergentes são recusados.
- **Concorrência e repetição:** `If-Match` detecta alterações posteriores à proposta, e `Idempotency-Key` vincula a repetição ao mesmo comando.
- **Dados pessoais:** `TurnScopedPiiVault` substitui CPF, CNPJ, e-mail e cartões válidos por tokens como `[TAX_ID_1]`, reidratados em memória durante a execução da ferramenta Java. Outros tipos dependem de detectores registrados por `AgentPiiDetectorContributor`.
- **Inspeção:** `AgentSecurityGuard` aplica verificações determinísticas locais, às quais o Google Model Armor pode ser adicionado como camada opcional.
- **MCP:** a fachada é desabilitada por padrão (`praxis.ai.mcp.server.enabled`), e a exposição de ferramentas que geram propostas exige uma configuração independente.

### 8.3 Estado governado e autoria

O Plano 5 também administra a configuração de interface por tenant e usuário (`ui_user_config`), as extensões de componentes (`ai_registry`), o catálogo de APIs para recuperação de contexto (`api_metadata`), a projeção incremental em `A2UI v1.0` e os provedores de modelo, incluindo Gemini/Vertex e endpoints compatíveis com OpenAI.

O `praxis-policy-studio` opera sobre esse plano de controle e organiza a autoria nas lentes de regras de negócio e de acesso e proteção de dados. Versões candidatas podem ser comparadas à versão ativa em cenários persistidos antes da revisão independente, enquanto a publicação e a autorização permanecem sob controle do servidor.

---

## 9. Fluxo integrado

O tratamento de um risco de violação do teto em `budget.payroll-ceilings` percorre os planos na sequência abaixo:

| Etapa | Plano | Operação | Garantia obtida |
| :----: | :----: | :---------------------------------------- | :--------------------------------- |
| 1 | 1 e 7 | Leitura de `/schemas/filtered` e `/capabilities` | Interface derivada do contrato vigente |
| 2 | 4 | Aplicação de `DATA_SCOPE`, `FIELD_USE` e `MASK` | Dados restritos ao principal |
| 3 | 2 | `POST /stats/simulation` | Distribuição com proveniência e âncoras revalidadas, quando configuradas |
| 4 | 2 e 3 | `POST /stats/counterfactual` | Candidatos aprovados por regras determinísticas |
| 5 | 5 | Criação da proposta pelo agente | Evidência vinculada ao turno e política `FOUR_EYES` |
| 6 | 5 | Confirmação por principal distinto | Segregação entre solicitante e aprovador |
| 7 | 1, 3 e 4 | `POST /{id}/actions/ajustar-escala` com `If-Match` e `Idempotency-Key` | Execução autorizada, consistente e auditável |

As etapas são independentes na adoção: um host sem o Plano 2, por exemplo, mantém as etapas 1, 2 e 7 com os mesmos contratos.

---

<a id="adocao"></a>

## 10. Adoção modular

### 10.1 Critérios de habilitação

| Necessidade | Planos |
| :--------------------------------------------------- | :------------------------------ |
| Eliminar divergência entre API, interface e agente | 1 e, para o runtime Angular, 7 |
| Externalizar e versionar regras de negócio | 3 |
| Centralizar escopo, uso de campos e mascaramento | 4 |
| Governar publicação e aprovação | 5 e 6 |
| Quantificar risco e avaliar alternativas | 2, com 3 para busca contrafactual |

### 10.2 Dependências obrigatórias e opcionais

O `praxis-metadata-starter` requer Java 21, Spring Boot 3.5 e JPA/OpenAPI. OPA, Python e provedores de LLM são opcionais. O starter traz como dependências Maven o `praxis-rules-engine` e o `praxis-intelligence-contracts`, bibliotecas Java que não exigem serviços externos.

### 10.3 Cobertura da demonstração pública

O [Cockpit público](https://praxis-api-quickstart.onrender.com/praxis/cockpit) é servido pelo `praxis-api-quickstart`, que integra os Planos 1, 3 e 5. A aplicação não inclui os starters de autorização com OPA nem de inteligência estatística.

### 10.4 Relação entre LLM e motor estatístico

O LLM interpreta a solicitação e seleciona ferramentas governadas. Os motores do Plano 2 executam o método declarado, com semente, versões e hashes registrados, o que permite reproduzir e auditar o cálculo de forma independente da conversa que o originou.

### 10.5 Proteção de dados pessoais

Os controles atuam na leitura (Seção 5), no envio analítico (Seção 7.7) e na interação com modelos externos (Seção 8.2). A conformidade com LGPD ou GDPR depende ainda da classificação dos campos, das políticas configuradas e das bases legais registradas pelo host.

### 10.6 Portabilidade

Os contratos de borda seguem os padrões da Seção 1.3 e podem ser consumidos por React, Vue, aplicações móveis ou integrações B2B. A materialização automática de interfaces é oferecida pelo runtime Angular, e os provedores de modelo são intercambiáveis por configuração.

---

## 11. Termos específicos da plataforma

| Termo | Definição |
| :----------------------- | :---------------------------------------------------------------- |
| Host | Aplicação que incorpora os starters e controla transação, persistência e efeitos |
| `x-ui` | Extensão OpenAPI com metadados de apresentação e comportamento |
| Ponto de decisão | Operação, ação ou decisão explícita à qual uma política é vinculada |
| `RuleSet` | Conjunto versionado de regras compilado em um plano de avaliação |
| *Model point* | Célula agregada de entrada da simulação, com peso, valor-base e sensibilidades |
| Âncora | Cenário representativo recalculado pela fórmula de domínio |
| Alavanca | Variável controlável, com limites declarados, usada na busca contrafactual |
| Envelope epistêmico | Metadados de classe, disponibilidade, significância e proveniência de um resultado |
| PAP / PDP / PEP | Pontos de administração, decisão e aplicação de políticas |

---

<a id="apendice-a"></a>

## Apêndice A — Entradas para reprodução dos exemplos

Os endpoints abaixo são internos à comunicação entre JVM e Python. Clientes devem usar `/{resource}/stats/*`, onde são aplicados autorização, revalidação e filtro de regras.

`POST /internal/v1/simulations/stochastic`, referente à Seção 7.5:

```json
{
  "requestId": "sim-saude-001",
  "datasetKey": "budget.payroll-ceilings",
  "scenarioCount": 8192,
  "horizonPeriods": 12,
  "seed": 20270101,
  "modelPoints": [
    { "pointKey": "efetivos", "weightCount": 820, "baseAmount": 3900000,
      "factorSensitivities": { "reajuste": 1.0 } },
    { "pointKey": "plantoes", "weightCount": 310, "baseAmount": 880000,
      "factorSensitivities": { "variacao-plantoes": 1.0 } }
  ],
  "stochasticFactors": [
    { "factorKey": "reajuste", "distribution": "TRIANGULAR",
      "parameters": { "min": 0.0, "mode": 0.03, "max": 0.06 } },
    { "factorKey": "variacao-plantoes", "distribution": "PERT",
      "parameters": { "min": -0.05, "mode": 0.05, "max": 0.30 } }
  ],
  "correlations": [
    { "factorA": "reajuste", "factorB": "variacao-plantoes", "rankCorrelation": 0.4 }
  ],
  "thresholds": [
    { "thresholdId": "teto", "label": "Teto mensal", "direction": "UPPER_CAP", "limitValue": 5000000 }
  ]
}
```

O cenário de supressão da Seção 7.7 acrescenta o *model point* `{ "pointKey": "cedidos", "weightCount": 4, "baseAmount": 36000 }`.

`POST /internal/v1/counterfactuals/search`, referente à Seção 7.6:

```json
{
  "requestId": "cf-saude-001",
  "datasetKey": "budget.payroll-ceilings",
  "targetMetricKey": "despesaMensal",
  "direction": "DECREASE_TO_TARGET",
  "baselineValue": 5090000,
  "targetValue": 5000000,
  "seed": 20270101,
  "maxCandidates": 6,
  "maxChangedLevers": 2,
  "mutableLevers": [
    { "leverKey": "horasExtras", "leverType": "DISCRETE_INT", "currentValue": 9000,
      "minValue": 6000, "maxValue": 9000, "stepSize": 100, "linearSensitivity": 45 },
    { "leverKey": "postosTemporarios", "leverType": "DISCRETE_INT", "currentValue": 24,
      "minValue": 10, "maxValue": 24, "stepSize": 1, "linearSensitivity": 9000 }
  ]
}
```

---

## Leituras relacionadas neste repositório

- [Repositório público no GitHub (README)](https://github.com/codexrodrigues/praxis-metadata-starter#readme) — quickstart e mapa da documentação
- [Home da Documentação](../index.md) · [Visão Geral Funcional](VISAO-GERAL.md) · [Visão Arquitetural Detalhada](../architecture-overview.md)
- [Hub de Conceitos Fundamentais da Plataforma (17 artigos)](../concepts/index.md) — fundação semântica, governança, ontologia, lote e inteligência epistêmica
- [Guia 00 — Blueprint Completo de um Recurso Praxis (20 Pilares)](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia Prático de Annotations Tipadas `x-ui`](../guides/TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Receitas Analíticas Verificadas e Inteligência Estatística](../guides/VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md) — operação dos endpoints `/stats/*`
- [Índice Técnico e RFCs (`PLAT-EVO-A` a `PLAT-EVO-F`)](../technical/README.md)
- [Índice Estruturado para Crawlers e LLMs (`llms.txt`)](../llms.txt)
