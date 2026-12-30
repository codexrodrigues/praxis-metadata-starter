# Exportação de Coleções (*Collection Export*)

Este guia ensina como funciona e como personalizar a **exportação de coleções orientada a recursos** (`POST /{resource}/export`) no `praxis-metadata-starter`, gerando arquivos **CSV**, **JSON** e **Excel (`.xlsx`)** com governança LGPD, isolamento por linha, limites de volume e proteção contra *formula injection* diretamente no servidor.

O foco aqui é **o contrato de backend, a governança de campos e o comportamento dos engines de exportação**. Para assuntos vizinhos, use os guias irmãos:

- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — como o mesmo `FilterDTO` e o `ResourceFilterAccessScope` protegem consultas e exportações;
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md) — validação *fail-closed* da ordenação aplicada à exportação;
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md) — como publicar e controlar disponibilidade de `operations.export` em `/capabilities`;
- [Core Resource Service](CORE-RESOURCE-SERVICE.md) — ciclo de vida completo das classes-base de serviço.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender por que exportar no navegador ou em controller ad hoc quebra governança | [1. O problema: exportação no navegador e planilhas sem governança](#1-o-problema-exportação-no-navegador-e-planilhas-sem-governança) |
| Guardar os princípios antes de customizar a exportação | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste entre um endpoint manual de CSV e o contrato canônico | [3. Antes e depois: CSV artesanal vs. exportação governada](#3-antes-e-depois-csv-artesanal-vs-exportação-governada) |
| Saber o que o starter já entrega pronto, customizar políticas e ver o JSON real | [4. Guia prático: o que vem pronto, política customizada e request canônico](#4-guia-prático-o-que-vem-pronto-política-customizada-e-request-canônico) |
| Escolher opções de CSV, JSON e Excel (`.xlsx`) com segurança contra *formula injection* | [5. Engines nativos: CSV, JSON e Excel (`.xlsx`)](#5-engines-nativos-csv-json-e-excel-xlsx) |
| Consultar os 6 códigos HTTP e todos os headers `X-Export-*` e `X-Data-Version` | [6. Referência: superfície HTTP e headers de resultado](#6-referência-superfície-http-e-headers-de-resultado) |
| Decidir entre CSV, XLSX formatado, XLSX tipado, JSON ou job assíncrono (`202`) | [7. Quando usar vs. quando não usar](#7-quando-usar-vs-quando-não-usar) |
| Revisar um PR ou homologar exportação em produção | [8. Lista de verificação para revisão](#8-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#9-glossário).

---

## 1. O problema: exportação no navegador e planilhas sem governança

Imagine uma coordenadora de RH filtrando 4.000 colaboradores por unidade em `@praxisui/table` e clicando em **"Exportar Excel"**. Quando um projeto resolve exportação improvisando no frontend (ou criando um `@GetMapping("/csv")` separado no backend), quatro problemas graves aparecem em produção:

1. **Dados incompletos ou navegador travado:** exportar apenas os 20 itens da página atual frustra o usuário; tentar baixar todas as páginas no navegador para montar uma planilha em JavaScript trava a aba e derruba a API.
2. **Vazamento de campos proibidos pela LGPD:** uma coluna sensível (`exportable = false` em `@DomainGovernance`) acaba indo para a planilha porque o endpoint manual serializa o DTO inteiro ou confia na lista de colunas enviada pelo cliente.
3. **Ataque de *formula injection* em planilhas:** se um campo textual começar com `=`, `+`, `-` ou `@` (como `=HYPERLINK(...)`), abrir o CSV ou XLSX no Excel sem sanitização executa a fórmula na máquina do operador.
4. **Quebra de isolamento e ordenação:** um endpoint separado de exportação frequentemente esquece o escopo de tenant (`ResourceFilterAccessScope`), deixa passar ordenação inválida ou carrega a tabela inteira em memória sem teto de linhas.

### O que muda com `POST /{resource}/export` no `praxis-metadata-starter`

Todo controller que estende `AbstractResourceQueryController` (`AbstractResourceController` ou `AbstractReadOnlyResourceController`) já herda **`POST /{resource}/export`**, conectado ao `AbstractBaseQueryResourceService`. No **fluxo padrão** (sem override de `exportCollection(...)` e com `DefaultCollectionExportExecutor`):

- A exportação reutiliza **exatamente** o `FilterDTO`, o `ResourceFilterAccessScope` (inclusive quando `scope = all`), o `ResourceSortRegistry` (*fail-closed*) e a autorização por registro (`AccessMode.EXPORT`).
- A allowlist `governedExportFields()` aplica `@DomainGovernance` e `ResourceGovernanceInterceptor.filterExportFields(...)`, e o `DefaultCollectionExportExecutor` rejeita qualquer campo desconhecido ou proibido com `400 Bad Request`.
- O serviço lê `windowSize + 1` linhas em `@Transactional(readOnly = true)` para detectar truncamento sem carregar toda a tabela, e os engines nativos de CSV e Excel neutralizam *formula injection* automaticamente.
- **Pontos de extensão (`override` e engines customizados):** sobrescrever `exportCollection(...)` no service sem delegar a `super` contorna o pipeline padrão (o controller apenas despacha o `CollectionExportResult` ou `null` → `501`), cabendo ao override preservar escopo, limites e autorização; igualmente, em um `CollectionExportEngine` customizado, o uso de `valueResolver`/`requireExportableValue`, a sanitização de saída e o retorno de `rowCount`/`metadata` ficam sob responsabilidade do engine.

### De onde o pedido sai e para onde vai

#### Fluxo 1 — Pipeline governado no servidor até a seleção do engine

```mermaid
flowchart TB
    UI["@praxisui/table ou @praxisui/list\nPOST /{resource}/export\n(CollectionExportRequest)"] --> CTRL["AbstractResourceQueryController\nChama service.exportCollection(request)"]
    CTRL --> SVC["Fluxo padrão: AbstractBaseQueryResourceService\n(@Transactional readOnly = true)\n1. supportsCollectionExport (501)\n   e 1 ≤ maxRows ≤ maxExportRows (400)\n2. authorizeExport(...) (403)"]
    CTRL -. "Override de\nexportCollection()" .-> SHORT["Override no service\n(pode pular passos 1–7 se não delegar a super)\nDespacho do controller pelo resultado:\n• null → 501 Not Implemented\n• DEFERRED → 202 Accepted JSON\n• COMPLETED + downloadUrl (content vazio)\n  → 200 OK JSON\n• demais COMPLETED → 200 OK inline\n(headers X-Export-* e X-Data-Version condicionais)"]
    SVC --> QRY["3. Resolve scope + ResourceFilterAccessScope (escopo de dados)\n   + ResourceSortRegistry (fail-closed)\n4. Lê janela de windowSize + 1 entidades"]
    QRY --> ENF["5. enforceEntitiesAccessAllowed(\n   entities, AccessMode.EXPORT) (403)\n6. Detecta truncamento, projeta DTOs\n   e resolve governedExportFields()\n   (@DomainGovernance + custom fields)"]
    ENF --> EXEC["7. DefaultCollectionExportExecutor\nReconcilia fields vs. allowlist (400)\ne seleciona o 1º CollectionExportEngine\nque suporta o formato (400 se ausente)"]
```

#### Fluxo 2 — Execução do engine selecionado, pós-processamento e respostas HTTP

```mermaid
flowchart TB
    EXEC["CollectionExportEngine selecionado\nRecebe (request, rows, fields,\nvalueResolver, metadata do serviço base)"] --> NAT["Engines Nativos (CSV, JSON, Excel)\n1. Invocam valueResolver por célula\n   (requireExportableValue → 400)\n2. Serializam: CSV (RFC 4180-like, UTF-8,\n   BOM/sep=;, anti formula injection),\n   JSON (RFC 8259, cru/formatado) ou\n   Excel (.xlsx OOXML, typedCells/formatting,\n   precisão acima de 15 dígitos, anti formula)\n3. Retornam COMPLETED + content,\n   rowCount = rows.size() e metadata"]
    EXEC -. "Engine customizado\n(1º compatível)" .-> CUST["CollectionExportEngine customizado\n• Pode usar valueResolver (opcional;\n  requireExportableValue só corre se invocado)\n• Pode retornar DEFERRED, COMPLETED com\n  downloadUrl (content vazio) ou demais COMPLETED\n• rowCount, metadata e warnings dependem do engine"]
    NAT --> POST["Pós-engine no AbstractBaseQueryResourceService\nSe truncated = true, anexa aviso em warnings\n(preservando status, content, rowCount e metadata)"]
    CUST --> POST
    POST -- "demais COMPLETED" --> INLINE["200 OK inline (Content-Disposition sempre)\nNos 3 nativos: X-Export-Row-Count,\nX-Export-Truncated e X-Export-Max-Rows\n(no controller: condicionais a rowCount /\nmetadata ≠ null; aplicável a engine customizado)\nCondicionais: X-Export-Candidate-Row-Count,\nX-Export-Warnings, X-Data-Version"]
    POST -. "DEFERRED ou COMPLETED +\ndownloadUrl (content vazio)" .-> ASYNC["200 OK JSON (downloadUrl, content vazio)\nou 202 Accepted JSON (deferred)\nCorpo JSON: status, format, scope,\nfileName, downloadUrl, jobId, rowCount,\nwarnings, metadata\nHeader condicional: X-Data-Version"]
```

Por isso a regra central deste guia é:

> **Exportação é leitura governada no servidor — nunca uma cópia crua das linhas carregadas no navegador.**

---

## 2. As quatro regras essenciais

Antes de customizar limites, campos ou formatos, guarde estas quatro regras:

### Regra 1: aproveite o que já vem pronto — personalize apenas política e limites

Em qualquer recurso que estenda `AbstractBaseResourceService` ou `AbstractReadOnlyResourceService`, a capacidade estrutural de exportação (`supportsCollectionExport()`) é habilitada assim que existe um `CollectionExportExecutor` ativo e ao menos um campo exportável permitido pela governança (`governedExportFields()`). Isso não substitui a disponibilidade contextual em `/capabilities` nem dispensa as verificações da execução efetiva: além do `SecurityFilterChain`, no **fluxo padrão** (`AbstractBaseQueryResourceService` + `DefaultCollectionExportExecutor`) cada requisição de `POST /{resource}/export` ainda exige um `CollectionExportEngine` registrado para o formato solicitado (`CSV`, `JSON` e `EXCEL` por padrão; `400` se ausente) e aprovação em `authorizeExport(...)`, `ResourceFilterAccessScope` e `AccessMode.EXPORT` (em overrides de `exportCollection(...)` sem delegação a `super` ou executores customizados, cabe à implementação customizada preservar essas verificações). Só sobrescreva `supportsCollectionExport()`, `maxExportRows(format)`, `getCollectionExportCapability()` ou `exportFields()` quando o recurso exigir política própria.

### Regra 2: anuncie em `/capabilities` somente os formatos que têm engine registrado

O enum `CollectionExportFormat` possui 5 valores (`csv`, `json`, `excel`, `pdf`, `print`), e a implementação padrão de `getCollectionExportCapability()` em `AbstractBaseQueryResourceService` anuncia todos os 5 (`List.of(CollectionExportFormat.values())`). Contudo, a autoconfiguração padrão (`OpenApiUiSchemaAutoConfiguration`) registra **3 engines nativos** (`CSV`, `JSON` e `EXCEL`). Sobrescreva `getCollectionExportCapability()` sempre que quiser anunciar exatamente os formatos atendidos no host (ou registre um `CollectionExportEngine` customizado para formatos extras).

### Regra 3: jamais confie nos `fields` ou no `maxRows` enviados pelo cliente

No fluxo padrão (`AbstractBaseQueryResourceService` + `DefaultCollectionExportExecutor`), o cliente pode escolher quais colunas quer ver, em que ordem e até um `label` amigável, mas `key`, `exportable`, `type`, `valuePath`, `format` e `presentation` prevalecem a partir da definição canônica do servidor; qualquer campo fora de `governedExportFields()` ou `maxRows` menor que `1` / acima de `maxExportRows(format)` falha imediatamente com `400 Bad Request`. Overrides de `exportCollection(...)` sem delegação a `super` ou executores customizados devem preservar essa mesma regra.

### Regra 4: trate truncamento com transparência e use `deferred` (`202`) para volumes grandes

No fluxo padrão, o serviço resolve em memória até `windowSize` linhas (`maxRows`, até o teto `maxExportRows(format)`, padrão `10_000`; em `CURRENT_PAGE`, `min(maxRows, pagination.pageSize)`) e sinaliza truncamento quando há mais de `windowSize` registros — sendo que em `CURRENT_PAGE` isso só ocorre se `pagination.pageSize > windowSize`. Em respostas `200 OK` inline truncadas com os 3 engines nativos, o controller publica `X-Export-Row-Count`, `X-Export-Truncated: true`, `X-Export-Max-Rows` e `X-Export-Warnings` (além de `X-Export-Candidate-Row-Count` quando `candidateRows` está em `metadata`); em engines customizados ou overrides, esses headers dependem de `rowCount`, `metadata` e `warnings` devolvidos no `CollectionExportResult`, e em respostas JSON (`200 OK` link pronto ou `202 Accepted` *deferred*) os dados vão no corpo JSON. Para volumes grandes, implemente `CollectionExportResult.deferred(...)` (`202 Accepted`) via override de `exportCollection(...)` ou engine customizado apontando para um job assíncrono do host.

---

## 3. Antes e depois: CSV artesanal vs. exportação governada

Compare um endpoint artesanal de exportação CSV com o modelo governado do starter.

### Antes (anti-padrão — sem escopo de dados, vulnerável a *formula injection* e sem limite)

```java
// Anti-padrão ilustrativo — não crie endpoints manuais de CSV fora do contrato do starter
@GetMapping(value = "/export-csv", produces = "text/csv")
public String exportCsv() {
    // 1) Carrega toda a tabela em memória; 2) Ignora filtros e tenant; 3) Vaza campos sensíveis; 4) Sem escape de "=SUM(...)"
    return repository.findAll().stream()
            .map(e -> e.getRegistration() + "," + e.getFullName() + "," + e.getCpf())
            .collect(Collectors.joining("\n"));
}
```

### Depois (exportação governada herdada em `POST /{resource}/export`)

No trilho canônico, o endpoint `POST /{resource}/export` já existe no controller. Quando você precisa de política customizada (como teto de `5_000` linhas em Excel, formatação `pt-BR` e allowlist explícita), basta centralizar a política e conectá-la aos ganchos do Service — como no `EmployeeExportPolicy` da seção 4.

### O que muda na prática

| Aspecto | Antes (`@GetMapping("/export-csv")` manual) | Depois (`POST /{resource}/export`) |
|---|---|---|
| **Filtros e isolamento por tenant** | Ignorados ou duplicados manualmente | Reutiliza `FilterDTO`, `ResourceFilterAccessScope` e `AccessMode.EXPORT` |
| **Campos LGPD (`exportable = false`)** | Podem vazar facilmente no CSV | Filtrados de forma inviolável por `governedExportFields()` (`final`) |
| **Proteção contra *formula injection*** | Texto `=SUM(A1:A2)` vira fórmula no Excel | Prefixado com apóstrofo (`'=SUM(A1:A2)`) em CSV e XLSX |
| **Limite de memória e truncamento** | `findAll()` sem teto pode gerar OOM | `maxExportRows(format)` + leitura `windowSize + 1` + headers `X-Export-*` |
| **Descoberta pela UI (`@praxisui/table`)** | Botão hardcoded no frontend | Anunciado automaticamente em `GET /{resource}/capabilities` (`operations.export`) |

**Exemplo de headers HTTP reais devolvidos na resposta inline (`200 OK`):**

```http
HTTP/1.1 200 OK
Content-Type: application/vnd.openxmlformats-officedocument.spreadsheetml.sheet
Content-Disposition: attachment; filename="colaboradores-ativos.xlsx"
X-Export-Row-Count: 1000
X-Export-Truncated: false
X-Export-Max-Rows: 5000
```

---

## 4. Guia prático: o que vem pronto, política customizada e request canônico

### 4.1 O que o starter já entrega vs. o que personalizar

Em `AbstractBaseQueryResourceService` (base de `AbstractBaseResourceService` e `AbstractReadOnlyResourceService`), o starter **já fornece a implementação completa da exportação** quando o bean `CollectionExportExecutor` está ativo e o `ResponseDTO` possui ao menos um campo exportável permitido pela governança:

- **`supportsCollectionExport()`:** retorna `true` automaticamente quando há `CollectionExportExecutor` e ao menos um campo permitido em `governedExportFields()`; sobrescreva retornando `false` se um recurso específico não puder ser exportado.
- **`maxExportRows(CollectionExportFormat format)`:** teto padrão de **`10_000`** linhas; deve sempre retornar um valor `>= 1` e `< Integer.MAX_VALUE` (caso contrário o starter falha com `IllegalStateException`). Sobrescreva para impor tetos diferenciados por formato (por exemplo, `5_000` para Excel e `10_000` para CSV).
- **`getCollectionExportCapability()`:** por padrão anuncia todos os valores de `CollectionExportFormat.values()` (inclusive `pdf` e `print`, mesmo sem engine registrado); sobrescreva para anunciar somente os formatos realmente suportados no host (`CSV`, `JSON`, `EXCEL`), os escopos aceitos e o mapa `maxRows` por formato.
- **`exportFields()` / `governedExportFields()`:** por padrão deriva os campos exportáveis do `ResponseDTO` via `ResourceExportSupport.defaults(getResponseType())`, incluindo apenas propriedades anotadas com `@UISchema` que **não** tenham `tableHidden = true` e passem por `@DomainGovernance`/`@DomainLineage` (use `ResourceExportSupport.allExportableFields(getResponseType())` se quiser incluir colunas `tableHidden = true` como selecionáveis sob demanda). `governedExportFields()` (método `final`) **sempre reaplica** `@DomainGovernance` e `ResourceGovernanceInterceptor.filterExportFields(...)`, mesmo quando o host customiza `exportFields()`, e integra *custom fields* ativos marcados como exportáveis.
- **`exportCollection(CollectionExportRequest<FilterDTO> request)`:** executa em `@Transactional(readOnly = true)`, aciona `ResourceGovernanceInterceptor.authorizeExport(...)`, aplica `ResourceFilterAccessScope` (inclusive quando `scope = all`), valida `sort` pelo `ResourceSortRegistry` (*fail-closed*), aplica `enforceEntitiesAccessAllowed(entities, AccessMode.EXPORT)`, lê `windowSize + 1` registros para detectar truncamento sem carregar a tabela inteira e valida o valor concreto de cada célula via `ResourceExportSupport.requireExportableValue(...)` (bloqueando `JsonNode`, tipos com `@JsonAnyGetter`/`@JsonValue` ou subtipos concretos que ocultem propriedades restritas por `@DomainGovernance`).

#### Exemplo compilável — Personalizando política, campos e execução (`EmployeeExportPolicy`)

```java
package com.example.hr.employee.export;

import org.praxisplatform.uischema.exporting.CollectionExportCapability;
import org.praxisplatform.uischema.exporting.CollectionExportExecutor;
import org.praxisplatform.uischema.exporting.CollectionExportField;
import org.praxisplatform.uischema.exporting.CollectionExportFieldPresentation;
import org.praxisplatform.uischema.exporting.CollectionExportFormat;
import org.praxisplatform.uischema.exporting.CollectionExportRequest;
import org.praxisplatform.uischema.exporting.CollectionExportResult;
import org.praxisplatform.uischema.exporting.CollectionExportScope;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public final class EmployeeExportPolicy {

    public record EmployeeExportRow(
            String registration,
            String fullName,
            LocalDate hiredAt,
            BigDecimal salary,
            boolean active
    ) {}

    public int maxExportRows(CollectionExportFormat format) {
        return format == CollectionExportFormat.EXCEL ? 5_000 : 10_000;
    }

    public CollectionExportCapability capability() {
        return new CollectionExportCapability(
                List.of(CollectionExportFormat.CSV, CollectionExportFormat.JSON, CollectionExportFormat.EXCEL),
                List.of(
                        CollectionExportScope.AUTO,
                        CollectionExportScope.SELECTED,
                        CollectionExportScope.FILTERED,
                        CollectionExportScope.CURRENT_PAGE
                ),
                Map.of(
                        CollectionExportFormat.CSV.value(), maxExportRows(CollectionExportFormat.CSV),
                        CollectionExportFormat.JSON.value(), maxExportRows(CollectionExportFormat.JSON),
                        CollectionExportFormat.EXCEL.value(), maxExportRows(CollectionExportFormat.EXCEL)
                ),
                false
        );
    }

    public List<CollectionExportField> canonicalFields() {
        return List.of(
                new CollectionExportField("registration", "Matrícula", true, true, "string", "registration"),
                new CollectionExportField("fullName", "Nome completo", true, true, "string", "fullName"),
                new CollectionExportField(
                        "hiredAt", "Data de admissão", true, true, "date", "hiredAt", "dd/MM/yyyy",
                        new CollectionExportFieldPresentation("date", "dd/MM/yyyy", null, "pt-BR", null, null, null, "-")
                ),
                new CollectionExportField(
                        "salary", "Salário", true, true, "currency", "salary", null,
                        new CollectionExportFieldPresentation("currency", null, "BRL", "pt-BR", null, null, null, "-")
                ),
                new CollectionExportField(
                        "active", "Ativo", true, true, "boolean", "active", null,
                        new CollectionExportFieldPresentation("boolean", null, null, "pt-BR", null, "Sim", "Não", "-")
                )
        );
    }

    public CollectionExportResult exportRows(
            CollectionExportExecutor executor,
            CollectionExportRequest<?> request,
            List<EmployeeExportRow> rows,
            boolean truncated
    ) {
        return executor.export(
                request,
                rows,
                canonicalFields(),
                (row, field) -> switch (field.key()) {
                    case "registration" -> row.registration();
                    case "fullName" -> row.fullName();
                    case "hiredAt" -> row.hiredAt();
                    case "salary" -> row.salary();
                    case "active" -> row.active();
                    default -> throw new IllegalArgumentException("Unsupported field: " + field.key());
                },
                Map.of("truncated", truncated, "maxRows", maxExportRows(request.format()))
        );
    }
}
```

#### Conectando a política ao Service do recurso

No `AbstractBaseResourceService` (ou `AbstractReadOnlyResourceService`), basta delegar os três ganchos de política para o `EmployeeExportPolicy` — o fluxo transacional, a autorização, o `ResourceFilterAccessScope` e o `DefaultCollectionExportExecutor` continuam inteiramente herdados:

```java
// Dentro do seu EmployeeService (que estende AbstractBaseResourceService / AbstractReadOnlyResourceService)
@Override
protected int maxExportRows(CollectionExportFormat format) {
    return exportPolicy.maxExportRows(format);
}

@Override
public Optional<CollectionExportCapability> getCollectionExportCapability() {
    return supportsCollectionExport() ? Optional.of(exportPolicy.capability()) : Optional.empty();
}

@Override
protected List<CollectionExportField> exportFields() {
    return exportPolicy.canonicalFields(); // governedExportFields() (final) ainda reaplica @DomainGovernance
}
```

---

### 4.2 Request canônico (`CollectionExportRequest`)

O payload `CollectionExportRequest<FilterDTO>` preserva todo o estado da consulta da interface:

- **`format`:** formato solicitado (`csv`, `json`, `excel` — padrão `csv` quando omitido);
- **`scope`:** `auto` (padrão: resolve para `selected` se houver `selectedKeys` ou `allMatchingSelected = true`; caso contrário, `filtered`), `selected`, `filtered`, `currentPage` ou `all`;
  - Em `selected`, `selection` é obrigatório: com `allMatchingSelected = true`, aplica `effectiveSpecification` (filtros + escopo de dados) excluindo `excludedKeys`; caso contrário, aplica `accessSpecification` (escopo de dados) + `selectedKeys` excluindo `excludedKeys`.
  - Em `currentPage`, `pagination.pageSize` deve ser positivo e `<= maxExportRows(format)`; `X-Export-Truncated` só fica `true` quando `pageSize > windowSize` (existir página seguinte na coleção não sinaliza truncamento).
- **`selection`:** `{ mode, keyField, selectedKeys, allMatchingSelected, excludedKeys }`;
- **`fields`:** lista opcional de `CollectionExportField` solicitados pelo cliente (reconciliada contra a allowlist do recurso);
- **`filters`:** `FilterDTO` canônico do recurso;
- **`sort` e `pagination`:** ordenação (validada pelo `ResourceSortRegistry`) e paginação (`pageIndex`, `pageNumber`, `pageSize`, `totalItems`) usada quando `scope = currentPage`;
- **`query` e `metadata`:** metadados auxiliares de busca/telemetria;
- **`includeHeaders`:** controla emissão de cabeçalho em formatos tabulares (padrão `true`);
- **`applyFormatting`:** quando `true`, materializa formatação visual governada por `CollectionExportFieldPresentation`;
- **`maxRows`:** limite solicitado pelo cliente (nunca confiável por si só: se `maxRows < 1` ou `maxRows > maxExportRows(format)`, a requisição falha com `400 Bad Request`);
- **`fileName`:** nome sugerido para o arquivo de download;
- **`formatOptions`:** subcontratos `csv` (`CollectionExportCsvOptions`) e `excel` (`CollectionExportExcelOptions`);
- **`localization`:** `{ locale, timeZone }` usados na formatação quando `applyFormatting = true`.

#### Payload JSON canônico de exportação XLSX com células tipadas

```json
{
  "componentType": "praxis-table",
  "componentId": "employees-grid",
  "resourcePath": "/api/human-resources/employees",
  "format": "excel",
  "scope": "filtered",
  "fields": [
    { "key": "registration", "label": "Matrícula", "visible": true },
    { "key": "fullName", "label": "Colaborador", "visible": true },
    { "key": "hiredAt", "label": "Admissão", "visible": true },
    { "key": "salary", "label": "Salário", "visible": true }
  ],
  "sort": "fullName,asc",
  "includeHeaders": true,
  "applyFormatting": false,
  "maxRows": 1000,
  "fileName": "colaboradores-ativos.xlsx",
  "formatOptions": {
    "excel": {
      "sheetName": "Colaboradores Ativos",
      "freezeHeaders": true,
      "autoFitColumns": true,
      "typedCells": true,
      "includeFormulas": false
    }
  },
  "localization": {
    "locale": "pt-BR",
    "timeZone": "America/Sao_Paulo"
  }
}
```

---

### 4.3 Capabilities (`GET /{resource}/capabilities`) e governança de campos

- **Descoberta em `/capabilities`:** no snapshot de coleção (`GET /{resource}/capabilities`), quando `supportsCollectionExport()` é `true`, o starter publica `canonicalOperations.export = true` e preenche `operations.export` a partir de `getCollectionExportCapability()` (`formats`, `scopes`, `maxRows` por formato e `async`). Quando `supportsCollectionExport()` retorna `false`, `operations.export` não anuncia detalhes operacionais de exportação.
- **Reconciliação estrita no `DefaultCollectionExportExecutor`:**
  - *Requisição sem `fields`:* exporta todos os campos padrão visíveis e exportáveis do recurso;
  - *Requisição com `fields`:* o cliente pode escolher subconjunto, ordem e `label` (quando não vazio), mas `key`, `exportable`, `type`, `valuePath`, `format` e `presentation` **sempre prevalecem a partir do servidor**;
  - *Campo desconhecido ou proibido:* qualquer campo ausente de `governedExportFields()` falha imediatamente com **`400 Bad Request`**, sem fallback silencioso.
- **Apresentação serializável (`CollectionExportFieldPresentation`):** suporta `semanticType` (`currency`, `number`/`integer`/`decimal`, `percent`/`percentage`, `enum`, `date`, `datetime`/`date-time`/`timestamp`, `boolean`/`bool`), `format` (incluindo `NumericFormat.YEAR` serializado sem separador de milhar como `"0"`), `currency`, `locale`, `timeZone`, `trueLabel`, `falseLabel`, `nullDisplay` e `valueLabels`.

---

## 5. Engines nativos: CSV, JSON e Excel (`.xlsx`)

### 5.1 CSV (`CsvCollectionExportEngine`)

- Content-Type padrão: `text/csv; charset=UTF-8` (com delimitador `,` e quebra de linha `\r\n`, ou `;` quando `excelCompatibility = true`).
- **Proteção contra *formula injection*:** valores iniciados por `=`, `+`, `-` ou `@` — inclusive após espaços em branco iniciais — são prefixados com apóstrofo (`'`) antes da serialização entre aspas.
- Quando `applyFormatting = true`, aplica `CollectionExportFieldPresentation`.
- Para máxima compatibilidade com abertura direta no Excel em `pt-BR`, basta enviar `formatOptions.csv.excelCompatibility = true` — esse atalho ativa automaticamente delimitador `;` (quando não informado), `includeBom = true` e `includeSepDirective = true` (quando o delimitador efetivo é `;`, emitindo `sep=;` na primeira linha). As opções `delimiter`, `encoding`, `includeBom`, `lineEnding` (`crlf` ou `lf`) e `includeSepDirective` também podem ser ajustadas individualmente. Mesmo nesse modo, o arquivo continua sendo CSV — não XLSX real.

### 5.2 JSON (`JsonCollectionExportEngine`)

- Preserva a ordem exata das colunas resolvidas e serializa uma lista de objetos tabulares.
- Com `applyFormatting = true`, materializa a apresentação governada dos campos; com `applyFormatting = false`, preserva valores normalizados crus (`BigDecimal.toPlainString()`, datas ISO, IDs compostos codificados).

### 5.3 Excel (`.xlsx` — `ExcelCollectionExportEngine`)

- Produz arquivo `.xlsx` real com Content-Type `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`.
- Preserva a ordem governada das colunas, respeita `includeHeaders`, aplica `CollectionExportFieldPresentation` quando `applyFormatting = true` e neutraliza *formula injection* em textos iniciados por `=`, `+`, `-` ou `@` (inclusive após espaços iniciais).
- **Fidelidade visual vs. células tipadas:**
  - Com `applyFormatting = true`, a prioridade é fidelidade visual ao contrato de apresentação publicado pelo recurso; nesse modo, os valores são gravados como texto formatado.
  - Com `formatOptions.excel.typedCells = true` **e** `applyFormatting = false`, o engine grava células numéricas, booleanas e de data (`dd/MM/yyyy` e `dd/MM/yyyy HH:mm:ss`) como tipos nativos do Excel.
- **Preservação de precisão em células tipadas:** campos declarados como `string` permanecem textuais mesmo quando o valor Java é numérico. Valores `BigDecimal`, `BigInteger` e `Long` que excedam a precisão de 15 dígitos significativos ou o intervalo seguro do Excel (conforme a [documentação da Microsoft](https://support.microsoft.com/en-us/excel/excel-specifications-and-limits)) são gravados automaticamente como texto com dígitos e sinal intactos, evitando arredondamento silencioso de identificadores longos ou decimais financeiros.
- **Opções suportadas em `formatOptions.excel` (`CollectionExportExcelOptions`):**
  - `sheetName`: nome da aba, sanitizado e limitado a 31 caracteres (padrão `"Export"`);
  - `freezeHeaders`: congela a primeira linha quando `includeHeaders` não é `false`;
  - `autoFitColumns`: ajusta automaticamente a largura das primeiras colunas (até 64 colunas);
  - `typedCells`: ativa tipos nativos quando `applyFormatting` não é `true`;
  - `includeFormulas`: reservado para evolução governada; valores fornecidos pelo usuário nunca são interpretados como fórmulas livres.

> **Volumes grandes:** o executor atual recebe as linhas já resolvidas em memória pelo Service. Para volumes extensos, combine `maxExportRows(format)` e detecção de truncamento — ou devolva `CollectionExportResult.deferred(...)` (`202 Accepted`) apontando para um job assíncrono governado do host.

---

## 6. Referência: superfície HTTP e headers de resultado

### Respostas HTTP de `POST /{resource}/export`

| Status HTTP | Quando ocorre | Corpo / contrato |
|---|---|---|
| **`200 OK` (arquivo inline)** | Exportação síncrona concluída com bytes em `content` | Arquivo binário ou textual com `Content-Disposition: attachment; filename="..."`, headers `X-Export-*` e `X-Data-Version` (quando presente) |
| **`200 OK` (link pronto)** | `downloadUrl` informado e `content` vazio | JSON com `status`, `format`, `scope`, `fileName`, `downloadUrl`, `jobId`, `rowCount`, `warnings` e `metadata` (+ `X-Data-Version`, quando presente) |
| **`202 Accepted`** | `CollectionExportResult.deferred(...)` | Mesmo envelope JSON de 9 campos (`status: "deferred"`, `format`, `scope`, `fileName`, `downloadUrl`, `jobId`, `rowCount`, `warnings`, `metadata`) + `X-Data-Version` |
| **`400 Bad Request`** | Campo desconhecido/proibido, valor opaco/restrito (`requireExportableValue`), `maxRows` fora do teto, `currentPage`/`selection` inválido, `sort` fora do `ResourceSortRegistry` ou formato sem engine | `ResponseStatusException(BAD_REQUEST)` mapeada pelo `GlobalExceptionHandler` (ver [Erros e Respostas](ERROS-E-RESPOSTAS.md)) |
| **`403 Forbidden`** | Negação em `ResourceGovernanceInterceptor.authorizeExport(...)` ou `enforceEntitiesAccessAllowed(..., AccessMode.EXPORT)` | Erro padronizado de acesso negado pelo handler de segurança/exceções do host |
| **`501 Not Implemented`** | `supportsCollectionExport() == false` ou resultado `null` | `ResponseStatusException(NOT_IMPLEMENTED)` mapeada pelo `GlobalExceptionHandler` |

### Headers de resultado (`200 OK` inline)

- **`Content-Disposition`:** `attachment; filename="..."`;
- **`X-Export-Row-Count`:** quantidade efetiva de linhas retornadas;
- **`X-Export-Truncated`:** `true` quando o resultado atingiu o teto do servidor (`result.metadata().get("truncated")`);
- **`X-Export-Max-Rows`:** teto efetivo aplicado pelo servidor (`result.metadata().get("maxRows")`);
- **`X-Export-Candidate-Row-Count`:** quantidade de linhas candidatas antes do corte, quando informada em `result.metadata().get("candidateRows")`;
- **`X-Export-Warnings`:** avisos legíveis concatenados com `" | "` (por exemplo, o aviso padrão de truncamento);
- **`X-Data-Version`:** versão atual do dataset publicada por `withVersion(...)` quando `getDatasetVersion()` está disponível (presente também em `200` link pronto e `202 Accepted`).

**Exemplo real de corpo JSON em `202 Accepted` (`exportResultBody`):**

```json
{
  "status": "deferred",
  "format": "excel",
  "scope": "all",
  "fileName": "colaboradores-ativos.xlsx",
  "downloadUrl": "/api/exports/job-123/download",
  "jobId": "job-123",
  "rowCount": 0,
  "warnings": [],
  "metadata": {
    "maxRows": 50000
  }
}
```

A interface deve tratar `X-Export-Truncated: true` como resultado parcial e exibir o aviso de `X-Export-Warnings` ao operador.

---

## 7. Quando usar vs. quando não usar

| Necessidade do usuário / integrador | Escolha recomendada | Por quê |
|---|---|---|
| Análise em planilha com somas, filtros e gráficos no Excel | **`excel` com `typedCells = true` e `applyFormatting = false`** | Grava números, datas e booleanos nativos no `.xlsx` preservando precisão > 15 dígitos. |
| Relatório pronto para leitura/impressão idêntico à tela | **`excel` ou `csv` com `applyFormatting = true`** | Materializa exatamente a formatação de `CollectionExportFieldPresentation` (`pt-BR`, `BRL`, `Sim`/`Não`). |
| Abertura rápida em Excel brasileiro sem gerar `.xlsx` binário | **`csv` com `delimiter = ";"`, `includeBom = true`, `lineEnding = "crlf"`** | Arquivo leve com proteção contra *formula injection* e acentuação preservada. |
| Integração entre sistemas ou reprocessamento automatizado | **`json` com `applyFormatting = false`** | Preserva valores normalizados crus (`BigDecimal.toPlainString()`, datas ISO) sem ambiguidade de separador. |
| Extração acima do teto síncrono (`> 10_000` linhas) | **`CollectionExportResult.deferred(...)` (`202 Accepted`)** | Evita estourar memória ou timeout HTTP, delegando para job assíncrono governado. |

---

## 8. Lista de verificação para revisão

Antes de habilitar ou homologar exportação em um recurso:

1. `supportsCollectionExport()` retorna `true` apenas quando há campos exportáveis governados e um `CollectionExportExecutor` ativo?
2. `getCollectionExportCapability()` anuncia somente formatos realmente suportados por um `CollectionExportEngine` registrado no host (ex.: `CSV`, `JSON`, `EXCEL`), além dos escopos, tetos por formato e flag `async`?
3. `maxExportRows(format)` define limites seguros no servidor e rejeita `maxRows` acima do teto com `400 Bad Request`?
4. A consulta aplica `ResourceFilterAccessScope`, `ResourceSortRegistry` (*fail-closed*) e `AccessMode.EXPORT`?
5. Campos sensíveis ou não exportáveis estão excluídos por `@DomainGovernance` / `governedExportFields()`?
6. Campos desconhecidos ou proibidos no request falham com `400 Bad Request` (sem fallback silencioso)?
7. Truncamento publica `X-Export-Truncated: true`, `X-Export-Max-Rows` e `X-Export-Warnings`, e a UI exibe o aviso ao operador?
8. Testes HTTP cobrem sucesso (CSV/JSON/XLSX), truncamento/teto de linhas e rejeição de campo inválido?

### O que o starter já garante automaticamente vs. o que depende de revisão humana

| Garantido automaticamente pelo starter | Depende de revisão humana |
|---|---|
| Execução em `@Transactional(readOnly = true)`, aplicação de `ResourceFilterAccessScope` e `ResourceSortRegistry`, reconciliação estrita de `fields` em `DefaultCollectionExportExecutor`, reaplicação inviolável de `@DomainGovernance` em `governedExportFields()` (`final`), leitura `windowSize + 1` para detectar truncamento, proteção contra *formula injection* e preservação de precisão > 15 dígitos em XLSX. | Definir tetos realistas em `maxExportRows(format)`, restringir `getCollectionExportCapability()` aos engines efetivamente registrados, decidir quando desabilitar exportação (`supportsCollectionExport() = false`) ou usar job assíncrono (`202`), e marcar corretamente `exportable = false` nos campos sensíveis do DTO. |

---

## 9. Glossário

| Termo | Significado neste guia |
|---|---|
| **Allowlist (`governedExportFields`)** | Lista fechada e autoritativa de campos permitidos para exportação após aplicação de `@DomainGovernance` e `ResourceGovernanceInterceptor` |
| ***Formula injection*** | Vulnerabilidade de planilhas em que textos iniciados por `=`, `+`, `-` ou `@` são interpretados como fórmulas executáveis pelo Excel; neutralizada automaticamente com prefixo `'` |
| **`typedCells`** | Modo do `ExcelCollectionExportEngine` (com `applyFormatting = false`) que grava números, datas e booleanos como tipos nativos do Excel em vez de texto formatado |
| **Truncamento (`X-Export-Truncated`)** | Sinalização de que havia mais linhas elegíveis do que o teto `maxExportRows(format)` do servidor, detectado lendo `windowSize + 1` registros |
| **`deferred` (`202 Accepted`)** | Resposta assíncrona criada com `CollectionExportResult.deferred(...)` para delegar exportações extensas a um job com `jobId` e `downloadUrl` |
| **BOM / `sep=;`** | Marcador UTF-8 (`\uFEFF`) e diretiva opcional de separador que ajudam o Excel em português a abrir arquivos CSV com acentos e colunas corretas |

---

## Relação com os demais guias

### Documentação Interna da Praxis Platform

- [Core Resource Service](CORE-RESOURCE-SERVICE.md)
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Checklist de Validação — Código Gerado por IA](CHECKLIST-VALIDACAO-IA.md)
- [Conceito: Analytics, Explicabilidade e Inteligência Epistêmica](../concepts/analytics-explainability-and-epistemic-intelligence.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **HTTP e Download de Arquivos:** [RFC 9110 — HTTP Semantics (`200`, `202`, `400`, `403`, `501`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 6266 — `Content-Disposition` Header](https://datatracker.ietf.org/doc/html/rfc6266)
- **Formatos de Exportação:** [RFC 4180 — CSV Format (base RFC 4180-like)](https://datatracker.ietf.org/doc/html/rfc4180) · [RFC 8259 — JSON](https://datatracker.ietf.org/doc/html/rfc8259) · [ECMA-376 — Office Open XML (`.xlsx`)](https://ecma-international.org/publications-and-standards/standards/ecma-376/)
- **Segurança de Planilhas e APIs:** [OWASP — CSV / Formula Injection](https://owasp.org/www-community/attacks/CSV_Injection) · [OWASP API1:2023 (BOLA)](https://owasp.org/API-Security/editions/2023/en/0xa1-broken-object-level-authorization/) · [OWASP API3:2023 (BOPLA)](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)
