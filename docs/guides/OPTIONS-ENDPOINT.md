# Options (id/label) e option-sources

> **Autoria de caminhos:** use constantes de compilação do `ApiPaths` do host em
> controllers, DTOs/FilterDTOs, comandos e registro de fontes; não espalhe caminhos
> de lookup. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).


Guia canonico para publicar selects metadata-driven no
`praxis-metadata-starter`.

## Estratégias de busca

Lookups que aceitam mais de uma intenção podem publicar
`filtering.searchStrategies` e, opcionalmente, `filtering.defaultSearchStrategy`.
Cada item tem uma `key` única, um `kind` e o limite mínimo. O cliente envia a
intenção em `searchStrategy`:

- com uma única estratégia declarada, o runtime a seleciona automaticamente;
- com duas ou mais estratégias, se `filtering.defaultSearchStrategy` estiver
  declarada no contrato, o servidor e o runtime a assumem como intenção padrão;
  se `defaultSearchStrategy` for omitida, a escolha explícita continua
  obrigatória (o runtime nunca infere código, nome ou documento a partir do texto).

Uma estratégia pode declarar `inputFormat=digits` quando o código de negócio é
estritamente numérico. O runtime rejeita outros caracteres antes de resolver o
provider. O default compatível é `text`; o formato público não revela coluna,
parâmetro, SQL nem binding interno.

Na busca textual descritiva (`searchMode` diferente de `exact`/`none` e estratégias
que não sejam `normalized-document`, `inputFormat=digits` ou `business-code`), o
executor JPA aplica tokenização Omnibox multi-token por espaço (até 5 tokens com
escape de `%`, `_` e `\`), exigindo que todos os tokens combinem em pelo menos um
dos `searchPropertyPaths`. Estratégias `normalized-document` (`CPF`/`CNPJ` sem
pontuação), `inputFormat=digits` e `business-code` preservam o termo íntegro sem
divisão por espaços.

`normalized-document` aceita dígitos com separadores visuais e encaminha apenas
os dígitos ao provider; o mínimo é avaliado depois da normalização. A validação
de checksum ou de documentos aceitos pelo domínio continua no provider. Nenhum
documento, argumento interno, SQL ou contexto de execução pode ser publicado
em metadata ou em `OptionDTO.extra`.

## Contrato publico

Endpoints canonicos:

- `POST /{resource}/options/filter`
- `GET /{resource}/options/by-ids?ids=1&ids=2`
- `POST /{resource}/option-sources/{sourceKey}/options/filter`
- `GET /{resource}/option-sources/{sourceKey}/options/by-ids?ids=a&ids=b`
- `POST /{resource}/option-sources/{sourceKey}/options/by-ids`

Para selected-value reload por IDs autossuficientes, use
`GET .../options/by-ids?ids=...`. Quando a reidratacao precisar de contexto
publico, dependencias declaradas ou filtro tipado, use
`POST .../option-sources/{sourceKey}/options/by-ids` com
`OptionSourceByIdsRequest<FilterDTO>`:

```json
{
  "filter": {},
  "filters": [
    { "field": "status", "operator": "equals", "value": "ACTIVE" }
  ],
  "ids": ["1", "2"]
}
```

O service base propaga esse `filter` e os `filters` estruturados para o executor
JPA e para providers externos no mesmo nivel de extensao usado por
`OptionSourceFilterRequest`, preservando a ordem dos IDs e omitindo valores que
nao pertencem ao contexto solicitado.

Recursos JPA com row scope devem sobrescrever `normalizeOptionSourceFilter(...)`.
O starter chama esse hook antes de construir a `Specification` em `filter`, GET
`by-ids` e POST `by-ids`; `includeIds` tambem e resolvido pela mesma consulta
governada. A normalizacao ocorre mesmo quando a lista de IDs esta vazia, para que
autorizacao e escopo falhem fechado antes de qualquer retorno antecipado. O
filtro recebido deve ser intersectado com o escopo resolvido no servidor, nunca
ampliado nem derivado de labels ou headers controlados pelo cliente.

Em sources `PROVIDER_REQUIRED`, o payload publico continua sendo apenas criterio
de consulta. O provider deve aplicar tenant, principal e row scope a partir do
`OptionSourceExecutionContext` privado produzido por `OptionSourceContextResolver`;
nao trate `filterPayload`, `includeIds` ou `ids` como evidencia de autorizacao.

Para `option-sources/{sourceKey}/options/filter`, o contrato canônico de request
agora é um envelope único que cobre:

- `filter`: filtro legado do recurso hospedeiro
- `filters`: filtros estruturados do lookup
- `search`: quick search textual
- `sort`: chave metadata-driven de ordenação
- `includeIds`: IDs extras para manter reidratação/seleção fora da página atual

Forma publica de retorno:

- `options/filter` retorna `Page<OptionDTO<...>>`
- `options/by-ids` retorna `List<OptionDTO<...>>`
- `option-sources/*` preserva a mesma forma publica de `OptionDTO{id,label,extra?}`

Forma canônica de request para `option-sources/{sourceKey}/options/filter`:

```json
{
  "filter": {
    "companyId": 10
  },
  "filters": [
    { "field": "status", "operator": "in", "values": ["ACTIVE", "APPROVED"] },
    { "field": "validUntil", "operator": "after", "value": "2026-05-01" }
  ],
  "search": "acme",
  "sort": "validUntilDesc",
  "includeIds": ["sup_123"]
}
```

Compatibilidade transitória:

- payload legado puro do filtro do recurso ainda é aceito
- o starter o normaliza internamente para `{ "filter": ... }`
- `search`, `sort` e `includeIds` ainda podem entrar por query string, mas o alvo
  canônico para Cut B é o envelope acima

- direcao invalida em `?sort=...` retorna `422`; o starter nao normaliza valores
  desconhecidos silenciosamente para `ASC`

## Quando usar cada superficie

- `/{resource}/options/*`
  - use quando existe um recurso proprio para a selecao
  - exemplos: `funcionarios`, `cargos`, `departamentos`
- `/{resource}/option-sources/{sourceKey}/options/*`
  - use quando a fonte e derivada do proprio recurso atual e nao possui endpoint ou ciclo de vida proprio de recurso
  - exemplos tipicos: buckets categóricos, distinct values governados, dimensoes derivadas

Regra pratica:

- se existe um catalogo proprio e estavel, prefira `/{resource}/options/*`
- se a opcao nasce de dimensao derivada, prefira `option-sources`

## Definindo o label de options do proprio recurso

```java
public class Funcionario {
  @Id
  private Long id;

  @OptionLabel
  private String nomeCompleto;
}
```

Se nao houver anotacao, o framework aplica heuristicas como `getLabel`,
`getNomeCompleto` e `getNome`.

## Registrando option-sources no service

`option-sources` vem do `OptionSourceRegistry` exposto pelo service.

No baseline atual do starter, esse registry do proprio recurso e a fonte canonica da feature. Os controllers base, o enrich de `/schemas/filtered` e os endpoints `/{resource}/option-sources/{sourceKey}/options/*` usam a auto-configuracao padrao do starter; nao e necessario registrar `OptionSourceQueryExecutor` ou `OptionSourceEligibility` manualmente no host comum.

```java
private static final OptionSourceRegistry OPTION_SOURCES = OptionSourceRegistry.builder()
    .add(VwAnalyticsFolhaPagamento.class, new OptionSourceDescriptor(
        "payrollProfile",
        OptionSourceType.DISTINCT_DIMENSION,
        ApiPaths.HumanResources.VW_ANALYTICS_FOLHA_PAGAMENTO,
        "payrollProfile",
        "payrollProfile",
        "payrollProfile",
        "payrollProfile",
        List.of("competenciaBetween", "universo"),
        Map.of("universo", "universoContexto"),
        new OptionSourcePolicy(true, true, "contains", 0, 25, 100, true, false, "label")
    ))
    .build();

@Override
public OptionSourceRegistry getOptionSourceRegistry() {
    return OPTION_SOURCES;
}
```

Para lookups provider-backed configurados fora do registry publico, use
`OptionSourcePublicationInventory` em testes ou startup diagnostics para declarar
quais sourceKeys deveriam estar publicadas por qual resource owner. O
`OptionSourcePublicationDiagnostics` auto-configurado compara esse inventario com
o `OptionSourceRegistry` e aponta sources `UNPUBLISHED` ou
`RESOURCE_MISMATCH`.

Esse diagnostico nao substitui o registry. Se uma source configurada pelo
provider nao aparecer em `/{resource}/option-sources/{sourceKey}/options/*`,
corrija a publicacao no `OptionSourceRegistry` do recurso canonico, nao criando
endpoint local paralelo.

## O que vai para o schema em `/schemas/filtered`

Quando o `ApiDocsController` encontra um campo cujo nome coincide com a source
registrada para o `resourcePath`, ele enriquece o schema com `x-ui.optionSource`.

Importante:

- `x-ui.optionSource.resourcePath` e o path base do recurso
- `x-ui.optionSource.filterEndpoint` e `x-ui.optionSource.byIdsEndpoint` sao os endpoints canonicos quando publicados; runtimes antigos ainda podem compor `.../option-sources/{key}/options/filter`
- `x-ui.optionSource.selectedReloadPolicy` declara se a reidratacao por IDs e obrigatoria, suportada, dispensada por waiver ou nao aplicavel
- `x-ui.optionSource.invalidSortPolicy` declara se sort invalido deve ser rejeitado, ignorado ou tratado como nao suportado
- quando `optionSource` existe, ele passa a ser a referencia canonica preferencial sobre o shape `endpoint`
- dependencias de LOV/options devem ser publicadas em `x-ui.optionSource.dependsOn`; em DTOs, `@UISchema(dependsOn = "empresaId, filialId")` materializa essa chave automaticamente.

Essa cascata e declarativa: o runtime observa os campos dependentes e recarrega
as opcoes usando o contrato da option source. Nao modele esse fluxo como
callback `onChange`, script local ou roteamento por nome de campo. Se a mudanca
do campo aciona uma transicao real de negocio, publique uma operacao HTTP real
e catalogue-a com `@WorkflowAction`.

## Como descobrir catalogos amplos do resource owner

`/schemas/filtered` continua estritamente estrutural: ele publica
`properties.*.x-ui.optionSource` somente quando uma propriedade real do schema
referencia a source. Um `OptionSourceRegistry` tambem pode hospedar um catalogo
amplo com sources operacionais que nao correspondem a campos do DTO ou do
`FilterDTO` do recurso. Nesse caso, Praxis nao cria propriedades sinteticas.

Use a projecao semantica existente:

```http
GET /schemas/domain?resource={resourceKey}
```

Os nos `policy_hint` com binding `option_source` materializam os descriptors do
resource owner, incluindo `key`, `type`, `resourcePath`, `dependsOn`,
`dependencyFilterMap`, `filtering`, endpoints e politicas de reload/sort, e o
no `concept` do recurso tambem agrega a colecao resumida em
`metadata.optionSources` (em paridade com `metadata.readOnly` e
`metadata.capabilities`). O owner e resolvido pelo `resourceKey` canonico ja
publicado por surfaces/actions para o mesmo `resourcePath`; a derivacao pelo
path existe apenas como fallback para recursos legados.

Filtros obrigatorios sao aqueles com
`filtering.availableFilters[].required=true`. Nao publique um segundo array
`requiredFilters`, pois ele duplicaria a mesma regra. `executionMode`, nome do
provider, SQL, datasource e contexto privado do host tambem nao fazem parte da
projecao publica. Capabilities informam que as operacoes de option source
existem, mas nao duplicam o descriptor estrutural ou semantico.

## Como o Angular consome isso

O `praxis-ui-angular` ja tem consumo explicito para `option-sources`.

Fluxo real:

- o normalizador le `x-ui.optionSource`
- o normalizador preserva `optionSource.dependsOn` e `optionSource.dependencyFilterMap`
- o mapper normaliza `optionSource.resourcePath` e deriva `dependencyFields` para o runtime Angular quando nao houver `dependencyFields` explicito
- o select remoto passa a chamar:
  - `filterOptionSourceOptions(sourceKey, ...)`
  - `getOptionSourceOptionsByIds(sourceKey, ids)` para IDs autossuficientes
  - `POST .../option-sources/{sourceKey}/options/by-ids` quando a metadata exigir reload contextual

Exemplo real do quickstart:

- campo de UI observado: `universo`
- chave de filtro backend: `universoContexto`
- endpoint: `POST /api/human-resources/vw-analytics-folha-pagamento/option-sources/payrollProfile/options/filter`

Payload efetivo depois da traducao por `dependencyFilterMap`:

```json
{
  "competenciaBetween": {
    "start": "2026-01-01",
    "end": "2026-12-31"
  },
  "universoContexto": "Marvel",
  "search": "exec"
}
```

## Request canônico para filtros ricos de entity lookup

Quando `optionSource.type=RESOURCE_ENTITY` e `optionSource.filtering` existe, a
busca avançada e a busca inline usam o mesmo endpoint e o mesmo envelope.

Exemplo:

```json
{
  "filter": {
    "departmentId": 22
  },
  "filters": [
    { "field": "status", "operator": "equals", "value": "ACTIVE" },
    { "field": "department.id", "operator": "equals", "value": 22 }
  ],
  "search": "human",
  "sort": "admissionDateDesc"
}
```

Regras operacionais:

- `field` precisa existir em `optionSource.filtering.availableFilters`
- `operator` precisa ser suportado por aquele campo
- `sort` precisa corresponder a uma chave de `optionSource.filtering.sortOptions`
- combinações inválidas retornam `422`
- quando `sort` vier pela query string, a chave e a direcao sao validadas antes do
  provider; providers externos nao recebem `Pageable.sort` nao governado
- `unknown source` retorna `404`

Para fontes executadas por providers externos, veja tambem
[Implementando OptionSourceProvider externo](OPTION-SOURCE-PROVIDER-SPI.md).

## Suporte atual e limites

Cobertura confirmada hoje:

- o starter expoe os endpoints em controllers base
- o `ApiDocsController` publica `resource.capabilities.optionSources=true` somente quando o
  resource hospeda ao menos uma source aplicavel e possui executor/eligibility configurados;
  a mera presenca dos mappings herdados nao anuncia suporte
- o runtime Angular ja consome `optionSource`

Execucao atualmente implementada no starter:

- `DISTINCT_DIMENSION`
- `CATEGORICAL_BUCKET`
- `LIGHT_LOOKUP` quando o descriptor informa `propertyPath` ou o par
  `valuePropertyPath`/`labelPropertyPath`
- `RESOURCE_ENTITY` com `entityLookup` rico

Tipos ainda nao implementados de ponta a ponta no executor JPA:

- `STATIC_CANONICAL`

`LIGHT_LOOKUP` usa a mesma projecao leve `OptionDTO{id,label}` dos endpoints de
options comuns. Use esse tipo para catalogos auxiliares que precisam de uma fonte
nomeada, busca e reidratacao por IDs, mas nao precisam de `selectionPolicy`,
`detail`, `display` rico nem metadados de entidade corporativa. Para executar via
JPA compartilhado, publique `propertyPath` quando valor e label sao o mesmo campo,
ou `valuePropertyPath` e `labelPropertyPath` quando o ID e o texto vêm de campos
distintos.

`RESOURCE_ENTITY` com `entityLookup` tambem e executado pelo executor JPA padrao. Ele
usa `valuePropertyPath` como identificador, `labelPropertyPath` como label, aplica busca
nos `searchPropertyPaths`, reidrata por IDs e projeta `OptionDTO.extra` com chaves
governadas como `code`, `description`, `status`, `selectable`, `disabledReason`,
`detailHref`, `detailRoute`, `resourcePath`, `entityKey` e, quando `display.badgePropertyPaths`
estiver configurado, `badges`. Quando `display.fields[]` existir, o executor tambem
materializa `OptionDTO.extra.richFields[]` com `key`, `label`, `icon`, `presentation`,
`tone`, `format` e `value`, preservando a semantica rica para listas e valores
selecionados sem exigir convencao local no host.

O bloco `display` e a forma canonica de publicar a UX preferencial do lookup sem
amarrar a option-source a um componente especifico. Use `preset=directory` para
pessoas/funcionarios, `reference` para codigo + descricao, `status` quando o
estado operacional for central, `hierarchical` para arvores/caminhos, `rich` para
leitura completa generica e `compact` para filtros inline ou celulas densas.
Use `display.fields[]` para atributos que merecem tratamento visual proprio, como
cargo com icone, departamento como chip, status como badge ou uma data formatada.

Contrato minimo recomendado para Entity Lookup:

```json
{
  "controlType": "entityLookup",
  "optionSource": {
    "key": "company",
    "type": "RESOURCE_ENTITY",
    "resourcePath": "/api/companies",
    "entityKey": "company",
    "valuePropertyPath": "id",
    "labelPropertyPath": "legalName",
    "codePropertyPath": "code",
    "descriptionPropertyPaths": ["documentNumber", "city", "state"],
    "statusPropertyPath": "status",
    "searchPropertyPaths": ["code", "legalName", "documentNumber"],
    "filtering": {
      "availableFilters": [
        {
          "field": "status",
          "label": "Status",
          "type": "enum",
          "operators": ["equals", "in"],
          "defaultOperator": "in"
        },
        {
          "field": "city",
          "label": "Cidade",
          "type": "text",
          "operators": ["contains", "startsWith", "equals"],
          "defaultOperator": "contains"
        }
      ],
      "defaultFilters": {
        "status": ["ACTIVE"]
      },
      "sortOptions": [
        {
          "key": "legalNameAsc",
          "field": "legalName",
          "direction": "asc",
          "label": "Nome A-Z"
        }
      ],
      "defaultSort": "legalNameAsc",
      "quickFilterFields": ["code", "legalName", "documentNumber"],
      "searchPlaceholder": "Buscar fornecedor por codigo, nome ou documento"
    },
    "selectionPolicy": {
      "selectablePropertyPath": "selectable",
      "statusPropertyPath": "status",
      "allowedStatuses": ["ACTIVE"],
      "allowRetainInvalidExistingValue": true
    },
    "capabilities": {
      "filter": true,
      "byIds": true,
      "detail": true,
      "create": false
    },
    "detail": {
      "kind": "surface",
      "surfaceId": "view",
      "presentation": "drawer",
      "preferredWidget": "praxis-dynamic-form",
      "mode": "view"
    },
    "display": {
      "preset": "directory",
      "usage": "form",
      "density": "comfortable",
      "selectedLayout": "compact",
      "resultLayout": "list",
      "primaryPropertyPath": "legalName",
      "fields": [
        { "key": "document", "propertyPath": "documentNumber", "label": "Documento", "icon": "badge", "presentation": "chip", "tone": "neutral" },
        { "key": "city", "propertyPath": "city", "label": "Cidade", "icon": "location_on", "presentation": "text", "tone": "info" }
      ],
      "secondaryPropertyPaths": ["documentNumber", "city", "state"],
      "badgePropertyPaths": ["status"],
      "showAvatar": true,
      "showCode": true,
      "showDescription": true,
      "showStatus": true,
      "showBadges": true,
      "showResultCount": true,
      "statusLabelMap": {
        "ACTIVE": "Ativa",
        "BLOCKED": "Bloqueada"
      }
    }
  }
}
```

### Derivação por DTO, Linhagem JPA e Modal Tabular (`x-ui.optionSource.dialog`)

Para evitar duplicação entre `ResponseDTO`, entidade JPA e `FilterDTO`, utilize:

- **`EntityLookupDescriptor.directoryBuilderFromDto(entityKey, EmployeeResponseDTO.class, Employee.class)`**: resolve campos achatados do DTO para caminhos JPA reais via `DtoEntityPathResolver` (promove `@DomainLineage.sourcePaths[0]` na entidade raiz apenas quando `sourcePaths.length == 1` e `transformation != DERIVED`, e resolve FKs relacionadas via `@ResourceReference.valueField` -> `@JoinColumn`, falhando fechado em ambiguidade);
- **`LookupFilteringDescriptor.builderFromFilterDto(EmployeeFilterDTO.class, registrySnapshot)`**: deriva `availableFilters` exclusivamente de campos `@Filterable` reais (preenchendo opções estáticas `enum` e `optionSource` + `dependsOn` + `dependencyFilterMap` em filtros `reference`, validados pelo gate `P50` contra vazamento de campos restritos);
- **`LookupDialogDescriptor` + `LookupResultColumnDescriptor`**: publica o contrato tabular do modal avançado sob `x-ui.optionSource.dialog`.

```java
var filtering = LookupFilteringDescriptor
    .builderFromFilterDto(EmployeeFilterDTO.class, referenceRegistry)
    .includedFields("companyId", "departmentId", "status", "hireDateBetween")
    .quickFilterFields(List.of("status"))
    .sortOptions(List.of(
        new LookupSortOption("code", "employeeCode", "asc", "Matrícula"),
        new LookupSortOption("name", "fullName", "asc", "Nome A-Z")))
    .defaultSort("name")
    .searchStrategies(List.of(
        new LookupSearchStrategyDefinition("text", "descriptive-text", 2),
        new LookupSearchStrategyDefinition("code", "business-code", 1)))
    .defaultSearchStrategy("text")
    .build();

var dialog = LookupDialogDescriptor.builder()
    .enabled(true)
    .title("Diretório de colaboradores (Workforce)")
    .size("lg")
    .previewPanel(true)
    .resultColumns(List.of(
        new LookupResultColumnDescriptor("employeeCode", "Código", "code", "112px"),
        new LookupResultColumnDescriptor("fullName", "Colaborador", "label"),
        new LookupResultColumnDescriptor("description", "Cargo e Departamento", "description"),
        new LookupResultColumnDescriptor("status", "Situação", "status", "124px")))
    .build();

var lookup = EntityLookupDescriptor
    .directoryBuilderFromDto("workforce.employees", EmployeeResponseDTO.class, Employee.class)
    .filtering(filtering)
    .dialog(dialog)
    .build();
```

## Boas praticas

- use `option-sources` para dimensoes derivadas
- mantenha `filterField` explicito quando necessario
- use `dependsOn` para cascata
- use `dependencyFilterMap` quando o nome do campo dependente nao for a chave de filtro esperada pelo executor
- use `excludeSelfField=true` quando a source nao deve se autofiltrar
- para `OptionDTO`, mantenha `optionLabelKey=label` e `optionValueKey=id`
- publique `display.statusLabelMap` quando o estado canônico precisar de rótulo localizado;
  não traduza nem substitua o código usado por `selectionPolicy`
- nao use callbacks genericos de campo para recarregar options

## Troubleshooting e Debugging

### Problemas Comuns e Soluções

- **Endpoint Retorna 404**: Verifique se o controller herda de `AbstractResourceController` ou `AbstractReadOnlyResourceController` e se o `OptionSourceRegistry` esta registrado no service.
- **Opções Não Aparecem no Frontend**: Confirme que o campo no `@UISchema` tem nome idêntico à `key` do descriptor. Use o browser dev tools para inspecionar `/schemas/filtered` e ver se `x-ui.optionSource` está presente.
- **Busca Não Funciona**: Certifique-se de que `allowSearch: true` na `OptionSourcePolicy` e que o `searchMode` (ex.: "contains") é suportado pelo executor.
- **Paginação Quebrada**: Verifique `defaultPageSize` e `maxPageSize` na policy; o frontend deve enviar `page` e `size` no request.
- **Dependências em Cascata Não Filtram**: Garanta que `dependsOn` lista campos corretos e que o filtro aplicado inclui esses valores. Teste manualmente com `POST /option-sources/{key}/options/filter` incluindo filtros dependentes.
- **Performance Lenta**: Habilite `cacheable: true` se apropriado, ou otimize queries no service (ex.: use índices no banco para distinct values).
- **Erro de Validação**: Leia logs do servidor; descriptors inválidos (ex.: `key` nula) lançam `IllegalArgumentException` na criação.

### Como Testar Manualmente

Use ferramentas como Postman ou curl para testar endpoints:

- **Filtro de Opções**:
  ```bash
  curl -X POST "http://localhost:8080/api/resource/option-sources/universo/options/filter?page=0&size=10" \
    -H "Content-Type: application/json" \
    -d '{"search": "Empresa", "filter": {}}'
  ```
  Esperado: `Page<OptionDTO>` com `id`, `label` (`page`, `size` e `sort` são parâmetros de query; `filter`, `filters`, `search`, `searchStrategy`, `sort` e `includeIds` compõem `OptionSourceFilterRequest`).

- **Reidratação por IDs**:
  ```bash
  curl "http://localhost:8080/api/resource/option-sources/universo/options/by-ids?ids=1&ids=2"
  ```
  Esperado: array JSON top-level `List<OptionDTO>` para IDs encontrados,
  preservando a ordem solicitada. IDs inexistentes sao omitidos; respostas 200
  nao devem conter itens `null`.

- **Reidratação contextual por IDs**:
  ```bash
  curl -X POST "http://localhost:8080/api/resource/option-sources/universo/options/by-ids" \
    -H "Content-Type: application/json" \
    -d '{"filter": {"empresaId": 10}, "filters": [{"field": "status", "operator": "equals", "value": "ACTIVE"}], "ids": ["1", "2"]}'
  ```
  Esperado: `List<OptionDTO>` preservando a ordem dos IDs encontrados dentro do
  contexto publico informado em `filter` e validado contra `filters`.

- **Verificar Schema**:
  ```bash
  curl "http://localhost:8080/schemas/filtered"
  ```
  Procure por `x-ui.optionSource` nos campos.

### Logs Úteis

- Ative logs em `org.praxisplatform.uischema` para ver resolução de descriptors.
- No frontend, use console logs do Angular para erros de normalização.

## Exemplos Avançados

### Integrando com `StatsFieldRegistry`

Para `DISTINCT_DIMENSION`, o `StatsFieldRegistry` imutável do recurso fornece os caminhos estatísticos elegíveis que alimentam o executor de option-sources:

```java
// No service, construa o StatsFieldRegistry via builder imutável
@Override
public StatsFieldRegistry getStatsFieldRegistry() {
    return StatsFieldRegistry.builder()
            .categoricalGroupByBucket("universo", "universo")
            .build();
}

// Em seguida, registre a fonte no OptionSourceRegistry com OptionSourceType.DISTINCT_DIMENSION
```

Isso reaproveita a governança e os mapeamentos de caminho definidos para stats nas opções filtradas.

### Customizando `OptionDTO` com `extra`

O contrato `OptionDTO<ID>(ID id, String label, Map<String, Object> extra)` é um `record` Java imutável. Para enriquecer opções com metadados adicionais (ex.: `count` de ocorrências), construa um novo `OptionDTO` dentro de um `OptionSourceProvider` customizado (consulte [Implementando OptionSourceProvider externo](OPTION-SOURCE-PROVIDER-SPI.md)):

```java
// Em um OptionSourceProvider customizado, retorne OptionDTO com extra preenchido:
Page<OptionDTO<Object>> enriched = options.map(option ->
        new OptionDTO<>(option.id(), option.label(), Map.of("count", 42)));
```

### `optionSource` Como Contrato Canonico

Forma baseada em endpoint direto:
```json
{
  "campo": {
    "endpoint": "/options/filter",
    "valueField": "id",
    "displayField": "label"
  }
}
```

Forma canonica com OptionSource:
```json
{
  "campo": {
    "x-ui.optionSource": {
      "key": "campo",
      "type": "RESOURCE_ENTITY",
      "resourcePath": "/api/campo"
    }
  }
}
```

Publique `x-ui.optionSource` como contrato canonico. Endpoints diretos para
opcoes podem existir como implementacao operacional, mas nao devem redefinir a
semantica metadata-driven publicada.
