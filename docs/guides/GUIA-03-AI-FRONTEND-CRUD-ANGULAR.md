# Guia 03 — IA Frontend: Runtime Angular de Recursos Completo

## Como ler este guia

| Se você precisa... | Vá direto para |
| --- | --- |
| Entender por que o frontend Praxis é *zero-boilerplate* | [Objetivo](#objetivo) |
| Conferir a ordem segura de construção entre backend e frontend | [Ordem de leitura para a LLM](#ordem-de-leitura-para-a-llm) |
| Saber quando usar `praxis-crud` vs. `praxis-table` (e quando não usar este guia) | [Quando usar este guia](#quando-usar-este-guia) |
| Preparar as 6 entradas mínimas e instalar os pacotes `@praxisui/*` | [O que a LLM deve receber como entrada](#o-que-a-llm-deve-receber-como-entrada) |
| Configurar `resourcePath`, `API_URL`, proxy e `layoutPolicy` schema-driven | [Contratos canônicos de runtime](#contratos-canônicos-de-runtime) |
| Entender como o Angular busca e cacheia `/schemas/filtered` (`ETag`/`304`) | [Fluxo de schema](#fluxo-de-schema) |
| Tratar conflitos de edição simultânea (`ETag` / `If-Match` / `412` / `428`) | [Concorrência em recursos versionados](#concorrência-em-recursos-versionados) |
| Copiar o prompt pronto, revisar o checklist e rodar a validação mínima | [Prompt recomendado para IA](#prompt-recomendado-para-ia) |

---

## Objetivo

Este guia orienta uma pessoa ou uma LLM a gerar o frontend Angular canônico (`@praxisui/*`) para um recurso que já publica corretamente o contrato semântico do `praxis-metadata-starter` — operando como o canal de **interfaces tradicionais e generativas** da **Praxis Platform**, sobre os mesmos recursos, regras, ações, dados e políticas também operados por agentes de IA e integrações.

O objetivo não é montar "qualquer tela Angular que compile". O objetivo é gerar um host **fino (*zero-boilerplate*)** alinhado ao runtime oficial da plataforma, onde colunas, máscaras, moeda, filtros, opções remotas, agrupamento de formulário e ações do recurso são materializados automaticamente a partir de `/schemas/filtered` (ver [Schema-driven UI](../concepts/schema-driven-ui.md) e [Declarative UI](../concepts/declarative-ui.md)):

| Dimensão na tela | Frontend Angular tradicional | Host Fino com `@praxisui/*` |
| --- | --- | --- |
| **Tabela, colunas e filtros** | Colunas, formatação monetária e componentes de filtro codificados à mão em cada página | `@praxisui/table` lê `x-ui` de `/schemas/filtered` e materializa colunas, `@MicroVisualization`, `@QuickFilter` e filtros |
| **Formulários e validações** | `FormGroup` + HTML repetidos para dezenas de campos, grupos e condicionais | `@praxisui/dynamic-form` (`layoutPolicy.source = 'schema'`) monta campos, grupos, presets, `@FormLayout` e validações |
| **Fluxo completo do recurso** | Modais/drawers, roteamento e checagem de permissões duplicados no TypeScript | `@praxisui/crud` orquestra listagem, criação, visualização, edição (`drawer`/`modal`/`route`) e ações via `/capabilities` |
| **Concorrência otimista** | Sobrescrita silenciosa no `PUT` ou lógica manual de versão por tela | `GenericCrudService` e `SchemaMetadataClient` gerenciam `ETag`, `If-Match`, `If-None-Match` e `X-Schema-Hash` |

Resumo dos componentes canônicos abordados neste guia:

- `@praxisui/crud` como shell canônico de fluxo completo de recurso (com suporte a `openMode = 'drawer'`, `'modal'` ou `'route'`)
- `@praxisui/table` como superfície canônica de listagem e filtro
- `@praxisui/dynamic-form` como superfície canônica de formulário (`layoutPolicy.source = 'schema'`)
- `@praxisui/list` como superfície alternativa de cards/lista
- `GenericCrudService` e `SchemaMetadataClient` consumindo `GET {resource}/schemas` e `/schemas/filtered`
- `resourcePath`, `idField`, `ETag` e `X-Schema-Hash` usados de forma coerente

---

## Ordem de leitura para a LLM

Este guia só deve ser usado depois que o backend já publicar corretamente o contrato metadata-driven.

Use esta ordem:

1. [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
2. [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
3. [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) *(quando houver ações, superfícies 360° ou `PATCH` parcial)*
4. Este Guia 03
5. [Checklist de Validação IA](CHECKLIST-VALIDACAO-IA.md)

Nenhum passo deste guia depende de consultar aplicação externa.

---

## Hierarquia canônica

Seguindo uma arquitetura ***contract-first* e *backend-agnostic*** sobre [OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3) e [JSON Schema](https://json-schema.org/), o backend define a semântica do domínio e o pacote Angular materializa a interface sem duplicar regras:

1. **`praxis-metadata-starter`**
   - define `x-ui`, `/schemas/filtered`, `idField`, capabilities, HATEOAS e o contrato metadata-driven.
2. **`praxis-ui-angular`**
   - define o runtime oficial: `@praxisui/core`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/crud` e `@praxisui/list`.

O starter não redefine semântica de frontend; ele orienta o consumo correto do runtime oficial Angular.

---

## Quando usar este guia

Use este guia quando a LLM precisar gerar a parte frontend de um fluxo completo de recurso já exposto pelo backend Praxis.

Este guia cobre:

- lista com `praxis-table`
- filtro remoto metadata-driven
- formulário metadata-driven com `layoutPolicy.source = 'schema'`
- ações `create`, `view`, `edit` e `delete`
- host unificado com `praxis-crud` (`drawer`, `modal` ou `route`)

---

## Quando não usar este guia

Este guia não é o lugar correto para:

- *page builder*
- editor visual de metadados
- UX fora do fluxo canônico de recurso

Se o pedido for apenas uma lista remota simples, `praxis-table` pode bastar.
Se o pedido exigir fluxo completo de listagem, detalhe, criação e edição do recurso, prefira `praxis-crud`.

---

## O que a LLM deve receber como entrada

No mínimo, informe 6 dados antes de gerar a interface:

1. nome do recurso frontend
2. `resourcePath` canônico do backend (sem prefixo `/api`)
3. `idField` (nome da propriedade identificadora no JSON, ex.: `id`)
4. estratégia de abertura: `drawer`, `modal` ou `route`
5. rota Angular desejada
6. `endpointKey` quando houver mais de uma API configurada

Exemplo:

```text
Gere o frontend Angular completo para o recurso abaixo.

Entrada:
- Recurso: Funcionários
- resourcePath: human-resources/funcionarios
- idField: id
- endpointKey: default
- rota da lista: /funcionarios
- rota de visualização: /funcionarios/view/:id
- openMode padrão: drawer
```

---

## Dependências frontend mínimas

Para um fluxo completo de recurso na linha ativa `@praxisui/*` (`10.0.0-rc.*` / `latest` correspondente ao trem Angular do host):

```bash
npm i @angular/animations @angular/cdk @angular/material
npm i @praxisui/core @praxisui/table @praxisui/dynamic-form @praxisui/crud @praxisui/dynamic-fields
```

Para um app Angular novo, resolva também o fecho completo de *peer dependencies* da linha `@praxisui/*` adotada (que pode incluir `@praxisui/settings-panel`, `@praxisui/metadata-editor`, `@praxisui/dialog`, `@praxisui/rich-content`, `@praxisui/visual-builder`, `@praxisui/table-rule-builder`, `@praxisui/ai` e `@google/generative-ai`).

Referência de linha ativa:

- `praxis-metadata-starter`: linha `8.x` (`8.0.0-rc.233` ou estável mais recente no Maven Central)
- `@praxisui/*`: linha `10.0.0-rc.*` no npm (`dist-tag=latest`, 22 pacotes)
- Conceitos fundamentais e contratos consumidos pelo runtime (incluindo `x-ui.sortable` via `ResourceSortRegistry`, `_fieldAccess` para mascaramento/*read-only* server-side, `emptyText` vs. `fallbackText` em `@MicroVisualization` e annotations tipadas `x-ui`): consulte o [Hub de Conceitos Fundamentais](../concepts/index.md).

---

## Contratos canônicos de runtime

### 1. `resourcePath`

No runtime Angular atual, o `resourcePath` segue o formato:

```text
human-resources/funcionarios
```

Se `API_URL` já aponta para `/api`, mantenha o `resourcePath` relativo ao domínio do recurso e **nunca** repita o prefixo `/api`, `/filter` ou `/all`.

### 2. `API_URL`

O app host precisa fornecer o token `API_URL`.

Exemplo mínimo:

```ts
import { ApplicationConfig } from '@angular/core';
import { API_URL, type ApiUrlConfig } from '@praxisui/core';

export const appConfig: ApplicationConfig = {
  providers: [
    {
      provide: API_URL,
      useFactory: (): ApiUrlConfig => {
        const origin =
          typeof window !== 'undefined' && window.location
            ? window.location.origin
            : 'http://127.0.0.1:4200';
        return {
          default: { baseUrl: origin, path: '/api', version: '' },
        } as ApiUrlConfig;
      },
    },
  ],
};
```

Se houver endpoint dedicado por domínio:

```ts
{
  provide: API_URL,
  useFactory: (): ApiUrlConfig => {
    const origin =
      typeof window !== 'undefined' && window.location
        ? window.location.origin
        : 'http://127.0.0.1:4200';
    return {
      default: { baseUrl: origin, path: '/api', version: '' },
      humanResources: { baseUrl: origin, path: '/api', version: '' },
    } as ApiUrlConfig;
  },
}
```

**Por que usar `baseUrl = window.location.origin` com `proxy.conf.js`?** Para um app Angular novo fora do workspace oficial, encaminhar `/api` e `/schemas` pelo proxy de desenvolvimento do Angular garante que frontend e backend respondam no **mesmo *origin*** (`http://127.0.0.1:4200`). Mesmo com o backend expondo `Access-Control-Expose-Headers` (`ETag`, `X-Schema-Hash`, `X-Praxis-Schema-Publication`), rodar no mesmo *origin* elimina pré-voos de **[CORS](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/CORS)** no desenvolvimento local e espelha exatamente a topologia de produção atrás de Nginx ou Kubernetes Ingress.

Para app novo, o bootstrap também deve prover:

- `provideHttpClient()`
- `provideAnimationsAsync()` ou equivalente
- estilos Material, Material Icons/Symbols, CDK Overlay e `@praxisui/core/theme-bridge.css`

### 3. `providePraxisGlobalConfigBootstrap()`

Não faz parte do baseline mínimo de um host Angular novo.

Só use esse bootstrap quando o host realmente integrar `praxis-config-starter` e precisar de configuração remota em `/api/praxis/config/**`.

### 4. `GenericCrudService` e `layoutPolicy` Schema-Driven

Na [Injeção de Dependências (DI) do Angular](https://angular.dev/guide/di), é importante entender quem provê o `GenericCrudService`:
- ***Self-hosted* (`praxis-table`):** o próprio componente declara o serviço nos seus `providers`, mantendo uma instância isolada para listagem, filtros e paginação.
- ***Host-driven* (`praxis-dynamic-form`):** o formulário consome o `GenericCrudService` fornecido pelo componente ou rota pai (ou pelo `praxis-crud`), permitindo que abertura, carregamento por ID, atualização e controle de `ETag` compartilhem o mesmo contexto.

Regras canônicas:

- `praxis-table` é *self-hosted* para `GenericCrudService`
- `praxis-dynamic-form` é *host-driven* para `GenericCrudService` e deve usar `layoutPolicy` orientada por schema:
  - formulários de criação/edição (`command`): `layoutPolicy: { source: 'schema', intent: 'command', preset: 'groupedCommand' }`
  - formulários de detalhe/leitura (`detail`): `layoutPolicy: { source: 'schema', intent: 'detail', preset: 'compactPresentation' }`
  - não declare `FormConfig.sections` manuais ou `sections: []` vazias apenas para fazer um formulário schema-driven funcionar; deixe o runtime materializar os grupos (`group`) e a ordem (`order`) publicados em `@UISchema` no backend (e o bloco opcional `x-ui.formLayout` publicado por `@FormLayout`, incluindo `mode = 'stepper' | 'tabs' | 'accordion' | 'flat'`, capítulos macro `steps[]`, etapas opcionais `optional`, revisão final `stepperReviewStep`, rascunho de sessão `draftPersistence` e política de leitura `stepperInReadMode`)
- `praxis-crud` é o shell recomendado para orquestrar listagem e manutenção completa do recurso (usando `CrudLauncherService` com `openMode = 'drawer'`, `'modal'` ou `'route'` sem criar drawers/modais manuais no host)

---

## Fluxo de schema

O frontend oficial descobre o contrato estrutural sem acoplar paths internos de OpenAPI, apoiado em **requisições condicionais HTTP** ([RFC 9110 — `ETag` §8.8.3](https://datatracker.ietf.org/doc/html/rfc9110#section-8.8.3), [`If-None-Match` §13.1.2](https://datatracker.ietf.org/doc/html/rfc9110#section-13.1.2) e [`304 Not Modified` §15.4.5](https://datatracker.ietf.org/doc/html/rfc9110#section-15.4.5)): na primeira visita, o servidor devolve o JSON Schema com `ETag` e `X-Schema-Hash`; nas visitas seguintes, o cliente reenvia `If-None-Match` e recebe `304 Not Modified` instantaneamente caso o contrato não tenha mudado.

Endpoints e cabeçalhos envolvidos:

- `GET {resource}/schemas` *(redireciona `302 Found` para `/schemas/filtered`)*
- `/schemas/filtered?path=.../filter&operation=post&schemaType=response`
- `/schemas/filtered?path=.../filter&operation=post&schemaType=request`
- `/schemas/filtered?path=...&operation=post&schemaType=request` (create)
- `/schemas/filtered?path=.../{id}&operation=put&schemaType=request` (update)

Cabeçalhos e propriedades estruturais consumidos pelo runtime:

- `If-None-Match`
- `ETag`
- `X-Schema-Hash`
- `x-ui.resource.idField`

```mermaid
sequenceDiagram
    autonumber
    participant UI as "Shell Angular (@praxisui/crud)"
    participant API as "Backend Praxis"

    UI->>API: GET /api/human-resources/funcionarios/schemas
    API-->>UI: 302 Found -> /schemas/filtered?path=...&schemaType=response
    UI->>API: GET /schemas/filtered?... (envia If-None-Match se já em cache)
    alt Contrato mudou ou 1ª carga
        API-->>UI: 200 OK | ETag + X-Schema-Hash + JSON Schema (x-ui)
    else Contrato idêntico ao cache local
        API-->>UI: 304 Not Modified
    end
    Note over UI: Materializa colunas da tabela, filtros e grupos do formulário
```

---

<a id="concorrencia-em-recursos-versionados"></a>
## Concorrência em recursos versionados

### Por que o frontend precisa lidar com isso (*Lost Update*)

Imagine que dois operadores abram ao mesmo tempo a ficha do colaborador `42` no `@praxisui/crud`. O primeiro corrige o telefone e salva; segundos depois, o segundo salva um ajuste cadastral usando a tela antiga carregada antes da primeira gravação. Sem controle de concorrência, o segundo `PUT` apagaria silenciosamente o novo telefone.

Para evitar essa perda (**Optimistic Offline Lock** — [Martin Fowler, PoEAA](https://martinfowler.com/eaaCatalog/optimisticOfflineLock.html)), o backend e o runtime Angular aplicam os padrões abertos da Web ([RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110) `ETag`/`If-Match`/`412`, [RFC 9111 §5.2.2.6](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6) `Cache-Control: no-transform` e [RFC 6585 §3](https://datatracker.ietf.org/doc/html/rfc6585#section-3) `428 Precondition Required` — veja também a visão do servidor no [Guia 02 — Item 8](GUIA-02-AI-BACKEND-CRUD-METADATA.md#8-concorrência-otimista-version-e-versionedcreateupdateresourceservice)).

```mermaid
sequenceDiagram
    autonumber
    participant UI as "Formulário (@praxisui/dynamic-form)"
    participant API as "Backend Versionado"

    UI->>API: GET /api/human-resources/funcionarios/42
    API-->>UI: 200 OK | ETag: "v1-hmac" | Cache-Control: no-transform
    UI->>API: PUT /api/human-resources/funcionarios/42 (com ou sem If-Match)
    alt Header If-Match ausente
        API-->>UI: 428 RESOURCE_VERSION_REQUIRED
    else Nenhum outro usuário salvou antes
        API-->>UI: 200 OK | novo ETag: "v2-hmac"
    else Outro usuário já atualizou (versão 2 no banco)
        API-->>UI: 412 STALE_RESOURCE_VERSION
        Note over UI: Recarrega o registro e pede decisão explícita do usuário (nunca repete PUT automático)
    end
```

### Regras normativas do contrato entre frontend e backend

Recursos que implementam `VersionedCreateUpdateResourceService` publicam update condicional:

1. a leitura do item retorna um `ETag` forte;
2. o cliente envia esse valor em `If-Match` no `PUT`;
3. o service bloqueia ou lê a versão persistida e valida a precondição dentro da mesma transação do update;
4. a resposta bem-sucedida devolve o novo `ETag`.

Quando `withResourceVersion` emite o `ETag` da revisão capturada, a resposta inclui `Cache-Control: no-transform`: preserva todas as políticas existentes e, se não houver política, usa `no-cache, no-store, max-age=0, must-revalidate` junto à diretiva. Isso protege o validador forte contra transformação por intermediários (como proxies que adicionam `W/` ao comprimir gzip/brotli) sem tornar respostas privadas cacheáveis. `GET` e `PUT` versionados e replay pelo helper usam essa regra; respostas sem revisão e ETags emitidos manualmente por outros caminhos não são alterados. O cliente deve reenviar o token original forte, sem remover `W/` ou normalizar a assinatura. Após release/adoção, confira o header efetivamente servido nas variantes `identity`/`gzip`/`br` e o uso do token intacto; testes MVC não certificam um proxy ou deployment específico.

Em `ResourceRepresentationResult`, corpo e `persistedVersion` são capturados da **mesma entidade**. `findById` projeta ambos na transação de leitura; o `PUT` versionado de três argumentos captura ambos após o último hook e `flush`, sem reconsulta tardia para formar o header. Serviços versionados implementam `getEntityResourceVersion(entity)` e exigem `result.requirePersistedVersion()` dentro da mesma transação de escrita antes de retornar, para que ausência de versão reverta domínio e versão juntos. A entrada Java de dois argumentos permanece protegida por `428`. Em replay histórico de action, reutilize revisão historicamente capturada ou omita `ETag`; nunca assine a versão atual para um corpo antigo.

O `ETag` também é vinculado ao escopo de isolamento resolvido pelo servidor. Por padrão o starter usa o escopo global; hosts multi-tenant devem publicar um `ResourceVersionScopeProvider` baseado no contexto autenticado de tenant e ambiente. O provider não deve confiar diretamente em valores livres do payload ou em headers não validados. Assim, um token emitido para outro tenant ou ambiente nunca é aceito como precondição, mesmo quando `id` e versão numérica coincidem.

Ausência de `If-Match` retorna `428 RESOURCE_VERSION_REQUIRED`; uma versão válida, mas desatualizada, retorna `412 STALE_RESOURCE_VERSION`; um header malformado retorna `400 INVALID_RESOURCE_VERSION`. O frontend deve recarregar o registro e pedir uma decisão explícita do usuário antes de tentar novamente — não deve sobrescrever silenciosamente nem construir o `ETag` a partir de campos de negócio.

Se outra transação vencer a corrida depois da validação inicial, o bloqueio otimista da persistência também é projetado como `412 STALE_RESOURCE_VERSION`. Detalhes de entidade, SQL e estado interno não são devolvidos. Esse resultado exige a mesma UX de conflito: recarregar, comparar e obter uma decisão explícita; nunca repetir automaticamente o `PUT`.

Recursos não versionados continuam usando `BaseCreateUpdateResourceService` e não passam a exigir `If-Match` por efeito colateral.

---

## Padrão canônico para fluxo completo de recurso

```text
lista + ações:
  praxis-crud
    -> praxis-table (self-hosted GenericCrudService)
    -> crudContext estável
    -> create/view/edit/delete (drawer | modal | route)

formulário:
  praxis-dynamic-form (host-driven GenericCrudService)
    -> schema-driven (layoutPolicy.source = 'schema')
    -> usa GenericCrudService quando depende de resourcePath/resourceId
```

> **Por que `crudContext` precisa ser estável?** Mantenha o objeto `crudContext` em uma propriedade imutável ou `signal` do componente host — nunca em um *getter* que cria um objeto novo `{ ... }` a cada ciclo de *change detection* do Angular. Trocar a referência de `crudContext` reinicia o `praxis-crud` e dispara recargas repetidas de `/schemas/filtered` e `/filter`.

---

## Arquivos mínimos do frontend

Para um app Angular novo, gere no mínimo:

- `src/app/app.config.ts`
- `src/app/app.routes.ts`
- componente host da lista com `praxis-crud`
- componente de view/edit roteado com `praxis-dynamic-form`, quando houver rota
- `src/styles.scss` com tema Material + `@praxisui/core/theme-bridge.css`
- `proxy.conf.js`
- `angular.json` com `serve.options.proxyConfig`

---

## Prompt recomendado para IA

```text
Você está gerando o frontend Angular canônico para um recurso semântico Praxis.

Use apenas o contrato metadata-driven já publicado pelo backend.
Considere praxis-ui-angular como runtime canônico.

Gere:
- host com praxis-crud para a lista principal (sem criar serviços HTTP customizados nem colunas hardcoded)
- praxis-dynamic-form com layoutPolicy.source='schema' (preset 'groupedCommand' para escrita e 'compactPresentation' para detalhe) quando houver rota
- API_URL coerente (sem duplicar /api no resourcePath)
- resource.path e idField corretos
- create/view/edit/delete conectados ao fluxo canônico

Não invente wrappers locais, FormConfig.sections manuais nem duplicações de contrato.

Entrada:
- resourcePath: {resource-path}
- idField: {id-field}
- endpointKey: {endpoint-key}
- rota da lista: {list-route}
- rota de view: {view-route}
- openMode padrão: {open-mode}
```

---

## Checklist mínimo

Antes de concluir:

- [ ] Existe um host `praxis-crud` para a lista principal.
- [ ] `resource.path` e `idField` estão corretos no metadata (sem `/api` no `resourcePath`).
- [ ] `GenericCrudService` foi provido ou configurado no host correto.
- [ ] O formulário usa `praxis-dynamic-form` com `layoutPolicy.source = 'schema'` sem `sections` manuais redundantes.
- [ ] O recurso remoto carrega schema sem ajuste local de contrato.
- [ ] `create`, `view`, `edit` e `delete` estão conectados ao fluxo correto (e conflitos `412`/`428` recarregam e pedem decisão explícita do usuário quando versionado).

---

## Validação mínima recomendada

Quando o workspace Angular tiver `node_modules` de Windows, prefira executar via `cmd.exe /c`.

Quando a prova usar um app Angular novo fora do workspace oficial, a validação mínima deve incluir:

```bash
npm run build
npm start -- --host 127.0.0.1 --port 4305
```

Evidências esperadas:

- build fecha sem erro de bundle ou *peer dependency*
- `/funcionarios` responde `200`
- o host sobe com proxy ativo para `/api` e `/schemas`
- `POST /api/.../filter?page=0&size=10` responde `200` no mesmo *origin* do host

Se houver trilha *browser-level* complementar, trate-a como validação separada do baseline material acima.

---

## Referências

### Documentação Interna e Repositórios da Praxis Platform

- Repositório público do runtime Angular: [codexrodrigues/praxis-ui-angular](https://github.com/codexrodrigues/praxis-ui-angular)
- Pacotes publicados: `@praxisui/core`, `@praxisui/table`, `@praxisui/dynamic-form`, `@praxisui/crud`, `@praxisui/list`
- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Checklist de Validação IA](CHECKLIST-VALIDACAO-IA.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md) · [Schema-driven UI](../concepts/schema-driven-ui.md) · [Declarative UI](../concepts/declarative-ui.md) · [Dynamic Component Rendering](../concepts/dynamic-component-rendering.md) · [Headless UI e Tokens Semânticos](../concepts/headless-ui-and-design-systems.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/)
- **HTTP, Caching Condicional e Concorrência:** [RFC 9110 — HTTP Semantics (`ETag`, `If-Match`, `If-None-Match`, `304`, `412`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching (`Cache-Control: no-transform`)](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6) · [RFC 6585 — `428 Precondition Required`](https://datatracker.ietf.org/doc/html/rfc6585#section-3) · [CORS (MDN Web Docs)](https://developer.mozilla.org/en-US/docs/Web/HTTP/Guides/CORS)
- **Arquitetura e Frontend:** [Optimistic Offline Lock — PoEAA](https://martinfowler.com/eaaCatalog/optimisticOfflineLock.html) · [Angular Dependency Injection](https://angular.dev/guide/di)
