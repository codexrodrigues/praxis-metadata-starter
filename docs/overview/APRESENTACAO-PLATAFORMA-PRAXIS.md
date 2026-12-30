---
marp: true
theme: default
paginate: true
size: 16:9
---

# Plataforma Praxis — Arquitetura e capacidades técnicas

> **Versão interativa em tela cheia e exportação PDF:** abra [Apresentação interativa em slides HTML](apresentacao-plataforma-praxis-slides.html) no navegador (`←`/`→`, `G` grade, `N` notas, `T` tema claro/escuro, `E` trilha executiva, `F` tela cheia, `Ctrl+P` PDF).
>
> **Versões de referência:** `praxis-metadata-starter 8.0.0-rc.225` (Java 21 / Spring Boot 3.5) · `@praxisui/* 10.0.0-rc.*` (22 pacotes Angular) · `17` conceitos canônicos · `7` planos integrados.
>
> **Estrutura:** 6 módulos (`26` slides) · Seleção executiva `[Executivo]` (`16` slides): `1`, `2`, `3`, `4`, `5`, `6`, `15`, `17`, `18`, `19`, `20`, `21`, `23`, `24`, `25`, `26`.

## Slide 1 · Módulo 1 (Fundamentos): Da descrição do domínio à aplicação corporativa completa `[Executivo]`

### Aplicações corporativas **prontas para pessoas e para inteligência artificial desde a origem**

> **Não colar inteligência artificial ao lado do sistema.**
> Construir uma aplicação em que recursos de negócio, regras, ações, dados e políticas de acesso são descritos **uma única vez no servidor** e passam a operar em **telas tradicionais, interfaces geradas automaticamente, assistentes de inteligência artificial e integrações** — sempre dentro de limites previsíveis e **fechados por padrão** (qualquer dúvida ou erro nega a operação em vez de expor dados).

- **Público-alvo:** arquitetos de software, engenheiros de servidor e interface e líderes técnicos
- **Escopo:** fundamentos semânticos, núcleo de recursos, operação corporativa, lote/regras/LGPD, inteligência estatística e camada Angular
- **Padrões abertos de mercado:** OpenAPI 3.0 · extensão estrutural `x-ui` · `JSON Logic` · `OPA / Rego v1` · links de hipermídia (`HATEOAS`) · `RFC 7807` (`ProblemDetail`) · `praxis.intelligence/v1`

> **Nota do apresentador:** Comece situando o objetivo central antes de listar nomes de projetos. A Plataforma Praxis não é um conversor rápido de banco em telas descartáveis nem um bate-papo acoplado ao sistema: ela é uma fundação arquitetural que elimina a duplicação entre regras do servidor, telas, permissões, planilhas, análises estatísticas e agentes inteligentes.

---

## Slide 2 · Módulo 1 (Fundamentos): Além do "salvar e listar" `[Executivo]`

Sistemas empresariais raramente param no cadastro simples. No dia a dia, toda equipe acaba precisando construir — e refazer — **doze capacidades práticas** com os módulos da Praxis que resolvem cada uma:

| Necessidade do dia a dia | O que o negócio exige na prática | O custo quando cada módulo faz à mão | Como a Praxis resolve (starter e slide) |
| :--- | :--- | :--- | :--- |
| **1. Pesquisas combinadas** | Filtrar por texto amplo, intervalos de data, vigência, status e itens de coleções relacionadas | Consultas lentas, falta de padronização e risco de erro de ordenação | `@Filterable` (27 operações) + busca ampla em `relations` · [`praxis-metadata-starter` (Slide 9)](#slide-9) |
| **2. Ordenação e paginação estável** | Ordenar por campos seguros (inclusive de tabelas ligadas) e navegar sem pular registros | Erros `500` em produção por campo inválido e páginas quebradas ao inserir dados | Paginação por cursor, `/locate` e `ResourceSortRegistry` · [`praxis-metadata-starter` (Slide 9)](#slide-9) |
| **3. Pesquisas de relacionamento** | Selecionar empresa, cargo ou centro de custo em cadastros com milhares de linhas e regras de ativo/inativo | Listas suspensas gigantes travando o navegador e seleção de registros encerrados | `OptionSourceDescriptor` + política que retém histórico · [`praxis-metadata-starter` (Slide 10)](#slide-10) |
| **4. Visão 360° e listas relacionadas** | Abrir ficha resumida de um registro e ver abas com dependentes, anexos ou histórico | Múltiplas chamadas desconexas e cartões diferentes em cada tela | `@ResourceIdentity` + `@ResourceReference` + `@UiSurface` · [`praxis-metadata-starter` (Slide 10)](#slide-10) |
| **5. Copiar como rascunho** | Duplicar um contrato ou cadastro parecido, limpando matrícula/protocolo antes de gravar | Usuário redigitando tudo do zero ou copiando chaves únicas por engano | `POST /{id}/duplicate-draft` + `@DraftCleared` · [`praxis-metadata-starter` (Slide 11)](#slide-11) |
| **6. Alterações parciais e fluxo** | Trocar só o endereço bancário ou aprovar/suspender um registro com justificativa e controle de versão | Formulários gigantes para mudar 1 campo e botões habilitados quando a ação é proibida | `@ResourceIntent` (`PATCH`) + `@WorkflowAction` + `If-Match` · [`praxis-metadata-starter` (Slides 11–12)](#slide-11) |
| **7. Operações em lote seguras** | Reajustar ou alterar 500 registros de uma vez com prévia, conferência e cancelamento | Travamento do banco, sobrescrita acidental e perda de rastreabilidade | Prévia (`evaluation`), proposta imutável e recibos · [`praxis-metadata-starter` (Slide 15)](#slide-15) |
| **8. Exportação, cálculos e gráficos** | Baixar Excel/CSV controlado, ver barras de meta na tabela e conferir passo a passo de cálculos | Planilhas com risco de fórmula maliciosa e divergência entre tela e relatório | `/export` protegido + `@MicroVisualization` + `@CalculationMemory` · [`praxis-metadata-starter` (Slide 14)](#slide-14) |
| **9. Regras e preenchimento reativo** | Calcular valores e preencher campos enquanto o usuário digita, sem espalhar `if/else` | Mesma regra copiada em Java, no navegador e em planilhas manuais | `@ReactiveDetermination` + motor `JSON Logic` · [`praxis-metadata-starter` (Slide 13)](#slide-13) · [`praxis-rules-engine` (Slide 17)](#slide-17) |
| **10. Segurança por linha, campo e LGPD** | Restringir linhas por unidade/empresa, mascarar documentos e registrar finalidade legal | Dados sensíveis vazando em filtros, relatórios ou exportações | Escopo SQL automático + 7 máscaras + 17 finalidades · [`praxis-authz-starter` (Slide 18)](#slide-18) |
| **11. Estatísticas e projeções** | Contar, agrupar, detectar desvios fora do padrão e simular cenários financeiros | Planilhas paralelas sem auditoria e uso inseguro de IA como calculadora | `StatsFieldRegistry` + receitas + ponte Java/Python · [`praxis-intelligence-starter` (Slide 20)](#slide-20) |
| **12. Telas consistentes e uso por IA** | Interface padronizada e assistente capaz de ajudar sem inventar rotas nem burlar regras | Meses criando telas parecidas e assistentes sem noção das permissões reais | 4 níveis Angular + plano de controle + agente IA · [`@praxisui/*` (Slide 21)](#slide-21) · [`praxis-config-starter` (Slide 22)](#slide-22) |

> **Nota do apresentador:** Leia esta tabela junto ao time técnico. Quase todo arquiteto reconhece que 70% do esforço de um sistema corporativo não está em "gravar uma linha no banco", mas exatamente nesses doze itens ao redor do cadastro. Nos slides seguintes, apresentamos primeiro os conceitos-base e depois cada solução nativa.

---

## Slide 3 · Módulo 1 (Fundamentos): Conceitos fundamentais da plataforma `[Executivo]`

Antes de entrar nos diagramas e controladores, vale alinhar os **quatro conceitos essenciais** que explicam como servidor, telas, regras e inteligência artificial trabalham sobre o mesmo contrato:

### Os 4 conceitos que sustentam a plataforma

| Conceito | O que significa na prática |
| :--- | :--- |
| **Aplicação orientada a metadados** *(metadata-driven)* | Descreve estrutura, rótulos, filtros, regras e permissões como dados legíveis em tempo de execução, evitando duplicar lógica manual em cada camada. |
| **API autodescritiva** *(self-describing API)* | O próprio servidor publica o que existe, como preencher cada campo e quais ações estão liberadas no momento, dispensando documentação paralela. |
| **Esquema de dados e esquema de tela** (`OpenAPI` + `x-ui`) | Separa a validação estrutural (`OpenAPI`) da intenção visual (`x-ui`, com 79 controles), sem prender o servidor a uma tecnologia fixa de interface. |
| **Execução fechada por padrão** *(fail-closed)* | Dicas visuais orientam a tela, mas qualquer dúvida, falta de permissão ou dado inválido é bloqueado pelo servidor na execução. |

### Mapa dos 17 artigos conceituais publicados em `docs/concepts/`

| Bloco de aprendizado | Conceitos publicados (`docs/concepts/`) | O que você aprende nesse bloco |
| :--- | :--- | :--- |
| **Bloco A — Contratos vivos e telas declarativas** | [APIs autodescritivas](../concepts/self-describing-apis.md) · [Modelo de recurso semântico](../concepts/semantic-resource-model.md) · [Esquema de dados contra esquema de tela](../concepts/ui-schema-vs-data-schema.md) · [Metadados de tela (`x-ui`)](../concepts/ui-schema.md) · [Heurística de controle](../concepts/CONTROLTYPE-HEURISTICA.md) · [Interface declarativa](../concepts/declarative-ui.md) · [Interface guiada por esquema](../concepts/schema-driven-ui.md) · [Renderização dinâmica](../concepts/dynamic-component-rendering.md) · [Sistemas de design desacoplados](../concepts/headless-ui-and-design-systems.md) · [Independência de servidor](../concepts/metadata-driven-backend-agnostic.md) | Como separar a validação estrutural (OpenAPI) da intenção visual (`x-ui`) com 79 tipos de campo sem prender o servidor a um desenho fixo |
| **Bloco B — Ontologia de negócio e configuração** | [Ontologia de domínio e base para IA](../concepts/ai-native-domain-ontology-and-grounding.md) · [Desenvolvimento guiado por configuração](../concepts/configuration-driven-development.md) | Como publicar o mapa de entidades (`/schemas/domain`), glossário de termos, linhagem de dados e ajustes de tela persistidos com aprovação |
| **Bloco C — Regras, segurança e operações em lote** | [Motores de regras e consultas](../concepts/rules-engines-and-specifications.md) · [Governança, linhagem e autorização](../concepts/domain-governance-lineage-and-authz.md) · [Operações em lote governadas](../concepts/governed-bulk-operations.md) | Como unir consultas JPA eficientes (27 operadores), ordenação segura, motor de regras determinístico, proteção LGPD e edição em lote em 2 fases |
| **Bloco D — Inteligência estatística e verificação** | [Análises, explicabilidade e inteligência epistêmica](../concepts/analytics-explainability-and-epistemic-intelligence.md) · [Verificação semântica do contrato](../concepts/semantic-contract-verification.md) | Como separar fato contábil de probabilidade estatística, proteger identidades, explicar cálculos e bloquear erros já nos testes automatizados |

> **Nota do apresentador:** Apresentar o vocabulário logo após a lista de dores cria a ponte certa: quem domina o Bloco A já coloca recursos produtivos no ar em poucos dias.

---

## Slide 4 · Módulo 1 (Fundamentos): Uma fonte única contra o descompasso `[Executivo]`

### Por que manter quatro cópias da mesma verdade gera erros silenciosos?

```mermaid
flowchart LR
    subgraph srv["Fronteira do servidor Spring Boot (fonte única)"]
        def["@ApiResource, DTOs, x-ui, @Filterable<br/>@DomainGovernance, regras e políticas"]
    end
    subgraph edge["Borda HTTP de contratos"]
        schemas["/schemas/filtered · /schemas/domain<br/>/capabilities · OpenAPI 3.0"]
    end
    subgraph ch["Canais consumidores"]
        ui["1. Telas Angular (@praxisui/*)"]
        gen["2. Montagem visual e visão 360°"]
        ai["3. Agentes de IA nos trilhos"]
        api["4. Integrações e /praxis/cockpit"]
    end
    srv --> edge
    edge --> ui & gen & ai & api
    ch -. "Execução revalidada (ETag + Authz + SQL)" .-> srv
```

- **No desenvolvimento tradicional:** a visibilidade de um campo fica escrita no código da tela, a obrigatoriedade na camada de serviço, a restrição de departamento em um filtro isolado, a descrição na documentação da API e a instrução do assistente em um texto separado. Quando uma regra muda, alguma camada fica para trás (**descompasso estrutural**).
- **Na Plataforma Praxis:** o servidor descreve a estrutura, os rótulos, os relacionamentos, os filtros, os cálculos e as permissões **uma única vez**. O cliente web e o assistente leem `/schemas/filtered`, `/schemas/catalog`, `/schemas/domain` e `/capabilities`.
- **Fechado por padrão na execução:** indicações visuais ajudam a interface a esconder ou bloquear botões, mas o servidor **sempre reavalia** acesso, escopo de linhas, ordenação, versão (`ETag` / `If-Match`) e regras antes de gravar qualquer dado.

> **Nota do apresentador:** Reforce uma frase simples para qualquer engenheiro: *"Dica de interface nunca substitui segurança no servidor."* O cliente fica mais inteligente porque recebe o contrato completo do recurso, mas quem manda na execução e na segurança continua sendo o servidor.

---

## Slide 5 · Módulo 2 (Núcleo de recursos): A escada de controladores base — escolha o poder exato do recurso `[Executivo]`

Na Praxis, você não escreve dezenas de métodos repetitivos em cada controlador. Você escolhe **qual degrau da hierarquia base** representa melhor o ciclo de vida daquela entidade:

```mermaid
flowchart TB
    subgraph base["Núcleo de leitura, descoberta e estatísticas (32 rotas)"]
        Q["AbstractResourceQueryController (32)"]
    end
    subgraph ro_zone["Zona somente leitura e comandos"]
        RO["AbstractReadOnlyResourceController (32)"]
        CMD["AbstractCollectionCommandResourceController"]
    end
    subgraph rw_zone["Zona de escrita progressiva"]
        CR["AbstractCreateResourceController (33)<br/>+ POST /"]
        CU["AbstractCreateUpdateResourceController (34)<br/>+ PUT /{id}"]
        UD["AbstractUnitDeleteResourceController (35)<br/>+ DELETE /{id}"]
        RC["AbstractResourceController (36)<br/>+ DELETE /batch"]
    end
    subgraph corp_zone["Zona corporativa avançada"]
        DD["AbstractDuplicateDraftResourceController (37)<br/>+ POST /{id}/duplicate-draft"]
        BG["AbstractBulkGovernedResourceController (45)<br/>+ 9 rotas de lote em 2 fases"]
        BGD["AbstractBulkGovernedDuplicateDraftResourceController (46)<br/>Ciclo completo do recurso + lote em 2 fases + rascunho"]
    end
    Q --> RO & CMD
    Q --> CR --> CU --> UD --> RC
    RC --> DD & BG
    BG --> BGD
```

- **`AbstractCollectionCommandResourceController`:** opção enxuta voltada para coleções guiadas exclusivamente por comandos de negócio (`GET /actions`, `GET /capabilities` e ações `@WorkflowAction`), sem expor criação ou exclusão genérica.
- **Princípio de menor privilégio:** se um recurso representa histórico contábil ou auditoria, estenda `AbstractReadOnlyResourceController` — as rotas de escrita sequer existem no servidor.

> **Nota do apresentador:** Mostre aos engenheiros como essa escada evita um erro comum: dar `DELETE` e `PUT` irrestritos para entidades que só deveriam aceitar leitura, inclusão imutável ou comandos de transição de estado.

---

## Slide 6 · Módulo 2 (Núcleo de recursos): Inventário completo — as 46 rotas HTTP herdadas automaticamente `[Executivo]`

Ao estender `AbstractBulkGovernedDuplicateDraftResourceController`, seu recurso entrega **46 rotas padronizadas**, documentadas em OpenAPI e ligadas ao esquema de tela:

| Família funcional | Quant. | Rotas HTTP herdadas automaticamente | Para que serve no dia a dia |
| :--- | :---: | :--- | :--- |
| **1. Leitura, paginação e localização** | **6** | `POST /filter`, `POST /filter/cursor`, `POST /locate`, `GET /all`, `GET /by-ids`, `GET /{id}` *(com `ETag`)* | Filtrar em grade paginada, rolar grandes volumes sem perder posição, descobrir em qual página um registro está e abrir detalhe com versão |
| **2. Opções e relacionamentos** | **5** | `POST /options/filter`, `GET /options/by-ids`, `POST /option-sources/{sourceKey}/options/filter`, `GET` e `POST /option-sources/{sourceKey}/options/by-ids` | Alimentar caixas de seleção e modais de pesquisa com texto, código, situação e recarga rápida de itens já escolhidos |
| **3. Descoberta e capacidades** | **7** | `GET /{id}/surfaces`, `GET /{id}/surfaces/{surfaceId}/summary`, `GET /{id}/actions`, `GET /actions`, `GET /capabilities`, `GET /{id}/capabilities`, `GET /schemas` | Informar à tela e à IA quais abas, formulários parciais, ações e botões estão disponíveis para aquele usuário e registro |
| **4. Estatísticas e inteligência** | **13** | `GET /stats/capabilities`, `POST /stats/group-by`, `timeseries`, `distribution`, `comparison`, `inference`, `anomalies`, `simulation`, `simulation/jobs`, `counterfactual`, `counterfactual/jobs`, `GET /stats/recipes`, `POST /stats/recipes/{recipeId}` | Gerar gráficos, séries históricas, receitas gerenciais travadas e análises estatísticas avançadas (somente nos módulos habilitados) |
| **5. Exportação governada** | **1** | `POST /export` | Exportar `CSV`, `JSON` ou `XLSX` respeitando filtros, seleção, lista de colunas permitidas e limites de segurança |
| **6. Escrita e exclusão** | **4** | `POST /`, `PUT /{id}`, `DELETE /{id}`, `DELETE /batch` | Criar, atualizar com conferência de versão (`If-Match`) e excluir unitariamente ou em seleção controlada |
| **7. Copiar como rascunho** | **1** | `POST /{id}/duplicate-draft` | Preparar um rascunho pronto com base em registro existente, limpando identificadores únicos antes de salvar |
| **8. Operações em lote (2 fases)** | **9** | `POST /bulk/update/evaluation`, `POST /bulk/update`, `POST /bulk/update-items/evaluation`, `POST /bulk/update-items`, `GET /bulk/proposals/{proposalId}`, `.../results`, `GET /bulk/executions/{executionId}`, `.../results`, `POST /bulk/executions/{executionId}/cancel` | Simular prévia por filtro ou planilha, reter proposta com trava de versão, confirmar em lote, consultar recibos e cancelar |

- **Mais 4 rotas globais do `praxis-metadata-starter`:** `GET /schemas/filtered` (esquema estrutural por operação), `GET /schemas/catalog` (catálogo de recursos), `GET /schemas/domain` (mapa semântico do negócio) e `GET /praxis/cockpit` (painel visual de inspeção).

> **Nota do apresentador:** Este slide responde diretamente à pergunta *"o que eu ganho de graça ao adotar a Praxis?"*. Um único controlador enxuto já nasce com leitura avançada, visão 360°, cópia em rascunho, exportação, capacidades ao vivo, lote em duas fases e base estatística — tudo optativo por anotação ou configuração de serviço.

---

## Slide 7 · Módulo 2 (Núcleo de recursos): Na prática — seu primeiro recurso completo (controlador, serviço e repositório)

Para colocar um recurso corporativo completo em funcionamento, o time escreve apenas o que pertence ao seu negócio:

```java
@ApiResource(
    value = ApiPaths.EMPLOYEES,
    resourceKey = "workforce.employees",
    identity = @ResourceIdentity(
        keyField = "id", titleField = "fullName", subtitleField = "roleTitle",
        metadataFields = {"employeeCode", "departmentName", "status"}
    ),
    quickFilters = {
        @QuickFilter(id = "active", label = "Ativos", icon = "verified_user", tone = QuickFilterTone.POSITIVE,
                     criteria = {@FilterCriterion(field = "active", bool = {true})})
    }
)
public class EmployeeController extends AbstractBulkGovernedDuplicateDraftResourceController<
        EmployeeResponseDTO, Long, EmployeeFilterDTO, EmployeeCreateDTO, EmployeeUpdateDTO, EmployeeDuplicateDraftDTO> {
    private final EmployeeService service;
    @Override protected EmployeeService getService() { return service; }
}
```

### Principais pontos de extensão prontos no serviço (`AbstractBaseResourceService` e `AbstractBaseQueryResourceService`)

| Momento do ciclo | Métodos que você sobrescreve quando precisar | Para que usar |
| :--- | :--- | :--- |
| **Mapeamento e identidade** | `getResourceMapper()`, `getEntityClass()`, `getDefaultSort()`, `getDatasetVersion()` | Ligar entidade JPA aos DTOs e definir ordenação inicial |
| **Regras de gravação** | `validateCreate()`, `validateUpdate()`, `validateDelete()`, `beforeCreate()`, `afterUpdate()` | Validar invariantes de domínio e ajustar campos derivados na gravação |
| **Enriquecimento e visualização** | `enrichResponses()`, `hydrateScopedResourceReferences()`, `computeOptionLabel()` | Preencher campos calculados na leitura e formatar rótulos de opções |
| **Segurança de acesso** | `resolveResourceFilterAccessScope()`, `assertEntityAccessAllowed()` | Restringir consultas e aberturas ao departamento/empresa do usuário |
| **Rascunho e versão** | `duplicateDraftFromEntity()`, `executeVersionedMutation()`, `applyVersionedPatch()` | Preparar cópia segura e gravar alterações parciais com `If-Match` |
| **Exportação e indicadores** | `exportFields()`, `maxExportRows()`, `getStatsFieldRegistry()`, `getStatsSupportConfig()` | Liberar colunas exportáveis, tetos e dimensões/métricas estatísticas |

> **Nota do apresentador:** Mostre que `BaseResourceRepository<Employee, Long>` estende `JpaRepository` e `JpaSpecificationExecutor` sem exigir código extra. Toda a engenharia de paginação, consultas dinâmicas, versões e lotes já está testada na base.

---

## Slide 8 · Módulo 2 (Núcleo de recursos): Separação de DTOs e desenho automático de telas (`@Schema`, `@UISchema` e anotações tipadas)

Em vez de criar um único objeto gigante para tudo, cada operação ganha um contrato próprio e seguro:

1. **5 papéis claros de DTO:** `ResponseDTO` (leitura completa, visão 360° e tabela), `CreateDTO` (inclusão), `UpdateDTO` (edição), `FilterDTO` (pesquisa) e `DuplicateDraftDTO` (rascunho copiado).
2. **Cobertura de 100% do domínio sem poluir a tabela:** mantenha todas as colunas de negócio acessíveis no formulário/ficha, mas marque `tableHidden = true` nos campos secundários para deixar **entre 5 e 10 colunas** limpas na tabela principal.
3. **Sem strings soltas:** use `optionItems = {@UiOption(...)}` ou `optionEnum`, além das anotações tipadas `@UiFormat`, `@UiRange`, `@UiPresentation`, `@UiDateRange`, `@UiInlineOverlay`, `@TableView` e `@FormLayout`.

```java
@TableView(columns = {"employeeCode", "fullName", "departmentName", "status", "occupancyRate"})
@FormLayout(mode = FormLayoutMode.TABS, sections = {
    @FormLayoutSection(id = "identity", title = "Identificação", groups = {"identificacao"}),
    @FormLayoutSection(id = "contract", title = "Lotação e Contrato", groups = {"lotacao", "remuneracao"})
})
public class EmployeeResponseDTO {

  @Schema(description = "Situação funcional corrente do colaborador no vínculo ativo.")
  @UISchema(label = "Situação", preset = UISchemaPreset.ENTERPRISE_STATUS,
            optionEnum = EmploymentStatus.class, group = "identificacao",
            order = 10, quickViewVisible = true, quickViewOrder = 1)
  private EmploymentStatus status;

  @Schema(description = "Salário contratual mensal vigente usado como base para proventos.")
  @UISchema(label = "Salário base", type = FieldDataType.NUMBER,
            controlType = FieldControlType.CURRENCY_INPUT,
            numericFormat = NumericFormat.CURRENCY, group = "remuneracao", order = 20)
  @UiFormat(currency = "BRL", decimalPlaces = 2)
  private BigDecimal baseSalary;
}
```

- **Capacidade embarcada:** **79** tipos de controle em `FieldControlType` (incluindo **28** variações `INLINE_*` para edição na linha da tabela), **18** modelos visuais prontos em `UISchemaPreset` e regras de exibição tipadas diretamente nas propriedades.

> **Nota do apresentador:** Chame atenção para a regra de redação: `@Schema(description = ...)` explica a semântica de negócio em uma frase completa (consumida pelo catálogo e por agentes de IA); `@UISchema(label = ...)` é um rótulo curto de tela (1 a 4 palavras). Nunca misturar os dois.

---

<a id="slide-9"></a>
## Slide 9 · Módulo 3 (Operação corporativa): Pesquisa corporativa densa, busca ampla e ordenação protegida

Sistemas reais precisam pesquisar por múltiplos ângulos sem obrigar o usuário a abrir dez caixas diferentes nem arriscar erros de SQL:

### 1. Matriz de pesquisa (`@Filterable` com 27 operações)
- **Caixa de busca única (`relations`):** um único campo `searchTerm` busca em paralelo (`OR`) por nome, sobrenome, documento, nome do setor ou nome do cargo:
  `@Filterable(operation = FilterOperation.LIKE, relations = {"fullName", "taxId", "department.name", "position.title"})`.
- **Datas sem quebrar índices de banco:** intervalos e comparações de `LocalDate` / `LocalDateTime` geram predicados contínuos que preservam o uso de índices do banco relacional (`BETWEEN`, `GREATER_OR_EQUAL`, `LESS_OR_EQUAL`, `IN_LAST_DAYS`, `IN_NEXT_DAYS`, `ON_DATE`).
- **Vigência e coleções relacionadas:** `EFFECTIVE_ON_DATE` avalia início/fim de validade na data informada; `SIZE_GT` / `SIZE_EQ` / `EXISTS` filtram coleções filhas (`1:N`) como dependentes ou anexos; `IS_NULL` / `IS_NOT_NULL` apoiam auditoria de cadastros incompletos.
- **Filtros rápidos na barra superior:** `@QuickFilter` com critérios tipados `@FilterCriterion` (validados contra o `FilterDTO` durante os testes).

### 2. Paginação moderna e ordenação fechada (`ResourceSortRegistry`)
- **Paginação por cursor (`POST /filter/cursor`) e localização (`POST /locate`):** evita que a inserção de um registro faça a página seguinte repetir linhas e permite pular direto para a página onde um registro específico está.
- **Ordenação protegida em 7 níveis de prioridade:** `ResourceSortRegistry` verifica cada campo pedido no parâmetro `sort` contra propriedades liberadas (incluindo `LEFT JOIN` para campos como `department.name`). Qualquer tentativa de ordenar por propriedade inexistente ou proibida retorna **`HTTP 400 INVALID_SORT_FIELD`** — nunca vaza erro interno de banco.

> **Nota do apresentador:** Mostre que você também pode rodar `FilterableIndexAdvisor.toPostgresDdl()` nos testes para gerar automaticamente sugestões de `CREATE INDEX` alinhadas aos filtros declarados no `FilterDTO`.

---

<a id="slide-10"></a>
## Slide 10 · Módulo 3 (Operação corporativa): Pesquisas de relacionamento e visão 360° (cartão de visualização rápida)

```mermaid
flowchart LR
    subgraph nav["Fronteira do navegador"]
        field["Campo de pesquisa em cascata"]
        drawer["Cartão rápido 360° e abas filhas"]
    end
    subgraph srv["Fronteira do servidor"]
        opt["OptionSourceDescriptor + LookupSelectionPolicy<br/>(dependsOn · allowRetainInvalidExistingValue)"]
        surf["@ResourceIdentity + @ResourceReference + @UiSurface<br/>(assertItemAccessible + relatedChildResourceKey)"]
    end
    field -->|"1. POST /option-sources/{k}/options/filter"| opt
    field -->|"2. GET .../options/by-ids (item legado)"| opt
    drawer -->|"3. GET /{id}/surfaces/{s}/summary"| surf
    drawer -->|"4. Coleção mestre-detalhe"| surf
```

### Por que caixas de seleção comuns falham em sistemas corporativos?
Carregar 10.000 cargos ou clientes em uma lista simples trava o navegador. Além disso, muitas vezes um registro antigo aponta para um departamento hoje inativo — você precisa **manter o valor histórico visível**, mas **impedir novas seleções desse item inativo**.

### Como a Praxis resolve com `OptionSourceDescriptor` e `EntityLookupDescriptor`
- **Contrato completo de pesquisa:** além do rótulo (`@OptionLabel`), a fonte publica código (`codePropertyPath`), descrições complementares (`descriptionPropertyPaths`), situação (`statusPropertyPath`), estratégia de ordenação (`LookupFilteringDescriptor`) e janela de detalhe.
- **Política de seleção inteligente (`LookupSelectionPolicy`):** bloqueia novos vínculos com itens inativos ou suspensos (`allowedStatuses` / `blockedStatuses`), exibe motivo amigável ao usuário e mantém valores legados na edição (`allowRetainInvalidExistingValue = true`).
- **Filtros em cascata e recarga exata:** `dependsOn` + `dependencyFilterMap` restringem automaticamente a lista de cargos ao departamento selecionado; na abertura da ficha, `by-ids` recarrega exatamente os itens salvos mesmo que estejam fora da primeira página.

### Visão 360° conectando toda a aplicação
- **`@ResourceIdentity`:** define chave (`keyField`), título (`titleField`), subtítulo (`subtitleField`) e até 3 destaques executivos (`metadataFields`).
- **`@ResourceReference`:** transforma qualquer célula de chave estrangeira na tabela (ex.: nome do departamento ou gerente) em um gatilho para abrir o cartão 360° daquele registro relacionado sem sair da tela atual.
- **`@UiSurface`:** organiza abas de detalhe (`READ_PROJECTION`, `VIEW`) e coleções filhas mestre-detalhe (`relatedChildResourceKey`) com verificação leve de acesso (`assertItemAccessible(id)`).

> **Nota do apresentador:** Quando o usuário passa o mouse ou clica no nome de um colaborador ou departamento na grade e abre imediatamente um cartão lateral completo com situação, lotação e abas relacionadas, essa experiência toda nasce de `@ResourceIdentity` + `@ResourceReference` + `@UiSurface`.

---

<a id="slide-11"></a>
## Slide 11 · Módulo 3 (Operação corporativa): Copiar como rascunho e alterações parciais especializadas

Duas situações cotidianas que costumam gerar código improvisado no frontend e gambiarras no backend são resolvidas por contrato nativo:

### 1. Copiar um registro como rascunho (`POST /{id}/duplicate-draft`)
- **Problema real:** um analista quer cadastrar um novo contrato ou colaborador muito parecido com outro já existente, revisando os campos antes de salvar. Se o sistema apenas clonar no navegador, acaba copiando matrícula, protocolo único, datas de aprovação ou campos protegidos.
- **Como usar na Praxis:**
  1. Estenda `AbstractDuplicateDraftResourceController` (ou `AbstractBulkGovernedDuplicateDraftResourceController`).
  2. Crie um `EmployeeDuplicateDraftDTO` dedicado e marque atributos que **jamais devem ser reaproveitados** com **`@DraftCleared`** (matrícula, número de protocolo, situação aprovada, data de encerramento).
  3. O servidor devolve o rascunho higienizado (sem gravar nada no banco ainda), a tela abre o formulário preenchido e o usuário só salva depois de conferir.

### 2. Alterações parciais especializadas (`@ResourceIntent` + `PATCH`)
- **Problema real:** em uma ficha com 60 campos, o setor de benefícios quer alterar apenas os dados bancários, ou o RH quer alterar apenas o centro de custo — sem reenviar dados pessoais nem liberar edição do salário no mesmo formulário.
- **Como usar na Praxis:**
  1. Declare uma superfície parcial (`@UiSurface(kind = SurfaceKind.PARTIAL_FORM)`) e um método **`PATCH`** anotado com **`@ResourceIntent`** recebendo um DTO pequeno e específico (ex.: `EmployeeBankAccountPatchDTO`).
  2. No serviço, execute com `applyVersionedPatch()` — garantindo checagem de versão (`If-Match`), validação apenas daquele subconjunto e registro claro na auditoria de intenção.

> **Nota do apresentador:** Ressalte a diferença prática: usar um `UpdateDTO` genérico de 50 campos para trocar um único telefone ou conta bancária enfraquece validações e permissões; `@ResourceIntent` deixa explícito para pessoas, telas e IA *o que* está sendo alterado.

---

<a id="slide-12"></a>
## Slide 12 · Módulo 3 (Operação corporativa): Ciclo de vida, ações de fluxo de trabalho e capacidades ao vivo

```mermaid
flowchart LR
    subgraph cli["Cliente (tela / IA)"]
        req["Solicita capacidades e dispara comando<br/>(If-Match ETag + Idempotency-Key)"]
    end
    subgraph srv["Fronteira do servidor"]
        st["@ResourceState + /capabilities<br/>(allowed = true/false + motivo)"]
        act["@WorkflowAction + VersionedService<br/>+ GovernedResourceCommandExecutor"]
    end
    subgraph data["Perímetro transacional"]
        db["Banco + @Version"]
        idem["Registro de idempotência"]
    end
    cli -->|"1. Consulta estado"| st
    cli -->|"2. POST /{id}/actions/{cmd}"| act
    act -->|"3. Confere ETag"| db
    act -->|"4. Evita duplicidade"| idem
```

### Por que ações de negócio não devem ser disfarçadas de `PUT` genérico?
"Aprovar admissão", "suspender contrato" ou "encerrar vínculo" têm pré-condições, exigem justificativa, disparam efeitos colaterais e dependem do estado atual do registro.

### Como modelar fluxos reais na Praxis
- **`@ResourceState` + `ResourceStateSnapshotProvider`:** lê a situação atual do registro e calcula quais regras estão satisfeitas naquele momento.
- **`@WorkflowAction` (escopo de item ou coleção):** declara explicitamente comandos como `POST /employees/{id}/actions/suspend`, informando contrato de entrada (ex.: motivo e data de efeito) e finalidade legal.
- **Concorrência otimista (`ETag` + `If-Match`) e idempotência (`Idempotency-Key`):**
  - `VersionedCreateUpdateResourceService` impede que o Usuário B sobrescreva silenciosamente uma alteração feita segundos antes pelo Usuário A (retornando conflito HTTP `409`/`412`).
  - `GovernedResourceCommandExecutor` garante que um clique duplo ou reenvio de rede com a mesma `Idempotency-Key` não aprove nem fature duas vezes.
- **Descoberta ao vivo (`/capabilities`, `/actions` e links `_links`):** antes de renderizar a barra de ações, a tela e o agente consultam `GET /{id}/capabilities`. Se uma ação estiver bloqueada (ex.: *"Registro já está suspenso"*), o servidor devolve **`allowed = false`** com motivo legível — e se alguém chamar a rota diretamente, o servidor bloqueia da mesma forma.

```java
@WorkflowAction(
    id = "suspend", title = "Suspender vínculo", icon = "pause_circle",
    scope = ActionScope.ITEM, legalPurpose = LegalTreatmentPurpose.HUMAN_RESOURCES_ADMINISTRATION
)
@PostMapping("/{id}/actions/suspend")
public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> suspend(@PathVariable Long id, @RequestBody SuspendRequestDTO body) { ... }
```

> **Nota do apresentador:** Arquitetos sempre perguntam a fronteira exata: mudança cadastral isolada (como trocar endereço ou banco) vai em `@ResourceIntent` (`PATCH`); transição com regra de estado, alçada ou efeito em outros módulos vai em `@WorkflowAction`.

---

<a id="slide-13"></a>
## Slide 13 · Módulo 3 (Operação corporativa): Reatividade durante o preenchimento (`@ReactiveDetermination`)

Formulários corporativos reais não validam apenas na hora do clique em "Salvar": enquanto o usuário digita, os campos conversam entre si.

### O que a plataforma resolve nativamente
- **Cálculos imediatos:** ao escolher cargo, jornada e data-base, o servidor devolve a faixa salarial prevista, carga horária semanal e data limite de experiência.
- **Preenchimento assistido:** ao informar um código postal ou CNPJ, traz endereço e dados básicos já normalizados.
- **Avaliação de elegibilidade:** antes mesmo de submeter o formulário, o usuário recebe o aviso de compatibilidade ou impedimento.

### Como funciona `@ReactiveDetermination` no contrato
- **Entradas, saídas e gatilhos declarados:** a anotação define exatamente quais campos observam mudanças (`inputs`), quais campos são preenchidos/atualizados (`outputs`), em quais modos do formulário dispara (`CREATE`, `EDIT`) e quando roda.
- **Execução ordenada (`A → B → C`) sem corrida de rede:** se o campo `A` determina `B` e `B` determina `C`, a plataforma executa na ordem certa; se o usuário digitar mais rápido que a rede, respostas antigas atrasadas são descartadas automaticamente.
- **Proveniência clara no campo:** a interface distingue o valor **digitado manualmente pelo usuário** do valor **sugerido/calculado pelo servidor**, preservando edições manuais conscientes quando permitido.

> **Nota do apresentador:** O grande ganho arquitetural aqui é retirar contas e buscas complexas de código solto no navegador: a regra reativa continua no servidor (ou em metadado governado), testável em Java e disponível também para fluxos automáticos.

---

<a id="slide-14"></a>
## Slide 14 · Módulo 3 (Operação corporativa): Exportação segura de planilhas, micro-gráficos e memória de cálculo

Três recursos que fazem diferença imediata na percepção de qualidade de qualquer sistema empresarial:

| Capacidade | Como declarar e usar | Benefício concreto em produção |
| :--- | :--- | :--- |
| **Exportação governada** (`POST /export`) | Sobrescreva `exportFields()` e `maxExportRows(format)` no serviço. Aceita `CSV`, `JSON` e `XLSX` sobre o filtro atual, seleção ou página inteira. | Lista fechada de colunas permitidas (respeita LGPD e mascaramento), cabeçalhos de auditoria (`X-Export-*`), limite de linhas protegido no servidor e **neutralização automática contra injeção de fórmulas maliciosas em planilhas** (`=`, `+`, `-`, `@`). |
| **Micro-gráficos na tabela** (`@MicroVisualization` + `@Threshold`) | Anote colunas numéricas do `ResponseDTO` com `kind` (`BULLET`, `RADIAL`, `HARVEY_BALL`, `STACKED_BAR`, `COMPARISON`, `DELTA`, `PROCESS_FLOW`), faixas de alerta e expressões (`valueExpr`, `targetExpr`, `totalExpr`). | Transforma números secos em leitura visual imediata de metas, ocupação e variação diretamente nas células da grade, com faixas coloridas padronizadas. |
| **Memória de cálculo explicável** (`@CalculationMemory` + `@CalculationTrail`) | Declare no `ResponseDTO` as trilhas de formação do valor (valor-base, acréscimos e deduções em expressões auditáveis, publicadas apenas em leitura `schemaType = response`). | Em folhas, tributos, comissões ou limites orçamentários, o usuário clica no valor e enxerga o **passo a passo em cascata** de como aquele número foi calculado. |

- **Verificação automática:** `PraxisExpressionStaticValidator` valida estaticamente todas as expressões de `@MicroVisualization` e `@CalculationMemory` nos testes unitários, impedindo parcelas duplicadas ou nomes de campos inválidos.

> **Nota do apresentador:** Em sistemas financeiros e de recursos humanos, "como você chegou nesse valor?" é a pergunta número um dos usuários. `@CalculationMemory` responde a essa pergunta por construção do próprio DTO.

---

<a id="slide-15"></a>
## Slide 15 · Módulo 4 (Lote, regras e LGPD): Operações em lote governadas em 2 fases (por que e como usar) `[Executivo]`

### Por que atualização em massa ingênua causa incidentes graves?
Rodar um laço simples atualizando 500 registros de uma vez trava tabelas no banco, ignora alterações feitas por outros usuários segundos antes, aplica validações parciais pela metade e não oferece botão seguro de desfazer ou acompanhar progresso.

### Os 3 modos nativos de operação em lote da Praxis
1. **`UNIFORM_UPDATE` (padronização coletiva):** aplica o mesmo conjunto de novos valores (ex.: trocar departamento ou turno) sobre uma lista explícita de identificadores ou sobre **todos os registros de um filtro** (`FilterDTO`).
2. **`PER_ITEM_UPDATE` (revisão item a item em grade):** recebe alterações diferentes por linha (como ajustar telefones, limites ou datas individuais em uma planilha conferida na tela).
3. **`DOMAIN_COMMAND` (ato coletivo de negócio):** executa uma `@WorkflowAction(scope = ActionScope.COLLECTION)` (ex.: homologar ou reajustar um grupo) com regras completas de elegibilidade.

```mermaid
sequenceDiagram
    box Fronteira do cliente
        participant UI as "Tela Angular / agente"
    end
    box Fronteira transacional do servidor
        participant Ctrl as "Controlador em lote"
        participant Guard as "BulkAuthorizationGuard + banco"
    end
    UI->>Ctrl: "Fase 1: POST /bulk/update/evaluation (prévia sem gravar)"
    Ctrl->>Guard: "Valida permissão linha a linha, @BulkEditable e @BulkResourceOperations"
    Guard-->>UI: "Proposta imutável (proposalId) + versões ETag + elegíveis x bloqueados"
    UI->>Ctrl: "Fase 2: POST /bulk/update (com Idempotency-Key)"
    Ctrl->>Guard: "Revalida versões ETag e aplica lote em execuções auditadas"
    UI->>Ctrl: "GET /bulk/executions/{id}/results (ou POST .../cancel)"
```

- **Travas de proteção no DTO:** `@BulkEditable` marca apenas os campos seguros para lote; `@BulkResourceOperations` protege campos sensíveis contra edição acidental (os validadores falham o teste se houver conflito entre os dois).

> **Nota do apresentador:** Destaque o valor para auditoria corporativa: entre a Fase 1 (prévia) e a Fase 2 (confirmação), o usuário ou gestor enxerga **quantos registros serão alterados e quais foram rejeitados com o motivo exato**, antes de qualquer escrita acontecer.

---

## Slide 16 · Módulo 4 (Lote, regras e LGPD): Catálogo semântico de domínio e árvore de fatos (`/schemas/domain`)

Quando uma empresa possui dezenas de módulos, não basta cada rota isolada explicar os próprios campos: arquitetos, analistas e assistentes precisam enxergar **como o negócio inteiro se conecta**.

### O que o ponto de entrada `/schemas/domain` publica automaticamente
- **Grafo de entidades e relacionamentos:** ligações entre colaboradores, lotações, cargos, centros de custo, folhas e contratos em formato legível por máquina.
- **Fatos mensuráveis (`@ResourceFact`):** declara métricas e indicadores oficiais com rótulo claro e unidade semântica — evitando que dois relatórios calculem o mesmo indicador com fórmulas diferentes.
- **Linhagem e produtos de dados (`@DomainLineage`):** rastreia de qual entidade, visão ou sistema cada campo e indicador se origina.

### Árvore de fatos em 5 raízes (`PraxisFactTreeBuilder`)
- Constrói automaticamente uma estrutura padronizada em **5 raízes semânticas** (sujeito principal, contexto organizacional, parâmetros temporais, agregações/indicadores e ambiente de execução) que alimenta diretamente o motor de regras determinístico — sem precisar escrever adaptadores manuais para cada regra nova.

> **Nota do apresentador:** Explique de forma simples: `/schemas/filtered` descreve *uma tela/recurso específico*; `/schemas/domain` entrega o *mapa oficial do negócio inteiro* para catalogação, governança de dados e fundamentação segura de agentes de IA.

---

<a id="slide-17"></a>
## Slide 17 · Módulo 4 (Lote, regras e LGPD): Motor determinístico de regras (`praxis-rules-engine`) e `Praxis Policy Studio` `[Executivo]`

### Por que separar regras de negócio mutáveis do código Java compilado?
Alíquotas, limites de alçada, faixas progressivas, prazos legais e critérios de elegibilidade mudam com frequência. Embuti-los em `if/else` exige recompilar o sistema inteiro; usar linguagens de script abertas traz risco de segurança e resultados imprevisíveis.

### Como o `praxis-rules-engine` garante exatidão e segurança
- **Baseado em `JSON Logic` determinístico:** as mesmas regras rodam com resultado idêntico no servidor Java e, quando aplicável à experiência de tela, no navegador Angular.
- **Composição em grafo sem laços:** permite combinar conjuntos de regras reutilizáveis em sequência previsível, com orçamento rígido de profundidade e operações para evitar travamentos.
- **Cinco estados explícitos de decisão:** em vez de apenas verdadeiro/falso, diferencia decisão aprovada, negada, não aplicável, dependente de entrada faltante ou bloqueada por erro — sempre avaliando sobre dados reais íntegros (antes do mascaramento visual).
- **Calculadores de faixas em `BigDecimal`:** tabelas progressivas e faixas numéricas operam com precisão decimal exata (zero erro de arredondamento binário).
- **`Praxis Policy Studio` (`praxis-policy-studio`):** estação visual onde especialistas editam regras e políticas, rodam simulações com casos reais de teste antes da publicação e passam por aprovação em quatro olhos (quem cria não é quem publica).

> **Nota do apresentador:** Reforce o papel de cada peça: código Java cuida de transações, persistência e integração; regras voláteis de elegibilidade e cálculo vivem versionadas, simuláveis e auditáveis no motor de regras.

---

<a id="slide-18"></a>
## Slide 18 · Módulo 4 (Lote, regras e LGPD): Autorização fechada por padrão, escopo de linhas e LGPD (`praxis-authz-*`) `[Executivo]`

```mermaid
flowchart LR
    subgraph pep["Fronteira de decisão (15 etapas + OPA/Rego v1)"]
        p1["1. Bloqueio pré-gravação<br/>(FIELD_WRITE)"]
        p2["2. Escopo de linhas SQL<br/>(DataScopePlan)"]
        p4["4. 7 máscaras LGPD + _fieldAccess"]
    end
    subgraph db["Perímetro de dados"]
        sql["Banco relacional (WHERE + RLS)"]
    end
    subgraph rules["Motor sobre estado íntegro"]
        r3["3. Regras de negócio<br/>(dados antes do mascaramento)"]
    end
    p1 --> p2 --> sql --> r3 --> p4
```

Em aplicações corporativas, segurança e proteção de dados pessoais (LGPD) não podem depender de o programador lembrar de colocar um `if` em cada consulta.

### 1. Classificação já no DTO (`@DomainGovernance` e `@DomainLineage`)
- **10 modelos prontos em `DomainGovernancePreset`:** identifica dados pessoais, sensíveis, financeiros, salariais, de saúde ou públicos diretamente nas propriedades do DTO.
- **17 finalidades legais (`LegalTreatmentPurpose`):** explicita para qual finalidade legítima um campo, ação ou superfície trata o dado (execução de contrato, obrigação legal, auditoria, gestão operacional).

### 2. Aplicação em 15 etapas com `OPA / Rego v1` (`praxis-authz-starter`)
- **Descoberta automática pelas anotações do starter:** o módulo de autorização lê os próprios contratos publicados pelo `praxis-metadata-starter`, sem exigir um segundo arquivo gigante de configuração paralela.
- **Filtro de linhas direto no banco (`ResourceFilterAccessScope` / `DataScopePlan`):** se um gerente só pode ver colaboradores da sua regional, a restrição entra no `WHERE` do SQL antes de os dados irem para a memória — protegendo paginação, totalizadores, exportações e estatísticas.
- **Proteção por campo (`_fieldAccess`) e 7 estratégias de mascaramento:** antes de serializar a resposta ou gravar um `POST`/`PUT`/`PATCH`, o sistema bloqueia alterações em campos proibidos e aplica mascaramento (ocultação total, parcial, faixa ou resumo) conforme o perfil e a finalidade, informando na resposta `_fieldAccess` o que a tela deve mostrar como oculto ou somente leitura.

> **Nota do apresentador:** Este ponto costuma ser decisivo para times de segurança da informação: além do controle por rota e botão, a Praxis garante **filtro relacional no SQL** e **mascaramento por finalidade legal** de maneira uniforme em leitura, exportação e IA.

---

## Slide 19 · Módulo 5 (Ecossistema e inteligência): Arquitetura completa — os 7 planos da Plataforma Praxis `[Executivo]`

Embora o **`praxis-metadata-starter` funcione de forma independente** em qualquer projeto Spring Boot, ele é o alicerce de uma arquitetura modular de **7 planos integrados e opcionais**:

```mermaid
flowchart TB
    subgraph cli["Fronteira do usuário (navegador)"]
        p7["Plano 7 · @praxisui/* (22 pacotes Angular) + Praxis Cockpit"]
        p6["Plano 6 · Praxis Policy Studio (autoria e simulação 4-olhos)"]
    end
    subgraph app["Fronteira da aplicação corporativa (Java 21 / Spring Boot 3.5)"]
        p1["Plano 1 · praxis-metadata-starter<br/>Controladores base, x-ui, /schemas/*, lote, exportação"]
        p3["Plano 3 · praxis-rules-engine<br/>JSON Logic + BigDecimal"]
        p4["Plano 4 · praxis-authz-* + OPA/Rego<br/>15 etapas + escopo de dados + 7 máscaras"]
    end
    subgraph ctrl["Fronteira de controle e IA"]
        p5["Plano 5 · praxis-config-starter<br/>ui_user_config, MCP, barreira LGPD"]
        llm["Provedor LLM externo (sem dados pessoais)"]
    end
    subgraph intel["Fronteira estatística isolada"]
        p2j["Plano 2 (JVM) · praxis-intelligence-starter<br/>HMAC-SHA256 + BigDecimal + k-anonimato"]
        p2p["Plano 2 (Python) · praxis-intelligence-python<br/>Sem estado (Polars / SciPy / Statsmodels)"]
    end
    subgraph data["Fronteira de dados persistentes"]
        pg["PostgreSQL transacional + RLS · Configurações e auditoria"]
    end
    p7 --> p1
    p6 --> p5
    p1 <--> p3 & p4 & p5
    p5 <--> llm
    p1 --> p2j <-->|"ndjson+gzip · sem dados pessoais"| p2p
    p1 & p4 & p5 --> pg
```

| Plano | Repositórios / projetos canônicos | Responsabilidade na arquitetura |
| :--- | :--- | :--- |
| **Plano 1 — Semântica e contratos** | **`praxis-metadata-starter`** *(público)* | Base de controladores/serviços, OpenAPI + `x-ui`, `/schemas/*`, filtros, ordenação, pesquisas, lote em 2 fases, exportação, rascunho e painel `/praxis/cockpit`. |
| **Plano 2 — Inteligência estatística** | `praxis-intelligence-contracts` · `starter` · `python` | Inferência calibrada, detecção de anomalias, simulações estocásticas conferidas em `BigDecimal` e sugestões contrafactuais sem expor dados pessoais. |
| **Plano 3 — Motor de regras** | `praxis-rules-engine` | Avaliação determinística em `JSON Logic`, grafos de regras sem laços, cinco estados de decisão e tabelas paramétricas em `BigDecimal`. |
| **Plano 4 — Autorização e LGPD** | `praxis-authz-contracts` · `enforcement-core` · `opa` · `starter` | Barreira em 15 etapas com `OPA / Rego v1`, filtro de linhas no banco de dados, bloqueio pré-gravação e 7 níveis de mascaramento. |
| **Plano 5 — Controle e agente IA** | `praxis-config-contracts` · `praxis-config-starter` | Persistência governada de layouts/preferências (`ETag`), aprovações em 4 olhos, contexto para IA e orquestração segura de assistentes. |
| **Plano 6 — Estação visual** | `praxis-policy-studio` | Ambiente visual de edição, teste em lote e aprovação de regras de negócio e políticas de segurança/privacidade. |
| **Plano 7 — Interface Angular** | `praxis-ui-angular` (`22` pacotes `@praxisui/*`) + `Praxis Cockpit` | Renderização automática em 4 níveis progressivos + painel ao vivo para inspecionar contratos. |

- **Camada transversal (exemplos, arquivos e vitrine):** `praxis-api-quickstart`, `praxis-ui-quickstart`, `praxis-file-management`, `praxis-ui-landing-page` e `praxisui-http-examples`.

> **Nota do apresentador:** Deixe explícito que a adoção é **modular e optativa**: qualquer equipe pode começar usando apenas o Plano 1 (`praxis-metadata-starter`) hoje e ligar os demais planos conforme a complexidade do sistema crescer.

---

<a id="slide-20"></a>
## Slide 20 · Módulo 5 (Ecossistema e inteligência): Estatísticas, receitas verificadas e inteligência poliglota (`praxis.intelligence/v1`) `[Executivo]`

```mermaid
flowchart LR
    subgraph jvm["Perímetro transacional JVM (dados reais)"]
        s1["1. Escopo SQL + lista permitida de colunas<br/>+ HMAC-SHA256 efêmero"]
        s3["3. Retorno: k-anonimato + conferência BigDecimal<br/>+ filtro no praxis-rules-engine"]
    end
    subgraph py["Contêiner Python sem estado (sem banco · sem dados pessoais)"]
        s2["2. Polars / NumPy / SciPy / Statsmodels<br/>7 testes · 5 anomalias · QMC · contrafactuais"]
    end
    s1 -->|"Rede interna ndjson+gzip"| s2
    s2 -->|"AnalyticalProvenance + EpistemicEnvelope"| s3
```

### 1. Indicadores e receitas gerenciais no próprio serviço
- **`StatsFieldRegistry` + `getStatsSupportConfig()`:** ao declarar quais campos são dimensões e métricas permitidas, o recurso libera `/stats/group-by`, `/stats/timeseries`, `/stats/distribution` e `/stats/comparison` respeitando o filtro e o acesso de cada usuário.
- **`@VerifiedAnalyticalRecipe`:** publica consultas analíticas pré-aprovadas e nomeadas (`GET /stats/recipes` e `POST /stats/recipes/{recipeId}`). Assim, painéis e agentes de IA executam métricas oficiais sem correr risco de somar ou agrupar colunas erradas.

### 2. Ponte Java 21 ↔ Python 3.12 sem vazamento de dados pessoais
| Camada | Papel exato | Garantias matemáticas e de privacidade |
| :--- | :--- | :--- |
| **Servidor Java (`praxis-intelligence-starter`)** | Aplica filtro de acesso, seleciona só colunas liberadas, troca chaves por códigos efêmeros (`HMAC-SHA256`) e calcula assinatura criptográfica do recorte | **Zero dado pessoal real** sai da máquina Java; aplica supressão por *k*-anonimato para não vazar grupos muito pequenos |
| **Serviço Python isolado (`praxis-intelligence-python`)** | Roda cálculos vetoriais (`Polars`, `NumPy`, `SciPy`, `Statsmodels`): 7 testes de hipótese, 5 detectores de anomalia, simulação Quasi-Monte Carlo e otimização contrafactual | Sem banco próprio nem estado entre chamadas; devolve certificado de proveniência (`AnalyticalProvenance`) e classificação do tipo de dado |
| **Conferência de retorno no Java** | Recalcula cenários-âncora em **`BigDecimal`** e filtra sugestões pelo **`praxis-rules-engine`** | Se o modelo vetorial divergir além da tolerância, trava a resposta (`HTTP 409`); sugestões viram **propostas revisáveis por humanos**, nunca alteração automática |

- **5 classes epistêmicas (`EpistemicKind`):** separa visualmente e em contrato o que é `DETERMINISTIC_LAW` (lei/cálculo exato), `CALIBRATED_PROBABILITY` (teste estatístico), `STOCHASTIC_SIMULATION` (simulação), `CAUSAL_HYPOTHESIS` (hipótese) e `OPTIMIZATION_RESULT` (sugestão validada).

> **Nota do apresentador:** Modelos de linguagem são excelentes para conversar e interpretar pedidos em português, mas nunca devem chutar médias, desvios ou cálculos financeiros. Aqui, quem faz matemática é código científico auditável validado pelo servidor Java em `BigDecimal`.

---

<a id="slide-21"></a>
## Slide 21 · Módulo 5 (Ecossistema e inteligência): Interface Angular em 4 níveis progressivos (`@praxisui/*` — 22 pacotes) `[Executivo]`

A camada de interface (`praxis-ui-angular`, `@praxisui/* 10.0.0-rc.*`) lê os contratos do servidor e permite escolher o **nível exato de automação ou controle manual** em cada tela:

| Nível de uso | Pacotes principais (`@praxisui/*`) | Quando utilizar |
| :--- | :--- | :--- |
| **Nível 1 · Telas automáticas por recurso** | `core`, `dynamic-fields`, `dynamic-form`, `table`, `crud` | **80% dos cadastros e consultas:** informe `resourcePath` e receba tabela, filtros, ordenação, formulário, ações, exportação e lote conectados automaticamente a `/schemas/filtered` e `/capabilities`. |
| **Nível 2 · Experiências compostas e específicas** | `list`, `charts`, `stepper`, `tabs`, `expansion`, `files-upload`, `cron-builder`, `rich-content`, `dialog`, `editorial-forms`, `manual-form` | Jornadas guiadas passo a passo, painéis com gráficos interativos, cartões em grade, envio controlado de arquivos, agendamentos ou formulários com layout HTML próprio aproveitando validações de metadados. |
| **Nível 3 · Montagem visual e edição de metadados** | `page-builder`, `visual-builder`, `table-rule-builder`, `settings-panel`, `metadata-editor` | Montar páginas ligando blocos visuais entre si, ajustar colunas/regras visualmente no painel lateral e salvar alterações com segurança no plano de controle. |
| **Nível 4 · Assistente conversacional integrado** | `ai` (em conjunto com `praxis-config-starter`) | Permitir que o usuário peça filtros, explicações do catálogo ou preparações de tela em linguagem natural, sempre com **prévia visual revisável antes de aplicar**. |

```html
<!-- Consumo mínimo em 1 linha (Nível 1): tabela, filtros, formulário, ações, exportação e lote -->
<praxis-resource-page resource="workforce/employees" />
```

- **Sem aprisionamento visual:** qualquer tela especial pode combinar componentes livres da aplicação com serviços compartilhados do `@praxisui/core` (`GenericCrudService`, `SchemaMetadataClient`, `ResourceDiscoveryService`).

> **Nota do apresentador:** Mostre o ganho prático para equipes de interface: em vez de escrever cem componentes de formulário e cem tabelas quase iguais, o time foca a energia nas poucas jornadas altamente específicas do produto.

---

<a id="slide-22"></a>
## Slide 22 · Módulo 5 (Ecossistema e inteligência): Plano de controle, personalização e agentes de IA (`praxis-config-starter`)

### O que acontece quando um usuário ou administrador personaliza páginas em produção?
Sem um plano de controle dedicado, ajustes de layout ou regras salvas na interface acabam guardados sem controle de versão, sem histórico de quem aprovou e sem isolamento por ambiente.

### Responsabilidades do `praxis-config-starter` (Plano 5)
- **Persistência governada de configurações (`ui_user_config`):** salva preferências de telas, colunas, páginas compostas e catálogos de páginas publicadas via `/api/praxis/config/ui`, com proteção de concorrência (`ETag`), isolamento por usuário/equipe/ambiente e proteção contra vazamento de segredos.
- **Fluxo de revisão e publicação:** alterações estruturais passam por simulação, revisão de evidências e aprovação em quatro olhos antes de irem para todos os usuários.
- **Base segura para o assistente de IA (`/api/praxis/config/ai-context/**` e protocolo MCP):**
  - O agente não inventa nomes de rotas nem campos: ele consulta o catálogo real de APIs, `/schemas/domain`, `/schemas/filtered` e `/capabilities` do usuário autenticado.
  - Proteções dedicadas de entrada e saída impedem exposição indevida de dados pessoais ao provedor de linguagem.
  - O assistente **nunca executa mudanças silenciosas de alto impacto**: ele prepara prévias e propostas rastreáveis para confirmação explícita humana.

> **Nota do apresentador:** Ressalte que a inteligência artificial dentro da Praxis funciona sob o mesmo guarda-chuva do usuário humano: se o usuário não pode ver um salário ou aprovar uma contratação, o assistente operando em nome dele também não pode.

---

## Slide 23 · Módulo 5 (Ecossistema e inteligência): Qualidade antes de subir — 20 pilares, 5 validadores JUnit e painel ao vivo `[Executivo]`

Na Praxis, você não descobre um erro de contrato só quando o usuário abre a tela. A própria plataforma entrega ferramentas de auditoria em **tempo de teste automatizado** e **em tempo real**:

### 1. Guia completo dos 20 pilares (`GUIA-00`)
Lista de verificação completa publicada em [`GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md`](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md): cobre 100% das colunas da entidade, separação de DTOs, busca ampla e filtros relacionais, ordenação segura, pesquisas de relacionamento ricas, visão 360°, cópia em rascunho, alterações parciais, ações de fluxo, lote nos 3 modos, exportação, micro-gráficos, memória de cálculo, governança LGPD e indicadores.

### 2. Os 5 validadores embarcados na bateria JUnit
| Validador nativo | O que ele garante antes mesmo de abrir o navegador |
| :--- | :--- |
| **`SemanticMetadataReviewer`** | Audita controladores, DTOs, ordenação (`reviewSortContract`), governança estrita (`reviewStrictGovernance`), fatos (`reviewResourceFacts`) e coerência de rótulos, ícones e filtros rápidos |
| **`PraxisExpressionStaticValidator`** | Valida estaticamente expressões de `@MicroVisualization` e `@CalculationMemory`, evitando nomes inválidos e parcelas duplicadas |
| **`XUiFieldSchemaRegistry`** | Impede que qualquer chave desconhecida ou digitada errada entre na extensão `x-ui` publicada ao frontend |
| **`OptionSourcePublicationDiagnostics`** | Verifica consistência entre declarações de fontes de opções, políticas de seleção e filtros publicados |
| **`FilterableIndexAdvisor`** | Inspeciona os campos `@Filterable` do recurso e sugere comandos `CREATE INDEX` prontos para PostgreSQL |

- **Painel ao vivo (`/praxis/cockpit`):** ambiente visual embarcado no servidor para testar filtros, visualizar tabelas, cartões 360°, capacidades, esquemas estruturais e ações sem depender de ferramentas externas.

> **Nota do apresentador:** Esse é um argumento fortíssimo para líderes técnicos: você reduz drasticamente retrabalho entre backend e frontend porque os cinco validadores acusam em segundos, no teste JUnit, um rótulo errado, uma chave `x-ui` inválida ou um filtro rápido apontando para um campo não filtrável.

---

## Slide 24 · Módulo 6 (Decisão e adoção): Comparativo arquitetural no mercado corporativo `[Executivo]`

| Critério arquitetural | Plataforma Praxis | Ferramentas visuais fechadas | Pacotes corporativos fechados (ERP / CRM) | Desenvolvimento artesanal isolado |
| :--- | :--- | :--- | :--- | :--- |
| **Propriedade e portabilidade do código** | **Total** — Java 21 / Spring Boot + Angular padrão em Git próprio | Baixa — formatos proprietários e dependência de licença contínua | Limitada a extensões dentro do fornecedor | Total — porém com alto custo de código repetitivo |
| **Contrato único (tela, API e IA)** | **Sim** — OpenAPI + `x-ui` + `/schemas/domain` + `/capabilities` | Parcial (voltado só à própria tela fechada) | Parcial e fragmentado por módulo | Raro — normalmente duplicado entre equipes |
| **Lote em 2 fases, rascunho e `PATCH` parcial** | **Nativos** ao estender os controladores base | Exige montagem manual por tela | Varia muito por tela | Construído manualmente em cada módulo |
| **Regras de negócio e autorização LGPD** | **Separadas e determinísticas** (`JSON Logic`, OPA/Rego, escopo de dados em SQL) | Presas ao fluxo proprietário | Presas às regras internas do pacote | Espalhadas em serviços e filtros manuais |
| **Estatísticas e IA com rigor contábil** | **`BigDecimal` + *k*-anonimato + motor de regras** antes de sugerir | Assistentes genéricos acoplados | Módulos adicionais caros e fechados | Integração artesanal com alto risco |

> **Resumo para decisão arquitetural:** A Praxis combina **velocidade de plataforma declarativa** com **soberania total de código-fonte, padrões abertos e controle rigoroso de segurança**.

> **Nota do apresentador:** Não ataque nenhuma ferramenta de mercado gratuitamente. Mostre que a Praxis ocupa um espaço que faltava: produtividade comparável a geradores visuais sem abrir mão de Java, Angular, Git, testes JUnit e controle completo de arquitetura.

---

## Slide 25 · Módulo 6 (Decisão e adoção): Roteiro de demonstração (5 minutos) e adoção gradual em 3 ondas `[Executivo]`

### Roteiro de demonstração ao vivo (5 minutos)
1. **Minuto 1 — Menos código repetitivo:** mostrar uma classe `Controller` herdando `AbstractBulkGovernedDuplicateDraftResourceController` e uma classe `Service` enxuta.
2. **Minuto 2 — Contrato vivo e painel (`/praxis/cockpit`):** abrir `GET /schemas/filtered` e navegar pelo recurso no `Praxis Cockpit`.
3. **Minuto 3 — Dia a dia do usuário:** pesquisar em um único campo (`relations`), abrir a pesquisa de cargo com item inativo bloqueado, clicar no cartão 360° e testar **Copiar como rascunho** (`POST /{id}/duplicate-draft`).
4. **Minuto 4 — Segurança em escala:** simular uma **alteração em lote** (`evaluation`) mostrando registros elegíveis e bloqueados antes de confirmar (`POST /bulk/update`).
5. **Minuto 5 — Decisão e qualidade:** exportar planilha (`POST /export`), consultar agrupamento (`POST /stats/group-by`) e rodar `SemanticMetadataReviewer` no JUnit.

### Adoção gradual sem virada única de alto risco (3 ondas)
- **Onda 1 — Leitura, descoberta e produtividade imediata (sem alterar escrita):** publicar novos painéis e consultas sobre tabelas existentes usando `AbstractReadOnlyResourceController` (pesquisa densa, ordenação segura, visão 360°, exportação e gráficos).
- **Onda 2 — Ciclo de vida completo nos novos recursos:** adotar `AbstractBulkGovernedDuplicateDraftResourceController`, `If-Match`, alterações parciais (`@ResourceIntent`), ações de fluxo (`@WorkflowAction`) e operação em lote em 2 fases nos módulos novos ou modernizados.
- **Onda 3 — Governança corporativa, regras e inteligência:** conectar motor determinístico de regras (`praxis-rules-engine`), proteção de linhas e LGPD (`praxis-authz-*`), plano de controle com assistente (`praxis-config-starter`) e inteligência estatística (`praxis-intelligence-*`).

> **Nota do apresentador:** Encerre tranquilizando gestores e arquitetos: ninguém precisa reescrever o sistema legado inteiro de um dia para o outro. A Onda 1 gera entrega visível em semanas, sem mexer nas rotinas críticas antigas de gravação.

---

## Slide 26 · Módulo 6 (Decisão e adoção): Próximos passos e mapa da documentação pública `[Executivo]`

| Se você quer aprofundar em… | Documento recomendado no repositório |
| :--- | :--- |
| **Checklist completo dos 20 pilares de um recurso corporativo** | [Guia 00 — Roteiro completo do recurso Praxis](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) |
| **Todos os 17 conceitos explicados com profundidade** | [Hub conceitual da Plataforma Praxis](../concepts/index.md) |
| **Visão arquitetural dos 7 planos e inteligência estatística** | [Ecossistema Plataforma Praxis (7 planos)](PRAXIS-PLATFORM-ECOSYSTEM.md) |
| **Visão geral introdutória do módulo público** | [Apresentação do `praxis-metadata-starter`](../../APRESENTACAO-BACKEND-METADATA-STARTER.md) |
| **Análise estratégica de mercado e capacidades do servidor** | [Estudo estratégico — servidor e metadados](../technical/ESTUDO-MERCADO-ROADMAP-METADATA-STARTER.md) |
| **Arquitetura e diferenciais da interface Angular (`@praxisui/*`)** | [Estudo estratégico — interface Angular orientada a metadados](../technical/ESTUDO-PRAXIS-UI-ANGULAR-METADATA-DRIVEN.md) |
| **Índice estruturado para buscas e assistentes de IA** | [Índice `llms.txt`](../llms.txt) · [Documentação principal](../README.md) |

> **Chamada para ação:** Clone o `praxis-metadata-starter`, execute a bateria local de testes com os validadores embarcados e explore o **`Praxis Cockpit`** para ver um contrato semântico completo em funcionamento.

> **Nota do apresentador:** Convide a audiência a abrir o `GUIA-00` e os slides em HTML caso queiram guardar uma cópia em PDF para revisão arquitetural interna.
