# Guia 06 — Redação Semântica de Annotations para IA

## Objetivo

Este guia define como pessoas e LLMs devem preencher textos semânticos em
annotations e descrições publicadas pelo `praxis-metadata-starter` e pelos hosts
que o consomem — peça essencial para **não construir IA ao lado da aplicação,
mas construir uma aplicação que, por definição, já seja legível e operável por
IA**, interfaces tradicionais, interfaces generativas e integrações.

Ele complementa:

- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 05 — Do Cadastro Básico ao Contrato Semântico](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md) e [Ontologia de Domínio e Grounding AI-Native](../concepts/ai-native-domain-ontology-and-grounding.md)

O foco aqui não é decidir se uma operação deve existir. O foco é escrever os
campos `summary`, `description`, `title`, `intent`, `tags`, `@Schema` e
metadados equivalentes de forma útil para:

- OpenAPI
- `/schemas/filtered`
- `/schemas/catalog`
- `/schemas/surfaces`
- `/schemas/actions`
- `/schemas/domain`
- `capabilities`
- catálogos documentais
- RAG
- assistentes de IA
- geração futura de UI sob demanda

## Regra central

Texto semântico é contrato de produto.

Não trate `description` como legenda técnica, tradução do nome do campo,
comentário cosmético ou texto gerado por heurística. A descrição deve explicar o
que o elemento representa no domínio, em qual contexto é usado, quais limites
tem e como se relaciona com o contrato real publicado pelo recurso.

## Contrato estrutural vs texto semântico

O texto semântico não muda a fonte da verdade estrutural.

No baseline atual:

- `/schemas/filtered` é a fonte estrutural canônica de request e response.
- `/schemas/catalog` resume as operações e aponta para os schemas filtrados; serve à
  descoberta documental e à indexação (por exemplo RAG).
- `/schemas/surfaces` publica discovery semântico de experiências de UI.
- `/schemas/actions` publica discovery semântico de comandos de negócio.
- `/schemas/domain` agrega vocabulário de domínio derivado das fontes acima,
  em formato orientado a runtime, RAG e LLMs; não substitui o filtrado nem os
  catálogos de surface/action.
- `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`
  agregam disponibilidade operacional (operações canônicas, surfaces e actions
  referenciadas); não publicam um payload paralelo ao contrato HTTP.

### Mapa rápido de superfícies

| Superfície | Papel principal | Consumo típico |
| --- | --- | --- |
| `/schemas/filtered` | Fragmento estrutural da operação + `x-ui` | UI dinâmica, validação de forma, hosts que hidratam schema para IA |
| `/schemas/catalog` | Lista enxuta de endpoints com links para o filtrado | Discovery, índice documental, pipelines RAG |
| `/schemas/surfaces` | Metadados de experiência apontando para operação e schema canônicos | Navegação semântica, discovery de UI |
| `/schemas/actions` | Metadados de comando apontando para operação e schemas canônicos | Discovery de workflow |
| `/schemas/domain` | Nos, arestas, evidências e glossário derivados | Assistência semântica, políticas, ingestão em stores de conhecimento |
| `.../capabilities` | Snapshot de disponibilidade agregada | Clientes que precisam saber o que é permitido no contexto |

### Pipeline de origem (visão de implementação)

Em linhas gerais: o Springdoc gera o OpenAPI por **grupo**; o starter obtém e cacheia
esse JSON (`OpenApiDocumentService`), resolve a operação canônica
(`CanonicalOperationResolver`) e deriva URLs e IDs de schema alinhados ao
filtrado (`SchemaReferenceResolver`). As annotations Praxis em métodos reais
alimentam registries que expõem surfaces e actions. O catálogo de domínio junta
esse material com propriedades do schema OpenAPI (por exemplo `description` de
campos). Ao revisar texto, pense em **onde ele entra nesse grafo**, não apenas
no Swagger UI.

### Fallback automático em `/schemas/catalog`

Se `summary` ou `description` da operação OpenAPI estiverem vazios, o starter
preenche valores genéricos a partir do verbo HTTP e do path (por exemplo
resumos do tipo "Filtrar X" ou "Endpoint para ..."). Isso **não** é neutro:
entra no mesmo payload usado para discovery e pode competir com texto curado em
buscas. Prefira sempre `@Operation(summary=..., description=...)` conscientes.

### O que o snapshot de `capabilities` carrega

O snapshot agrega **disponibilidade**: operações canônicas, surfaces e actions.
Títulos e descrições úteis para humanos e IA costumam vir dos itens de surface
e action embutidos, não de um campo isolado inventado no conceito de capability.
Melhorar `@UiSurface`, `@WorkflowAction` e `@Operation` melhora o que esse
endpoint devolve em conjunto.

Consequências:

- Nunca documente uma `surface` ou `action` como se ela tivesse payload próprio
  paralelo.
- Nunca use `description` para prometer campo, request, response ou efeito que
  não existe no endpoint real.
- Nunca trate `/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`,
  `/schemas/domain` ou `capabilities` como substitutos de `/schemas/filtered`.
- Sempre escreva textos que ajudam discovery sem redefinir contrato.

## Fontes obrigatórias antes de escrever

Antes de preencher ou revisar annotations, leia o recurso real.

No mínimo:

1. Controller e método HTTP real.
2. DTO de request.
3. DTO de response.
4. FilterDTO, quando existir.
5. Entidade ou view/projeção.
6. Service ou regra de negócio relevante.
7. Relacionamentos expostos por `...Id`, campos desnormalizados e options.
8. Constraints de validação.
9. Anotações de UI, governança, filtro, analytics ou workflow já existentes.

Se a descrição não pode ser defendida a partir dessas fontes, ela não deve ser
escrita como fato.

## O que nunca fazer

Não gere descrições em lote a partir de:

- `@UISchema(label = "...")`
- nomes de propriedade em camelCase
- nomes de método
- nomes de endpoint
- sinônimos genéricos
- listas fixas de palavras-chave por domínio

Esse padrão produz texto aparentemente rico, mas semanticamente fraco. Ele
degrada OpenAPI, catálogos, RAG e assistentes, porque aumenta o vocabulário sem
aumentar a verdade de domínio.

## Princípios de redação

### 0. Preserve `resourceKey` como identidade semântica

Antes de redigir annotations do recurso, confira se o `resourceKey` representa a
semântica canônica do recurso, não apenas a URL.

Exemplo:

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

O `resourcePath` pode mudar por roteamento, versão operacional ou reorganização
de paths. O `resourceKey` só deve mudar quando a identidade semântica do recurso
mudar.

Isso importa porque `@ResourceIntent`, `@UiSurface`, `@WorkflowAction`,
`/schemas/surfaces`, `/schemas/actions` e `capabilities` usam essa identidade
para discovery.

`@ApiGroup` publica a identidade visual e textual do bounded context em
`/schemas/catalog.groupVisual`. `@ApiResource` publica a identidade do recurso em
`resourceVisual`. Use esses campos para decisões semânticas de discovery; deixe
cor exata, gradiente e layout para o runtime oficial.

### 1. Escreva a ação de negócio, não a técnica HTTP

Prefira:

```text
Filtrar folhas por competência, colaborador e valores financeiros
```

Evite:

```text
Executar POST /filter com paginação
```

O path, verbo HTTP, paginação e schema já aparecem no contrato técnico. O texto
semântico deve explicar o motivo de negócio.

### 2. Seja específico sem inventar regra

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

A segunda pode até parecer executiva, mas introduz temas que podem não estar no
DTO, no filtro ou no service.

### 3. Não polua busca semântica com negações fora de escopo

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

### 4. Use o vocabulário real do contrato

Se o DTO possui `ativo`, não escreva `status` como se houvesse um enum de status.
Use `situação ativa`, `indicador ativo` ou `flag de atividade`, conforme o
domínio.

Se o DTO possui `pago: Boolean`, prefira `situação de pagamento` ou
`indicador de liquidação`, não `workflow de pagamento`, a menos que exista fluxo
real.

### 5. Preserve a fronteira entre resource, surface e action

- `resource` define payload e schema.
- `@ResourceIntent` nomeia uma intenção parcial ainda resource-oriented.
- `@UiSurface` descreve uma experiência de UI descoberta semanticamente.
- `@WorkflowAction` descreve comando explícito de negócio.
- `capabilities` agrega disponibilidade; não redefine contrato.

Não use uma `surface` para esconder action. Não use `WorkflowAction` para
rotular operações básicas de cadastro. Não descreva `capability` como se fosse fonte de payload.

### 6. Escreva em linguagem de domínio

Evite termos internos quando houver termo de negócio:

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

### 7. Mantenha PT-BR consistente

Use acentos e português correto em textos públicos. O contrato pode conter nomes
técnicos em inglês (`resourceKey`, `id`, enum, path), mas `title`, `summary` e
`description` devem ser escritos como documentação de produto.

### 8. Habilite investigações operacionais complexas com vocabulário humano e predicados de ausência

Quando um operador ou gestor pergunta ao assistente de IA algo como *"quero
investigar servidores da saúde que tiveram aumento superior a 30% sem
movimentação funcional nos últimos 3 meses"*, o motor de grounding (`api_metadata`
+ `/schemas/filtered` + `/schemas/domain`) depende de três propriedades no
contrato publicado:

1. **Vocabulário humano nos filtros relacionais de organização e classificação:**
   um usuário nunca pergunta por `setor = "03.01.01"` ou `companyCode = 1`. O
   `FilterDTO` precisa publicar filtros relacionais sobre nomes legíveis, tipos
   de unidade e categorias de negócio (`lotacao.nome`, `lotacao.tipoSetor`,
   `vinculo.categoria`, `cargoEntidade.nome`) e descrever explicitamente no
   `@Schema(description = ...)` os valores de domínio aceitos (ex.: `SAUDE`,
   `MAGISTERIO`, `GUARDA_MUNICIPAL`, `UNIDADE_SAUDE`, `ESCOLA`) para que o RAG
   e o planejador da LLM saibam traduzir a linguagem natural em predicados exatos;
2. **Predicados explícitos de ausência, omissão ou estagnação (`IS_NULL`,
   `IS_FALSE`, janelas anti-evento):** além de janelas positivas (`IN_LAST_DAYS`,
   `IN_NEXT_DAYS`), documente claramente os filtros que provam a *ausência* de
   um evento ou estado (ex.: `semHomologacaoEstagio`, `semSubstitutoDesignado`,
   `semParcelaProgramada`, `diasSemMovimentacaoFuncionalMin`), explicando no
   `@Schema(description)` qual omissão ou inatividade aquele filtro audita;
3. **Projeções analíticas cross-domain (`Radar*`):** perguntas que cruzam
   múltiplos subdomínios com cálculos agregados ou temporais devem ser atendidas
   por recursos read-only consolidados (`AbstractReadOnlyResourceController`)
   cujo `@Schema(description)` no DTO e na operação `/filter` declare
   explicitamente as dimensões cruzadas, os indicadores pré-calculados
   (`@ResourceFact`) e as projeções analíticas (`@UiAnalytics`).

## Como preencher `@Operation`

### `summary`

O `summary` deve ser curto, orientado à ação e específico o bastante para
diferenciar operações semelhantes.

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

### `description`

A `description` deve responder:

1. Quais campos ou dimensões reais participam da operação?
2. Qual caso de uso a operação atende?
3. Quais limites, pré-condições ou efeitos reais importam?
4. Que leitura de negócio o consumidor pode fazer?
5. Há relação com outro recurso ou projection?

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

## Como preencher `@ResourceIntent`

Use `@ResourceIntent` quando o método representa uma escrita parcial
resource-oriented, com DTO próprio e semântica própria.

### `id`

Deve ser estável, curto e semanticamente local ao recurso.

Bom:

```java
id = "profile"
id = "payment-schedule"
id = "contact-preferences"
```

Ruim:

```java
id = "patch1"
id = "custom-update"
id = "form-profile-v2"
```

### `title`

Use um título humano que indique a finalidade.

Prefira verbos de negócio claros:

```text
Atualizar perfil de contato
Ajustar agenda de pagamento
Manter preferências de notificação
```

`Manter` pode ser usado quando a operação cobre criação e atualização conceitual
ou quando o domínio fala em manutenção cadastral. Para um `PATCH` específico,
`Atualizar` ou `Ajustar` costumam ser mais precisos.

### `description`

Explique a finalidade da escrita parcial sem listar campos fora de escopo por
negação.

Boa:

```text
Atualiza dados de contato e apresentação do colaborador para manter canais de
comunicação e informações cadastrais de perfil.
```

Ruim:

```text
Atualiza contato sem alterar salário, cargo ou departamento.
```

Não omita o recorte afetado. A descrição deve deixar claro qual parte do mesmo
recurso está sendo mantida, mas sem transformar campos fora de escopo em
palavras-chave da operação.

### `order`

Use um valor estável quando o recurso expuser várias intenções de escrita
parcial. A ordem sugere prioridade em catálogos e discovery documental futuros;
evite reordenar sem motivo de produto.

## Como preencher `@UiSurface`

`@UiSurface` descreve uma experiência de UI sobre uma operação real.

Ela não define payload. Ela aponta para operação e schema canônicos.

### `id`

Identificador estável da experiência dentro do recurso.

Bom:

```java
id = "profile"
id = "payment-schedule"
id = "payroll-history"
```

Evite ids que expressem tecnologia, layout temporário ou versão visual:

```java
id = "modal1"
id = "new-screen"
id = "profile-card-v2"
```

### `kind`

Escolha o tipo semântico real da experiência entre os valores de `SurfaceKind`:

- `FORM`: formulário completo de criação ou edição do recurso
- `PARTIAL_FORM`: formulário que altera apenas parte do recurso
- `VIEW`: detalhe de leitura de um item
- `READ_PROJECTION`: projeção de leitura, como listagens e visões consolidadas
- `CHART`: visualização analítica
- `HIERARCHY_TREE`: árvore hierárquica

Não use `PARTIAL_FORM` apenas porque a tela é pequena. Use quando a operação
real recebe DTO parcial e altera parte do recurso.

### `scope`

Use:

- `COLLECTION` quando a experiência opera sobre coleção.
- `ITEM` quando depende de um recurso específico.

Lembre-se de que os catálogos de `ITEM` servem apenas à descoberta. Disponibilidade real por item vem
dos endpoints contextuais e de `capabilities`.

O registry também pode derivar **surfaces baseline** (por exemplo listagem,
detalhe, criação ou edição) para controllers na hierarquia metadata-driven,
além das explicitamente anotadas com `@UiSurface`. Ao revisar discovery,
confira essas entradas derivadas: `@Operation` e `@Schema` continuam sendo a
fonte textual principal para a operação por trás da surface.

### `title`

Título curto e orientado ao usuário.

Bom:

```text
Atualizar perfil de contato
Reagendar pagamento
Consultar histórico de folha
```

### `description`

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

Se a experiência depende de request/response, o texto deve remeter ao caso de
uso. O schema continua vindo da operação HTTP real resolvida via
`/schemas/filtered`.

### `intent`

Use intent como rótulo semântico estável para descoberta por assistentes.

Bom:

```java
intent = "profile"
intent = "payment-schedule"
intent = "payroll-history"
```

Não use frases longas, labels de UI ou nomes acoplados ao frontend.

### `tags`, `legalPurpose` e `legalBasisRef`

Tags devem ajudar agrupamento e discovery, sem virar um amontoado de palavras-chave. Quando a surface expuser dados pessoais, sensíveis, financeiros ou sujeitos à LGPD/compliance, preencha também `legalPurpose = LegalTreatmentPurpose.*` (`HUMAN_RESOURCES_ADMINISTRATION`, `PAYROLL_AND_TAX_COMPLIANCE`, `OFFICIAL_HEALTH_EXPERTISE`, `SOCIAL_SECURITY_AND_BENEFITS`, `ACTIVE_PUBLIC_TRANSPARENCY_LAI`, `EXTERNAL_AUDIT_CONTROL`, `EMPLOYEE_SELF_SERVICE`, `STATUTORY_LEGAL_OBLIGATION`, entre outros; a lista completa está no enum) e `legalBasisRef` (ex.: `"LGPD:ART_7_III"`, `"LGPD:ART_7_II"`, `"Lei 8.112/1990 art. 202"`), que são publicados em `/schemas/surfaces` e consumidos pelo PEP/PDP (`praxis-authz-*`).

Boas tags:

```java
tags = {"profile", "contact"}
tags = {"payroll", "schedule"}
tags = {"analytics", "read-projection"}
```

Evite adicionar tags de assuntos que a operação apenas nega ou tangencia.

## Como preencher `@WorkflowAction`

Use para comandos explícitos de negócio.

### `id`

Verbo estável de comando:

```java
id = "approve"
id = "reject"
id = "resubmit"
id = "bulk-approve"
```

### `title`

Verbo humano claro:

```text
Aprovar
Rejeitar
Reenviar
Aprovar eventos pendentes
```

### `description`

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
descrição não contradiz essas restrições. A action pode mencionar condições de
disponibilidade quando elas forem parte relevante do negócio, mas a fonte
operacional da disponibilidade continua nas propriedades da annotation e no
runtime.

### `successMessage`

Deve dizer o resultado esperado sem prometer efeitos que o service não garante.

Bom:

```text
Eventos pendentes aprovados com sucesso.
```

Ruim:

```text
Folha fechada, contabilizada e enviada ao banco.
```

### `scope`, `allowedStates`, `requiredAuthorities`, `legalPurpose` e `legalBasisRef`

Ao revisar uma action, valide também:

- `scope`: item ou coleção, conforme o endpoint real.
- `allowedStates`: estados reais em que o comando faz sentido.
- `requiredAuthorities`: autoridades exigidas pelo domínio ou segurança do host.
- `legalPurpose` (`LegalTreatmentPurpose`) e `legalBasisRef`: finalidade e base legal LGPD do ato administrativo/comando, publicadas em `/schemas/actions` e auditadas em decisões `decisionKind = AUTHORIZATION`.

Não use texto para compensar `scope`, estado ou autoridade mal modelados.

## Como preencher `@Schema`

Use `@Schema.description` em DTOs como documentação de domínio do contrato
público.

### Campo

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

### DTO

A descrição do DTO deve explicar o papel do contrato.

Boa:

```text
Cadastro de colaborador no domínio de RH: identificação civil, contato,
remuneração, vínculo funcional e sinalizadores operacionais.
```

Ruim:

```text
DTO de funcionário.
```

## Como preencher `@UISchema`

`@UISchema` descreve comportamento e apresentação de campo. Ele não substitui
`@Schema`.

Use:

- `label` para rótulo curto.
- `helpText` para micro-orientação de preenchimento.
- `description` quando houver explicação de apresentação ou uso visual.
- `controlType` quando o controle é conhecido.
- `group`, `order`, `icon`, `tableHidden`, `formHidden` para UX.

Não use `@UISchema(label)` como fonte automática para `@Schema.description`.
Label é rótulo; description é semântica.

## Governança de domínio e dados sensíveis

Quando o host usar anotações de governança (`@DomainGovernance`, `@DomainLineage`, `@AiUsagePolicy`), o texto deve ser ainda mais preciso:

- Em `@DomainGovernance`, prefira `preset = DomainGovernancePreset.*` (`LGPD_PERSONAL_ID`, `LGPD_PERSONAL_CONTACT`, `LGPD_PERSONAL_DATA`, `LGPD_SENSITIVE_DATA`, `CONFIDENTIAL_FINANCIAL`, `PUBLIC_TRANSPARENCY_REMUNERATION`, `SECURITY_CREDENTIAL`, `INTERNAL_OPERATIONAL`, `CONFIDENTIAL_OPERATIONAL`, `LEGAL_COMPLIANCE`) combinado com `reason` claro, `exportable` e `@AiUsagePolicy`. A annotation também pode ser aplicada à classe ou à interface (`@Target(ElementType.TYPE)`), com herança monotônica para os campos, e pode compor meta-annotations declaradas pelo próprio host (`ElementType.ANNOTATION_TYPE`, resolvidas por `ResolverUtils`). O starter não fornece meta-annotations de governança prontas; veja o exemplo abaixo. Os 9 atributos válidos de `@DomainGovernance` são `preset`, `kind`, `classification`, `dataCategory`, `complianceTags`, `exportable`, `aiUsage`, `reason` e `confidence`.
- Em atributos projetados a partir de entidades JPA ou classes ancestrais, adicione `@DomainLineage(attributeId = "...", sourceClass = ..., sourcePaths = {...}, transformation = ...)` mantendo `@DomainGovernance` no DTO; o starter publica a linhagem em `x-domain-governance.lineage` e o `SemanticMetadataReviewer` (achado `lineage-governance-weakened`) bloqueia qualquer enfraquecimento de classificação, exportabilidade ou política de IA em relação à origem.

Exemplo de meta-annotation composta, declarada no host:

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

Descreva:

- categoria real do dado
- finalidade legítima
- motivo de restrição (`reason`)
- uso esperado por IA (`AiVisibilityMode`, `AiTrainingUseMode`, `AiControlledUseMode`)
- relação com compliance ou política interna

Exemplo:

```text
Documento pessoal usado para identificação fiscal do colaborador.
```

Evite:

```text
Dado sensível.
```

Se o starter ou host publicar catálogo de domínio, essas descrições passam a
alimentar descoberta semântica, governança de regras (`decisionKind = BUSINESS`) e
políticas de autorização/mascaramento (`decisionKind = AUTHORIZATION`).

### Heurística em `/schemas/domain`, modo estrito (`?strict=true`) e texto em propriedades

No vocabulário agregado em `/schemas/domain`, classificações de governança para
campos sem `@DomainGovernance` explícito podem usar inferência heurística considerando
**nome do campo**, **`title` e `description` do schema OpenAPI**, `format` e padrões
textuais (marcados com `source = "dto-field-heuristic"`; a governança declarada por annotation
é publicada com `source = "java.annotation"`). O modo estrito (`GET /schemas/domain?strict=true`)
torna fail-closed a **resolução de schemas**: exige `resource` ou `group` explícito e falha quando
um schema canônico declarado não pode ser resolvido. Ele **não** rejeita campos sem
`@DomainGovernance`: a classificação heurística continua valendo nesse modo, e quem precisa
separar governança declarada de inferida deve filtrar pelo campo `source`. Isso implica:

- Evite metáforas ou jargão que **acionem** uma classe de governança sem que o
  dado seja realmente daquela categoria.
- Quando o dado for sensível, use vocabulário **alinhado ao contrato** (o que o
  campo realmente representa) para que classificação e auditoria façam sentido.
- `description` vazio ou genérico reduz explicabilidade no grafo de domínio; o
  nome do campo sozinho pode não bastar para contexto de IA.

## Catálogos sem schema inline

Surfaces, actions e capabilities devem referenciar operações e schemas
canônicos. Elas não devem duplicar payload. O mesmo vale para o material
derivado em `/schemas/domain`: ele **interpreta** schemas e annotations já
publicados, não corrige DTO mal modelado.

Ao escrever descrições:

- não descreva estrutura de request como se ela nascesse em `/schemas/surfaces`,
  `/schemas/actions` ou `/schemas/domain`
- não prometa resposta que não exista no método HTTP real
- não invente contrato alternativo para facilitar UI
- não use catálogo semântico para corrigir DTO mal modelado

Se a descrição precisar explicar campos de entrada ou saída, confira primeiro o
schema real em `/schemas/filtered` e a operação OpenAPI.

## Filtros e options

Filtros devem descrever critério de busca real, não apenas o tipo técnico.

Boa:

```text
Filtrar funcionários por cargo atualmente atribuído para recortes de lotação e
relatórios de RH.
```

Ruim:

```text
Filtro por cargoId.
```

Options devem explicar a finalidade da seleção:

```text
Produz opções compactas de departamentos para campos de seleção, busca,
filtros de estrutura organizacional e composição de vínculos de funcionários.
```

## Analytics e projections

Para views read-only, analytics e projections:

- deixe claro que é leitura ou projeção
- cite dimensões reais
- cite métricas reais
- não transforme projection em comando
- use nomes de métricas que coincidam com os do DTO e da annotation
- quando a experiência primária for visualização analítica, use
  `@UiSurface(kind = SurfaceKind.CHART)` e mantenha `@UiAnalytics` como fonte
  dos detalhes de projection, dimensões, métricas e apresentação

Boa:

```text
Agrupar salário líquido por universo, perfil ou composição de folha.
```

Ruim:

```text
Agrupar analytics.
```

### `@UiAnalytics` e `x-ui.analytics`

Operações de estatísticas podem ser anotadas com `@UiAnalytics`. O starter publica
um bloco **`x-ui.analytics`** no OpenAPI com projections, bindings e hints de
apresentação. O texto em `@Operation` deve estar **coerente** com ids, intents e
fontes declaradas na anotação; caso contrário, assistentes e clientes veem
descrição e metadata técnica divergentes.

Quando a leitura depende de uma política executada pelo domínio, use
`@AnalyticsPolicyReference` em `policyRefs` para publicar `policyId`,
`policyVersion`, papel, campo de resultado e os campos opcionais de atestação.
Não copie thresholds, expressões ou regras para a annotation. A referência
preserva provenance; ela não concede acesso nominal nem substitui a autorização
de actions e surfaces.

## operationId, tags e exemplos OpenAPI

### `operationId`

Mantenha **estável e único** dentro do escopo do grupo quando exposto. Ferramentas,
clientes gerados e ligações entre catálogos usam essa identidade. Renomear sem
necessidade quebra referências e confunde discovery.

### `tags`

Use tags como **eixo de agrupamento** no OpenAPI e no `/schemas/catalog`. Evite
tags decorativas, duplicadas ou excessivamente genéricas que não reflitam domínio
ou módulo real.

### Exemplos (`@ExampleObject`, `examples` no OpenAPI)

Exemplos entram no payload do `/schemas/catalog` e embutem contexto semântico
para humanos e para pipelines que os indexam. Prefira exemplos **alinhados à
validação e ao caso de uso**; dados fictícios inconsistentes com o DTO geram
ruído para IA e para conferência humana.

## Checklist de revisão para LLM/Codex

Antes de concluir uma alteração de annotations, responda:

1. Li DTO, FilterDTO, controller, service e entidade/projeção?
2. O texto menciona somente campos, relações e efeitos reais?
3. Alguma negação introduz palavras de outro domínio e pode poluir RAG?
4. O `summary` diferencia a operação de endpoints semelhantes?
5. A `description` explica finalidade de negócio, não apenas técnica HTTP?
6. `ResourceIntent`, `UiSurface` e `WorkflowAction` respeitam suas fronteiras?
7. `title` e `intent` são estáveis e reutilizáveis por assistentes?
8. `tags` ajudam discovery sem virar keyword stuffing?
9. `@Schema.description` explica o campo no domínio, e não o label?
10. `resourceKey` continua representando a identidade semântica do recurso?
11. O texto preserva `/schemas/filtered` como fonte estrutural canônica?
12. O texto evita schema inline em catálogos semânticos e não confunde
    `/schemas/domain` com fonte estrutural?
13. Revisei se `@Operation` evita depender só do fallback automático do
    `/schemas/catalog`?
14. Para campos sensíveis, o texto em `@Schema` não aciona a heurística de governança
    por engano nem esconde o tipo real do dado?
15. `@UiAnalytics` (se houver) está alinhado ao `summary`/`description` da mesma
    operação?
16. Policy references publicam somente identidade/versionamento e atestação,
    sem regra executável ou dados de runtime?
17. `operationId` e `tags` permanecem coerentes com agrupamento e ferramentas?
18. Exemplos OpenAPI refletem o contrato validado?
19. O texto está em PT-BR correto e coerente com o restante do recurso?
20. Não foi usado script ou heurística de preenchimento em lote?
21. A mudança exige atualizar README, índice, guia ou exemplo derivado?

## Critérios objetivos de rejeição

Não aprove uma revisão semântica se qualquer item abaixo for verdadeiro:

- O texto serviria igualmente para qualquer recurso.
- A descrição apenas repete o nome do campo, label ou método.
- O texto contradiz DTO, validação, mapper, service ou workflow real.
- O texto inventa regra, impacto, integração ou efeito não implementado.
- O texto omite efeito colateral relevante da operação real.
- O texto menciona domínios fora de escopo por negação e polui discovery.
- `@ResourceIntent` descreve workflow em vez de escrita parcial do recurso.
- `@UiSurface` descreve payload ou contrato paralelo.
- `@WorkflowAction` descreve manutenção cadastral básica ou patch de manutenção.
- `successMessage` promete resultado que o service não garante.
- `tags` foram usadas como lista de palavras-chave para melhorar busca.
- `@Schema.description` foi derivado de `@UISchema(label)` ou camelCase.
- `/schemas/catalog`, `/schemas/surfaces`, `/schemas/actions`,
  `/schemas/domain` ou `capabilities` aparecem como fonte estrutural em vez de
  discovery ou agregação derivada.
- `resourceKey` foi alterado por causa de path, nome de controller ou
  conveniência local, sem mudança semântica real do recurso.

## Padrão recomendado de trabalho para agentes

1. Classifique a mudança.
2. Identifique a fonte canônica.
3. Leia o recurso inteiro antes de editar.
4. Escreva ou revise poucos textos por vez.
5. Compare cada texto com DTO, filtro e service.
6. Faça busca por termos problemáticos:
   - `sem alterar`
   - `não altera` e `nao altera`
   - `status`
   - `lookup`
   - `dashboard`
   - `surface`
   - `CRUD`
   - `Endpoint para` (sinal típico de fallback do `/schemas/catalog`)
   - termos sem acento quando o texto público deve estar em PT-BR
7. Peça auditoria de outro agente quando a revisão for ampla.
8. Corrija problemas apontados.
9. Valide diff e links de documentação.

## Anti-exemplos comuns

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

## Relação com os demais guias

- Use o [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) para criar uma aplicação nova.
- Use o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) para adicionar um recurso metadata-driven.
- Use o [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) para decidir se algo é resource, surface, action ou capability.
- Use o [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) para explicar o contrato semântico completo além de operações cadastrais básicas.
- Consulte o [Hub de Conceitos Fundamentais](../concepts/index.md) e [Ontologia de Domínio e Grounding AI-Native](../concepts/ai-native-domain-ontology-and-grounding.md) para entender como `@Schema`, `@DomainGovernance` e `@DomainLineage` alimentam `/schemas/domain` e o grounding semântico.
- Use este Guia 06 para escrever os textos que tornam esse contrato legível por
  humanos, LLMs e consumidores documentais, incluindo o que flui para
  `/schemas/domain` e para snapshots de `capabilities` sem substituir o
  contrato estrutural do `/schemas/filtered`.
