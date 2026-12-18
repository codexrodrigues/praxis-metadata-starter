# Exportação de Coleções (*Collection Export*)

> **Relação com os demais guias:** este guia detalha o contrato de backend do endpoint `POST /{resource}/export`, complementando o [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md), o [Core Resource Service](CORE-RESOURCE-SERVICE.md) e [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md).

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Entender os códigos HTTP de `POST /{resource}/export` | [Superfície pública HTTP](#superfície-pública-http) |
| Saber o que o starter já entrega pronto no Service e como personalizar limites/formatos | [O que o starter já entrega vs o que personalizar](#o-que-o-starter-já-entrega-vs-o-que-personalizar) |
| Consultar o contrato completo de `CollectionExportRequest` (com payload JSON real) | [Request canônico (`CollectionExportRequest`)](#request-canônico-collectionexportrequest) |
| Publicar corretamente `operations.export` em `/capabilities` | [Capabilities (`GET /{resource}/capabilities`)](#capabilities-get-resourcecapabilities) |
| Entender allowlist de campos, governança LGPD e `CollectionExportFieldPresentation` | [Campos exportáveis e governança](#campos-exportáveis-e-governança) |
| Tratar contagem de linhas, truncamento e avisos no cliente | [Headers de resultado](#headers-de-resultado) |
| Escolher opções de CSV, JSON e Excel (`.xlsx`) com segurança contra *formula injection* | [Engines nativos: CSV, JSON e Excel (`.xlsx`)](#engines-nativos-csv-json-e-excel-xlsx) |

---

## Objetivo

Este guia documenta o contrato canônico de backend para **exportação de coleções orientada a recursos** no `praxis-metadata-starter`.

A exportação atende componentes como tabelas e listas (`@praxisui/table`, `@praxisui/list`) mantendo no servidor todas as garantias de **segurança, escopo de acesso, limites de volume, ordenação e allowlist de campos**, sem deslocar regras sensíveis para o frontend.

---

## Superfície pública HTTP

O endpoint canônico herdado por todo controller que estende `AbstractResourceQueryController` (`AbstractResourceController` ou `AbstractReadOnlyResourceController`) é:

```http
POST /{resource}/export
```

O controller traduz `CollectionExportResult` em cinco respostas HTTP previsíveis:

- **`200 OK` (arquivo inline):** corpo binário ou textual com `Content-Disposition: attachment; filename="..."` e headers `X-Export-*`;
- **`200 OK` (JSON com link pronto):** quando `downloadUrl` é informado e `content` está vazio;
- **`202 Accepted` (execução assíncrona):** JSON com `status: "deferred"`, `downloadUrl` e `jobId` (criado via `CollectionExportResult.deferred(...)`);
- **`400 Bad Request`:** requisição inválida (`IllegalArgumentException`), como campo desconhecido/proibido, `maxRows` acima do teto do recurso, paginação `currentPage` inválida, ordenação fora do `ResourceSortRegistry` ou formato sem engine configurado;
- **`501 Not Implemented`:** recurso com exportação desabilitada (`supportsCollectionExport() == false`) ou resultado `null`.

---

## O que o starter já entrega vs o que personalizar

Em `AbstractBaseQueryResourceService` (base de `AbstractBaseResourceService` e `AbstractReadOnlyResourceService`), o starter **já fornece a implementação completa da exportação** quando o bean `CollectionExportExecutor` está ativo e o `ResponseDTO` possui ao menos um campo exportável permitido pela governança:

- **`supportsCollectionExport()`:** retorna `true` automaticamente quando há `CollectionExportExecutor` e ao menos um campo permitido em `governedExportFields()`; sobrescreva retornando `false` se um recurso específico não puder ser exportado.
- **`maxExportRows(CollectionExportFormat format)`:** teto padrão de **`10_000`** linhas; sobrescreva para impor tetos diferenciados por formato (por exemplo, `5_000` para Excel e `10_000` para CSV).
- **`exportFields()` / `governedExportFields()`:** por padrão deriva os campos exportáveis do `ResponseDTO` via `ResourceExportSupport.defaults(getResponseType())`; `governedExportFields()` (método `final`) **sempre reaplica** `@DomainGovernance` e `ResourceGovernanceInterceptor.filterExportFields(...)`, mesmo quando o host customiza `exportFields()`, e integra *custom fields* ativos marcados como exportáveis.
- **`exportCollection(CollectionExportRequest<FilterDTO> request)`:** executa em `@Transactional(readOnly = true)`, aciona `ResourceGovernanceInterceptor.authorizeExport(...)`, aplica `ResourceFilterAccessScope` (inclusive quando `scope = all`), valida `sort` pelo `ResourceSortRegistry` (*fail-closed*), aplica `enforceEntitiesAccessAllowed(entities, AccessMode.EXPORT)` e busca `windowSize + 1` registros para detectar truncamento sem carregar a tabela inteira.

> **Atenção aos formatos anunciados:** o enum `CollectionExportFormat` possui 5 valores (`csv`, `json`, `excel`, `pdf`, `print`), mas a autoconfiguração padrão do starter registra **3 engines nativos**: `CsvCollectionExportEngine`, `JsonCollectionExportEngine` e `ExcelCollectionExportEngine`. Sobrescreva `getCollectionExportCapability()` sempre que quiser restringir os formatos anunciados em `/capabilities` exatamente aos engines disponíveis no host (ou registre um `CollectionExportEngine` customizado para formatos adicionais).

### Exemplo 1 — Personalizando política, campos e execução no Service (compilável)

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

---

## Request canônico (`CollectionExportRequest`)

O payload `CollectionExportRequest<FilterDTO>` preserva todo o estado da consulta da interface:

- **`format`:** formato solicitado (`csv`, `json`, `excel` — padrão `csv` quando omitido);
- **`scope`:** `auto` (padrão: resolve para `selected` se houver `selectedKeys` ou `allMatchingSelected = true`; caso contrário, `filtered`), `selected`, `filtered`, `currentPage` ou `all`;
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

### Exemplo 2 — Payload JSON canônico de exportação XLSX com células tipadas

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

## Capabilities (`GET /{resource}/capabilities`)

No snapshot de **coleção** (`GET /{resource}/capabilities`), quando `supportsCollectionExport()` é `true`, o starter publica `canonicalOperations.export = true` e preenche `operations.export` a partir de `getCollectionExportCapability()`:

- `formats`: formatos aceitos pelo recurso;
- `scopes`: escopos aceitos pelo recurso;
- `maxRows`: mapa de teto de linhas por formato;
- `async`: indica se o recurso pode devolver resposta assíncrona (`202 Accepted` com `CollectionExportResult.deferred(...)`).

Quando `supportsCollectionExport()` retorna `false`, `operations.export` não anuncia detalhes operacionais de exportação como se o recurso estivesse habilitado.

---

## Campos exportáveis e governança

Em `DefaultCollectionExportExecutor`, a lista de campos solicitada pelo cliente passa por reconciliação estrita contra a allowlist canônica do recurso (`governedExportFields()`):

- **Requisição sem `fields`:** exporta todos os campos padrão visíveis e exportáveis do recurso;
- **Requisição com `fields`:** o cliente pode escolher o subconjunto, a ordem e um `label` amigável (quando não vazio), mas `key`, `exportable`, `type`, `valuePath`, `format` e `presentation` **sempre prevalecem a partir da definição canônica do servidor**;
- **Campo desconhecido ou proibido:** qualquer campo ausente da allowlist faz a requisição falhar imediatamente com **`400 Bad Request`**, sem fallback silencioso nem ampliação de dados.

A apresentação serializável (`CollectionExportFieldPresentation`) suporta `semanticType` (`currency`, `number`/`integer`/`decimal`, `percent`/`percentage`, `enum`, `date`, `datetime`/`date-time`/`timestamp`, `boolean`/`bool`), `format` (incluindo `NumericFormat.YEAR` serializado sem separador de milhar como `"0"`), `currency`, `locale`, `timeZone`, `trueLabel`, `falseLabel`, `nullDisplay` e `valueLabels`.

---

## Headers de resultado

Na conclusão inline (`200 OK`), `AbstractResourceQueryController` publica os seguintes headers de observabilidade:

- **`Content-Disposition`:** `attachment; filename="..."`;
- **`X-Export-Row-Count`:** quantidade efetiva de linhas retornadas;
- **`X-Export-Truncated`:** `true` quando o resultado atingiu o teto do servidor (proveniente de `result.metadata().get("truncated")`);
- **`X-Export-Max-Rows`:** teto efetivo aplicado pelo servidor (`result.metadata().get("maxRows")`);
- **`X-Export-Candidate-Row-Count`:** quantidade de linhas candidatas antes do corte, quando informada em `result.metadata().get("candidateRows")`;
- **`X-Export-Warnings`:** avisos legíveis concatenados com `" | "` (por exemplo, o aviso padrão de truncamento).

A interface deve tratar `X-Export-Truncated: true` como resultado parcial e exibir o aviso de `X-Export-Warnings` ao operador.

---

## Engines nativos: CSV, JSON e Excel (`.xlsx`)

### CSV (`CsvCollectionExportEngine`)

- Content-Type padrão: `text/csv; charset=UTF-8` (com delimitador `,` e quebra de linha `\r\n`, ou `;` quando `excelCompatibility = true`).
- **Proteção contra *formula injection*:** valores iniciados por `=`, `+`, `-` ou `@` — inclusive após espaços em branco iniciais — são prefixados com apóstrofo (`'`) antes da serialização entre aspas.
- Quando `applyFormatting = true`, aplica `CollectionExportFieldPresentation`.
- Para máxima compatibilidade com abertura direta no Excel em `pt-BR`, o cliente pode enviar em `formatOptions.csv`: `delimiter = ";"`, `encoding = "UTF-8"`, `includeBom = true`, `lineEnding = "crlf"` e, quando desejado, `includeSepDirective = true` (emite `sep=;` na primeira linha). Mesmo nesse modo, o arquivo continua sendo CSV — não XLSX real.

### JSON (`JsonCollectionExportEngine`)

- Preserva a ordem exata das colunas resolvidas e serializa uma lista de objetos tabulares.
- Com `applyFormatting = true`, materializa a apresentação governada dos campos; com `applyFormatting = false`, preserva valores normalizados crus (`BigDecimal.toPlainString()`, datas ISO, IDs compostos codificados).
- Prefira JSON para integração entre sistemas ou reprocessamento automatizado; prefira CSV ou XLSX para consumo humano em planilhas.

### Excel (`.xlsx` — `ExcelCollectionExportEngine`)

- Produz arquivo `.xlsx` real com Content-Type `application/vnd.openxmlformats-officedocument.spreadsheetml.sheet`.
- Preserva a ordem governada das colunas, respeita `includeHeaders`, aplica `CollectionExportFieldPresentation` quando `applyFormatting = true` e neutraliza *formula injection* em textos iniciados por `=`, `+`, `-` ou `@` (inclusive após espaços iniciais).
- **Fidelidade visual vs células tipadas:**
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

## Checklist de aceite para publicação

Antes de habilitar ou homologar exportação em um recurso:

- [ ] `supportsCollectionExport()` retorna `true` apenas quando há campos exportáveis governados e um `CollectionExportExecutor` ativo;
- [ ] `getCollectionExportCapability()` anuncia somente formatos realmente suportados por um `CollectionExportEngine` registrado no host (ex.: `CSV`, `JSON`, `EXCEL`), além dos escopos, tetos por formato e flag `async`;
- [ ] `maxExportRows(format)` define limites seguros no servidor e rejeita `maxRows` acima do teto com `400 Bad Request`;
- [ ] A consulta aplica `ResourceFilterAccessScope`, `ResourceSortRegistry` (*fail-closed*) e `AccessMode.EXPORT`;
- [ ] Campos sensíveis ou não exportáveis estão excluídos por `@DomainGovernance` / `governedExportFields()`;
- [ ] Campos desconhecidos ou proibidos no request falham com `400 Bad Request` (sem fallback silencioso);
- [ ] Truncamento publica `X-Export-Truncated: true`, `X-Export-Max-Rows` e `X-Export-Warnings`;
- [ ] CSV e XLSX neutralizam *formula injection*;
- [ ] Testes HTTP cobrem sucesso (CSV/JSON/XLSX), truncamento/teto de linhas e rejeição de campo inválido.

---

## Referências

- [Core Resource Service](CORE-RESOURCE-SERVICE.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Adoção Corporativa de Disponibilidade (*Enterprise Availability*)](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Ordenação Padrão e `ResourceSortRegistry`](ORDEM-PADRAO.md)
- [Conceito: Analytics, Explicabilidade e Inteligência Epistêmica](../concepts/analytics-explainability-and-epistemic-intelligence.md)
