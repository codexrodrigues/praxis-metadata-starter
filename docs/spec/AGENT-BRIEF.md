# Brief — Backend Alinhado ao Praxis UI (ex.: .NET)

## Objetivo

- Padronizar contrato e metadados (`OpenAPI + x-ui`) para que qualquer backend (por exemplo, .NET / ASP.NET Core, Node.js ou Go) seja compatível com os consumidores Praxis.
- Fornecer especificação validável por JSON Schema e critérios claros de conformidade.

## Escopo de alinhamento

- Endpoint `GET /schemas/filtered` com parâmetros: `path`, `operation`, `schemaType` (`response|request`), `includeInternalSchemas` (`bool`), `idField` (opcional), `readOnly` (opcional).
- Resposta mescla `x-ui` por propriedade e inclui `x-ui.resource` (`idField`, `idFieldValid`, `readOnly`, `capabilities`, `identity`, `quickFilters`).
- ETag forte e `304 Not Modified` com `If-None-Match`; headers: `ETag`, `X-Schema-Hash`, `Access-Control-Expose-Headers: ETag,X-Schema-Hash`.
- `schemaId` composto pelas dimensões estruturais: `path|operation|schemaType|internal|idField|readOnly`.
- Grupos OpenAPI resolvidos por especificidade do caminho com suporte a `/schemas/catalog`, `/schemas/domain`, `/schemas/surfaces` e `/schemas/actions`.
- `x-ui` (campo, validações, `optionSource`, `fieldAccess` e `presentation`) e `x-ui` (operação) respeitando a precedência: defaults `@UISchema` → detecção (tipo/formato/heurísticas) → valores explícitos → Bean Validation → `extraProperties`.
- Superfícies de recurso: leitura, escrita, `POST /filter`, `POST /filter/cursor`, `POST /locate`, `POST /options/filter`, `GET/POST /option-sources/{sourceKey}/options/*`, `POST /export`, `POST /stats/*`, `GET /capabilities` e `GET /praxis/cockpit`.
- i18n/tenant: `Accept-Language` e `X-Tenant` permanecem no boundary canônico, sem alterar `schemaId` nem `ETag` quando o payload estrutural não muda.
- Segurança configurada no host (JWT/OIDC, CORS, CSRF conforme política da aplicação).

## Referências públicas

- Starter Java (referência): [`praxis-metadata-starter`](https://github.com/codexrodrigues/praxis-metadata-starter)
- Host operacional de referência: [`praxis-api-quickstart`](https://github.com/codexrodrigues/praxis-api-quickstart)
- UI Angular pública: [`praxis-ui-angular`](https://github.com/codexrodrigues/praxis-ui-angular)
- Pacotes publicados relevantes: `@praxisui/core`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/crud`, `@praxisui/list`, `@praxisui/charts`

## Especificação (machine-readable)

- JSON Schemas normativos nesta pasta:
  - `x-ui-field.schema.json` — valida `extensions["x-ui"]` de propriedades (campo)
  - `x-ui-operation.schema.json` — valida `paths.{path}.{operation}.x-ui`
  - `x-ui-resource.schema.json` — valida `x-ui.resource` no payload de `/schemas/filtered`
  - `x-ui-analytics.schema.json` — valida `x-ui.analytics`
  - `x-ui-chart.schema.json` — valida `x-ui.chart`
  - `bulk-protocol.schema.json` — valida o protocolo de operações em lote
- [README da spec](README.md) e [Guia de Conformidade](CONFORMANCE.md): regras normativas (`MUST`/`SHOULD`/`MAY`), precedência e validação local via AJV.

## Critérios de conformidade

- Validar `/schemas/filtered` contra os JSON Schemas deste diretório.
- Verificar `ETag`/`304`, `Access-Control-Expose-Headers` e estabilidade de `schemaId`/`ETag` quando apenas `X-Tenant` ou `Accept-Language` variarem sem alterar o payload estrutural.
- Garantir compatibilidade de `filter`, `filter/cursor`, `locate`, `options/filter`, `capabilities` e renderização dinâmica com os pacotes `@praxisui/*` mudando apenas o `baseUrl` do host.
