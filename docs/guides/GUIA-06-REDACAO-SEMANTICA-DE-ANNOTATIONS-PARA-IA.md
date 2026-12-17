# Guia 06 — Redação Semântica de Annotations para IA

Este guia ensina a escrever os textos que o `praxis-metadata-starter` publica a
partir das annotations: `summary`, `description`, `title`, `intent`, `tags`,
`@Schema` e equivalentes. Ele serve a pessoas e a agentes de IA que criam ou
revisam recursos em um host Praxis.

O foco não é decidir se uma operação deve existir. O foco é escrever bem o
texto de uma operação que já existe. Para decidir o que modelar, use os guias
irmãos:

- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md) e [Ontologia de Domínio e Grounding AI-Native](../concepts/ai-native-domain-ontology-and-grounding.md)

Como ler este guia:

| Se você quer | Vá para |
| --- | --- |
| Entender por que o texto importa | [1. O problema](#1-o-problema-uma-pergunta-que-o-sistema-não-consegue-responder) |
| Começar a escrever agora | [2. As três regras essenciais](#2-as-três-regras-essenciais) e [3. Antes e depois](#3-antes-e-depois-um-recurso-completo) |
| Seguir as convenções de vocabulário, idioma e tamanho | [4. Princípios de redação](#4-princípios-de-redação) |
| Preencher uma annotation específica | [5. Como preencher cada annotation](#5-como-preencher-cada-annotation) |
| Saber de onde o texto sai e para onde vai | [6. Referência](#6-referência-de-onde-o-texto-sai-e-para-onde-vai) |
| Revisar o trabalho de alguém | [7. Lista de verificação](#7-lista-de-verificação) e [8. Galeria de exemplos](#8-galeria-de-exemplos) |
| Operar como agente de IA ou modelar filtros investigativos | [9. Para agentes de IA](#9-para-agentes-de-ia) e [Apêndice A](#apêndice-a-filtros-para-investigações-operacionais) |

Os termos em inglês usados aqui estão no [Glossário](#glossário).

## 1. O problema: uma pergunta que o sistema não consegue responder

Uma gestora de RH abre o assistente da aplicação e escreve:

> Quero investigar servidores da saúde que tiveram aumento superior a 30% sem
> movimentação funcional nos últimos 3 meses.

O assistente não conhece o banco de dados nem o código. Ele conhece o que a
aplicação publica sobre si mesma: as operações, os campos, os filtros e os
textos que descrevem cada um. Para responder, ele precisa de três coisas:

1. Achar a operação certa entre centenas.
2. Entender que "saúde" corresponde a um valor de filtro.
3. Saber que existe um filtro para "sem movimentação funcional".

Agora veja o que ele encontra quando os textos não foram escritos. Os paths e
os campos abaixo são ilustrativos; os textos padrão são os que o starter
publica hoje.

### O que o assistente lê quando ninguém escreveu

Toda operação herdada das classes-base do starter já chega com um texto
padrão. No catálogo de operações, a consulta de vínculos aparece assim:

```json
{
  "path": "/api/pessoal/vinculos/filter",
  "method": "POST",
  "summary": "Filtrar registros",
  "description": "Aplica filtros aos registros com paginacao."
}
```

A consulta de folhas de pagamento aparece com o mesmo `summary` e a mesma
`description`. A de dependentes também. E a de cargos. O assistente recebe
centenas de operações chamadas "Filtrar registros" e precisa adivinhar qual
serve.

Quando ele abre os campos de filtro, encontra descrições como estas:

```java
@Schema(description = "Lotação.")
private Long lotacaoId;

@Schema(description = "Sem homologação.")
private Boolean semHomologacaoEstagio;
```

Nada ali diz que "saúde" é um tipo de unidade, nem que o segundo campo prova
a ausência de um evento. O assistente responde errado, ou desiste.

### O que muda quando alguém escreve

Com os textos escritos, o mesmo percurso fica assim:

```json
{
  "path": "/api/pessoal/vinculos/filter",
  "method": "POST",
  "summary": "Filtrar vínculos por lotação, categoria e situação funcional",
  "description": "Lista vínculos funcionais por servidor, lotação, tipo de unidade, categoria e datas de exercício para conferência cadastral e investigação de movimentações."
}
```

```java
@Schema(description = "Tipo da unidade de lotação do vínculo. Valores aceitos: "
        + "UNIDADE_SAUDE, ESCOLA, ADMINISTRATIVA. Use para recortar servidores "
        + "por área de atuação, como saúde ou educação.")
private String tipoSetor;

@Schema(description = "Quando verdadeiro, retorna apenas vínculos cujo estágio "
        + "probatório ainda não foi homologado. Audita a omissão do ato de "
        + "homologação.")
private Boolean semHomologacaoEstagio;
```

Agora o assistente consegue ligar "saúde" a `UNIDADE_SAUDE` e sabe qual
filtro prova uma ausência. Nenhuma linha de lógica mudou. Só o texto.

### Onde o seu texto vai parar

O texto que você escreve em uma annotation não fica só no Swagger. Ele é lido
em vários pontos da plataforma:

| O que você escreve | Onde aparece |
| --- | --- |
| `@ApiResource` e `@ApiGroup` (`title`, `description`) | Publicados como `resourceVisual` e `groupVisual` em `/schemas/catalog` e `/schemas/catalog/resources`. O runtime Angular exibe `resourceVisual` nos seletores de recurso, o Cockpit usa `groupVisual`, e o `praxis-config-starter` lê os dois por reflexão para descoberta de recursos |
| `@Operation(summary, description)` | OpenAPI, `/schemas/catalog` e `/schemas/catalog/resources`. Na ingestão do `praxis-config-starter`, entram junto com método, path, `operationId`, tags, parâmetros e campos de request/response no texto indexado para busca semântica |
| `@UiSurface(title, description)` | `/schemas/surfaces` e `capabilities`. No runtime Angular, a `description` vira o subtítulo da tela aberta, serve de dica em botões e é enviada ao assistente para escolher entre surfaces parecidas |
| `@WorkflowAction(title, description, disallowedStateReason)` | `/schemas/actions` e `capabilities`. No runtime Angular, `description` é a dica do botão permitido e subtítulo/confirmação de formulários de ação; quando a ação está indisponível, `disallowedStateReason` tem precedência no tooltip |
| `@ResourceIntent(title, description)` | Lido por reflexão pelo `praxis-config-starter` para resolver, autorizar e executar mutações parciais por ID (não aparece nos catálogos `/schemas/surfaces` ou `/schemas/actions` sozinho; combine com `@UiSurface` quando precisar de descoberta) |
| `@Schema(description)` | `/schemas/filtered` e os nós de `/schemas/domain`, que são indexados para busca semântica e RAG |
| `@ResourceFact`, `@QuickFilter` e `@UiOption` (`label`, `description`) | Alimentam o agente operacional, o índice de `/schemas/domain` e componentes do runtime Angular (cards KPI, chips de filtro rápido e opções de seleção) |

Por isso a regra central deste guia é:

> **Texto semântico é contrato de produto.**

Não trate `description` como legenda técnica, tradução do nome do campo,
comentário cosmético ou texto gerado por heurística. A descrição deve explicar
o que o elemento representa no domínio, em qual contexto é usado, quais limites
tem e como se relaciona com o contrato real publicado pelo recurso.

## 2. As três regras essenciais

Se você só puder guardar três coisas deste guia, guarde estas.

### Regra 1: leia o recurso antes de escrever

Antes de preencher ou revisar annotations, leia o recurso real. No mínimo:

1. Controller e método HTTP real.
2. DTO de request.
3. DTO de response.
4. FilterDTO, quando existir.
5. Entidade ou projeção de leitura.
6. Service ou regra de negócio relevante.
7. Relacionamentos expostos por `...Id`, campos desnormalizados e options.
8. Constraints de validação.
9. Annotations de UI, governança, filtro, analytics ou workflow já existentes.

O texto é uma afirmação sobre o que o sistema faz. Só quem leu o código pode
fazer essa afirmação.

### Regra 2: escreva o negócio, não a técnica

O path, o verbo HTTP, a paginação e o schema já aparecem no contrato técnico.
O texto semântico explica o motivo de negócio.

Prefira:

```text
Filtrar folhas por competência, colaborador e valores financeiros
```

Evite:

```text
Executar POST /filter com paginação
```

### Regra 3: não invente

Se a descrição não pode ser defendida a partir das fontes da Regra 1, ela não
deve ser escrita como fato.

Boa descrição:

```text
Lista folhas de pagamento por funcionário, ano, mês, data de pagamento, salário
bruto, descontos e salário líquido para conferência mensal, fechamento
financeiro e acompanhamento operacional da folha.
```

Descrição ruim:

```text
Lista folhas para auditoria completa, compliance trabalhista, provisões,
benefícios e gestão bancária.
```

A segunda parece mais executiva, mas introduz temas que podem não estar no
DTO, no filtro ou no service. Um assistente que confiar nela vai prometer ao
usuário algo que a operação não entrega.

Quando você não souber o que um campo ou uma operação faz, não preencha com um
palpite. Pergunte a quem conhece o domínio e registre a pendência. Um texto
ausente é detectável; um texto falso, não.

## 3. Antes e depois: um recurso completo

O exemplo abaixo é ilustrativo. Ele usa o domínio de folha de pagamento, o
mesmo dos outros guias, para mostrar todas as annotations de um recurso sendo
escritas juntas.

### Antes

```java
@ApiResource(
        value = ApiPaths.HumanResources.FOLHAS_PAGAMENTO,
        resourceKey = "human-resources.folhas-pagamento",
        title = "Folhas",
        description = "Recurso de folhas."
)
public class FolhaPagamentoController extends AbstractResourceController<...> {

    @PatchMapping("/{id}/agenda-pagamento")
    @Operation(summary = "Atualizar dados")
    @UiSurface(
            id = "form2",
            kind = SurfaceKind.PARTIAL_FORM,
            scope = SurfaceScope.ITEM,
            title = "Editar"
    )
    public ResponseEntity<RestApiResponse<FolhaPagamentoResponseDTO>> reagendar(...) { ... }

    @PostMapping("/{id}/actions/aprovar")
    @Operation(summary = "Executar action")
    @WorkflowAction(
            id = "action1",
            title = "Aprovar",
            scope = ActionScope.ITEM,
            successMessage = "Folha fechada, contabilizada e enviada ao banco."
    )
    public ResponseEntity<RestApiResponse<AprovacaoFolhaResponseDTO>> aprovar(...) { ... }
}
```

```java
@Schema(description = "DTO de folha.")
public class FolhaPagamentoResponseDTO {

    @Schema(description = "Data de pagamento.")
    private LocalDate dataPagamento;
}
```

O que está errado, ponto a ponto:

| Trecho | Problema |
| --- | --- |
| `description = "Recurso de folhas."` | Repete o título. Não diz o que o recurso contém |
| `summary = "Atualizar dados"` | Serviria para qualquer operação de qualquer recurso |
| Sem `description` no `@Operation` | O catálogo publica o fallback "Endpoint para atualizar dados" |
| `id = "form2"`, `id = "action1"` | O id expressa ordem de criação, não significado |
| `title = "Editar"` | Não diz o quê |
| Sem `description` na surface e na action | O botão da ação fica sem dica própria e a tela sem subtítulo próprio |
| `successMessage = "Folha fechada, contabilizada e enviada ao banco."` | Promete três efeitos. O service só aprova a folha para pagamento |
| `"DTO de folha."`, `"Data de pagamento."` | Repetem o nome da classe e do campo |

### Depois

```java
@ApiResource(
        value = ApiPaths.HumanResources.FOLHAS_PAGAMENTO,
        resourceKey = "human-resources.folhas-pagamento",
        title = "Folhas de pagamento",
        description = "Folhas mensais por funcionário, com valores consolidados, descontos e data de pagamento."
)
public class FolhaPagamentoController extends AbstractResourceController<...> {

    @PatchMapping("/{id}/agenda-pagamento")
    @Operation(
            summary = "Reagendar a data de pagamento de uma folha",
            description = "Altera a data operacional de pagamento de uma folha ainda não paga para alinhamento com tesouraria e fechamento financeiro."
    )
    @ResourceIntent(
            id = "agenda-pagamento",
            title = "Reagendar pagamento",
            description = "Atualiza a data operacional de pagamento da folha para conciliação com tesouraria."
    )
    @UiSurface(
            id = "agenda-pagamento",
            kind = SurfaceKind.PARTIAL_FORM,
            scope = SurfaceScope.ITEM,
            title = "Reagendar pagamento",
            description = "Permite ajustar a data operacional de pagamento da folha para alinhamento com tesouraria, fechamento financeiro e comunicação interna.",
            intent = "agenda-pagamento"
    )
    public ResponseEntity<RestApiResponse<FolhaPagamentoResponseDTO>> reagendar(...) { ... }

    @PostMapping("/{id}/actions/aprovar")
    @Operation(
            summary = "Aprovar folha de pagamento para liquidação",
            description = "Conclui a conferência da folha mensal selecionada e libera o registro para pagamento, exigindo estado em revisão."
    )
    @WorkflowAction(
            id = "aprovar-folha",
            title = "Aprovar folha",
            description = "Executa a transição de aprovação da folha selecionada após a conferência financeira.",
            scope = ActionScope.ITEM,
            allowedStates = {"EM_REVISAO"},
            disallowedStateReason = "Somente folhas em revisão podem ser aprovadas.",
            successMessage = "Folha aprovada com sucesso."
    )
    public ResponseEntity<RestApiResponse<AprovacaoFolhaResponseDTO>> aprovar(...) { ... }
}
```

```java
@Schema(description = "Folha mensal de um funcionário: competência, valores consolidados, descontos, salário líquido e data de pagamento.")
public class FolhaPagamentoResponseDTO {

    @Schema(description = "Data em que o pagamento da folha está programado ou foi efetuado; referência para conciliação com tesouraria.")
    private LocalDate dataPagamento;
}
```

O que cada mudança resolve:

- **`@ApiResource.description`** agora diz o que o recurso contém.
- **`summary`** diferencia a operação das outras do mesmo recurso.
- **`description` do `@Operation`** substitui o fallback do catálogo e entra
  na busca semântica com vocabulário real.
- **`id`** virou um nome estável e com significado de domínio.
- **`@ResourceIntent` + `@UiSurface`** separam a intenção de escrita parcial da experiência de descoberta no mesmo `PATCH`.
- **`description` da surface e da action** dão subtítulo à tela e dica ao botão da ação, e `disallowedStateReason` explica ao operador quando o botão fica desabilitado.
- **`successMessage`** promete só o que o service garante (e é exibido no snackbar em ações unitárias abertas por formulário).
- **`@Schema.description`** explica o papel do contrato e do campo.

Cada texto do "depois" só pode ser escrito por quem leu o service. É por isso
que a Regra 1 vem primeiro.

## 4. Princípios de redação

### 4.1 Preserve `resourceKey` como identidade semântica

Antes de redigir as annotations do recurso, confira se o `resourceKey`
representa a semântica canônica do recurso, e não apenas a URL.

```java
@ApiResource(
        value = ApiPaths.HumanResources.FUNCIONARIOS,
        resourceKey = "human-resources.funcionarios",
        title = "Funcionários",
        description = "Pessoas contratadas, seus vínculos e dados funcionais governados pelo domínio de RH.",
        icon = "groups",
        visualTone = "human-resources"
)
@ApiGroup(
        value = "human-resources",
        title = "Pessoas e RH",
        description = "Contexto de pessoas, vínculos, folha e operação de RH.",
        icon = "diversity_3",
        visualTone = "people"
)
```

O path do recurso pode mudar por roteamento, versão operacional ou
reorganização. O `resourceKey` só deve mudar quando a identidade semântica do
recurso mudar.

Isso importa porque `@UiSurface`, `@WorkflowAction`, `/schemas/surfaces`,
`/schemas/actions`, `/schemas/domain` e `capabilities` usam essa identidade
para descoberta, e o `praxis-config-starter` vincula intenções e ações ao
recurso por meio do `@ApiResource` da classe.

`@ApiGroup` publica a identidade visual e textual do contexto de negócio em
`/schemas/catalog.groupVisual` (usado pelo Cockpit do starter; no
`praxis-config-starter`, `title` e `description` também alimentam a busca
lexical de candidatos por reflexão). `@ApiResource` publica a identidade do
recurso em `resourceVisual` (consumido pelo runtime Angular nos seletores de
recurso e pelo agente operacional por reflexão). O campo `visualTone` é
publicado nos catálogos, mas ainda não altera cor ou estilo visual no runtime
Angular nem no `praxis-config-starter`. Use esses campos para identidade
semântica; deixe cor exata, gradiente e layout para o runtime oficial.

### 4.2 Não polua a busca semântica com negações fora de escopo

Evite descrições como:

```text
Atualiza contato sem alterar salário, cargo, departamento, lotação ou vínculo.
```

Mesmo sendo uma negação, a descrição adiciona `salário`, `cargo`,
`departamento`, `lotação` e `vínculo` ao contexto semântico da operação. Um LLM
ou buscador vetorial pode recuperar essa operação para pedidos que não dizem
respeito a ela.

Prefira:

```text
Atualiza dados de contato e apresentação do colaborador para manter canais de
comunicação, identificação visual e informações cadastrais de perfil.
```

Diga qual parte do recurso a operação mantém. Não liste o que ela não toca.

### 4.3 Use o vocabulário real do contrato

Se o DTO possui `ativo`, não escreva `status` como se houvesse um enum de
status. Use `situação ativa`, `indicador ativo` ou `flag de atividade`,
conforme o domínio. Além da precisão semântica, a palavra `status` dispara a
heurística `compliance-field-name` em `/schemas/domain` quando o campo não tem
`@DomainGovernance` explícito.

Se o DTO possui `pago: Boolean`, prefira `situação de pagamento` ou
`indicador de liquidação`, e não `workflow de pagamento`, a menos que exista
um fluxo real.

### 4.4 Preserve a fronteira entre resource, surface e action

- O recurso define payload e schema.
- `@ResourceIntent` nomeia uma escrita parcial do próprio recurso.
- `@UiSurface` descreve uma experiência de UI descoberta semanticamente.
- `@WorkflowAction` descreve um comando explícito de negócio.
- `capabilities` agrega disponibilidade; não redefine contrato.

Não use uma surface para esconder uma action. Não use `@WorkflowAction` para
rotular operações básicas de cadastro. Não descreva uma capability como se
fosse fonte de payload.

Um mesmo método não deve ter `@UiSurface` e `@WorkflowAction`. O starter trata
isso como conflito: por padrão registra um aviso, e com
`praxis.metadata.validation.surface-workflow-conflict=FAIL` impede a
inicialização.

Para decidir qual dos três usar, consulte o
[Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md).

### 4.5 Escreva em linguagem de domínio

Nos textos publicados, evite termos internos quando houver termo de negócio:

| Evite | Prefira |
| --- | --- |
| endpoint | operação, consulta, comando |
| payload | dados enviados, contrato de entrada |
| lookup | seleção, busca, catálogo, opções |
| dashboard | painel |
| surface | experiência, formulário, visão, área de trabalho |
| CRUD | cadastro, manutenção, consulta, remoção |

Use termos técnicos apenas quando fizerem parte do contrato público ou quando
a precisão técnica for necessária.

### 4.6 Escreva em português correto, com acentos

`title`, `summary`, `description`, `label`, `helpText` e `successMessage` são
textos de produto. Escreva-os em PT-BR, com acentos e cedilha.

A falta de acento não é só estética. "Não e salário" não significa "não é
salário", e uma busca por "situação" pode não encontrar "situacao".

### 4.7 Identificadores: reservados em inglês, de domínio consistentes no host

Ids não são texto de produto. São chaves estáveis, usadas por telas, políticas
e configurações salvas.

| Tipo de id / tag | Convenção | Exemplos |
| --- | --- | --- |
| Reservados da plataforma | Inglês, com significado fixo | Surfaces/operações: `list`, `detail`, `view`, `item`, `create`, `new`, `edit`, `update`, `delete`, `duplicate`, `duplicate-draft`<br>Lote (`bulk`): `bulk-update`, `bulk-update-items`, `bulk-uniform-update`, `bulk-per-item-update`<br>Tag reservada: `operational-proof` |
| De domínio, criados pelo host | Minúsculas, sem acento, com hífen (`kebab-case`), no idioma padrão adotado pelo host (português ou inglês) | `agenda-pagamento`, `aprovar-folha`, `historico-folha` (ou `payment-schedule`, `approve-payroll`) |

Regras:

- Use um id reservado só com o significado que a plataforma dá a ele. O host
  pode declarar a própria surface `detail`, por exemplo, mas ela precisa ser o
  detalhe do item.
- No `PraxisTable`, a criação de coleção (`scope = COLLECTION` e
  `kind = FORM` ou `PARTIAL_FORM`) é reconhecida pelo valor `create` em `id`,
  `intent`, `operationId` (`create` ou `*.create`) ou `tags`. Já o
  `CrudOperationResolutionService` prefere apenas `id = "create"`. A tag
  `operational-proof` oculta ações diagnósticas do agente operacional em
  recursos comuns.
- Os valores reservados valem também para `intent` e `tags`. Não os traduza.
- Escolha um único idioma para os ids de domínio do host (em times PT-BR,
  português em `kebab-case` sem acento costuma ser a opção mais legível; hosts
  internacionais ou de referência como o `praxis-api-quickstart` adotam inglês)
  e mantenha consistência.
- Não renomeie um id de domínio que já está publicado. Trocar um id existente
  quebra telas, configurações e políticas que o referenciam.
- Não use acento nem cedilha em ids, mesmo em português.

### 4.8 Tamanho

| Texto | Orientação |
| --- | --- |
| `label` de `@UISchema` | Até 36 caracteres, sem ponto final. O revisor aponta rótulos maiores ou terminados em ponto |
| `title` | Poucas palavras, sem ponto final |
| `summary` | Uma frase curta, sem ponto final |
| `description` | De uma a três frases |
| `successMessage` | Uma frase |

Se a `description` precisar de mais de três frases, é sinal de que a operação
faz coisas demais ou de que o texto está explicando a implementação.

## 5. Como preencher cada annotation

A tabela resume o que é obrigatório neste guia. "Obrigatório" aqui é regra de
redação: o `SemanticMetadataReviewer` ainda não cobra todos esses campos, como
mostra a [seção 7](#o-que-o-revisor-automático-já-confere).

| Annotation | Obrigatório | Recomendado |
| --- | --- | --- |
| `@ApiResource` | `title`, `description` | `icon`, `visualTone` |
| `@ApiGroup` | `value` | `title`, `description`, `icon`, `visualTone` |
| `@Operation` | `summary`, `description` | `operationId` estável |
| `@ResourceIntent` | `id`, `title`, `description` | `order` |
| `@UiSurface` | `id`, `kind`, `scope`, `title`, `description` | `intent`, `tags` |
| `@WorkflowAction` | `id`, `title`, `description` | `disallowedStateReason`, `successMessage`, `tags` |
| `@Schema` em DTO e em campo | `description` | `example` |
| `@UISchema` | — | `label`, `helpText` |
| `@ResourceFact` | `key`, `label`, `description` | `icon`, `tone`, `unit` |
| `@QuickFilter` | `id`, `label` | `description`, `icon`, `tone` |
| `@UiOption` | `value`, `label` | `description`, `icon`, `tone` |

### `@Operation`

#### `summary`

Curto, orientado à ação e específico o bastante para diferenciar operações
semelhantes.

Formato recomendado:

```text
<verbo de negócio> <objeto de domínio> <recorte relevante>
```

Exemplos:

```text
Filtrar funcionários por identificação, lotação e situação ativa
Obter detalhe analítico de folha de um colaborador
Agrupar salário líquido por universo, perfil ou composição de folha
Aprovar eventos pendentes de folha em lote
```

Evite:

```text
Buscar por ID
Listar registros
Atualizar dados
Executar action
Time-series stats
```

#### `description`

A `description` deve responder:

1. Quais campos ou dimensões reais participam da operação?
2. Qual caso de uso a operação atende?
3. Quais limites, pré-condições ou efeitos reais importam?
4. Que leitura de negócio o consumidor pode fazer?
5. Há relação com outro recurso ou projeção?

Modelo:

```text
<O que retorna/altera/executa> com <campos reais relevantes> para
<casos de uso reais>, <decisões ou fluxos apoiados> e <contexto operacional>.
```

Exemplo:

```text
Retorna a folha mensal de um funcionário com competência, valores consolidados,
descontos, salário líquido e data de pagamento para inspeção financeira,
conciliação e composição de visões de RH.
```

#### Operações herdadas das classes-base

As operações que o controller herda (`filter`, `getAll`, `getById`, `create`,
`update` e outras) já vêm com `@Operation` genérico, como "Filtrar registros"
e "Listar itens". Esses textos são iguais em todos os recursos.

Para dar texto próprio a uma operação herdada, sobrescreva o método no
controller, declare o `@Operation` (preservando `@ApiResponses` para manter os
códigos de resposta documentados no OpenAPI) e delegue para a classe-base:

```java
@Override
@PostMapping
@Operation(
        operationId = "criarFolhaPagamento",
        summary = "Registrar folha de pagamento de um funcionário",
        description = "Cria a folha mensal de um funcionário com competência, valores consolidados e data de pagamento programada."
)
@ApiResponses({
        @ApiResponse(responseCode = "201", description = "Folha de pagamento criada com sucesso."),
        @ApiResponse(responseCode = "400", description = "Dados inválidos ou violação de regra de negócio."),
        @ApiResponse(responseCode = "403", description = "Operação de criação indisponível neste contexto.")
})
public ResponseEntity<RestApiResponse<FolhaPagamentoResponseDTO>> create(
        @Valid @RequestBody CreateFolhaPagamentoDTO input) {
    return super.create(input);
}
```

O mesmo cuidado vale para endpoints de seleção (`/options/filter` e
`/options/by-ids`): quando sobrescritos, descreva a finalidade da seleção em
vez de manter o texto genérico da classe-base:

```text
Produz opções compactas de departamentos para campos de seleção, busca,
filtros de estrutura organizacional e composição de vínculos de funcionários.
```

### `@ResourceIntent`

Use quando o método representa uma escrita parcial do próprio recurso
(`PATCH`), com DTO próprio e semântica própria. No baseline atual, o
`praxis-metadata-starter` não publica `@ResourceIntent` em `/schemas/surfaces`
nem em `/schemas/actions`; o `praxis-config-starter` a lê por reflexão para
resolver, autorizar e executar a mutação por ID. Quando a operação também
precisar aparecer na descoberta de UI ou na listagem de experiências, combine
com `@UiSurface(kind = SurfaceKind.PARTIAL_FORM)` no mesmo método.

#### `id`

Estável, curto e semanticamente local ao recurso.

Bom:

```java
id = "perfil"
id = "agenda-pagamento"
id = "preferencias-contato"
```

Ruim:

```java
id = "patch1"
id = "custom-update"
id = "form-perfil-v2"
```

Os ruins expressam ordem de criação, tecnologia ou versão visual. Nenhum deles
diz o que a operação mantém.

#### `title`

Um título humano que indique a finalidade, com verbo de negócio claro:

```text
Atualizar perfil de contato
Ajustar agenda de pagamento
Manter preferências de notificação
```

`Manter` pode ser usado quando a operação cobre criação e atualização
conceitual ou quando o domínio fala em manutenção cadastral. Para um `PATCH`
específico, `Atualizar` ou `Ajustar` costumam ser mais precisos.

#### `description`

Explique a finalidade da escrita parcial, deixando claro qual parte do recurso
está sendo mantida.

Boa:

```text
Atualiza dados de contato e apresentação do colaborador para manter canais de
comunicação e informações cadastrais de perfil.
```

Ruim:

```text
Atualiza contato sem alterar salário, cargo ou departamento.
```

A ruim cai na armadilha das negações, descrita em
[4.2](#42-não-polua-a-busca-semântica-com-negações-fora-de-escopo).

#### `order`

Use um valor estável quando o recurso expuser várias intenções de escrita
parcial. Evite reordenar sem motivo de produto.

### `@UiSurface`

`@UiSurface` descreve uma experiência de UI sobre uma operação real. Ela não
define payload. Ela aponta para a operação e o schema canônicos.

#### `id`

Identificador estável da experiência dentro do recurso.

Bom:

```java
id = "perfil"
id = "agenda-pagamento"
id = "historico-folha"
```

Evite ids que expressem tecnologia, layout temporário ou versão visual:

```java
id = "modal1"
id = "nova-tela"
id = "cartao-perfil-v2"
```

O starter deriva surfaces automáticas com os ids reservados `list`, `detail`,
`create` e `edit` para os controllers da hierarquia metadata-driven. Ao
revisar, confira também essas entradas: nelas, `@Operation` e `@Schema`
continuam sendo a fonte do texto.

O revisor exige que todo controller declare ao menos uma `@UiSurface` do
próprio item (`scope = ITEM`, `kind` `VIEW` ou `READ_PROJECTION` e
`relatedChildResourceKey` vazio — `item-detail-surface-missing`). É comum o
host declarar essa surface com o id reservado `detail`.

#### `kind`

Escolha o valor de `SurfaceKind` que corresponde ao que a operação faz:

| Valor | Use quando |
| --- | --- |
| `FORM` | A experiência é um formulário completo de criação ou edição |
| `PARTIAL_FORM` | A operação recebe um DTO parcial e altera parte do recurso |
| `VIEW` | A experiência é a leitura padrão do recurso. As surfaces automáticas `list` e `detail` usam este valor |
| `READ_PROJECTION` | A experiência é uma projeção de leitura declarada pelo host, como uma ficha de detalhe contextual ou uma visão consolidada |
| `CHART` | A experiência principal é uma visualização analítica |
| `HIERARCHY_TREE` | A experiência é uma árvore hierárquica |

Não use `PARTIAL_FORM` apenas porque a tela é pequena. Use quando a operação
real recebe DTO parcial e altera parte do recurso.

`CHART` é publicado pelo backend, mas o runtime Angular ainda não o reconhece
entre os tipos de surface. Uma surface `CHART` aparece no catálogo e não é
aberta pelas telas padrão. Leve isso em conta antes de adotá-lo.

#### `scope`

- `COLLECTION` quando a experiência opera sobre a coleção.
- `ITEM` quando depende de um recurso específico.

Lembre-se de que os catálogos de `ITEM` servem apenas à descoberta. A
disponibilidade real por item vem dos endpoints contextuais e de
`capabilities`.

#### `title`

Curto e orientado ao usuário:

```text
Atualizar perfil de contato
Reagendar pagamento
Consultar histórico de folha
```

#### `description`

Descreva a experiência e a finalidade, não o layout.

Boa:

```text
Permite ajustar a data operacional de pagamento da folha para alinhamento com
tesouraria, fechamento financeiro e comunicação interna.
```

Ruim:

```text
Surface parcial para editar o campo dataPagamento no formulário.
```

A ruim descreve a implementação com termos internos. O usuário que lê o
subtítulo da tela não sabe o que é uma "surface parcial".

#### `intent` (recomendado)

Rótulo semântico estável para descoberta por assistentes.

```java
intent = "perfil"
intent = "agenda-pagamento"
intent = "historico-folha"
```

Não use frases longas, labels de UI ou nomes acoplados ao frontend.

#### `tags` (recomendado)

Tags ajudam agrupamento e descoberta, sem virar um amontoado de
palavras-chave.

```java
tags = {"perfil", "contato"}
tags = {"folha", "agenda"}
tags = {"analitico", "projecao-leitura"}
```

Evite adicionar tags de assuntos que a operação apenas nega ou tangencia.

#### `legalPurpose` e `legalBasisRef`

Quando a surface expuser dados pessoais, sensíveis, financeiros ou sujeitos à
LGPD, declare os dois juntos:

- `legalPurpose` é um valor do enum `LegalTreatmentPurpose`, como
  `HUMAN_RESOURCES_ADMINISTRATION`, `PAYROLL_AND_TAX_COMPLIANCE` ou
  `OFFICIAL_HEALTH_EXPERTISE`. A lista completa está no enum. No
  `praxis-authz-starter`, esse valor flui para `DecisionPointDescriptor`
  (inclusive como tag `purpose:<valor>` casável por seletores de política),
  `AuthorizationPolicyDefinition`, catálogos PAP, dossiês de conformidade LGPD
  e uma constante declarativa `legal_purpose` no pacote Rego (ela não gera
  regras condicionais de autorização sozinha).
- `legalBasisRef` é a referência normativa ou o artigo legal que fundamenta
  essa finalidade, em texto. Hoje não há validador rígido de formato: o Javadoc
  de `@UiSurface` exemplifica citação normativa completa
  (`"LGPD Art. 11, II, 'a'; Lei 8.112/1990 Art. 202"`), enquanto o
  `praxis-authz-starter` adota códigos curtos nos defaults e pilotos
  (`"LGPD:ART_7_III"`). Escolha um padrão consistente no host.

O revisor aponta `legalBasisRef` preenchido com `legalPurpose` não declarado
(`legal-basis-without-legal-purpose`) e `legalPurpose` declarado sem
`legalBasisRef` (`legal-purpose-without-legal-basis-ref`). Os dois são erros.

Cuidados:

- Cite norma. Nome de rotina, pacote ou tela do sistema de origem não é base
  legal.
- Separe várias normas com ponto e vírgula.
- A escolha da base legal de cada operação é avaliação jurídica. Na dúvida,
  consulte o encarregado de dados.

### `@WorkflowAction`

Use para comandos explícitos de negócio.

#### `id`

Verbo estável de comando:

```java
id = "aprovar"
id = "rejeitar"
id = "reenviar"
id = "aprovar-em-lote"
```

#### `title`

Verbo humano claro:

```text
Aprovar
Rejeitar
Reenviar
Aprovar eventos pendentes
```

#### `description`

Explique transição, escopo e efeito observável.

Boa:

```text
Executa a transição de aprovação para eventos de folha selecionados, retornando
totais e resultado por item para apoiar fechamento de competência, conferência
financeira e tratamento de falhas parciais.
```

Ruim:

```text
Executa workflow.
```

Quando a action tiver `allowedStates` ou `requiredAuthorities`, confira se a
descrição não contradiz essas restrições. A descrição pode mencionar condições
de disponibilidade relevantes para o negócio, mas a fonte operacional da
disponibilidade continua nas propriedades da annotation e no runtime.

#### `disallowedStateReason` (recomendado quando houver `allowedStates`)

Explique em uma frase por que o comando está indisponível no estado atual do
registro. Quando `availability.allowed` é falso, o runtime Angular exibe esse
texto no tooltip do botão desabilitado (com precedência sobre `description`).

Bom:

```text
Somente folhas em revisão podem ser aprovadas.
```

Ruim:

```text
Ação bloqueada.
```

#### `successMessage` (recomendado para ações unitárias com formulário)

Diga o resultado esperado sem prometer efeitos que o service não garante. No
runtime Angular, `successMessage` é exibido em `MatSnackBar` para ações
unitárias ou atômicas abertas em formulário; em execuções `PER_ITEM` ou no
diálogo de lote (`bulk`), o feedback vem do resultado por item e
`successMessage` não é exibido.

Bom:

```text
Folha aprovada com sucesso.
```

Ruim:

```text
Folha fechada, contabilizada e enviada ao banco.
```

#### `scope`, `allowedStates`, `requiredAuthorities`, `legalPurpose` e `legalBasisRef`

Ao revisar uma action, valide também:

- `scope`: item ou coleção, conforme o endpoint real.
- `allowedStates`: estados reais em que o comando faz sentido.
- `requiredAuthorities`: autoridades exigidas pelo domínio ou pela segurança
  do host.
- `legalPurpose` e `legalBasisRef`: as mesmas regras da surface.

Não use texto para compensar `scope`, estado ou autoridade mal modelados.

### `@Schema`

Use `@Schema.description` em DTOs como documentação de domínio do contrato
público.

#### Campo

Cada campo deve explicar:

1. O que representa.
2. Como é usado no domínio.
3. Limites ou validações importantes.
4. Relações reais com outros recursos.
5. Sensibilidade, quando aplicável.

Exemplo:

```java
@Schema(description = "Data de início do vínculo empregatício; ancora requisitos de experiência, férias e históricos de folha.")
private LocalDate dataAdmissao;
```

Evite:

```java
@Schema(description = "Data de admissão.")
```

A versão ruim só repete o nome do campo. Quem já leu `dataAdmissao` não
aprendeu nada.

#### DTO

A descrição do DTO explica o papel do contrato.

Boa:

```text
Cadastro de colaborador no domínio de RH: identificação civil, contato,
remuneração, vínculo funcional e sinalizadores operacionais.
```

Ruim:

```text
DTO de funcionário.
```

#### Filtros

Em campos de `FilterDTO`, descreva o critério de busca real, não o tipo
técnico. Quando o campo aceitar um conjunto fechado de valores, liste-os.
Quando o filtro provar a ausência de algo, diga qual omissão ele audita.

Boa:

```text
Filtrar funcionários por cargo atualmente atribuído para recortes de lotação e
relatórios de RH.
```

Ruim:

```text
Filtro por cargoId.
```

O [Apêndice A](#apêndice-a-filtros-para-investigações-operacionais) trata dos
filtros que sustentam perguntas complexas feitas a um assistente.

### `@UISchema`

`@UISchema` descreve comportamento e apresentação de campo. Ele não substitui
`@Schema`.

Use:

- `label` para o rótulo curto (até 36 caracteres, sem ponto final).
- `helpText` para a micro-orientação de preenchimento exibida nos inputs do
  formulário.
- `controlType` quando o controle é conhecido.
- `group`, `order`, `icon`, `tableHidden` e `formHidden` para a experiência de uso.

Cuidado com `@UISchema(description)`: evite usá-lo para frases meramente
visuais ou redundantes. No starter, ele preenche `property.description` no
OpenAPI quando `@Schema(description)` está vazio; no runtime Angular
(`schema-normalization-kernel`) e no digest operacional do
`praxis-config-starter`, `@UISchema(description)` tem precedência sobre
`@Schema(description)` — e nos inputs padrão de formulário ele sequer é
renderizado (aparece apenas em controles específicos como checkbox/consent,
tooltip de textarea, botões, Filter Manager, editores ou quando
`tooltipOnHover = true`). Para orientar o preenchimento, prefira sempre
`helpText`; reserve `@UISchema(description)` para quando quiser substituir
deliberadamente a descrição exibida na UI e no digest do agente.

Não use `@UISchema(label)` como fonte automática para `@Schema.description`.
Label é rótulo; description é semântica.

```java
@Schema(description = "Data de início do vínculo empregatício; ancora requisitos de experiência, férias e históricos de folha.")
@UISchema(label = "Admissão", helpText = "Data do primeiro dia de trabalho.")
private LocalDate dataAdmissao;
```

### `@ResourceFact`, `@QuickFilter` e `@UiOption`

Além das annotations de operação e campo, três annotations publicam textos
curtos lidos diretamente pelo runtime Angular, pelo agente operacional e pelo
índice de `/schemas/domain`:

- **`@ResourceFact` (`key`, `label`, `description`):** declara indicadores ou
  fatos do recurso. `label` deve ser conciso (sem virar frase) e `description`
  explica o significado de negócio do indicador — ambos viram `label` e
  `caption` nos cards KPI automáticos (`<praxis-kpi-band>`) e entram no digest
  do agente e no RAG. Quando declarada em controller anotado com `@ApiResource`,
  omita `resourceKey` para herdá-lo automaticamente.
- **`@QuickFilter` (`id`, `label`, `description`):** declara atalhos de filtro
  usados na toolbar, no `<praxis-scope-bar>`, em cards KPI e pelo agente. O
  `label` deve ser curto, sem ponto final, e refletir o recorte de negócio (por
  exemplo, `"Folhas em revisão"` em vez de `"Status igual a EM_REVISAO"`).
- **`@UiOption` (`value`, `label`, `description`):** declara opções estáticas
  de seleção dentro de `@UISchema(optionItems = {...})`. O `label` deve ser
  curto e sem ponto final; o agente operacional usa esse rótulo para formatar
  opções (`"value (label)"`) e cartões de resposta.

```java
@QuickFilter(
        id = "em-revisao",
        label = "Em revisão",
        description = "Exibe folhas aguardando conferência financeira antes da aprovação.",
        criteria = @FilterCriterion(field = "situacao", values = "EM_REVISAO"),
        icon = "fact_check"
)
```

### Governança de domínio e dados sensíveis

Quando o host usar annotations de governança (`@DomainGovernance`,
`@DomainLineage`, `@AiUsagePolicy`), o texto deve ser ainda mais preciso.

Em `@DomainGovernance`:

- Prefira `preset = DomainGovernancePreset.*` combinado com `reason` claro.
  Os presets são `LGPD_PERSONAL_ID`, `LGPD_PERSONAL_CONTACT`,
  `LGPD_PERSONAL_DATA`, `LGPD_SENSITIVE_DATA`, `CONFIDENTIAL_FINANCIAL`,
  `PUBLIC_TRANSPARENCY_REMUNERATION`, `SECURITY_CREDENTIAL`,
  `INTERNAL_OPERATIONAL`, `CONFIDENTIAL_OPERATIONAL` e `LEGAL_COMPLIANCE`.
  O detalhe de cada um está em
  [Semantic Metadata Authoring](SEMANTIC-METADATA-AUTHORING.md).
- Os nove atributos da annotation são `preset`, `kind`, `classification`,
  `dataCategory`, `complianceTags`, `exportable`, `aiUsage`, `reason` e
  `confidence`.
- A annotation pode ser aplicada à classe ou à interface, com herança
  monotônica para os campos.

Em atributos projetados a partir de entidades JPA ou de classes ancestrais,
adicione `@DomainLineage(attributeId = "...", sourceClass = ..., sourcePaths =
{...}, transformation = ...)` e mantenha `@DomainGovernance` no DTO. O starter
publica a linhagem em `x-domain-governance.lineage`. O revisor emite o achado
`lineage-governance-weakened` quando a governança do DTO é mais fraca que a da
origem.

#### Meta-annotations do host

O starter não fornece meta-annotations de governança prontas. O host pode
declarar as suas, porque `@DomainGovernance` aceita
`ElementType.ANNOTATION_TYPE` e o starter resolve annotations compostas:

```java
@Retention(RetentionPolicy.RUNTIME)
@Target({ElementType.FIELD, ElementType.RECORD_COMPONENT})
@DomainGovernance(
        preset = DomainGovernancePreset.LGPD_PERSONAL_ID,
        reason = "Documento civil protegido pela LGPD."
)
@UISchema(label = "CPF", preset = UISchemaPreset.CPF_CNPJ)
public @interface CpfMetadata {
}
```

Depois disso, o campo usa `@CpfMetadata` e mantém o próprio
`@Schema(description = ...)`.

Atenção ao combinar meta-annotations com `@UISchema`: diferentemente de
annotations tipadas como `@UiFormat`, `@UiRange`, `@UiPresentation`,
`@UiDateRange` e `@UiInlineOverlay` (que fazem merge atributo a atributo entre
estereótipo e anotação direta), `@UISchema` usa apenas a instância de maior
precedência. Se o campo declarar um `@UISchema(order = 10)` local junto com
`@CpfMetadata`, o `@UISchema` local encobre o `@UISchema` da meta-annotation e
descarta `label` e `preset`. Quando o estereótipo precisar conviver com
`@UISchema` local no campo, coloque no estereótipo apenas `@DomainGovernance` e
annotations tipadas como `@UiFormat`.

#### O que escrever em `reason` e na descrição

Descreva:

- a categoria real do dado;
- a finalidade legítima;
- o motivo da restrição;
- o uso esperado por IA (`AiVisibilityMode`, `AiTrainingUseMode`,
  `AiControlledUseMode`);
- a relação com compliance ou política interna.

Exemplo:

```text
Documento pessoal usado para identificação fiscal do colaborador.
```

Evite:

```text
Dado sensível.
```

"Dado sensível" não diz qual dado, nem por que é sensível.

#### Cuidado com palavras que acionam a heurística

Para campos sem `@DomainGovernance`, o catálogo `/schemas/domain` classifica a
governança por heurística, olhando o nome do campo e também o `title`, a
`description` e o `format` do schema. A
[seção 6](#heurística-de-governança-e-modo-estrito) explica o mecanismo. Para
quem escreve, isso implica:

- Evite metáforas ou jargão que acionem uma classe de governança sem que o
  dado seja daquela categoria. Um campo descrito como "senha do armário" pode
  ser classificado como credencial, e usar a palavra "status" em um campo
  booleano pode disparar a heurística de compliance (`compliance-field-name`).
- Quando o dado for sensível, use vocabulário alinhado ao contrato, para que
  a classificação e a auditoria façam sentido.
- `description` vazia ou genérica reduz a explicabilidade no grafo de domínio.

### Analytics e projeções de leitura

Para projeções de leitura e operações de estatística:

- deixe claro que é leitura ou projeção;
- cite dimensões reais;
- cite métricas reais;
- não transforme uma projeção em comando;
- use nomes de métricas que coincidam com os do DTO e da annotation.

Boa:

```text
Agrupar salário líquido por universo, perfil ou composição de folha.
```

Ruim:

```text
Agrupar analytics.
```

Operações de estatística — ou o próprio controller em nível de classe
(`@Target({METHOD, TYPE})`, caso em que o bloco é anexado automaticamente a
`/stats/group-by` ou, na ausência deste, a `/filter`) — podem ser anotadas com
`@UiAnalytics`. O starter publica um bloco `x-ui.analytics` no OpenAPI com
projeções, bindings e orientações de apresentação. O texto em `@Operation` deve
estar coerente com os ids, os intents e as fontes declarados na annotation.
Caso contrário, assistentes e clientes veem descrição e metadados técnicos
divergentes.

Quando a leitura depende de uma política executada pelo domínio, use
`@AnalyticsPolicyReference` em `policyRefs` para publicar `policyId`,
`policyVersion`, papel, campo de resultado e os campos opcionais de atestação.
Não copie limites, expressões ou regras para a annotation. A referência
preserva a proveniência; ela não concede acesso nominal nem substitui a
autorização de actions e surfaces. Para documentação didática de regras
governadas ("de humano para humano"), o catálogo `/schemas/domain` publica
`RuleDocumentationDescriptor` em nós `policy_hint` a partir das definições do
domínio, sem misturar texto narrativo com as expressões executáveis.

### `operationId`, tags e exemplos OpenAPI

- **`operationId`:** mantenha estável e único dentro do grupo. Ferramentas,
  clientes gerados e ligações entre catálogos usam essa identidade. Renomear
  sem necessidade quebra referências.
- **`tags`:** use como eixo de agrupamento no OpenAPI e no `/schemas/catalog`.
  Evite tags decorativas, duplicadas ou genéricas demais.
- **Exemplos (`@ExampleObject`):** eles entram no JSON de `/schemas/catalog`
  (`operationExamples`) e `/schemas/filtered`, mas hoje não são ingeridos nem
  indexados para busca semântica pelo `praxis-config-starter`. Ainda assim,
  prefira exemplos alinhados à validação e ao caso de uso: dados fictícios
  inconsistentes com o DTO confundem quem consulta o contrato.

## 6. Referência: de onde o texto sai e para onde vai

Esta seção explica o mecanismo. Você não precisa dela para escrever um bom
texto, mas precisa dela para entender por que uma descrição não pode prometer
o que o contrato não entrega.

### Contrato estrutural e texto semântico

O texto semântico não muda a fonte da verdade estrutural.

- `/schemas/filtered` é a fonte estrutural canônica de request e response.
- `/schemas/catalog` resume as operações a partir do OpenAPI e aponta para os
  schemas filtrados; serve à descoberta documental e à indexação.
- `/schemas/catalog/resources` publica uma projeção leve de descoberta de
  recursos e operações diretamente do Spring MVC, `@ApiResource`, `@ApiGroup`,
  `@Tag` e `@Operation`, sem gerar documentos OpenAPI.
- `/schemas/surfaces` publica a descoberta semântica de experiências de UI.
- `/schemas/actions` publica a descoberta semântica de comandos de negócio.
- `/schemas/domain` agrega vocabulário de domínio derivado das fontes acima,
  em formato orientado a runtime, busca semântica e LLMs; não substitui o
  filtrado nem os catálogos de surface e action.
- `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`
  agregam disponibilidade operacional; não publicam um payload paralelo ao
  contrato HTTP.

| Catálogo | Papel principal | Consumo típico |
| --- | --- | --- |
| `/schemas/filtered` | Fragmento estrutural da operação e `x-ui` | UI dinâmica, validação de forma, hosts que hidratam schema para IA |
| `/schemas/catalog` | Lista enxuta de operações baseada em OpenAPI com links para o filtrado | Descoberta, índice documental, seletores de recurso, busca semântica |
| `/schemas/catalog/resources` | Descoberta leve de recursos e operações sem gerar OpenAPI | Catálogo rápido de recursos e capacidades estruturais |
| `/schemas/surfaces` | Metadados de experiência apontando para operação e schema canônicos | Navegação semântica, descoberta de UI |
| `/schemas/actions` | Metadados de comando apontando para operação e schemas canônicos | Descoberta de workflow |
| `/schemas/domain` | Nós, arestas, evidências e glossário derivados | Assistência semântica, políticas, ingestão em bases de conhecimento |
| `.../capabilities` | Retrato da disponibilidade agregada | Clientes que precisam saber o que é permitido no contexto |

Consequências para quem escreve:

- Nunca documente uma surface ou action como se ela tivesse payload próprio.
- Nunca use `description` para prometer campo, request, response ou efeito
  que não existe na operação real.
- Nunca trate `/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`,
  `/schemas/domain` ou `capabilities` como substitutos de `/schemas/filtered`.
- Não use o catálogo semântico para corrigir um DTO mal modelado.

Se a descrição precisar explicar campos de entrada ou saída, confira primeiro
o schema real em `/schemas/filtered` e a operação OpenAPI.

### O caminho do texto

Em linhas gerais: o Springdoc gera o OpenAPI por grupo. O starter obtém e
guarda esse JSON (`OpenApiDocumentService`), resolve a operação canônica
(`CanonicalOperationResolver`) e deriva URLs e ids de schema alinhados ao
filtrado (`SchemaReferenceResolver`). As annotations Praxis nos métodos
alimentam os registros que expõem surfaces e actions. O catálogo de domínio
junta esse material com as propriedades do schema OpenAPI, como a
`description` dos campos.

Ao revisar um texto, pense em onde ele entra nesse caminho, e não apenas em
como ele aparece no Swagger UI.

### Fallback automático em `/schemas/catalog` e `/schemas/catalog/resources`

Os catálogos nunca publicam `summary` ou `description` vazios. Quando falta um
deles, eles preenchem assim:

| Situação no `@Operation` | O que o catálogo publica |
| --- | --- |
| Sem `summary` e sem `description` | `summary` montado com verbo + rótulo do recurso (último segmento fixo do path em `/schemas/catalog`, ou `@ApiResource.title` antes do segmento do path em `/schemas/catalog/resources`, como "Listar Folhas") **e** `description` = `"Endpoint para "` seguido desse `summary` em minúsculas |
| Com `summary`, sem `description` | `description` = `"Endpoint para "` seguido do `summary` em minúsculas |
| Sem `summary`, com `description` | `summary` = a própria `description` |

Isso não é neutro. O texto de reserva entra no mesmo payload usado para
descoberta e compete com o texto curado nas buscas. Declare sempre `summary`
e `description`.

### O que `capabilities` carrega

O retrato de `capabilities` agrega disponibilidade: operações canônicas,
surfaces e actions. Os títulos e descrições úteis vêm dos itens de surface e
action embutidos. Melhorar `@UiSurface`, `@WorkflowAction` e `@Operation`
melhora o que esse endpoint devolve.

### Heurística de governança e modo estrito

Em `/schemas/domain`, campos sem `@DomainGovernance` ou `@DomainLineage`
explícitos podem receber uma classificação por heurística, a partir do nome do
campo, do `title`, da `description` e do `format` do schema. Essas
classificações são marcadas com `source = "dto-field-heuristic"`.

A governança declarada explicitamente é publicada conforme a origem:

- `source = "java.annotation"` quando declarada com `@DomainGovernance`;
- `source = "java.lineage"` quando herdada apenas via `@DomainLineage`;
- `source = "java.lineage+annotation"` quando combina `@DomainLineage` e
  `@DomainGovernance` local.

O modo estrito (`GET /schemas/domain?strict=true`) torna fail-closed a
resolução de schemas: exige `resource` ou `group` explícito e falha quando um
schema canônico declarado não pode ser resolvido. Ele não rejeita campos sem
`@DomainGovernance`. A classificação heurística continua valendo nesse modo.
Quem precisa separar governança declarada de inferida deve excluir
`source = "dto-field-heuristic"` (ou aceitar os três valores declarados acima)
em vez de filtrar apenas por `"java.annotation"`, para não descartar campos com
`@DomainLineage`.

## 7. Lista de verificação

Use esta lista para revisar annotations, suas ou de outra pessoa. Em todos os
itens, "sim" significa aprovado. Um único "não" reprova a revisão.

**Leitura do recurso**

1. Controller, DTOs, FilterDTO, service e entidade ou projeção foram lidos
   antes de escrever?
2. Todo texto menciona somente campos, relações e efeitos que existem no
   código?
3. Todo efeito colateral relevante da operação está descrito?

**Texto**

4. O texto deixaria de fazer sentido se fosse colado em outro recurso?
5. Cada `summary` diferencia a operação das outras do mesmo recurso?
6. Cada `description` explica a finalidade de negócio, e não a técnica HTTP?
7. Os textos estão livres de negações que citam assuntos fora do escopo da
   operação?
8. Os textos estão em PT-BR correto, com acentos?
9. Os textos usam o vocabulário do contrato, sem `status`, `workflow` ou
   termos equivalentes onde o DTO não tem esses conceitos?

**Annotations**

10. Todo `@Operation` tem `summary` e `description` próprios, sem depender do
    fallback do catálogo nem do texto genérico da classe-base?
11. Toda `@UiSurface`, `@WorkflowAction` e `@ResourceIntent` tem
    `description`?
12. `@ResourceIntent` descreve escrita parcial do recurso, e não workflow?
13. `@UiSurface` descreve a experiência, sem descrever payload nem contrato
    paralelo?
14. `@WorkflowAction` descreve um comando de negócio, e não manutenção
    cadastral?
15. `successMessage` promete só o que o service garante?
16. `tags` agrupam por assunto real, sem servir de lista de palavras-chave?
17. `@Schema.description` explica o campo no domínio, sem repetir o label nem
    o nome da propriedade?
18. Os ids de domínio têm significado, seguem a convenção de idioma adotada pelo
    host em `kebab-case` sem acento e não colidem com ids reservados?
19. `resourceKey` continua representando a identidade semântica do recurso,
    sem ter sido alterado por causa de path ou nome de controller?

**Contrato e governança**

20. O texto preserva `/schemas/filtered` como fonte estrutural, sem tratar
    catálogos, `/schemas/domain` ou `capabilities` como fonte de payload?
21. Para campos sensíveis, o texto de `@Schema` evita palavras que acionariam
    a heurística de governança por engano?
22. `legalBasisRef`, quando presente, cita norma e vem acompanhado de
    `legalPurpose`?
23. `@UiAnalytics`, quando presente, está coerente com o `summary` e a
    `description` da mesma operação?
24. As referências de política publicam só identidade, versão e atestação,
    sem regra executável nem dados de runtime?
25. `operationId` e `tags` permanecem estáveis e coerentes com o agrupamento?
26. Os exemplos OpenAPI refletem o contrato validado?

**Processo**

27. Os textos foram escritos um a um, sem script nem preenchimento em lote?
28. README, índices e exemplos derivados foram atualizados quando necessário?

### O que o revisor automático já confere

O `SemanticMetadataReviewer` emite achados para parte desta lista (a tabela
abaixo destaca os achados diretamente ligados a texto, rótulo, finalidade legal
e governança). Um achado do revisor não substitui a leitura, mas evita os erros
mais comuns.

| Achado | O que detecta |
| --- | --- |
| `schema-description-missing` | Campo sem `@Schema(description)` |
| `schema-description-copies-ui-label` | Descrição que repete o label de `@UISchema` |
| `schema-description-derived-from-field-name` | Descrição derivada do nome do campo |
| `preset-without-domain-description` | Campo com `UISchemaPreset` mas sem `@Schema(description)` explícito |
| `ui-label-looks-like-sentence` | Label de `@UISchema` com mais de 36 caracteres ou terminado em ponto |
| `quick-filter-label-blank`, `quick-filter-label-sentence-like` | `@QuickFilter` com rótulo vazio, longo demais ou em forma de frase |
| `uischema-option-label-blank`, `uischema-option-label-looks-like-sentence` | `@UiOption` com rótulo vazio ou em forma de frase |
| `resource-fact-description-missing`, `resource-fact-label-missing`, `resource-fact-label-looks-like-sentence` | `@ResourceFact` sem descrição, sem rótulo ou com rótulo em forma de frase |
| `form-layout-section-title-blank`, `uirange-preset-label-blank` | Seção de formulário sem título ou preset de faixa sem rótulo |
| `legal-basis-without-legal-purpose` | `legalBasisRef` sem `legalPurpose` |
| `legal-purpose-without-legal-basis-ref` | `legalPurpose` declarado sem `legalBasisRef` |
| `item-detail-surface-missing` | Controller sem nenhuma `@UiSurface` do próprio item (`scope = ITEM`, `kind` `VIEW` ou `READ_PROJECTION` e `relatedChildResourceKey` vazio) |
| `lineage-governance-weakened` | Governança do DTO mais fraca que a da origem |

O revisor ainda não confere `description` ausente em `@Operation`,
`@UiSurface`, `@WorkflowAction` e `@ResourceIntent`, nem acentuação, nem
negações fora de escopo. Esses itens dependem da revisão humana.

## 8. Galeria de exemplos

### Texto genérico

Ruim:

```text
Atualiza o registro informado.
```

Bom:

```text
Mantém dados cadastrais do dependente, parentesco, data de nascimento e vínculo
com o funcionário titular para benefícios, conferência familiar e atendimento
administrativo.
```

O ruim serviria para qualquer recurso. O bom só serve para dependentes.

### Texto tecnicamente correto, semanticamente pobre

Ruim:

```text
Retorna dados paginados.
```

Bom:

```text
Navega por períodos de ausência usando cursor, preservando filtros por
funcionário, tipo e janela de datas em calendários de RH, tabelas operacionais
e painéis de disponibilidade.
```

O ruim é verdadeiro e inútil: toda consulta paginada retorna dados paginados.

### Texto rico demais e falso

Ruim:

```text
Calcula provisões, encargos, benefícios, repasses bancários e conformidade
trabalhista.
```

Bom:

```text
Lista folhas de pagamento por funcionário, ano, mês, data de pagamento,
salário bruto, descontos e salário líquido para conferência mensal e fechamento
financeiro.
```

O ruim é o mais perigoso dos três. Ele parece completo e faz o assistente
oferecer cálculos que a operação não executa.

### Texto gerado a partir do nome

Não gere descrições em lote a partir de:

- `@UISchema(label = "...")`;
- nomes de propriedade em camelCase;
- nomes de método;
- nomes de endpoint;
- sinônimos genéricos;
- listas fixas de palavras-chave por domínio.

Esse padrão produz texto aparentemente rico, mas semanticamente fraco. Ele
degrada OpenAPI, catálogos, busca semântica e assistentes, porque aumenta o
vocabulário sem aumentar a verdade de domínio.

## 9. Para agentes de IA

Esta seção é para agentes que editam annotations. Tudo o que vem antes também
vale para você.

Padrão de trabalho:

1. Avalie o alcance da mudança seguindo a governança do seu repositório:
   lembre-se de que o texto de uma annotation faz parte do contrato público
   publicado (OpenAPI, `/schemas/catalog`, `/schemas/domain`, surfaces e
   actions), não é apenas comentário interno.
2. Identifique a fonte canônica de cada texto: o controller para operações,
   surfaces e actions; o DTO para campos.
3. Leia o recurso inteiro antes de editar, conforme a
   [Regra 1](#regra-1-leia-o-recurso-antes-de-escrever).
4. Escreva ou revise poucos textos por vez.
5. Compare cada texto com DTO, filtro e service.
6. Busque os termos que costumam indicar problema:
   - `sem alterar`
   - `não altera` e `nao altera`
   - `status`
   - `lookup`
   - `dashboard`
   - `surface`
   - `CRUD`
   - `Endpoint para`, sinal de fallback do `/schemas/catalog`
   - `Filtrar registros` e `Listar itens`, textos genéricos da classe-base
   - palavras sem acento em texto publicado, como `nao`, `situacao` e
     `operacao`
7. Rode o `SemanticMetadataReviewer` e trate os achados.
8. Peça a revisão de outro agente ou de uma pessoa quando a mudança for
   ampla.
9. Valide o diff e os links de documentação.

Não use script nem heurística para preencher descrições em lote. Não escreva
como fato o que você não conferiu no código. Quando não souber, registre a
pendência em vez de preencher.

## Apêndice A: filtros para investigações operacionais

Este apêndice trata de modelagem, e não de redação. Ele está aqui porque a
qualidade do texto depende de o filtro existir.

Para que um assistente responda a perguntas como a da
[seção 1](#1-o-problema-uma-pergunta-que-o-sistema-não-consegue-responder), o
contrato publicado precisa de três propriedades:

1. **Vocabulário humano nos filtros de organização e classificação.** Um
   usuário nunca pergunta por `setor = "03.01.01"` ou `companyCode = 1`. O
   `FilterDTO` precisa publicar filtros sobre nomes legíveis, tipos de unidade
   e categorias de negócio, como `lotacao.nome`, `lotacao.tipoSetor`,
   `vinculo.categoria` e `cargoEntidade.nome`. O `@Schema(description = ...)`
   deve listar os valores de domínio aceitos, como `SAUDE`, `MAGISTERIO`,
   `GUARDA_MUNICIPAL`, `UNIDADE_SAUDE` e `ESCOLA`.
2. **Predicados explícitos de ausência, omissão ou estagnação.** Além de
   janelas positivas (`IN_LAST_DAYS`, `IN_NEXT_DAYS`), publique filtros que
   provem a ausência de um evento ou estado (`IS_NULL`, `IS_FALSE`), como
   `semHomologacaoEstagio` e `semParcelaProgramada`. O `@Schema(description)`
   deve explicar qual omissão ou inatividade o filtro audita.
3. **Projeções analíticas que cruzam domínios.** Perguntas que cruzam vários
   subdomínios com cálculos agregados ou temporais devem ser atendidas por
   recursos de leitura consolidados (`AbstractReadOnlyResourceController`). O
   `@Schema(description)` do DTO e o `@Operation` de `/filter` devem declarar
   as dimensões cruzadas, os indicadores pré-calculados (`@ResourceFact`) e as
   projeções analíticas (`@UiAnalytics`).

Para decidir quais filtros e recursos criar, use o
[Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) e o
[Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md).

## Glossário

| Termo | Significado neste guia |
| --- | --- |
| Action | Comando explícito de negócio, declarado com `@WorkflowAction` |
| Annotation | Anotação Java, como `@Operation` ou `@UiSurface` |
| Capability | Retrato agregado do que é permitido em um recurso ou item |
| Descoberta (discovery) | Capacidade de um cliente ou assistente encontrar operações, experiências e comandos sem conhecê-los de antemão |
| Fail-closed | Comportamento de falhar em vez de prosseguir com informação incompleta |
| Fallback | Valor de reserva usado quando o valor declarado está ausente |
| Grounding | Ancoragem da resposta de um assistente em dados publicados pela aplicação |
| Host | Aplicação que usa o `praxis-metadata-starter` |
| Payload | Dados enviados ou devolvidos por uma operação |
| Projeção | Visão de leitura derivada de uma ou mais entidades |
| Runtime | Componentes que executam a aplicação, como o runtime Angular que monta as telas |
| Surface | Experiência de UI descoberta semanticamente, declarada com `@UiSurface` |
| Texto semântico | Texto publicado que descreve o significado de negócio de um elemento do contrato |

## Relação com os demais guias

- Use o [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) para criar uma aplicação nova.
- Use o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) para adicionar um recurso metadata-driven.
- Use o [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) para decidir se algo é resource, surface, action ou capability.
- Use o [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) para entender o contrato semântico completo além de operações cadastrais básicas.
- Consulte [Semantic Metadata Authoring](SEMANTIC-METADATA-AUTHORING.md) para presets, formatação e os achados do revisor.
- Consulte o [Hub de Conceitos Fundamentais](../concepts/index.md) e [Ontologia de Domínio e Grounding AI-Native](../concepts/ai-native-domain-ontology-and-grounding.md) para entender como `@Schema`, `@DomainGovernance` e `@DomainLineage` alimentam `/schemas/domain`.
- Use este Guia 06 para escrever os textos que tornam esse contrato legível por humanos, LLMs e consumidores documentais.
