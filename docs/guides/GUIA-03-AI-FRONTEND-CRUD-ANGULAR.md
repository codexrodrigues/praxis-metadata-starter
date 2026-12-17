# Guia 03 — Frontend Angular: Runtime de Recursos Completo

Este guia orienta pessoas e agentes de IA a conectar um host **Angular** ao
contrato semântico publicado pelo `praxis-metadata-starter`, usando o runtime
oficial **`@praxisui/*`** (`praxis-ui-angular`).

O objetivo não é montar "qualquer tela Angular que compile". O objetivo é
construir um host **fino (zero-boilerplate)** em que colunas, máscaras, moeda,
filtros, opções remotas, layout de formulário, ações e disponibilidade são
materializados a partir de `/schemas/filtered` e dos endpoints de descoberta —
operando como o canal de **interfaces tradicionais e generativas** da
**Praxis Platform** sobre os mesmos recursos já operados por agentes de IA e
integrações.

Use este guia somente depois que o backend já publicar corretamente o contrato
metadata-driven:

1. [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
2. [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
3. [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
4. Este **Guia 03**
5. [Checklist de Validação](CHECKLIST-VALIDACAO-IA.md)

Como ler este guia:

| Se você quer | Vá para |
| --- | --- |
| Entender a divisão entre backend, runtime oficial e host | [1. Hierarquia canônica e escopo](#1-hierarquia-canônica-e-escopo) |
| Instalar os pacotes e configurar `API_URL`, proxy e providers | [2. Dependências e bootstrap do host](#2-dependências-e-bootstrap-do-host) |
| Conectar `praxis-crud`, `praxis-table` e `praxis-dynamic-form` | [3. Contratos de runtime e layout por schema](#3-contratos-de-runtime-e-layout-por-schema) |
| Saber quais URLs de schema e discovery o Angular chama | [4. Fluxo de schema, cache e descoberta](#4-fluxo-de-schema-cache-e-descoberta) |
| Lidar com `ETag`, `If-Match`, `412` e `428` em recursos versionados | [5. Concorrência em recursos versionados](#concorrencia-em-recursos-versionados) |
| Ver os arquivos mínimos, o prompt para IA e a validação | [6. Estrutura mínima, prompt e validação](#6-estrutura-mínima-prompt-para-ia-e-validação) |

Os termos em inglês usados aqui estão no [Glossário](#glossário).

## 1. Hierarquia canônica e escopo

1. **`praxis-metadata-starter`** (linha `8.x`, ex.: `8.0.0-rc.230` ou versão
   mais recente no Maven Central) define `x-ui`, `/schemas/filtered`,
   `idField`, capabilities, surfaces, actions e HATEOAS.
2. **`praxis-ui-angular`** (linha `10.0.0-rc.*` no npm, 22 pacotes para
   Angular 21) define o runtime oficial: `@praxisui/core`, `@praxisui/table`,
   `@praxisui/dynamic-form`, `@praxisui/crud`, `@praxisui/dynamic-fields`,
   `@praxisui/list` e bibliotecas complementares.

O starter não redefine semântica de frontend; ele orienta o consumo correto do
runtime oficial Angular. Para a especificação completa de um host corporativo
Angular (bridges 360°, Quick View, Page Builder, 21 provedores de metadados e
gates estáticos), consulte também `docs/AI-ANGULAR-HOST-BLUEPRINT.md` no
repositório público [`praxis-ui-angular`](https://github.com/codexrodrigues/praxis-ui-angular)
e o [Hub de Conceitos Fundamentais](../concepts/index.md).

### Quando usar (e quando não usar) este guia

- **Use** para integrar um recurso backend Praxis a um fluxo completo de
  listagem, filtros remotos, detalhe, criação, edição e ações (`praxis-crud`,
  `praxis-table`, `praxis-dynamic-form`, `PraxisResourcePageComponent` +
  `createCrudFormRoute`). Se precisar apenas de uma listagem remota simples,
  `praxis-table` pode bastar.
- **Não use** como referência principal para Page Builder, editor visual de
  metadados ou UX sob medida fora do fluxo canônico de recurso.

### Entrada mínima para uma LLM gerar o recurso no host

```text
Entrada:
- Recurso: Funcionários
- resourcePath: human-resources/funcionarios
- idField: id
- endpointKey: default
- rota da lista: /funcionarios
- rota de visualização: /funcionarios/view/:id
- openMode padrão: drawer (ou modal | route)
```

## 2. Dependências e bootstrap do host

### Pacotes mínimos

Na linha ativa `@praxisui/*` (`10.0.0-rc.*` / `latest` compatível com Angular
21):

```bash
npm i @angular/cdk @angular/material
npm i @praxisui/core @praxisui/table @praxisui/dynamic-form @praxisui/crud @praxisui/dynamic-fields
```

> **Peer dependencies:** resolva também o fecho completo de peer dependencies da
> linha adotada (por exemplo, `@praxisui/dynamic-fields` requer
> `@praxisui/cron-builder`, e recursos avançados podem incluir
> `@praxisui/settings-panel`, `@praxisui/metadata-editor`, `@praxisui/dialog`,
> `@praxisui/rich-content`, `@praxisui/visual-builder`,
> `@praxisui/table-rule-builder` e `@praxisui/ai`). Instale
> `@angular/animations` apenas se o host realmente utilizar o módulo legado de
> animações do Angular.

### `resourcePath` e `API_URL`

Quando `API_URL` já aponta para `/api`, mantenha `resourcePath` relativo ao
domínio do recurso — **nunca** repita `/api`, `/filter` nem `/all`:

```text
human-resources/funcionarios
```

O token `API_URL` (`ApiUrlConfig`, exportado por `@praxisui/core`) aceita uma
ou mais entradas (`default` ou chaves por domínio) com `baseUrl`, `path`,
`version`, `headers` e `trustedOrigins` (útil quando o `ResourceDiscoveryService`
precisa dobrar links absolutos retornados pelo backend por um proxy relativo):

```ts
import { ApplicationConfig } from '@angular/core';
import { provideHttpClient } from '@angular/common/http';
import { provideRouter } from '@angular/router';
import { API_URL, type ApiUrlConfig } from '@praxisui/core';
import { routes } from './app.routes';

export const appConfig: ApplicationConfig = {
  providers: [
    provideRouter(routes),
    provideHttpClient(),
    {
      provide: API_URL,
      useFactory: (): ApiUrlConfig => {
        const origin =
          typeof window !== 'undefined' && window.location
            ? window.location.origin
            : 'http://127.0.0.1:4200';
        return {
          default: {
            baseUrl: origin,
            path: '/api',
            version: '',
            trustedOrigins: [origin],
          },
        };
      },
    },
  ],
};
```

No `src/styles.scss`, inclua o tema Angular Material, Material Icons/Symbols,
CDK Overlay e **`@praxisui/core/theme-bridge.css`** (exportado em
`@praxisui/core`).

### Nível mínimo vs. host corporativo completo

- **Fluxo CRUD básico (`drawer`, `modal`, `route`):**
  - `openMode: 'drawer'` funciona **por padrão** sem provider extra: quando
    `CRUD_DRAWER_ADAPTER` (de `@praxisui/crud/drawer-adapter`) não está
    registrado, o `CrudLauncherService` abre `DynamicFormDialogHostComponent`
    em painel lateral via `DialogService`.
  - `openMode: 'route'` exige `provideRouter(...)`.
- **`providePraxisGlobalConfigBootstrap()` (opcional):** exportado por
  `@praxisui/core`, retorna `Provider[]` (use com spread:
  `...providePraxisGlobalConfigBootstrap(...)`). Só inclua quando o host
  realmente integrar `praxis-config-starter` e persistir configuração remota em
  `/api/praxis/config/ui`.
- **Host corporativo completo (Quick View 360°, surfaces em drawer, exportação
  HTTP, settings panel):** registre também os provedores de runtime
  (`providePraxisDynamicFieldsCore()`, `providePraxisIconDefaults()`,
  `providePraxisLoadingDefaults()`, `providePraxisHttpCollectionExportProvider()`
  e os bridges de diálogo/Quick View/surface/settings descritos no
  `AI-ANGULAR-HOST-BLUEPRINT.md`).

### Proxy de desenvolvimento (`proxy.conf.js`)

Fora do workspace oficial, prefira `baseUrl` no mesmo origin do dev server com
proxy para `/api` e `/schemas` (e inclua `/v3/api-docs` e `/praxis/cockpit`
quando usar descoberta multi-grupo ou o Cockpit):

```js
module.exports = {
  '/api': { target: 'http://127.0.0.1:8080', secure: false, changeOrigin: true },
  '/schemas': { target: 'http://127.0.0.1:8080', secure: false, changeOrigin: true },
  '/v3/api-docs': { target: 'http://127.0.0.1:8080', secure: false, changeOrigin: true },
};
```

## 3. Contratos de runtime e layout por schema

### `GenericCrudService`

- `GenericCrudService` usa `@Injectable({ providedIn: null })` para isolar o
  estado de cada recurso.
- **Tanto `PraxisTable` quanto `PraxisDynamicForm` são *self-hosted*:** ambos
  declaram `GenericCrudService` no próprio `@Component({ providers: [...] })`
  — você não precisa registrar um provider global no app nem criar serviços
  HTTP por recurso.
- `PraxisCrudComponent` não instancia um segundo `GenericCrudService`: ele
  reutiliza a instância da `PraxisTable` interna via `viewChild`.

### `praxis-crud`, rotas declarativas e `interactionMode`

Para orquestrar listagem, filtros, seleção, ações e formulários sem criar
drawers ou modais manuais:

- **Forma declarativa recomendada (zero-boilerplate):** use
  `PraxisResourcePageComponent` + `createCrudFormRoute` (exportados por
  `@praxisui/crud`) direto em `app.routes.ts` em vez de criar um componente
  wrapper por recurso.
- **Forma embarcada (`<praxis-crud>`):** passe um `CrudMetadata` mínimo com
  `component: 'praxis-crud'`, `resource: { path, idField, endpointKey }` e
  `table`. O `PraxisCrudComponent` mantém `crudContext` estável para a tabela
  e delega `create`/`view`/`edit`/`delete` ao `CrudLauncherService`.
- **Atenção ao `interactionMode` em recursos remotos read-only:** o valor
  `'inspect-only'` é estritamente reservado a dados **locais** (`data[]` sem
  `resource.path`, `actions` nem `form`); combiná-lo com recurso remoto falha
  com `CRUD_INSPECT_ONLY_INCOMPATIBLE_METADATA`. Para recursos remotos somente
  leitura (como views), mantenha **`interactionMode: 'interactive'`** (padrão).

### `praxis-dynamic-form` e `layoutPolicy` orientada por schema

Sempre configure `layoutPolicy` orientada pelo schema do backend:

- **Criação / edição (`command`):**
  `layoutPolicy: { source: 'schema', intent: 'command', preset: 'groupedCommand' }`
- **Detalhe / leitura (`detail`):**
  `layoutPolicy: { source: 'schema', intent: 'detail', preset: 'compactPresentation' }`

Não declare `FormConfig.sections` manuais nem `sections: []` vazias apenas
para "fazer o formulário funcionar": deixe o `form-layout-materializer`
materializar os grupos (`group`), a ordem (`order`) de `@UISchema` e o bloco
opcional `x-ui.formLayout` publicado por `@FormLayout` no backend — incluindo
`mode` (`'flat' | 'tabs' | 'accordion' | 'stepper'`), `steps[]`, `sections[]`,
`optional`, `stepperReviewStep`, `draftPersistence`, `stepperInReadMode`,
`defaultTabId`, `tabsAppearance`, `accordionMulti`, `hideSectionHeaderInTabs` e
`hideSectionHeaderInStepper`.

## 4. Fluxo de schema, cache e descoberta

O runtime oficial consome diretamente o contrato de metadados do starter:

- **Listagem / colunas (`GenericCrudService.getSchema`):** chama
  `GET /schemas/filtered?path={basePath}/filter&operation=post&schemaType=response`
  (só recorre a `GET {resource}/schemas` como fallback se `/schemas/filtered`
  retornar `404`).
- **Filtros (`GenericCrudService.getFilterSchema`):** chama
  `GET /schemas/filtered?path={basePath}/filter&operation=post&schemaType=request`.
- **Formulários CRUD (`ResourceDiscoveryService` / `SchemaMetadataClient`):**
  - criação: `GET /schemas/filtered?path={basePath}&operation=post&schemaType=request`
  - detalhe/leitura: `GET /schemas/filtered?path={basePath}/{id}&operation=get&schemaType=response`
  - atualização: `GET /schemas/filtered?path={basePath}/{id}&operation=put&schemaType=request`
- **Descoberta operacional (`ResourceDiscoveryService`):** consome
  `GET {resource}/capabilities`, `GET {resource}/{id}/capabilities`, links
  HATEOAS de `surfaces` e `actions`, e `GET /schemas/actions?resource={resourceKey}`.

### Cache condicional de schemas

Nas leituras de schema, `SchemaMetadataClient`, `GenericCrudService` e
`fetchWithETag` enviam `If-None-Match` com o hash em cache, priorizam
`X-Schema-Hash` sobre `ETag` na resposta `200`, reaproveitam o cache em `304` e
usam `x-ui.resource.idField` para identificar a chave do registro. Quando o
backend estiver em outro origin (CORS), certifique-se de expor `ETag` e
`X-Schema-Hash` em `Access-Control-Expose-Headers`.

A `PraxisTable` também usa `verifyServerSchemaVersion()` contra
`/schemas/filtered` para detectar mudanças de schema no servidor. Outros
metadados de backend consumidos nativamente incluem `x-ui.sortable` (via
`ResourceSortRegistry`), `_fieldAccess` (mascaramento/read-only server-side),
`emptyText` em `@MicroVisualization` e annotations tipadas `x-ui` (ver
[Hub de Conceitos Fundamentais](../concepts/index.md)).

<a id="concorrencia-em-recursos-versionados"></a>
## 5. Concorrência em recursos versionados

Recursos backend que implementam `VersionedCreateUpdateResourceService`
publicam atualização condicional protegida por versão:

1. A leitura do item (`GET /{id}`) devolve um `ETag` forte.
2. O cliente reenvia esse valor intacto em `If-Match` no `PUT /{id}`.
3. O service lê ou bloqueia a versão persistida e valida a pré-condição dentro
   da mesma transação do update.
4. A resposta bem-sucedida devolve o novo `ETag`.

### Garantias no backend (`praxis-metadata-starter`)

- **`Cache-Control: no-transform`:** quando `withResourceVersion` emite o
  `ETag` da revisão capturada, a resposta inclui `no-transform` (preservando
  políticas existentes ou aplicando
  `no-cache, no-store, max-age=0, must-revalidate, no-transform`). Isso protege
  o validador forte contra alteração por proxies/compressão sem tornar
  respostas privadas cacheáveis. O cliente deve reenviar o token forte original,
  sem remover `W/` nem normalizar a assinatura. Após release/adoção, confira o
  header efetivamente servido em `identity`/`gzip`/`br` (testes MVC não
  certificam proxies intermediários).
- **Pareamento atômico corpo + versão (`ResourceRepresentationResult`):** corpo
  e `persistedVersion` são capturados da **mesma entidade**. `findById` projeta
  ambos na transação de leitura; o `PUT` versionado captura ambos após o último
  hook e `flush`, sem reconsulta tardia. Serviços versionados implementam
  `getEntityResourceVersion(entity)` e exigem `result.requirePersistedVersion()`
  antes de retornar, revertendo domínio e versão juntos em caso de ausência. A
  entrada Java de dois argumentos permanece protegida por `428`. Em replay
  histórico de action, reutilize a revisão capturada historicamente ou omita o
  `ETag` — nunca assine a versão atual para um corpo antigo.
- **Isolamento multi-tenant (`ResourceVersionScopeProvider`):** por padrão o
  starter usa escopo global; hosts multi-tenant devem registrar um
  `ResourceVersionScopeProvider` baseado no contexto autenticado de tenant e
  ambiente (nunca em valores livres do payload ou headers não validados), para
  que um `ETag` emitido em outro tenant/ambiente nunca seja aceito mesmo que ID
  e versão coincidam.
- **Recursos não versionados** continuam usando `BaseCreateUpdateResourceService`
  e não passam a exigir `If-Match`.

### Comportamento real no runtime Angular (`praxis-ui-angular`)

- **Validação de ETag forte:** `readStrongResourceEtag()` aceita apenas tokens
  fortes entre aspas (`/^"[\x21\x23-\x7E\x80-\xFF]*"$/`), rejeitando tags
  fracos `W/` e preservando os bytes exatos recebidos.
- **Captura e envio automático:** `GenericCrudService` armazena o `ETag` por
  chave isolada (`apiUrl|tenant|env|resourcePath|parentPath|id`) em `GET`,
  `POST` e `PUT` e envia `If-Match` no `PUT`. `PraxisDynamicForm` captura a
  revisão na hidratação (`loadedResourceRevision`), envia `If-Match` em
  `PUT`/`PATCH` e rotaciona dados + `ETag` atomicamente após salvar
  (`captureSavedResourceRevision`).
- **Tratamento de `412` e `428`:**
  - `428 RESOURCE_VERSION_REQUIRED` (ausência de `If-Match`) e
    `412 STALE_RESOURCE_VERSION` (versão desatualizada ou corrida capturada por
    `@Version`/bloqueio otimista) limpam o `ETag` em cache, marcam a revisão
    como invalidada (`rejectResourceRevision()`), bloqueiam retentativa
    silenciosa (`PraxisDynamicFormResourceRevisionReloadError`) e exibem
    orientação acionável de recarregamento via `ErrorMessageService`.
  - O formulário exibe erro/aviso e exige recarregamento explícito pelo usuário
    (ele **não** abre automaticamente um diálogo de comparação nem repete o
    `PUT` em segundo plano; nunca construa `ETag` a partir de campos de negócio).
- **Atenção para `400 INVALID_RESOURCE_VERSION`:** quando o header `If-Match` é
  malformado, o backend responde `400 INVALID_RESOURCE_VERSION`, mas o runtime
  Angular atual ainda trata esse retorno como erro genérico de validação `400`
  (sem invalidar `loadedResourceRevision`). Mantenha o token original intacto
  para evitar esse caminho.

## 6. Estrutura mínima, prompt para IA e validação

### Arquivos mínimos em um app Angular novo

- `src/app/app.config.ts` (`provideRouter`, `provideHttpClient`, `API_URL`)
- `src/app/app.routes.ts` (rotas com `PraxisResourcePageComponent` +
  `createCrudFormRoute` ou componente host com `<praxis-crud>`)
- `src/styles.scss` (tema Material + `@praxisui/core/theme-bridge.css`)
- `proxy.conf.js` e `angular.json` com `serve.options.proxyConfig`

### Padrão canônico de composição

```text
lista + ações:
  PraxisResourcePageComponent (ou host com <praxis-crud>)
    -> praxis-table (GenericCrudService próprio)
    -> crudContext estável
    -> create / view / edit / delete (drawer | modal | route)

formulário (drawer, modal ou rota via createCrudFormRoute):
  praxis-dynamic-form (GenericCrudService próprio)
    -> layoutPolicy.source = 'schema'
```

### Prompt recomendado para IA

```text
Você está gerando o frontend Angular canônico para um recurso semântico Praxis.

Use apenas o contrato metadata-driven já publicado pelo backend.
Considere praxis-ui-angular (@praxisui/*) como runtime canônico.

Gere:
- rota declarativa com PraxisResourcePageComponent + createCrudFormRoute (ou host fino com <praxis-crud>), sem criar serviços HTTP customizados nem colunas hardcoded
- praxis-dynamic-form com layoutPolicy.source = 'schema' (preset 'groupedCommand' para escrita e 'compactPresentation' para detalhe)
- API_URL coerente com trustedOrigins (sem duplicar /api no resourcePath)
- resource.path e idField corretos (mantendo interactionMode = 'interactive' em recursos remotos, mesmo read-only)
- create / view / edit / delete conectados ao fluxo canônico

Não invente wrappers HTTP locais, FormConfig.sections manuais nem duplicações de contrato.

Entrada:
- resourcePath: {resource-path}
- idField: {id-field}
- endpointKey: {endpoint-key}
- rota da lista: {list-route}
- rota de view: {view-route}
- openMode padrão: {open-mode}
```

### Checklist mínimo antes de concluir

1. O recurso usa `PraxisResourcePageComponent` ou `<praxis-crud>` sem wrappers
   HTTP nem colunas duplicadas no host?
2. `resource.path` e `idField` estão corretos, sem repetir `/api`, `/filter` ou
   `/all`?
3. Recursos remotos (mesmo read-only) mantêm `interactionMode = 'interactive'`?
4. Os formulários usam `praxis-dynamic-form` com `layoutPolicy.source = 'schema'`
   sem `FormConfig.sections` manuais redundantes?
5. `proxy.conf.js` encaminha `/api` e `/schemas` (e `/v3/api-docs` quando
   necessário) no mesmo origin?
6. `create`, `view`, `edit` e `delete` funcionam no `openMode` escolhido sem
   ajustes locais de contrato?

### Validação mínima recomendada

Em um app Angular novo:

```bash
npm run build
npm start -- --host 127.0.0.1 --port 4305
```

Evidências esperadas:

- o build conclui sem erros de bundle nem peer dependencies;
- a rota da lista (ex.: `/funcionarios`) responde `200`;
- o proxy está ativo para `/api` e `/schemas`;
- `GET /schemas/filtered?path=.../filter&operation=post&schemaType=response` e
  `POST /api/.../filter?page=0&size=10` respondem `200` no mesmo origin do host.

Se houver validação E2E em navegador, QA visual em múltiplos viewports ou
auditoria estática de completude do host, trate-a como trilha complementar ao
baseline acima.

## Glossário

| Termo | Significado neste guia |
| --- | --- |
| `API_URL` | Token de injeção de `@praxisui/core` que configura base URL, path e `trustedOrigins` dos endpoints |
| `CrudMetadata` | Contrato declarativo que liga `<praxis-crud>` ao recurso, tabela, ações e formulários |
| `ETag` / `If-Match` | Validador forte de versão de registro usado para impedir sobrescrita concorrente em `PUT`/`PATCH` |
| `GenericCrudService` | Serviço de CRUD e schema instanciado pela própria `PraxisTable` e pelo próprio `PraxisDynamicForm` |
| `layoutPolicy` | Política que instrui `praxis-dynamic-form` a montar seções e ordem a partir de `/schemas/filtered` |
| `openMode` | Estratégia de abertura de formulários/detalhes no `@praxisui/crud` (`drawer`, `modal` ou `route`) |
| `resourcePath` | Caminho relativo do recurso sem o prefixo `/api` (ex.: `human-resources/funcionarios`) |

## Referências

- Repositório público do runtime Angular: [praxis-ui-angular](https://github.com/codexrodrigues/praxis-ui-angular) (`@praxisui/core`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/crud`, `@praxisui/dynamic-fields`, `@praxisui/list`)
- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Checklist de Validação](CHECKLIST-VALIDACAO-IA.md)
- [Conceito: UI Orientada a Schema](../concepts/schema-driven-ui.md)
