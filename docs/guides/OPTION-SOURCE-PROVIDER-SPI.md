# Implementando `OptionSourceProvider` externo

> **Autoria de caminhos:** centralize caminhos de recurso e chaves de fonte (`sourceKey`) no `ApiPaths` do host; nunca espalhe URLs ou detalhes técnicos do provider em DTOs. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).

Use o SPI `OptionSourceProvider` quando o contrato público de uma *option-source* deve permanecer 100% canônico no Praxis (`/{resource}/option-sources/{sourceKey}/options/*` e `x-ui.optionSource`), mas a execução vem de uma fonte fora do executor JPA padrão do starter — como um catálogo externo, consulta registrada, *table function*, serviço remoto, banco legado ou outro mecanismo específico do host.

O núcleo do Praxis não conhece SQL, datasource, package, function, *bind parameters*, `providerConfig`, nomes de *adapter* nem detalhes de sistemas externos. Toda essa mecânica permanece encapsulada no provider privado do host.

## Como ler este guia

| Se você precisa... | Vá direto para |
| --- | --- |
| Entender o pipeline do SPI e como o starter resolve providers | [1. Arquitetura e pipeline de execução](#1-arquitetura-e-pipeline-de-execução) |
| Desligar o fallback JPA com `PROVIDER_REQUIRED` | [2. Quando usar `PROVIDER_REQUIRED`](#2-quando-usar-provider_required) |
| Implementar `supports`, `filter`, `byIds` e precedência (`Ordered`/`@Order`) | [3. Implementando `supports`, `filter`, `byIds` e ordenação](#3-implementando-supports-filter-byids-e-ordenação) |
| Entender o que o Praxis valida antes de chamar seu provider | [4. Validação prévia: sort, filtros, busca, dependências e `byIds`](#4-validação-prévia-sort-filtros-busca-dependências-e-byids) |
| Passar tenant, usuário e escopo privado com `OptionSourceContextResolver` | [5. Contexto privado do host e fronteira de segurança](#5-contexto-privado-do-host-e-fronteira-de-segurança) |
| Montar `OptionDTO` rico com mascaramento LGPD automático | [6. Materializando `OptionDTO` rico com `EntityLookupOptionMapper`](#6-materializando-optiondto-rico-com-entitylookupoptionmapper) |
| Validar catálogos amplos em `/schemas/domain` e evitar fontes não publicadas | [7. Prova pública e diagnóstico de publicação](#7-prova-pública-e-diagnóstico-de-publicação) |
| Desacoplar `X-Data-Version` da tabela JPA do recurso hospedeiro | [8. Versionamento de dataset (`X-Data-Version`)](#8-versionamento-de-dataset-x-data-version) |
| Revisar os testes obrigatórios antes de abrir PR | [9. Checklist de validação e leituras relacionadas](#9-checklist-de-validação-e-leituras-relacionadas) |

---

## 1. Arquitetura e pipeline de execução

Seguindo o padrão **SPI (*Service Provider Interface*) / Arquitetura Hexagonal (*Ports & Adapters*)**, um `OptionSourceProvider` é um mecanismo de **execução privada** por trás do contrato público de *option-sources* ([OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3), [JSON Schema](https://json-schema.org/) e [RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)) — ele nunca cria um endpoint paralelo nem altera o formato público de `x-ui.optionSource` ou `OptionDTO`, mantendo o isolamento de acesso no servidor ([OWASP API1:2023](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/) e [OWASP API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)).

```mermaid
flowchart LR
    REQ["Controller / InProcessOptionSourceService"] --> EXEC["CompositeOptionSourceQueryExecutor"]
    EXEC --> CTX["OptionSourceContextResolver (tenant, principal, row scope)"]
    CTX --> NORM["OptionSourceExecutionRequest (normalização de search e strategy)"]
    NORM --> VAL["OptionSourceRequestValidator (fail-closed)"]
    VAL -->|"Payload/policy inválido"| E422["422 Unprocessable Entity (provider não é chamado)"]
    VAL -->|"Capability desabilitada"| E501["501 Not Implemented"]
    VAL -->|"Válido"| REG["DefaultOptionSourceProviderRegistry (Ordered / @Order)"]
    REG -->|"suportado"| PROV["OptionSourceProvider do Host ou JpaOptionSourceProvider"]
    REG -->|"PROVIDER_REQUIRED sem match"| E501
    PROV --> OUT["Page ou List de OptionDTO (normalizado e ordenado)"]
```

Na auto-configuração padrão (`OpenApiUiSchemaAutoConfiguration`), toda requisição passa pelo seguinte pipeline determinístico:

1. **`CompositeOptionSourceQueryExecutor`** (bean canônico de `OptionSourceQueryExecutor`) recebe a chamada do controller ou do `InProcessOptionSourceService`.
2. **`OptionSourceContextResolver`** resolve o `OptionSourceExecutionContext` privado do host (tenant, principal, autoridades, escopo e atributos internos).
3. **`OptionSourceExecutionRequest`** normaliza `search` e `searchStrategy` conforme as regras declaradas no descritor.
4. **`OptionSourceRequestValidator`** valida capacidades, `allowSearch`, `minSearchChars`, `maxPageSize`, `includeIds`, `dependsOn`/`dependencyFilterMap`, filtros estruturados, `sortKey` e `Pageable.sort` **antes** de selecionar ou invocar qualquer provider.
5. **`DefaultOptionSourceProviderRegistry`** seleciona o `OptionSourceProvider` elegível de maior precedência (`Ordered` / `@Order`) cujo método `supports(...)` retorne `true`.
6. O provider executa `filter(request)` ou `byIds(request)`. No caso de `byIds`, o `CompositeOptionSourceQueryExecutor` ainda normaliza a lista retornada, removendo itens `null` ou sem `id` e reordenando o resultado conforme a ordem dos IDs solicitados.

> **Regra de auto-configuração:** registre apenas seus beans `OptionSourceProvider` (e, se necessário, `OptionSourceContextResolver`). **Não** registre um segundo bean `OptionSourceQueryExecutor` nem exponha `JpaOptionSourceQueryExecutor` como bean Spring, pois o executor composto já coordena o `JpaOptionSourceProvider` como fallback padrão.

---

## 2. Quando usar `PROVIDER_REQUIRED`

Use `OptionSourceExecutionMode.PROVIDER_REQUIRED` sempre que a fonte **não puder** ser executada pelo fallback JPA padrão do starter.

```java
new OptionSourceDescriptor(
    "externalLookup",
    OptionSourceType.LIGHT_LOOKUP,
    ApiPaths.Catalog.EXTERNAL_ITEMS,
    null,
    null,
    "label",
    "id",
    List.of("companyId"),
    Map.of("companyId", "companyId"),
    new OptionSourcePolicy(false, true, "contains", 3, 10, 20, false, false, "label")
).withExecutionMode(OptionSourceExecutionMode.PROVIDER_REQUIRED);
```

Regras importantes ao declarar o descritor:

- **`sourceKey` segura para URL:** use apenas caracteres correspondentes a `[A-Za-z0-9][A-Za-z0-9._-]*`. Como a chave compõe `/{resource}/option-sources/{sourceKey}/options/*`, barras, espaços ou caminhos internos não devem ir na `sourceKey` — mantenha-os na configuração privada do provider.
- **Falha controlada sem fallback JPA:** se nenhum provider suportar uma fonte `PROVIDER_REQUIRED` para a operação solicitada, o registry lança `OptionSourceProviderNotFoundException` (subclasse de `UnsupportedOperationException`), traduzida pelo controller base para **HTTP `501 Not Implemented`**. O starter nunca tenta resolver caminhos JPA por acidente.
- **Sem `includeIds` sem suporte real:** em catálogos externos leves, prefira `allowIncludeIds = false` na `OptionSourcePolicy` e exponha a reidratação pelo endpoint canônico `.../options/by-ids`, salvo quando o provider realmente mesclar `includeIds` na primeira página.

---

## 3. Implementando `supports`, `filter`, `byIds` e ordenação

Implemente `OptionSourceProvider` como um componente Spring e declare precedência explícita com `Ordered` ou `@Order` para preceder o `JpaOptionSourceProvider` (que opera com `Ordered.LOWEST_PRECEDENCE`).

```java
@Component
public class ExternalLookupOptionSourceProvider implements OptionSourceProvider, Ordered {

    @Override
    public boolean supports(
            OptionSourceDescriptor descriptor,
            OptionSourceExecutionContext context,
            OptionSourceOperation operation
    ) {
        return descriptor != null
                && "externalLookup".equals(descriptor.key())
                && ApiPaths.Catalog.EXTERNAL_ITEMS.equals(descriptor.resourcePath())
                && (operation == OptionSourceOperation.FILTER || operation == OptionSourceOperation.BY_IDS);
    }

    @Override
    public Page<OptionDTO<Object>> filter(OptionSourceExecutionRequest<?> request) {
        String tenantId = request.context().tenant().orElseThrow();
        Object companyId = extractFilterValue(request.filterPayload(), "companyId");
        String search = request.search();
        String sortKey = request.sortKey();
        Pageable pageable = request.pageable();

        // Execute aqui a consulta tipada no backend do host aplicando tenantId e companyId.
        return Page.empty(pageable);
    }

    @Override
    public List<OptionDTO<Object>> byIds(OptionSourceExecutionRequest<?> request) {
        String tenantId = request.context().tenant().orElseThrow();
        if (request.ids().isEmpty()) {
            return List.of();
        }
        // Reidrate somente os IDs autorizados para tenantId (e filterPayload/filters quando contextual).
        return request.ids().stream()
                .map(String::valueOf)
                .map(id -> new OptionDTO<Object>(id, "Label " + id, Map.of()))
                .toList();
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    private Object extractFilterValue(Object filterPayload, String field) {
        if (filterPayload instanceof Map<?, ?> map) {
            return map.get(field);
        }
        return EntityLookupOptionMapper.readPropertyPath(filterPayload, field);
    }
}
```

### Resolução de conflitos entre providers

- O `DefaultOptionSourceProviderRegistry` percorre os providers em ordem crescente de precedência (`Ordered` / `@Order`).
- Se **dois providers com a mesma prioridade** retornarem `supports(...) == true` para a mesma fonte e operação, o registry falha explicitamente com `AmbiguousOptionSourceProviderException` (**HTTP `501`**), sem escolher um implicitamente e sem vazar nomes internos de classes na resposta HTTP.

---

## 4. Validação prévia: sort, filtros, busca, dependências e `byIds`

O Praxis valida a semântica pública da requisição **antes** de resolver ou invocar o provider. Entradas inválidas falham com **`422 Unprocessable Entity`** (ou **`501`** quando a capacidade está desabilitada) sem que `supports`, `filter` ou `byIds` sejam chamados.

### Ordenação (`sortKey` e `Pageable`)

O `OptionSourceRequestValidator` governa tanto `request.sortKey()` quanto `request.pageable().getSort()`:

- se `optionSource.filtering.sortOptions` existir, `sort` precisa ser uma das chaves publicadas ali;
- se a fonte não declarar `sortOptions`, apenas os aliases legados `id` e `label` são aceitos;
- direção inválida em `?sort=campo,direcao` retorna `422` (sem fallback silencioso para `ASC`);
- no provider externo, prefira `request.sortKey()` mapeado via `switch`/`Map` tipado para escolher a ordenação interna — **nunca** interpole nenhum valor público diretamente em SQL, `ORDER BY` ou consultas equivalentes.

### Envelope canônico e campos recebidos em `OptionSourceExecutionRequest`

Envelope público enviado em `POST /{resource}/option-sources/{sourceKey}/options/filter`:

```json
{
  "filter": {
    "companyId": "10"
  },
  "filters": [
    { "field": "status", "operator": "equals", "value": "ACTIVE" }
  ],
  "search": "net",
  "searchStrategy": "name",
  "sort": "label"
}
```

O provider recebe um `OptionSourceExecutionRequest<?>` já validado e normalizado:

- **`request.filterPayload()`**: payload efetivo do filtro do recurso hospedeiro (incluindo campos de cascata mapeados por `dependencyFilterMap`).
- **`request.filters()`**: filtros estruturados validados contra `optionSource.filtering.availableFilters` (campo, operador e formato).
- **`request.search()`**: termo já normalizado e validado contra `policy.allowSearch`, `policy.minSearchChars` e o `minSearchChars` da estratégia ativa.
- **`request.searchStrategy()`**: chave efetiva da estratégia de busca:
  - com **1 estratégia declarada**, o `OptionSourceExecutionRequest` a seleciona automaticamente;
  - com **2 ou mais estratégias e `filtering.defaultSearchStrategy`**, a estratégia padrão é assumida automaticamente;
  - com **2 ou mais estratégias sem `defaultSearchStrategy`**, a ausência da chave é rejeitada com `422` antes do provider.
- **`request.includeIds()`**: populado apenas quando `policy.allowIncludeIds()` for `true` (caso contrário, o envio de `includeIds` falha com `422` antes do provider).
- **`request.ids()`**: em `byIds`, preserva os IDs solicitados e sua ordem.
- **`request.context()`**: o `OptionSourceExecutionContext` privado resolvido pelo host.

### Normalização de `inputFormat=digits` e `normalized-document`

- Quando uma estratégia (não `normalized-document`) declara `inputFormat = "digits"`, caracteres não numéricos são rejeitados com `422` antes da resolução do provider. Essa propriedade descreve apenas a forma pública da entrada — nunca publique tipo de coluna, assinatura de função ou bind interno nela.
- Quando uma estratégia declara `kind = "normalized-document"`, o `OptionSourceExecutionRequest` aceita dígitos e separadores visuais (`.`, `-`, `/`, espaço), remove os separadores e entrega **somente os dígitos** em `request.search()` (com `minSearchChars` avaliado após a normalização). Validação de dígito verificador e regras do domínio continuam no provider.

### Dependências efetivas (`dependsOn` e `dependencyFilterMap`)

- O validador exige que **toda chave** de `dependencyFilterMap` esteja declarada em `dependsOn`.
- Quando a fonte publica dependências, o provider **deve** aplicar o payload efetivo correspondente tanto em `filter` quanto em `POST .../by-ids` contextual. Se o provider não conseguir aplicar uma dependência, remova-a do descritor em vez de publicar um contrato enganoso.

### Regras de `byIds` (reidratação de selecionados)

- Retorne somente instâncias concretas de `OptionDTO` para os IDs encontrados e autorizados; IDs inexistentes ou fora do escopo devem ser omitidos (nunca retorne `null`).
- O `CompositeOptionSourceQueryExecutor` também sanitiza a saída antes de devolvê-la ao HTTP: remove itens `null`, descarta opções com `id == null` e reordena a lista exatamente na ordem dos IDs solicitados.
- **Falha fechada em lista vazia:** resolva o contexto privado e valide autorização **antes** de retornar `List.of()` quando `request.ids()` estiver vazia, para que nenhum retorno antecipado contorne o controle de acesso.

---

## 5. Contexto privado do host e fronteira de segurança

Os valores de `filterPayload`, `filters`, `includeIds` e `ids` são exclusivamente **critérios públicos de consulta**, nunca evidência de autorização. Tenant, principal, autoridades e escopo de linha devem vir de `request.context()`.

### Substituindo `OptionSourceContextResolver`

Registre um bean `OptionSourceContextResolver` para injetar atributos privados resolvidos no servidor (por exemplo, a partir do `SecurityContextHolder` e de um provedor de escopo do host):

```java
@Bean
OptionSourceContextResolver optionSourceContextResolver() {
    return (descriptor, operation) -> new OptionSourceExecutionContext(
            descriptor.key(),
            descriptor.type(),
            descriptor.resourcePath(),
            operation,
            Map.of(
                    OptionSourceExecutionContext.ATTR_TENANT, currentTenant(),
                    OptionSourceExecutionContext.ATTR_PRINCIPAL_NAME, currentUser()
            )
    );
}
```

O `OptionSourceExecutionContext` oferece chaves padronizadas (`ATTR_TENANT`, `ATTR_LOCALE`, `ATTR_PRINCIPAL`, `ATTR_PRINCIPAL_NAME`, `ATTR_AUTHORITIES`, `ATTR_HEADERS`) e acessores tipados (`tenant()`, `locale()`, `principal()`, `authorities()`), além de aceitar chaves privadas próprias do host acessíveis via `context.attributes().get(...)`.

Em chamadas *in-process* sem loopback HTTP (`InProcessOptionSourceService`), o método `default resolve(descriptor, operation, OptionSourceInvocationContext)` mescla o contexto da invocação preservando **precedência absoluta dos atributos resolvidos pelo host**. Além disso, descritores *standalone* (sem controller/service associado) falham fechado por padrão, exigindo autorização explícita via bean `StandaloneOptionSourceAuthorizer`.

### Fronteira de privacidade e chaves proibidas em contratos públicos

Os atributos de `OptionSourceExecutionContext` e detalhes internos do provider **nunca** podem aparecer em:

- `x-ui.optionSource`;
- documento OpenAPI, `/schemas/filtered` ou `/schemas/domain`;
- payloads de exemplo ou documentação pública;
- mensagens de erro ou logs voltados ao consumidor;
- `OptionDTO.extra`.

**Chaves proibidas em contratos públicos e em `OptionDTO.extra`:**

- `sql`, `query`, `bindParameters`;
- `provider`, `providerName`, `providerConfig`;
- `package`, `function`, `table`, `datasource`;
- `context`, `hostContext`, `attributes`;
- nomes internos de *adapter*, credenciais, *ROWIDs*, *locators* ou identificadores de sistemas legados.

`OptionDTO.extra` deve conter apenas atributos públicos de domínio úteis à UI (`code`, `description`, `status`, `selectable`, `disabledReason`, `detailHref`, `detailRoute`, `badges`, `richFields` ou atributos funcionais governados). Não mascare vazamentos com sanitização silenciosa no provider: escreva testes de regressão que falhem imediatamente se qualquer chave privada aparecer.

---

## 6. Materializando `OptionDTO` rico com `EntityLookupOptionMapper`

Quando um `OptionSourceProvider` customizado atende a um lookup `RESOURCE_ENTITY` com `display.fields[]`, `descriptionPropertyPaths`, `badgePropertyPaths`, `status`, `selectionPolicy` e governança de dados sensíveis (`@DomainGovernance`), use o utilitário público `EntityLookupOptionMapper` em vez de montar `OptionDTO.extra` manualmente:

```java
OptionDTO<Object> option = EntityLookupOptionMapper.toOption(
        request.descriptor(),
        employeeEntity
);
```

Para projeções parciais, mapas ou resultados externos sem entidade JPA direta, utilize `EntityLookupOptionMapper.mapFromValues(...)` ou `EntityLookupOptionMapper.mapFromResolved(...)` informando a classe DTO ou entidade portadora de `@DomainGovernance`.

O `EntityLookupOptionMapper`:

- projeta `code`, `description`, `status`, `selectable`, `disabledReason`, `detailHref`, `detailRoute`, `resourcePath`, `entityKey`, `badges` e `richFields[]` (incluindo `key`, `label`, `icon`, `presentation`, `tone`, `format`, `value` e, para campos booleanos configurados, `labelTrue`, `labelFalse`, `toneTrue` e `toneFalse`);
- aplica automaticamente governança declarativa conforme `@DomainGovernance` (mascaramento `***` ou omissão de campos negados) quando não há camada de governança externa ativa; quando o host executa sob governança externa (como `praxis-authz-starter` / OPA), o escopo `EntityLookupOptionMapper.executeUnderExternalGovernance(...)` delega o mascaramento dinâmico a essa camada sem vazar valores crus nem identidade de provider.

---

## 7. Prova pública e diagnóstico de publicação

### Descoberta de catálogos amplos (*registry-wide*)

- Quando a fonte corresponde a uma propriedade real de DTO ou `FilterDTO`, valide-a em `properties.*.x-ui.optionSource` de `GET /schemas/filtered?path=...`.
- Quando o recurso dono hospeda um catálogo amplo de *option-sources* operacionais que não correspondem a propriedades do schema estrutural, valide-as em:

```http
GET /schemas/domain?resource={resourceKey}
```

O catálogo semântico deriva do mesmo `OptionSourceRegistry` e materializa cada descritor em nós `policy_hint` (com `filtering`, `dependsOn`, `dependencyFilterMap`, endpoints e políticas de reload/sort), além de `bindings` e `evidence` do tipo `option_source` — sem criar propriedades sintéticas em `/schemas/filtered` nem inventar um endpoint paralelo de descoberta. A obrigatoriedade de cada filtro estruturado vive em `filtering.availableFilters[].required = true`.

`OptionSourceExecutionMode.PROVIDER_REQUIRED` governa apenas o roteamento interno do executor e **nunca** é publicado no contrato externo.

### Diagnóstico de publicação (`OptionSourcePublicationInventory`)

Quando um provider gerencia um catálogo próprio de `sourceKey` configuradas fora do código do recurso, publique um inventário sanitizado para testes ou diagnósticos de inicialização:

```java
@Bean
OptionSourcePublicationInventory workforceOptionSourceInventory() {
    return OptionSourcePublicationInventory.of(
            OptionSourcePublicationCandidate.of(
                    "workforce.employees.directory",
                    ApiPaths.HumanResources.EMPLOYEES,
                    "workforce-directory-catalog"
            )
    );
}
```

O bean auto-configurado `OptionSourcePublicationDiagnostics` compara esse inventário com o `OptionSourceRegistry` público e classifica cada candidato como:

| Status | Significado |
| --- | --- |
| `PUBLISHED` | O recurso dono canônico publicou o descritor esperado em `OptionSourceRegistry`. |
| `UNPUBLISHED` | A `sourceKey` existe no catálogo do provider, mas não foi publicada por nenhum recurso. |
| `RESOURCE_MISMATCH` | A `sourceKey` foi publicada em um `resourcePath` diferente do esperado. |

Esse diagnóstico não cria endpoint novo nem executa o provider: ele evita falso progresso (o provider existe, mas a rota pública `/{resource}/option-sources/{sourceKey}/options/*` não está publicada). Corrija sempre o `OptionSourceRegistry` do recurso dono canônico.

O inventário deve conter apenas identidade pública segura (`sourceKey`, `expectedResourcePath` e uma `catalogKey` não sensível) — nunca SQL, datasource, tenant, credenciais, *bind parameters* ou nomes de *adapter*.

---

## 8. Versionamento de dataset (`X-Data-Version`)

Por padrão, o serviço base pode calcular a versão do dataset consultando o repositório JPA do recurso hospedeiro (ex.: contagem ou `max(updatedAt)`). Para fontes externas que **não** dependem da tabela JPA do recurso base, sobrescreva `getOptionSourceDatasetVersion(sourceKey)` no serviço:

```java
@Override
public Optional<String> getOptionSourceDatasetVersion(String sourceKey) {
    if ("externalLookup".equals(sourceKey)) {
        return Optional.of("externalLookup:v1");
    }
    return super.getOptionSourceDatasetVersion(sourceKey);
}
```

Se a fonte não possuir versão estável própria, retorne `Optional.empty()`. Isso garante que os endpoints de *option-source* não consultem nem dependam da tabela JPA do recurso base apenas para emitir o header `X-Data-Version`.

---

## 9. Checklist de validação e leituras relacionadas

### Checklist de testes para um `OptionSourceProvider`

- [ ] **Projeção pública:** `/schemas/filtered?path=...` (para campos de DTO) e/ou `/schemas/domain?resource={resourceKey}` (para catálogos amplos) publicam o contrato esperado sem vazar `executionMode`, provider ou atributos privados.
- [ ] **Seleção e precedência:** o provider correto é selecionado por `DefaultOptionSourceProviderRegistry`; `PROVIDER_REQUIRED` sem provider retorna `501`; dois providers com a mesma ordem falham com `AmbiguousOptionSourceProviderException` (`501`).
- [ ] **Validação antes do provider:** `search` desabilitado ou abaixo de `minSearchChars`, `size > maxPageSize`, `sort` ou filtro estruturado inválido, `includeIds` desabilitado e `searchStrategy` ausente (quando há 2+ sem `defaultSearchStrategy`) retornam `422` **com prova de que `supports`/`filter`/`byIds` não foram chamados**.
- [ ] **Filtro e dependências:** valores em `dependsOn` / `dependencyFilterMap` alteram de fato o conjunto retornado pelo provider.
- [ ] **Reidratação `byIds`:** `GET` e `POST` contextual preservam a ordem dos IDs solicitados, omitem IDs inexistentes/não autorizados e não retornam itens `null`.
- [ ] **Segurança *fail-closed*:** `OptionSourceExecutionContext` aplica tenant/principal/row scope em `filter`, `includeIds`, `byIds` contextual e também quando `ids` está vazia.
- [ ] **Pureza de `OptionDTO.extra` e erros:** nenhuma chave proibida ou atributo privado vaza na resposta ou em exceções.
- [ ] **Versionamento desacoplado:** `getOptionSourceDatasetVersion(sourceKey)` funciona sem consultar o repositório JPA da tabela base.

### Leituras relacionadas

- [Options (id/label) e option-sources](OPTIONS-ENDPOINT.md)
- [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md)
- [Autoria de metadados semânticos](SEMANTIC-METADATA-AUTHORING.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)
- [RFC `x-ui.optionSource`](../spec/x-ui-option-source-rfc.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos, URI e HTTP:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 3986 — URI Path Segments](https://datatracker.ietf.org/doc/html/rfc3986) · [RFC 9110 — HTTP Semantics (`422`, `501`)](https://datatracker.ietf.org/doc/html/rfc9110)
- **Segurança e Arquitetura:** [OWASP API Security Top 10 — API1:2023 (BOLA)](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/) · [OWASP API3:2023 (BOPLA)](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/) · [DTO — PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html)
