# Changelog - praxis-metadata-starter

## Não publicado — `Idempotency-Key` inválida responde `400`

- **`executeVersionedItemCommand` e `executeVersionedItemCommandDirect`**: `Idempotency-Key` em branco ou com mais de 256 caracteres passa a responder `400 Bad Request` no envelope canônico (`category = VALIDATION`, `code = INVALID_IDEMPOTENCY_KEY`), em vez de `500`. A nova `InvalidIdempotencyKeyException` é lançada antes de consultar o store, autorizar ou executar a mutação; por isso, uma chave longa demais em host sem `ResourceCommandIdempotencyStore` também responde `400`, e não mais `503`. Chave ausente, chave válida, `503` sem store e `409` por reutilização com outro conteúdo não mudam, nem o mapeamento global de `IllegalArgumentException`.

## Não publicado — Evolução de contratos de arquivos (`@UiFileAttachment` / `@UiFileBinding`) e criação em lote (`BulkMode.BULK_CREATE` + dupla alçada)

- **Extensão de `@UiFileAttachment` e `@UiFileBinding` (`FilePreviewMode`, `FileValueMode`, `FileStagingMode`)**: Adicionados os atributos opcionais `previewMode` (`AVATAR`, `IMAGE`, `DOCUMENT`), `valueMode` (`AUTO`, `ID`, `METADATA`, `ID_LIST`, `METADATA_LIST`) e `stagingMode` (`AUTO`, `ON_SELECT`, `ON_SUBMIT`) diretamente sobre as anotações existentes, emitidos em `x-ui.fileAttachment` e `x-ui.fileBinding` via `CustomOpenApiResolver` e refletidos em `docs/spec/x-ui-field.schema.json` e exemplos. Para campos `String` anotados com `@UiFileBinding`, `valueMode = FileValueMode.AUTO` resolve automaticamente para `"id"`.
- **Remoção de heurística nominal indevida de `FILE_UPLOAD` (`OpenApiUiUtils`)**: `determineSmartControlTypeByFieldName` deixa de inferir `FieldControlType.FILE_UPLOAD` por substrings nominais (`file`, `arquivo`, `foto`, `imagem`, `image`, `photo`), evitando falsos positivos em campos textuais/metadados como `fileName`, `nomeArquivoOriginal` ou `profile`; a inferência estrutural de upload permanece restrita a formatos OpenAPI binários (`binary`/`byte`) e declarações explícitas via `@UISchema(controlType = FieldControlType.FILE_UPLOAD)` / `@UiFileBinding` / `@UiFileAttachment`.
- **Contratos canônicos para criação em lote (`BulkMode.BULK_CREATE`) e política de aprovação (`BulkApprovalPolicy`)**:
  - Adicionados `BulkMode.BULK_CREATE` (com `BulkMode#requiresUpdateSource()`), `BulkResourceOperation.Role.CREATE_EVALUATION` / `CREATE_CONFIRMATION`, `BulkControllerOperationIds#createConfirmationId`, `BulkApprovalPolicy` (`SINGLE_OWNER`, `FOUR_EYES`), `@BulkOperation(approvalPolicy = ...)` e projeção `approvalPolicy` em `BulkExecutionContract` e `BulkProposal` (mantendo construtores anteriores para compatibilidade).
  - Adicionados os DTOs canônicos `BulkCreateItem<C>` (com helper determinístico `ofRow(ordinal, payload)`) e `BulkCreateEvaluationRequest<C>`, o campo opcional `createdId` em `BulkItemResult` (restrito a itens `CONFIRMED`), leitura estrita em `BulkProtocolReader` / `PraxisBulkProtocolHttpMessageConverter`, síntese OpenAPI em `BulkEvaluationSchemaSynthesizer`, snapshot/codec em `BulkIntentSnapshot` / `BulkSnapshotStorageCodec` / `BulkStoredProposal` / `BulkEvaluationSnapshot` e suporte de contexto `Kind.CREATE` em `ResourceMutationContext`.
  - Adaptados `BulkResourceOperationBindings`, `BulkOperationBinding`, `BulkOperationStructuralDescriptor`, `BulkOperationStructuralCompiler`, `BulkStructuralSegmentDigest`, `BulkOperationalDescriptorComposer`, `BulkOperationLifecycle`, `AnnotationDrivenBulkDescriptorDiscovery` e `BulkCapabilityContractProvider` para suportar modos sem `UPDATE_SOURCE` (`PUT`), com identidade de capability `bulk-create` / `bulk-create-atomic`, ponteiro canônico `/properties/items/items/properties/clientItemId` e atualização de `docs/spec/bulk-protocol.schema.json` e exemplos.

## Não publicado — Performance OpenAPI, tokens leves e governança de grupo application

- **Tokens leves e zero-copy de sumário OpenAPI (`CachedOpenApiDocumentService`, `OpenApiDocumentCapture`, `OpenApiPublicationCandidate`, `CanonicalOpenApiGroupSnapshot`)**: `GroupDocumentCacheToken` passa a carregar apenas identidades escalares (`invalidationEpoch`, `publicationId`, `groupName`, `entryId`) e `localPublishedBulkOpenApiPublicationToken()` retorna um objeto opaco leve, eliminando retenção de árvores JSON / candidatos publicados em caches downstream e comparações recursivas em promoções estritas. A inspeção de unicidade global passa a extrair e memoizar um `GroupOperationSummary` mínimo (skeleton de paths/operações + localizações em paths, callbacks e webhooks) sem `deepCopy()` do documento completo, protegendo contra mutação por SPIs customizados.
- **SPI em lote transparente a Spring AOP (`BatchCanonicalOperationResolver`, `OpenApiCanonicalOperationResolver`, `AbstractBulkGovernedResourceController`, `ReactiveDeterminationCatalogSource`, `ReactiveDeterminationMetadataCompiler`)**: Descoberta de determinações e geração de links HATEOAS em controladores bulk delegam via `BatchCanonicalOperationResolver` (compatível com proxies CGLIB e JDK), desacoplando `ReactiveDeterminationCatalogSource` de varreduras OpenAPI cross-group mantendo fail-closed local e atômico sob um único `withSchemaCacheReadLock`, enquanto `ReactiveDeterminationMetadataCompiler` agrupa lookups de operações e leituras por grupo e respeita o modo estrito. Índices em memória (`OperationIndex` e `documentHashCache`) retêm 2 slots para evitar thrashing entre preparação concorrente e publicação ativa.
- **Resolução e cache em `ApiResourceIdentityResolver` e `SemanticDomainCatalogService`**: `ApiResourceIdentityResolver` passa a expor `resolveResourceKey(HandlerMethod, String)` desdobrando proxies Spring (`AopUtils`/`AopProxyUtils`) sem instanciar controllers `@Lazy` nem chamar `getBean` por endpoint e reutiliza um `HandlerIndex` único por resolução; `SemanticDomainCatalogService` substitui o `ConcurrentHashMap` ilimitado de `catalogCache` por cache LRU limitado configurável via `praxis.domain-catalog.cache.max-entries` (padrão `512`).
- **Grupo `application` configurável (`praxis.openapi.application-group.enabled`)**: `PraxisMetadataAutoConfiguration` permite desabilitar o grupo catch-all `application` em hosts multi-grupo de grande porte (e adiciona `META-INF/additional-spring-configuration-metadata.json`), mantendo falha rápida e segura em `OpenApiDocsSupport`, `DomainCatalogController` (`400 Bad Request` quando `group`/`path` são omitidos sem bean customizado `application`) e `SemanticDomainCatalogService`.

## Não publicado — Evolução do Custom Field Studio (`customfields`)

- `CustomFieldDescriptor` passa a publicar `tableHidden`, `placeholder` e `width` em `x-ui` nas projeções estruturais (removendo `tableHidden` dos schemas de filtro).
- Campos `ARRAY` com `options` finitas passam a projetar `items: {type: "string", enum: ...}`, `minItems: 1` quando obrigatórios, validação de elementos/obrigatoriedade não vazia em `CustomFieldValidator` e suporte completo a `FilterOperation.IN` sobre arrays JSONB (`jsonb_extract_path` + `jsonb_exists` e `H2JsonbFunctions`).
- `ResourceExportSupport.exportable(...)` e `AbstractBaseQueryResourceService.governedExportFields()` agora reconhecem caminhos `<container>.<safeKey>` anotados com `@CustomFields` sujeitos à governança efetiva e integram descritores ativos marcados como `exportable = true`.
- `ApiResourceIdentityResolver.resolveDtoCustomFieldResourceKey(...)` garante que schemas de DTOs anotados com `@CustomFields(resourceKey = ...)` (inclusive visões consolidadas/radares e filtros) utilizem a chave de extensão declarada no DTO quando presente.

## Não publicado — Confirmação Bulk com leituras agrupadas

- A atestação viva do runtime captura e limita `statement_timeout` no mesmo envio JDBC do catálogo. O limite anterior, inclusive quando inferior a 250 ms, é restaurado junto da verificação do vínculo de namespace antes da callback. Nenhuma decisão de autorização é armazenada em cache.
- Locks de quota e leituras protegidas da preparação PER_ITEM compartilham envios JDBC com resultados ordenados e validação de cardinalidade, escopo, versão do protocolo, geração e fencing. Domínio e receipt continuam na mesma transação; ACK permanece posterior ao commit.
- `advance` valida a reserva e confirma o primeiro marcador na mesma transação de controle. O retorno terminal continua exigindo leitura durável e fencing; o domínio só começa após o commit desse marcador. Incerteza desse commit exige reconciliação, sem redespacho automático.
- A admissão da quota de execução agrupa somente leituras/locks antes de qualquer escrita. A captura pendente conserva o toque MVCC do bucket; relógio e contagem de execuções ativas são lidos juntos sob o lock já adquirido.
- A leitura protegida da primeira preparação fornece também a conferência da reserva; terminal sem trabalho consome os resultados sem exigir decodificação do payload. A ativação técnica depende do consumo da proposta via `RETURNING`, valida ambas as contagens e lê a reserva no mesmo envio, conservando rollback integral em qualquer divergência.
- Os prazos absolutos de execução, unidade e conjunto ATOMIC, os limites de SQL/lock e a recusa por revogação permanecem obrigatórios. A prova HTTP focal exige captura sem efeito, conclusão, persistência única e replay da mesma execução antes de admitir a suíte integral; o resultado de integração fica no checkpoint 8.23 do host.

## Não publicado — Orçamento de captura no adapter JPA

- A avaliação declarativa usa o teto canônico de captura protegida de 30 segundos, compartilhado com `JdbcBulkProposalStore`, em vez de confundi-lo com os 5 segundos de cada unidade de mutação. A mudança efetiva do adapter é de 5 para 30 segundos; o teto do protocolo já existente e o limite por unidade permanecem os mesmos.
- O store continua usando o menor saldo entre chamador, captura e expiração, sem renovar prazos, relaxar locks ou repetir callbacks. Falhas técnicas conservam rollback e `UNAVAILABLE` sanitizado.
- A captura registra diagnóstico privado limitado à etapa, classes e origem confiável da exceção; não registra mensagem, SQL, payload ou identificadores de negócio. Uma falha do observador não substitui a falha original.

## Não publicado — Decimais textuais na confirmação de lote

- O leitor estrito do DTO de update preserva `BigDecimal` explicitamente declarado com `@JsonFormat(shape = STRING)`, permitindo confirmar o plano sem perder precisão.
- Campos numéricos comuns, IDs e booleans continuam rejeitando coerções textuais implícitas. NULL, zero e deserializers próprios do host conservam seus contratos; o ObjectMapper global não é alterado.

## Não publicado — Admissão contextual de mutações

- `ResourceMutationContext` identifica lifecycle, modo, etapa e instante do servidor; os hooks de admissão rodam após preparação e antes de persistir, sob locks/versão quando aplicáveis.
- Os adapters de lote encaminham o contexto na avaliação, revalidação e escrita; evidência adicional de domínio integra a fotografia protegida comparada na confirmação.
- Exclusão em lote admite todos os alvos antes da primeira remoção/efeito. Migração Java de `BulkDomainResourceAdapter` exige atualizar implementações e decoradores no mesmo corte; não altera o payload HTTP. Consulte [RESOURCE-MUTATION-ADMISSION](docs/guides/RESOURCE-MUTATION-ADMISSION.md).

## Não publicado — Razões declaradas de executores Java

- O catálogo de domínio inclui em `reasonCodes` e `targetFields` as razões declaradas pelo host para slots Java ativos, inclusive múltiplos resultados sem `falseReasonCode` de JSON Logic.
- Bindings Java desabilitados não acrescentam razões ao índice ativo. A declaração permanece no `DomainRuleSetDescriptor` do host; o starter não executa nem infere regras de negócio.

## Não publicado — Execução de filtros herdados

- Predicados e aliases de ordenação reconhecem campos `@Filterable` nas superclasses do DTO, evitando ignorar recortes funcionais publicados pelo contrato herdado.
- Execução, ranges e períodos relativos compartilham a descoberta dos campos efetivos: declaração mais específica prevalece; campos estáticos e sintéticos não são critérios da requisição.
- O escopo autenticado continua sendo responsabilidade de `ResourceFilterAccessScope`; herança do filtro não substitui autorização.

## Não publicado — Ontologia G2 no catálogo de domínio

- Descritores exigem bindings conceituais por operação, com identidade e papel explícitos; consumidores do monorepo migrados no mesmo corte beta.
- Determinações usam o compilador e o seletor canônicos do formulário, com bindings `api_operation`/`form_config` e grafo tipado no contrato v0.2 existente.
- Publicação preserva caminhos aninhados, governança dos ancestrais, referências e self-reference; valida integridade do grafo e mantém captura sob o lock de schemas.
- Migração Java incompatível do construtor; não há publicação de versão neste incremento. Adoção e limites em [DOMAIN-CATALOG-ONTOLOGY](docs/guides/DOMAIN-CATALOG-ONTOLOGY.md).

## Não publicado — Composição estrutural na confirmação bulk QUERY

- O snapshot de uma publicação OpenAPI imutável reutiliza seu índice global de
  operações durante a mesma composição, evitando recópias e reindexação por binding.
  Publicação, grupos, mappings MVC, providers e admissão durável continuam revalidados.
- Normalização de caminhos reutiliza expressões regulares compiladas, preservando
  aliases estruturais e a detecção de colisões em paths, callbacks e webhooks.
- O prazo de reserva permanece em cinco segundos, sem retries ou alteração de
  contratos HTTP, políticas públicas e estados READY. Candidato local sem publicação.

## Não publicado — Correções da revisão P5-B

- Comandos versionados capturam definições e fatos anteriores pelo contrato DTO,
  sem exigir marker JPA ou snapshot do grafo. Validam o resultado de domínio e
  permitem determinações read-only do servidor; guardas de entrada permanecem.
- PATCH tipado resolve nomes públicos com o ObjectMapper, preservando renames,
  estratégias de nomes, aliases admitidos e presença explícita.
- `assertEntitiesAccessAllowed` permite autorização em lote nas fronteiras de
  consulta sem remover escopo SQL nem guardas individuais.

## Não publicado — Blindagem pós-auditorias (P5-A)

- Correções R01–R07: origem estruturada de operandos nulos; fatos JPA escalares
  com custom fields preservados; classificação coerente de ausência, conflito e
  falha técnica entre admissão/mutação; erros de payload bulk tipados; autorização
  global antes da correlação de status; precedência de nulos no fallback keyset.
  Evidências e limites em `docs/technical/P5-A-CORRECTIONS-2026-11-02.md`.
- Integração P5-B: `ResourceStateCopySupport.copySuppliedPatchProperties` centraliza
  patches tipados preservando omissão e valores explícitos. Comandos versionados
  validam custom fields na projeção DTO resultante contra o estado anterior autorizado.
- Violações de regras preservam categoria, mensagem e HTTP `409`/`422`; comandos
  mantêm falhas tipadas de custom fields e traduzem `422` em `INVALID_ENTITY`.
- PUT/bulk aceitam snapshots read-only inalterados; comparações com opcionais
  vazios são dispensadas somente com origem nula comprovada no próprio `value`.
  Regras condicionais continuam ativas e outros erros permanecem técnicos.
- Draft de update aplica os novos valores à cópia destacada do estado autorizado.
- Locate, exportação e includeIds aplicam a guarda por item; acesso precede lock
  e é revalidado após refresh. Cursores são vinculados ao Sort efetivo.
- Bulk descarta estado de avaliação sujo e reverte rejeições funcionais durante a
  escrita antes de registrar falha por item. Discovery resolve status por escopo.
- Blueprint embarcado e GUIA-00 são cópias integrais com as APIs das Ondas 1–3.
- Validação e limites deste recorte em `docs/technical/P5-A-HARDENING.md`.

## Não publicado — Correções de adoção de campos dinâmicos (P4 / R1–R3)

- Omissão opcional dispensa somente constraints locais de valor; regras condicionais
  entre campos continuam ativas, com análise do dialeto em vez de heurística textual.
- `CustomFieldValidationRules.validate` unifica admissão de authoring e publicação;
  operadores contextuais sem contexto são recusados antes de gravar a definição.
- Preparo explícito de draft hidratado em create/update/bulk mantém guardas primitivas,
  acesso, versão, estado persistido e preservação de campos protegidos independentes.
- [Contrato e adoção](docs/guides/GOVERNED-RULE-BRIDGE.md). Candidato local, sem publicação.

## Não publicado — Kernel declarativo de operações em lote (Onda 3 / P3)

- Conversor HTTP bulk auto-configurado com codec do ID real, limites estritos e normalização dos filtros aninhados.
- Descoberta estrutural das identidades de confirmação, sem listas manuais ou ativação automática de infraestrutura.
- Base com nove endpoints, helpers de DOMAIN_COMMAND, adapter do service e engine JPA sobre propostas e recibos duráveis existentes.
- Schemas de avaliação tipados sintetizados no documento OpenAPI canônico; campos editáveis comparados ao contrato publicado e protegido.
- BOM dos binários de teste embedded PostgreSQL alinhado a 17.11.0 também no Windows.
- [Adoção, políticas e limites](docs/guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md). Implementação local; consumidores e publicação pertencem a gates posteriores.

## Não publicado — Ponte governada de regras (Onda 2 / P2)

- Correções da revisão: update usa a entidade autorizada, preservando precondições
  e um único snapshot de definições; create declara `entity = null` e validação standalone
  recusa referências à raiz indisponível. Violações preservam apenas as causas
  consolidadas do engine. Operadores contextuais sem contexto são recusados na admissão.
  [Correções e regressões](docs/technical/GOVERNED-RULE-BRIDGE-P2-CORRECTIONS.md);
  [parecer histórico](docs/technical/GOVERNED-RULE-BRIDGE-P2-REVIEW.md).

- Tradução canônica de `PraxisRuleViolationException` para HTTP 422 com códigos,
  campo alvo, decisão original e proveniência dos slots, sem facts/outputs privados.
- `CustomFieldDescriptor.validationRules.jsonLogic` validado e executado pelo runtime
  Java canônico; projeção no schema de escrita, fingerprint e exclusão nos filtros.
- Dependência do engine `0.1.0-beta.17` neste candidato local; instalação local não
  equivale a disponibilidade de release. [Guia da ponte](docs/guides/GOVERNED-RULE-BRIDGE.md).

## Revisão local P1 — 2026-11-01

- Governança de exportação percorre containers genéricos e subtipos e rejeita JSON opaco; campos monetários deixam de inferir BRL.
- Preconditions são vinculadas ao ID da escrita; recibos validam DataSource/conexão/isolation reais e autorizam o item na transação, inclusive no replay.
- Inclusão de IDs suporta `@IdClass` e filtros unpaged; identidades embutidas de componente único e leitura de proxies são tratadas no keyset/locate.
- Snapshot anterior separa valores mutáveis suportados e exige hook explícito para associações; exclusões múltiplas adquirem locks em ordem estável.
- Coleções filhas usam sua própria versão de dataset; exportações limitadas publicam aviso de corte. Leituras by-ids exigem existência de todos os alvos.
- Evidência e restrições de adoção: `docs/technical/CORE-RESOURCE-P1-REVIEW.md`.

## Não publicado — Core Resource Service (Onda 1 / P1)

- Keyset JPA para identidade simples/composta, sort `id` expandido e locate por COUNT SQL.
- Escopo obrigatório em coleções e hook de autorização de item, enriquecimento em lote e exportação
  nos cinco escopos com allowlist governada e defaults de `@UISchema`.
- Update versionado padrão, revisão `@Version` introspectada, locks e comandos/intents com ETag
  capturado; recibos PostgreSQL opt-in com replay histórico e atomicidade transacional.
- Snapshot de estado delegado ao serviço, stats AUTO por registry e builders de lookup/determinação.
- Mudança de comportamento: cursores posicionais antigos deixam de ser aceitos; exclusões de IDs
  inexistentes retornam 404 e exclusão múltipla executa hooks por item. Consumidores devem iniciar
  nova navegação após atualizar o starter. Adoção em hosts pertence às ondas posteriores.
- `@DomainGovernance.exportable` é publicado no schema e nos itens de governança do catálogo;
  o record Java `DomainGovernanceItem` ganha esse componente. O POM atual ainda precisa de
  alinhamento dos binários embedded Windows/Linux ao requisito PG17 do kernel Bulk.
- Guia: [Core resource service e comandos versionados](docs/guides/CORE-RESOURCE-SERVICE.md).


All notable changes to this module will be documented in this file.

## [Unreleased] — candidatos de capacidade

### Presença de PATCH e recusa de discovery
- `PartialUpdateInput` distingue omissão de null explícito sem alterar o JSON dos DTOs; nullabilidade e invariantes permanecem sob responsabilidade do contrato e domínio.
- Projeções de discovery que perdem a prova operacional final retornam 503 com `BULK_DISCOVERY_UNAVAILABLE`, sem causas internas ou snapshot parcial.
- O revisor semântico exclui estado explicitamente ignorado no JSON e oculto no schema; ocultação documental isolada não dispensa descrição.
- Contrato e limites: [atualizações parciais tipadas](docs/spec/PARTIAL-UPDATE-PRESENCE.md). Candidato ainda não publicado.

### API Java neutra de rascunho de duplicação — T01

- Substitui `DuplicateDraftLegacyBackedResourceCommandService`, `DuplicateDraftLegacyBackedResourceService`
  e `AbstractDuplicateDraftLegacyBackedResourceController` por `DuplicateDraftResourceCommandService`,
  `DuplicateDraftResourceService` e `AbstractDuplicateDraftResourceController`, respectivamente.
- Remove as bases redundantes `LegacyBackedResourceCommandService`, `LegacyBackedResourceService`
  e `AbstractLegacyBackedResourceController`: consumidores passam a usar `BaseResourceCommandService`,
  `BaseResourceService` e `AbstractResourceController`, mantendo a ordem dos parâmetros genéricos.
- Quebra de API Java sem aliases de compatibilidade. Serviços diretos continuam sem obrigação de
  herdar JPA. Endpoint, envelope, `DraftDTO` e comportamento de opt-in são preservados.
- Suporte estrutural, unificação de disponibilidade e migrações downstream são incrementos posteriores;
  este corte isolado não autoriza integração ou publicação com consumidores ainda não migrados.

### Correções da revisão do candidato #303
- Schemas de escrita deixam de publicar custom fields readonly; schemas de resposta e filtros elegíveis preservam suas projeções próprias.
- Chaves reservadas pelos consumidores JavaScript são rejeitadas no descriptor e na spec, sem aliases; hosts precisam migrar definições/dados antigos incompatíveis.
- `AUTO` materializa controles concretos pela inferência básica de tipo/formato já existente, incluindo operandos de filtro, sem heurística por nome.
- Preservação de campos customizados readonly em atualizações e regressões com mapper de substituição.
- Schema de filtro derivado do tipo MVC, obrigatoriedade do container, enumeração coerente e normalização de schemaType.
- Discovery de fatos com proxies Spring, defaults temporais no catálogo e fidelidade de reason/confidence.

### Campos customizados por tenant e catálogo de fatos — candidato #303

- Adiciona `@CustomFields`, descritores e SPI de definições por recurso/tenant,
  validação antes dos hooks de escrita e predicados JSONB para filtros declarados.
- Projeta o container estrutural em `/schemas/filtered`, isola o cache interno por
  tenant e fingerprint e publica `Vary: Accept-Encoding, X-Tenant, X-Tenant-ID`.
  Respostas com contexto customizado usam cache privado com revalidação.
- Publica campos customizados e fatos declarativos em `/schemas/domain`, preservando
  os contratos existentes e a separação entre descoberta e execução de regras.
- Acrescenta `CollectionExportValueResolver.reflective()` para leitura opt-in de
  caminhos aninhados previamente autorizados pelo host, em CSV, JSON e XLSX.
- [Contrato e limites](docs/spec/custom-fields-and-resource-facts.md) e
  [registro de execução e gates](docs/technical/ISSUE-303-EXECUTION.md).
  Validação, revisão arquitetural, integração e publicação têm estados próprios.

### Indisponibilidade de comando governado

- Acrescenta `UNAVAILABLE` ao outcome/categoria de comando e ao kind canônico de
  falha de recurso. O executor preserva indisponibilidade esperada em HTTP 503,
  categoria `SYSTEM`, código/outcome `UNAVAILABLE` e mensagem pública fixa;
  reason, código, target e causa privados do provider não chegam ao envelope.
- O adapter sanitiza também resultados diretos `UNAVAILABLE`. Falhas genéricas e
  status sem mapeamento permanecem 500 sanitizados; 503 não autoriza retry de
  mutação. Fonte e candidato privado não equivalem à publicação ou adoção host.

### Entrada Java de update versionado

- `AbstractBaseResourceService.update(id, dto)` rejeita com `428 RESOURCE_VERSION_REQUIRED`
  quando o serviço implementa `VersionedCreateUpdateResourceService`, antes de carregar
  entidade, executar hooks ou aplicar mapper. Fecha a precedência do método concreto
  sobre o default da interface sem depender de override defensivo no host.
- Preserva o update de dois argumentos dos serviços não versionados e a implementação
  explícita versionada de três argumentos. Overrides concretos próprios continuam
  responsáveis por exigir a precondição; este corte não publica versão ou adoção host.

### Instalação de operações em lote por owner gerenciado

- Corrige migrações e bootstrap para owner CREATEROLE sem SUPERUSER em PostgreSQL17+, distinguindo ADMIN, INHERIT e SET; exige proveniência administrativa exata e restaura privilégios temporários.
- Seleciona uma linhagem canônica a partir do histórico completo, preservando recursos/checksums já aplicados. Não usa repair/clean nem altera histórico; prefixos originaisV5–V16 não têm continuação automática.
- Grants iniciais e latches permanecem na mesma transação; estados inseguros e ACLs parciais/completas revogadas são rejeitados sem healing. Quinze cenários PostgreSQL17.11 e oito testes de linhagem passaram em fontes identificadas e revisão independente.
- [Plano de adoção, provas e limites](docs/spec/BULK-MANAGED-OWNER-ADOPTION-PLAN.md). Publicação, adoção pública e HTTP hospedado ainda são gates separados; não certifica a autoridade opcional de capacidade nem o backend integral.

### Resolução efetiva de MicroVisualization e discovery estatístico

- Corrige a precedência da base `@MicroVisualization`: presets antes da anotação,
  overrides de `@UISchema.extraProperties` por último, preservando co-anotações e options.
- Nos campos anotados cujo presenter efetivo é `microVisualization`, exige fallback
  textual não vazio após os overrides; presenter alternativo explícito continua permitido.
- Documenta `GET /{resource}/stats/capabilities` e `_links.stats` como discovery do
  snapshot contextual, sem inferir autorização ou endpoint GET de agregação.
- Trinta e cinco testes focais do converter passaram; publicação e adoção pública
  permanecem pendentes e não decorrem desta entrada Unreleased.

### B5b.3 — composição explícita candidata

- [Composição explícita do worker — candidato B5b.3](docs/technical/BULK-WORKER-EXPLICIT-COMPOSITION.md): vínculo canônico e callbacks por unidade; provas focais e consumidor JAR privado executados, revisão/integração e publicação pendentes, sem ingresso HTTP ASYNC.

### C0-04 — administração local candidata

- Acrescenta `BulkCapacityLocalAdministrationMain` como entrada operacional INSPECT/FENCE com JSON estrito privado, OWNER e vínculo completo explícitos. INSPECT não inicializa; FENCE revalida catálogo sob lock e só confirma após commit conhecido e readback independente. Código local é compartilhado com Installation; sem migração nova ou exposição do núcleo interno.
- Prazo agregado de 20 segundos, lock de três segundos e limites de driver mais estritos permanecem. Resultados tardios/incertos negam confirmação e exigem reconciliação explícita, sem retry, refund ou reabertura automáticos.
- 20 testes focais SDK sem falhas/erros/skips e prova candidata do JAR Quickstart com seis JVMs separadas; provas não equivalem a publicação ou adoção pública. A composição do host conserva spring-jcl e exclui o commons-logging redundante que contaminava stdout.
- Ver [contrato, operação e limites](docs/spec/BULK-CAPACITY-LOCAL-ADMINISTRATION.md). Wrapper Docker instalado, sessões/cópias, custódia e continuidade/start/restore continuam gates separados; sem C0/C2 integral, worker, READY ou Angular.

### B5b.1b.A — instalação inicial

- Evolui a autoridade para V2 com leitura individual autenticada e atestado imutável; V18 acrescenta marker local que fixa banco, binding, autoridade UUID/epoch e atestado, além da instalação owner-only. Runtime recebe apenas SELECT local; não há credencial de alocação no leitor.
- Bootstrap de grants PENDING→COMPLETE é transacional e validate-only após conclusão, inclusive antes do primeiro uso. A validação live não lê histórico/latch owner-only; o owner confronta histórico e catálogo. Fence de instalação é terminal e não permite reassociação, nem após reinício.
- 97 casos distintos aceitos por composição em PostgreSQL14.22/Java21, sem erro/skip nos casos aceitos: 96 válidos da campanha corretiva e um método rerodado após corrigir somente seu oráculo textual. Inclui quatro JVMs owner, rollback/replay, upgrades e ACLs. Campanhas vermelhas históricas foram preservadas; não houve verify integral nem prova HTTP/host.
- Não publica versão ou aceita jobs/ocupações, worker, ASYNC/202/READY, executor fence, sucessão/restore-safe ou Angular. Ver [instalação e limites](docs/spec/BULK-CAPACITY-INSTALLATION.md).

### B5b.1a — histórico do emissor


- Acrescenta o núcleo de emissão de direitos de capacidade em autoridade PostgreSQL separada por implantação/ambiente. Demandas duráveis, cursor por classe e transação global preservam os limites ACTIVE 2/tenant e 8/implantação, QUEUE 20/tenant e 80/implantação, incluindo direitos ainda não entregues.
- Migrador explícito, catálogo canônico independente do banco e logins restritos; issuer, infrastructure e catalog permanecem package-private. Bootstrap reverte identidade e concessões juntos. A migração foi provada com owner CREATEROLE sem superuser; não há auto-configuração ou DDL automático no host.
- 10 casos do emissor e 32 de migração passaram em PostgreSQL 14.22/Java 21, zero falhas/erros/skips nos focais finais. Não publica versão nem comprova instalação local, jobs, retirada/reuso, restore invisível, HTTP202, ASYNC ou READY. Ver [escopo e limites](docs/spec/BULK-CAPACITY-AUTHORITY.md).

## [8.0.0-rc.154] — publicado em 04/10/2026

- A rc.154 permite ao perfil publicado de `UNIFORM_UPDATE/SYNC/PER_ITEM` oferecer QUERY junto de EXPLICIT, com teto QUERY de até 200 alvos. O filtro e as exclusões vinculam a intenção; a população autorizada pelo host é congelada na avaliação, no manifesto e no preview, sem reconsultar o filtro na confirmação.
- A captura usa `ReadyAdmission` opaca do lifecycle e a mesma transação gravável sob controle/quota; a reserva inédita revalida a publicação. Provas focais do SDK e HTTP do host cobrem captura de 200 alvos e confirmação/replay separados de um alvo. O workflow oficial [37236119846](https://github.com/codexrodrigues/praxis-metadata-starter/actions/runs/37236119846) passou com 1.530 testes, zero falhas/erros e três skips; POM/JAR públicos foram conferidos no Maven Central. A adoção pública no host foi posteriormente integrada pelo [PR388](https://github.com/codexrodrigues/praxis-api-quickstart/pull/388); o verify integral histórico permaneceu com 1.209 testes, uma falha, zero erros e 23 skips, e o aceite foi concluído por composição focal. As provas focais privadas (25 casos compostos SDK, 49 host e três métodos HTTP adicionais) não demonstram confirmação de 200 alvos, IAM completo ou READY geral. `PER_ITEM_UPDATE`, `DOMAIN_COMMAND`, ATOMIC e ASYNC não recebem QUERY neste corte. Ver [persistência](docs/spec/BULK-PROPOSAL-STORAGE.md), [evidência](docs/spec/BULK-EVALUATION-EVIDENCE.md), [reserva](docs/spec/BULK-DURABLE-EXECUTION.md), [lifecycle](docs/spec/BULK-OPERATION-LIFECYCLE.md) e [composição CRUD](docs/spec/BULK-CRUD-OPERATIONS.md).

## [8.0.0-rc.153] — publicado em 04/10/2026

- Publica a captura EXPLICIT/SYNC sob locks de controle, quota e grant retido pelo host, na transação operacional gravável, com migração V17. A seleção QUERY ainda não integra este artefato público.
- POM/JAR foram conferidos no Maven Central. A adoção EXPLICIT sem override no host foi integrada pelo PR387; o verify reportou 1.198 testes, zero falhas/erros e 23 skips explícitos. Esse resultado não certifica QUERY, READY geral ou Angular. Ver [armazenamento protegido](docs/spec/BULK-PROPOSAL-STORAGE.md).

## [8.0.0-rc.152] — publicado em 04/10/2026

- Reutiliza a semântica de comando governado, parâmetros tipados e identidade da
  ação. A composição e a projeção aceitam ATOMIC somente com WorkflowAction e
  declaração bulk concordantes, provider e referências exatos, EXPLICIT/SYNC,
  até 50 alvos e orçamento agregado máximo de cinco segundos para o conjunto.
- Não cria capability CRUD, DTO, ledger, migration ou endpoint do host. Clean verify oficial reportou 1.496 testes, zero falhas/erros e três skips;
  publicação Central comprovada. Adoção e prova do host permanecem gates próprios; não inclui CREATE
  com versão de ausência inventada nem encerra a prova de outbox T15.

## [8.0.0-rc.151] — publicado em 03/10/2026

- Deriva as identidades CRUD de `(mode, atomicity)`, preservando `bulk-update` e
  `bulk-update-items` e acrescentando suas variantes `-atomic`. Declaração duplicada
  do trio resource/mode/atomicity é rejeitada.
- Compõe ATOMIC somente para UPDATE EXPLICIT/SYNC, 1–50 alvos e até 5 segundos;
  DOMAIN_COMMAND/ATOMIC permanece fechado. Provider, controle e refs são exatos;
  a fence global e a publicação individual por variante permanecem coerentes.
- 83 testes focais de estrutura, composição, lifecycle PostgreSQL e capabilities
  HTTP aprovados, além de duas provas de artefato isolado e 47 casos downstream
  contra a árvore privada exata; revisão independente e skills concluídas.
  A adoção do JAR público no host permanece um gate separado.
  Tag `v8.0.0-rc.151`/commit `ce4aa3fb86a8ec26517d8bcd8295634e3112c401`,
  workflow oficial `37153312491`: publicação e gate Central aprovados. POM e JAR
  públicos conferidos. Preparação local: 1.491 testes reportados, zero falhas/erros,
  três skips explícitos, Javadoc e gate público aprovados. A adoção HTTP ATOMIC
  do host permanece separada; este artefato não compõe DOMAIN_COMMAND/ATOMIC.

## [8.0.0-rc.150] — publicado em 03/10/2026

- Publica o núcleo Java ATOMIC/V16 e ERROR-WIRE após correções de preservação de
  payload opaco e achatamento independente do mapper. Não habilita composer,
  capability ou rotas HTTP ATOMIC; a adoção do host é um gate separado.
- Tag `v8.0.0-rc.150`/commit `986d6f3f8268bd6c3d85aa4b3e87036050af05a5`,
  workflow oficial `37135766711` concluído. POM e JAR foram conferidos no Maven
  Central, incluindo a V16 idêntica à fonte revisada.
- Preparação local: clean verify com 1.485 testes, zero falhas/erros e três skips
  explícitos, Javadoc e gate de contrato público aprovados; revisão independente
  de fonte, consumidores e evidências. Esse resultado não fecha B4–B7 nem outbox.

## [8.0.0-rc.149] — baseline publicado (histórico)

- Baseline Java 21/Boot 3.5.15/Springdoc 2.8.17; Spring/Hibernate/Jackson seguem o BOM, sem pin paralelo de `spring-context` nem Swagger annotations não Jakarta.
- Adaptações das APIs Springdoc preservam a geração publicada e a materialização `x-ui`; construtor público beta `GenerationScopedGenericResponseService` migra de quatro para três argumentos.
- Hosts devem fixar `springdoc.api-docs.version=OPENAPI_3_0`; OAS 3.1 não é certificado. Orçamentos, IAM, locks e protocolo de receipt permanecem inalterados.
- Publicação e adoção do baseline no host PR340 foram comprovadas; esta versão não incluía o executor ATOMIC nem fechava o backend.

## Histórico de preparação — anterior à publicação rc.150

- V16 preserva snapshots canônicos com NUL escapado em campos opacos: a extração de
  `atomicity` usa uma cópia lexical para parsing JSON, sem alterar payload ou fingerprint.
  O CHECK rejeita metadata ausente/nula e divergente, e a validação atesta a expressão
  exata do catálogo. Upgrade histórico, bytes protegidos e inserts protocol-two possuem
  contraprovas PostgreSQL; não amplia a linguagem do codec ou a prontidão operacional.
- ERROR-WIRE independe do mixin Jackson externo: o DTO achata extensões explicitamente
  e preserva round-trip tanto no mapper simples quanto no mapper Spring. O contêiner
  `properties` não aparece no wire e continua proibido na entrada; campos tipados e
  chaves reservadas mantêm autoridade única. Provas HTTP negativas preservam ausência
  de efeitos e mensagens sanitizadas. Publicação/adoção permanecem gates separados.

- Núcleo Java ATOMIC protegido integrado: `executeAtomic` e ledger V16 confirmam admissão,
  mutação, receipt agregado, resultados ordenados e referências reais de efeitos na mesma
  transação. Replay consulta receipt antes dos gates de nova mutação; recuperação reconcilia
  sob epoch durável sem repetir callbacks. ACL/catálogo e retenção verificam evidência terminal.
  V16 suspende publicações/controles READY anteriores; requer republicação governada, sem
  reinterpretar receipts PER_ITEM históricos. O corte sustenta 1–50 alvos EXPLICIT/SYNC e
  prazo agregado máximo de 5 s, mas não habilita composer, capability ou HTTP ATOMIC.
  Provas focais PostgreSQL do núcleo e do consumidor privado foram aprovadas; a publicação
  oficial, adoção sem override e prova operacional HTTP continuam gates separados.
  Ver `docs/technical/BULK-ATOMIC-KERNEL-CANDIDATE.md`.

- Candidato ERROR-WIRE: `CustomProblemDetail` publica `code`, `target`, `message`, `category` e
  membros RFC por fonte tipada única, sem duplicar chaves JSON no mapa de extensões. A API Java
  beta deixa de espelhar `code`/`target` em `getProperties()`; consumidores usam os getters tipados
  ou os campos HTTP `errors[].code`/`errors[].target`. Extensões como `traceId`/`outcome` continuam
  flat; o mapa retornado é um snapshot superficial imutável e nomes reservados são rejeitados
  antes da substituição. `target` nulo/em branco indica ausência. A leitura Jackson recebe um
  objeto JSON, sem delegação implícita de string. Não declara release ou adoção do host concluída.


- Candidato R2: leitura estrutural sem publicação governada utilizável retorna HTTP `503` com código `GOVERNED_OPENAPI_PUBLICATION_UNAVAILABLE` no envelope canônico, preservando a causa privada apenas no servidor. Não há recaptura ou retry de domínio implícito; erros inesperados fora do guard de publicação conservam seu tratamento.

- Candidato R2: publicação OpenAPI governada com captura integral atestada, registro Servlet após a ordem efetiva da segurança Boot e atendimento público pelos bytes imutáveis instalados. V14/V15 vinculam geração/digest global e operação na mesma transação; instalação ocorre após commit ou reconciliação exata, sem repetir CAS. Cache frio ou divergente requer reconciliação explícita e não regenera autoridade durante leitura. A assinatura beta do CAS passa a oito argumentos, sem caminho paralelo. Provas de kernel PostgreSQL e Boot não substituem a campanha HTTP/JWT do host, publicação e adoção sem override. Ver `docs/spec/BULK-OPERATION-LIFECYCLE.md`.

- Candidato P3b: correção da materialização de enum Java inline explicitamente nullable em OpenAPI 3.0 para admitir JSON null no enum estrutural. Opções e contagens UI excluem null; o SDK mantém a rejeição de constraints incompatíveis com CLEAR. Enum explícito/referenciado, declarações contraditórias e dialeto 3.1 não recebem inferência permissiva. Publicação e adoção do host são gates separados. Ver `docs/spec/BULK-EDITABLE-FIELDS.md`.
- Request-body type validation now resolves declared generic ancestors without interpreting Jackson's inferred JDK interface bindings as raw DTO declarations. Closed DTOs using boxed identifiers such as `Integer` remain eligible, while raw and wildcard declarations are still rejected.

- Candidato P3b-S2: composição operacional de UNIFORM_UPDATE/PER_ITEM_UPDATE sobre a fonte PUT de S1 e projeção `CapabilityOperation.bulk` em duas operações de coleção. Perfil conserva EXPLICIT/SYNC/PER_ITEM; schemas e campos elegíveis não substituem autorização ou execução do host. Provas focais aprovaram 95 casos Metadata distintos, incluindo PostgreSQL e HTTP real, com o digest command preservado. A prova da fixture certifica descoberta e controle, sem mutação CRUD de domínio. Publicação e adoção pública continuam separadas. Ver `docs/spec/BULK-CRUD-OPERATIONS.md`.

- Candidato P3b-S1: `BulkResourceOperations` declara uma única fonte PUT por recurso com `updateSourceOperationId` e `protectedUpdateFields`; `UPDATE_SOURCE` materializa a identidade explícita no PUT herdado ou sobrescrito. Os descriptors de update capturam DTO, schema, projeção e allowlists no mesmo snapshot OpenAPI. O framing `praxis.bulk.structure/4` pertence aos updates; `DOMAIN_COMMAND` conserva `/3`. `BulkOperationLifecycle` passa a receber o `ObjectMapper` configurado no lugar de `TypeFactory`, sem overload legado. O corte estrutural S1 não habilita perfis operacionais, capabilities ou execução CRUD bulk; a composição operacional é tratada em S2. As provas focais Metadata aprovaram 87 casos distintos, sem falhas na evidência final; dois seletores HTTP do host passaram contra o candidato local com override explícito, e a revisão independente aprovou o corte estrutural. Isso não representa publicação ou adoção pública. Ver `docs/spec/BULK-CRUD-STRUCTURE.md`.

- Candidato B4-R1: `ResourceRepresentationResult` pareia DTO e revisão persistida da mesma entidade em `findById` e PUT versionado; o controller emite ETag da revisão capturada, sem lookup tardio. A API Java beta migra os serviços/overrides versionados para o resultado pareado. Cada implementação deve exigir revisão presente dentro da transação após o último flush/hook, revertendo a escrita se faltar; o guard do controller após commit não fornece esse rollback. Replay histórico usa revisão capturada ou omite ETag. Endpoints e DTO wire não mudam. O candidato local passou 46 testes focais Metadata e 28 testes focais host: 13 com PostgreSQL (5 JPA/MockMvc e 8 receipt/replay), 1 unitário de providers e 14 TCP/H2. A correção adicional do helper de header usa SET singleton para evitar 500 pós-commit em resposta read-only de lista, sem alterar o contrato pareado. Revisão final, integração, release e adoção sem override ainda pendentes; não declara backend completo, grants de role ou snapshot de relações.

- Histórico B3: `JdbcBulkDurableExecution.advance` adicionou composição síncrona com reserva interna protegida, validação durável de vínculo/fence e transação/orçamento por unidade. Replay de qualquer ordinal, inclusive ACK perdido na segunda unidade, não despacha o sufixo; stop, cancelamento, terminal e incerteza encerram a chamada sem retry/recovery automático. O host mantém UUID e lê resultados pelo reader autorizado. Na prova candidata, passaram 17 casos PostgreSQL focais únicos no kernel e 32 casos HTTP focais P1/P2. Depois, Metadata rc.145 foi publicada oficialmente pelo run 36876399026; a preparação local de release reportou 1.203 testes, 0 falhas/erros e 3 skips, e a classe publicada manteve paridade com o candidato. A adoção B3 do host foi integrada pelo PR326 na main `6eaf771`, com composto de 832 casos únicos (804 aprovados, 28 skips), sem repetir toda a suite após o conserto focal da fixture. Esses fatos B3 não são prova PostgreSQL da correção B4-R1 nem autorizam novo backend/deploy.

- A configuração principal exclui auto-configurações registradas do component scan, mantendo o carregamento pelo manifesto ordenado, e publica as definições de grupos antes das condições do core Springdoc, preservando o processor de escopo prototype e o isolamento do cache OpenAPI por grupo com cache padrão habilitado. A prova HTTP distingue grupos read-only, mutantes, agregados e infraestrutura e mantém o adaptador de respostas genéricas. O teste de leitura strict agora confirma rejeição sem alteração de cache/hash, seguida de refresh protegido. Sem novo contrato ou bypass no host.

- Catálogo de actions e capabilities de coleção reutilizam uma composição estrutural por resposta síncrona, com availability fora dos locks de preparo/cache. Readiness scoped revalida provider e geração durável; um fence efêmero preserva época, revisão de transporte e saldo do prazo em reads curtos. Cleanup impede reutilização entre respostas, e falhas após o início do builder propagam sem retry. Não altera autorização ou admissão transacional. Na API Java beta, o construtor de quatro argumentos de `ActionCatalogService` passa a receber o projetor com consumer; callers explícitos devem migrar a assinatura. O construtor de três argumentos permanece disponível.

- A integração Springdoc isola as informações de respostas genéricas por geração do OpenAPI, preservando handlers e schemas sem acumular listas históricas entre grupos. O bean canônico precede o default Springdoc e respeita override explícito do host; o caminho sem respostas genéricas e as invocações diretas não HTTP possuem provas focais. A prioridade explícita do converter Praxis preserva os adaptadores Springdoc antes da resolução terminal, sem depender da ordem incidental das definições. Não modifica budgets, cache de autoridade ou lifecycle durável.

### Added
- Strict cache reads reject a changed exact-group document before replacing public JSON or retaining an obsolete schema hash. Identical promotion and cold strict reads remain supported; changes require the existing guarded refresh/invalidation path.
- S4c/P1 materializa `ActionExecutionContract.bulk` somente para `DOMAIN_COMMAND` com composição corrente e controle durável `READY` estável em geração, fingerprint e revisão. O catálogo recebe o lote em uma composição, preserva availability contextual e omite `bulk` em falhas/stale. `CapabilityOperation.bulk` para updates permanece fora deste corte.
- Referências UI das sete roles usam a seleção compartilhada de `/schemas/filtered` e dimensões `idField`/`readOnly` explícitas por role; confirmação reutiliza as referências capturadas da action. Seleção/materialização indisponível impede composição operacional, publicação/readiness e exposição da projeção. O digest `praxis.bulk.structure/3` inclui referências e evidência UI separadas do transporte bruto: adoção exige suspender/recompor e republicar pelo lifecycle. Nenhum endpoint, autorização, release ou prontidão produtiva é criado.
- S4c/P1 composition now preserves the action registry's canonical schema references, including the resource `idField`/`readOnly` projection, and keeps the `@ApiGroup` catalog category distinct from the exact OpenAPI snapshot group. Both action schema links and the catalog group remain in the versioned structural digest (introduced in `praxis.bulk.structure/2`, extended to `/3` by the UI projection), while the action operation and all seven bulk operations retain strict identity checks.
- The strict response-schema reader preserves bounded, non-empty `oneOf` variants after recursively resolving each schema in the same canonical snapshot. Request schemas remain composition-free; malformed branches, cyclic references, and resource limits still fail closed.
- RS1 acrescenta `BulkAuthorizedProposalReader` e o provider puro `BulkProposalProjectionProvider`: proposta pública existente somente após autorização integral no mesmo snapshot, projeção de intenção explícita do domínio e validação do preview persistido. READY/BLOCKED são resultados históricos, distintos da readiness operacional. Expiração retida é GONE após autorização; corrupção, legado ou projeção incompatível falham fechados, sem resposta parcial. Não cria endpoint, nova migration ou release.
- G3c-b compõe resultados de execução autorizados com `BulkAuthorizedExecutionResultsReader`, cursor AEAD EXECUTION_RESULTS e janela fixa do RS4; reautoriza o conjunto integral no mesmo snapshot e publica apenas identidade wire, status certificado e diagnóstico genérico. Tombstone continua restrito ao criador sem payload. Não cria HTTP ou READY; publicação e adoção permanecem gates separados.
- G3c-a acrescenta `BulkAuthorizedExecutionReader` para resumo RS3 autorizado na mesma fotografia PostgreSQL: DTO derivado da intenção durável e do prefixo certificado, com tombstone sem payload somente para o criador com grant atual. Autorização integral precede a projeção; corrupção pré-autorização não enumera existência. Não acrescenta endpoint HTTP, resultados paginados RS4, migração, retenção operacional do host ou READY.
- G3b evolui a fachada `BulkAuthorizedProposalResultsReader` com configuração obrigatória `BulkReadCursorConfiguration`, continuação AEAD vinculada ao solicitante/escopo efetivo e reautorização integral em cada página. Publica `CursorPage<BulkProposalItemResult<Object>>` com identidade wire, decisão de avaliação e diagnósticos allowlisted. A migração beta remove o construtor sem configuração e a antiga Page/Item opaca. TTL original até15min, chaves provisionadas e precedência não enumerável são obrigatórios. Não cria controller, RS1 público, leitura de tombstones ou READY; adoção HTTP do host é gate separado.
- G3a publica a fachada Java server-side `BulkAuthorizedProposalResultsReader` e o SPI `BulkReadAuthorizationProvider` para compor a primeira página RS2 somente depois de autorização global e integral do conjunto protegido. RS1, decisão do host e página allowlisted compartilham a mesma conexão e o mesmo snapshot PostgreSQL `REPEATABLE READ READ ONLY`; falhas antes da autorização completa não enumeram proposta, avaliação ou alvo. O contrato tem orçamento monotônico e retorno opaco, mas não é controller, não emite cursor/continuação e não declara endpoint, capability ou `READY`. A adoção pelo host depende de artefato publicado e binding confiável da infraestrutura.
- O read model interno agora contém RS1 de proposta/avaliação, RS2 bounded sobre a projeção V9/V11, resumo RS3 e resultados RS4 bounded. O codec AEAD interno vincula propósito, identidades, escopo e fingerprint de autorização, revisão da projeção, watermark, ordinal, tamanho da página e validade para futura continuação com reautorização; nenhum desses componentes publica sozinho response HTTP, tombstone autorizado, cursor público ou readiness.
- V13 certifica a cronologia persistida da execução. A migration atesta os guards V5/V10, corrige somente o skew histórico comprovável e impõe `created_at <= updated_at`, `terminal_at <= updated_at` e, quando aplicável, `cancel_requested_at <= terminal_at`; writers terminais usam um único instante SQL. O cutover exige drenar binários V12 e não é rolling upgrade. Ver `docs/spec/BULK-H1B-READ-MODEL.md`.
- RS1 interno observa proposta e avaliação protegidas no mesmo snapshot PostgreSQL `REPEATABLE READ READ ONLY`, com escopo confiável, validação dos codecs existentes, distinção segura entre ausência, proposta sem avaliação e avaliação íntegra, e falha fechada em corrupção/ACL. O valor é package-private e opaco à serialização; não publica HTTP, redaction genérica, autorização, cursor ou `READY`. Provas PostgreSQL cobrem expiração concorrente entre os SELECTs, escopo cruzado e corrupção. Ver `docs/spec/BULK-H1B-READ-MODEL.md`.
- V12 cria um gate owner-only para a leitura interna RS2: função `SECURITY DEFINER STABLE` com `EXECUTE` somente para roles runtime configuradas exige markers V11 e V12 `COMPLETE` no mesmo snapshot PostgreSQL `REPEATABLE READ READ ONLY`. O bootstrap V12 concede acesso uma vez e valida função, ACL e owner sem reparar drift após `COMPLETE`; o reader package-private limita janela e bytes, valida checksum V11 por item e não decodifica a avaliação protegida por página. Não há endpoint, cursor, DTO público ou capability `READY`; o cutover requer drenar hosts V11, e a exposição HTTP depende de autorização e benchmark. Ver `docs/spec/BULK-H1B-READ-MODEL.md`.
- V11 acrescenta integridade versionada por item à projeção segura: cada folha vincula avaliação, revisão/allowlist, manifest, ordinal, decisão e diagnostics persistidos. O bootstrap `PENDING/COMPLETE` faz backfill e validação integral em uma transação, com fence de writers antigos, ACL focal e sem reparo automático depois de `COMPLETE`; retenção remove folhas explicitamente antes do parent. O checksum protege drift sob ACL/imutabilidade e não é autenticação contra schema owner ou superuser. Ver `docs/spec/BULK-H1B-READ-MODEL.md`.
- V10 acrescenta pedido de cancelamento durável ao núcleo protegido: `JdbcBulkDurableExecution.requestCancel(scope, executionId)` grava uma única marca temporal no PostgreSQL, é idempotente e preserva receipts/admissions já confirmados. O fence físico impede um writer antigo de iniciar tentativa após o pedido ou confirmar nova evidência depois dele; ACK de evidência anterior ainda reconcilia o prefixo. `STOPPED+CANCELLED_BY_USER` libera a allocation na mesma transação, e o purge guarda `CANCELLED` na tombstone mínima. `BulkExecutionMigrator` valida coluna, CHECKs, trigger, funções/ACL/owner e upgrades. Há provas PostgreSQL de corrida, rollback, JPA, quota, recuperação, retenção e drift; ver `docs/spec/BULK-DURABLE-CANCELLATION.md`. O corte não publica rota HTTP, reader, cursor ou capability READY.
- V9 introduz projeção física RS2 por ordinal: decisão e diagnósticos seguros fornecidos por allowlist do provider, vinculados à avaliação e ao manifest V8. A mudança beta é incompatível na fonte: `JdbcBulkProposalStore.insertEvaluated` agora exige `(evaluation, projection)` e o overload anterior foi removido. `COMPLETE` grava allowlist e digest versionado dos itens, e `UNAVAILABLE` conserva avaliação nova sem projector seguro. Trigger diferido rejeita writers antigos/incompletos; avaliações pré-V9 permanecem `UNAVAILABLE_LEGACY`. Migrator valida vínculo, cardinalidade, integridade, ACLs e bootstrap; retenção/expurgo removem a projeção na mesma unidade. V9 isoladamente não publicou reader, cursor, HTTP ou `READY`; ver `docs/spec/BULK-H1B-READ-MODEL.md`.
- V8 persiste um manifest privado por ordinal, vinculado por FK à avaliação exata, com identidade wire e versão opaca sem perda, digest compacto e fence diferido contra writers antigos. `insertEvaluated` grava o manifest atomicamente; o migrator faz backfill/validação fechada, atualiza retenção e limita os grants da nova tabela às roles runtime configuradas e elegíveis durante o upgrade. Um marcador `PENDING/COMPLETE` torna esse bootstrap repetível após falha e impede restaurar grants revogados em migrations futuras. Instalação inicial e upgrade têm sequências de ACL distintas; ver `docs/spec/BULK-PROPOSAL-STORAGE.md` e `docs/spec/BULK-H1B-READ-MODEL.md`. Ainda sem reader público, cursor, cancelamento ou READY.
- `BulkExecutionInfrastructure` exige a `BulkExecutionRoleConfiguration` explícita. Cada operação de runtime e control-plane revalida identidade de sessão, ACLs e fences V7 na própria conexão antes do namespace/callback/CAS; timeout mais estrito é preservado. Corpos SQL esperados das migrations V5/V6/V7 ficam em cache lazy imutável, pré-normalizados uma única vez, enquanto os catálogos de autorização são consultados a cada entrada. O construtor anterior de quatro argumentos foi removido: hosts devem passar o owner e grantees reais do provisionamento. A prova PostgreSQL reporta amostras agregadas de entradas runtime/control-plane para caracterizar o custo do caminho testado; esses números são sintéticos, não SLA nem promessa de latência de produção. Ver `docs/spec/BULK-EXECUTION-INFRASTRUCTURE.md`.
- `BulkOperationLifecycle` compõe bindings MVC, action e todos os grupos OpenAPI publicados com exatamente um provider/perfil, publica e suspende o descritor completo no controle PostgreSQL (o candidato R2 evolui o vínculo para V14/V15), reconcilia confirmação de commit incerta e instala um fence central para qualquer limpeza/refresh de cache. O control plane prova que sua conexão e a runtime veem o mesmo lock advisory transacional no mesmo banco. Ao ativar o lifecycle, o host precisa desabilitar o cache interno Springdoc com `springdoc.cache.disabled=true`. O novo contrato `BulkIdentityCodec.canonicalWireSchema()` exige equivalência wire explícita com o schema publicado. Isso ainda não expõe endpoints, actions/capabilities bulk ou prova os sete handlers/adoção produtivos do host; ver `docs/spec/BULK-OPERATION-LIFECYCLE.md`.
- `@BulkOperation` vincula uma operação `@WorkflowAction` de confirmação a uma avaliação por operationId explícito; `BulkResourceOperationBindings` exige os dois handlers POST distintos no mesmo `@ApiResource`, corpos, action e atomicidade coerentes, e inclui ambos na validação global de IDs. A API só projeta identidade estrutural: não compõe provider/descriptor, readiness, capability ou execução.
- `CanonicalOpenApiGroupSnapshot` oferece captura exata e leituras públicas de request/response sobre a mesma cópia defensiva do grupo, incluindo verificação pública de operação bodyless. `CanonicalOperationResolver` adiciona binding estrito em lote e resolução do DTO de uma referência já validada, com falha fechada para implementações substitutas e sem reler o grupo capturado. O compositor interno usa essas provas para reunir sete operações e a action canônica; aliases estruturais de rota entre grupos são aceitos, IDs conflitantes no mesmo alvo são recusados. O resultado não inclui provider, fingerprint operacional, readiness, capability ou autorização de execução.
- Migração V7 vincula proposta e execução à geração, fingerprint e revisão estrutural do descritor autorizado, rejeita writers antigos sem tuple e serializa nova mutação com suspensão do control plane. O migrator valida estrutura, ACL mínima e binding; registros históricos permanecem sem autoridade retroativa. Ainda não compõe o descritor nem expõe endpoint/capability bulk.
- Migration V6 separa o fence runtime do CAS governado de operação: o runtime recebe `EXECUTE` para lock compartilhado, o control plane recebe `EXECUTE` para transição CAS e nenhuma dessas credenciais ganha acesso direto à tabela de controle. `BulkExecutionRoleConfiguration` declara os três grupos de roles; o migrator rejeita herança PostgreSQL não declarada, inclusive roles predefinidas privilegiadas. Incremento de segurança/substrato, sem composição do descriptor ou capability/endpoints bulk.
- Migração V5 conecta propostas e execuções ao ledger durável de capacidade (100 pendentes por deployment, 10 por sujeito, 80 ativas), com replay antes dos gates exclusivos, liberação terminal atômica, owner/roles e retenção restrita com tombstone. A especificação documenta estados, ACL e provas PostgreSQL; ainda não há exposição governada/endpoint nem adoção completa no host.
- Governança obrigatória em `BulkEvaluationSnapshot`: observações de política, revisão do avaliador e fingerprint de autorização. Comparação canônica de recaptura preserva inteiro/decimal e verifica contexto/validade, sem conceder execução. Constructor beta anterior removido; payload sem governança é recusado, sem alterar migrations V1/V2.
- `BulkTargetEvidence` e `BulkEvaluationSnapshot` vinculam fatos/plano por alvo à proposta com framing próprio, cobertura exata e cópias defensivas. Store grava entrada+evidência atomicamente; migração V2 preserva V1 e valida FK/imutabilidade. Não emite READY nem substitui política do Config.
- `BulkStoredProposal`/`JdbcBulkProposalStore` persistem intenções EXPLICIT/SYNC nas três modalidades, preservando números exatos, contexto e fingerprint. `BulkExecutionMigrator` aplica migração PostgreSQL explícita em schema próprio e valida estrutura física; sem READY ou executor.
- `BulkExecutionInfrastructure` vincula datasource/manager/namespace e participa de transação JDBC/JPA local obrigatória, com prova PostgreSQL real de commit, rollback e locks. Sem DDL, store ou execução bulk.
- `CanonicalOperationResolver.requireResourceRequestBody` vincula a operação estrita ao DTO @RequestBody concreto do handler MVC, preservando genéricos herdados/aninhados e recusando corpos abertos/opcionais/wrappers. Sem fetch de schema ou executor.
- Leitura estrita `OpenApiDocumentService.requireRequestSchema` com snapshot isolado, dialeto declarado e resolução limitada de referências locais; preferência documental de mídia compartilhada e preservada. Sem registro executável de operações em lote.
- Leitores canônicos de request/response exigem grupo OpenAPI exato e compartilham um snapshot isolado; responses só provam contrato com status 2xx explícitos, mídia JSON sintaticamente concreta e schema canônico equivalente. Implementações substitutas devem prover `getDocumentForGroupStrict`; ainda não há composição de descriptor, endpoint ou capability de lote.
- `@BulkEditable` e `BulkEditableFields` compilam opt-in de DTO, nomes wire e schema resolvido em allowlists imutáveis por modalidade, com rejeição de campos protegidos/ocultos/readonly e CLEAR sem nullabilidade explícita. SDK estrutural, sem bootstrap ou runtime de lote.
- Resolução estrita `CanonicalOperationResolver.requireResourceOperation` com ID explícito global, recurso e método HTTP, rejeitando bindings ausentes ou ambíguos. Sem bootstrap declarativo ou runtime de lote neste incremento.
- Tipos de proposta/execução/resultado e fingerprint da intenção normalizada no SDK `bulk`, com snapshots defensivos, totais/estados validados e schemas documentais. A composição HTTP, storage e idempotência durável permanecem fora deste incremento.
- Fundação Java `bulk` com requests das três modalidades, confirmação por proposalId, codecs Integer/Long/String/UUID, parser isolado com limites e validação estrutural SET/CLEAR/omissão. Ainda sem endpoints, discovery ou executor; ver `docs/spec/BULK-PROTOCOL-INPUT.md`.

### Fixed
- Composição bulk prepara documentos fora do write lock público e reconfere a revisão local de invalidação antes do callback/CAS; no candidato R2, a fotografia pública instalada substitui a comparação pública/fresh durante leituras; nó frio exige reconciliação explícita. Cliente HTTP oficial recebe timeouts positivos e orçamento agregado de admissão, sem prometer cancelamento do servidor. Falha pré-CAS não reconcilia READY concorrente como sucesso próprio. Ver limites no lifecycle.
- Commons Lang alinhado à versão 3.20.0 para compatibilidade com a cadeia Commons Compress/POI/PostgreSQL; prova permanente extrai e inicia PostgreSQL sem reutilizar cache de binários.
- O profile E2E cria um banco H2 por contexto Spring; o encerramento de uma suíte com `@DirtiesContext` não remove tabelas de outro contexto ainda cacheado.
- Parser bulk preserva decimais válidos além da faixa double; normalização mantém snapshots numericamente válidos após persistência, sem alterar fingerprints. BulkStoredProposal recusa tokens wire incompatíveis com o codec canônico declarado.
- Infraestrutura bulk recusa manager com `globalRollbackOnParticipationFailure=false`, preservando rollback-only após erro do callback.
- Lookup canônico por `operationId` rejeita IDs efetivos duplicados em vez de escolher o primeiro handler; consumidores com configuração ambígua precisam corrigir suas identidades/referências.
- O executor de commands governados agora preserva `ResourceVersionPreconditionException` para o
  handler HTTP canônico, inclusive quando a revalidacao transacional detecta a corrida. Assim,
  `400`, `412` e `428` mantêm seus códigos públicos distintos em vez de virarem erro inesperado.
- O transporte de versao agora valida separadamente um `If-Match` forte antes de resolver replay
  idempotente, mantendo o header obrigatorio sem rejeitar a versao original ja obsoleta.
- Commands governados agora classificam uma colisao JPA de concorrencia otimista como
  `PRECONDITION_FAILED`/HTTP `412`, com mensagem sanitizada, em vez de converter a corrida
  protegida por `@Version` em falha inesperada.
- Requests de `/schemas/filtered` para `/{resource}/stats/*` agora materializam em `filter`
  o `FilterDTO` concreto já publicado por `/{resource}/filter`, preservando a conformidade de
  campos mesmo quando o Springdoc apaga o parâmetro genérico dos DTOs analíticos.
- Responses concretas `RestApiResource<DTO>` em projections relacionadas agora registram o DTO
  de domínio no grupo OpenAPI pai e publicam o componente flatten `DTO + _links`, permitindo que
  `/schemas/filtered` resolva o schema sem depender de inferência pelo nome do wrapper.
- Capabilities opcionais de resource (`options`, `optionSources`, `stats*` e `export`) agora
  resultam da intersecao entre mapping OpenAPI e suporte estrutural executavel do service.
  `/schemas/filtered`, `/capabilities`, `operations.supported` e `stats.fields` deixam de
  anunciar endpoints herdados que terminariam em `501`/`UnsupportedOperationException`.
- `POST /{resource}/filter` agora reaplica o escopo de acesso server-side ao
  carregar `includeIds`, impedindo que a reidratacao de selecionados atravesse
  o row scope funcional em recursos mutaveis ou read-only.
- `/schemas/domain` agora associa option sources registry-wide ao `resourceKey`
  canonico ja materializado por surfaces/actions para o mesmo `resourcePath`,
  preservando a descoberta mesmo quando a URL nao codifica a identidade
  semantica completa do recurso.
- `/schemas/filtered` publica `x-ui.resource.identity` somente para schemas de
  resposta; schemas de request representam filtros e comandos, nao registros
  materializados.
- `ApiResourceIdentityResolver` agora injeta explicitamente o
  `requestMappingHandlerMapping` canonico do Spring MVC, evitando falha de
  auto-configuracao em hosts que tambem publicam mappings auxiliares, como
  `controllerEndpointHandlerMapping`.

### Removed
- `@ResourceCapabilities`, anotacao declarativa sem consumo runtime que podia divergir do service
  executavel. Durante o beta, a fonte canonica passa a ser a descricao estrutural do service
  associada ao controller resource-oriented.

### Added
- API pública `ResourceRepresentationMaterializer` para projections pai-filho materializarem DTOs
  pelo `resourceKey` canônico do recurso filho. A implementação annotation-driven reutiliza a
  composição oficial de `self`, actions, surfaces e capabilities, rejeita resource keys ausentes
  ou duplicados e evita acoplamento controller-to-controller nos hosts.
- Familia canonica `gauge` no draft `x-ui.chart`, limitada no primeiro corte a um
  bucket, uma metrica e escala explicita, sem opcoes especificas da engine.
- Familia canonica `treemap` no draft `x-ui.chart`, com ao menos uma dimensao e
  exatamente uma metrica, mantendo hierarquia e layout especificos fora do contrato de engine.
- Familias canonicas `funnel` e `pyramid` no draft `x-ui.chart`, ambas com ao menos
  uma dimensao e exatamente uma metrica, sem expor configuracao especifica da engine.
- Preconditions cross-resource para `@WorkflowAction`: collection actions podem declarar
  `IF_MATCH` somente com `resourceVersionTargetResourceKey` e
  `resourceVersionTargetIdField`, permitindo que discovery/capabilities identifiquem o owner
  canônico do ETag e o binding do request sem inferência por URL.
- SPI tenant-neutral `ReactiveDeterminationDefinitionProvider` e projecao fechada
  `x-ui.reactiveDeterminations` em request schemas exatos de `/schemas/filtered`. O starter resolve
  a capability POST por `operationId`, deriva href e schema URLs e falha fechado para bindings
  inexistentes, ids duplicados, writers sobrepostos, ciclos ou tentativa de raw path; regras,
  facts e decisoes aplicadas por tenant permanecem no backend/Config e fora do cache publico.
- `display.statusLabelMap` para Entity Lookups: o backend pode publicar rótulos localizados de
  estados sem substituir os códigos canônicos usados por políticas de seleção, filtros e regras
  de negócio. O runtime continua recebendo `status` bruto em `OptionDTO.extra` e aplica o mapa
  apenas na apresentação.
- Composicao resource-oriented create-only por meio de `AbstractCreateResourceController`,
  `BaseCreateResourceService` e `BaseCreateResourceCommandService`. Recursos podem publicar
  leitura e `POST` sem anunciar ou mapear `PUT`/`DELETE` enquanto essas operacoes permanecem
  indisponiveis por regra de dominio, concorrencia ou gate de migracao.
- Concorrencia otimista atomica e opt-in para updates resource-oriented por meio de
  `VersionedCreateUpdateResourceService`: o controller vincula o `If-Match` a identidade
  canonica, e o service valida a precondicao contra a versao persistida dentro da mesma
  transacao e do mesmo lock do update. Recursos nao versionados preservam o contrato anterior.
- `@WorkflowAction` agora publica um bloco canonico `execution` em `/schemas/actions` e
  `/capabilities`, cobrindo politica de interacao e risco, requisitos de idempotencia,
  correlacao e versao persistida, binding de selecao, atomicidade/outcome e invalidacao de
  projections. `resourceVersionField` identifica a versão presente nas linhas para que tabelas
  e listas materializem `If-Match` ou mapas de versões sem aliases locais. O contrato referencia
  os schemas reais da operacao e nao duplica payload.
- `filtering.searchStrategies` para option sources governados, com seleção
  explícita por `searchStrategy` no endpoint canônico. O runtime resolve a
  estratégia única automaticamente, rejeita busca ambígua antes do provider e
  normaliza `normalized-document` sem publicar o valor bruto em metadata ou
  `OptionDTO.extra`.
- `filtering.searchStrategies[].inputFormat=digits` para validar códigos de
  negócio numéricos antes da resolução do provider, mantendo `text` como
  default compatível e sem expor bindings internos.
- API publica `ResourceStructuralCapabilities` e resolver annotation-driven por `@ApiResource`
  para centralizar a disponibilidade estrutural estavel de options, option sources, stats e
  export sem misturar autorizacao contextual.
- Contrato publico governado `ResourceOperationFailure` para falhas conhecidas de operacoes
  resource-oriented, com kind canonico derivando HTTP/category, codigo estavel, mensagem segura,
  target publico opcional e causa privada transportada separadamente por
  `ResourceOperationFailureException`. `BusinessException(String)` preserva os defaults anteriores,
  e create/update/delete agora documentam o envelope de erro no OpenAPI.
- API publica `ResourceFilterAccessScope` e hook
  `AbstractBaseQueryResourceService.resolveResourceFilterAccessScope()` para o
  host declarar explicitamente acesso irrestrito, negado ou restrito por
  `Specification`, sempre resolvido pelo contexto autenticado do servidor.

- `@AnalyticsRecordOpen`, `@AnalyticsSurfaceTarget` e
  `x-ui.analytics.projections[].interactions.recordOpen` para ligar o campo
  publico de identidade de uma linha nominal a uma surface ITEM cross-resource.
  O contrato publica somente `sourceIdentityField`, `resourceKey` e `surfaceId`;
  catalogo, availability, enforcement e materializacao de `surface.open`
  permanecem em suas fontes canonicas.
- `@AnalyticsDimensionBinding.keyFilterField` e
  `x-ui.analytics.projections[].bindings.primaryDimension.keyFilterField` para
  vincular `bucket.key` ao campo publico exato do request de filtro. Projections
  com `crossFilter=true` agora falham fechado quando o binding nao existe, sem
  expor property paths internos nem inferir por nome ou label.
- `/capabilities.operations` agora publica tambem `byId`, `update`, `all`,
  `filter`, `cursor`, `options`, `optionSources`, `statsGroupBy`,
  `statsTimeSeries`, `statsDistribution` e `statsComparison`, permitindo ao
  `ResourceOperationAvailabilityProvider` governar query/stats por principal
  sem transformar `canonicalOperations` em autorizacao.
- `@AnalyticsPolicyReference` e
  `x-ui.analytics.projections[].governance.policyRefs[]` para publicar identidade
  e versao de policies de dominio, papel, campo de resultado e atestacao
  opcional sem expor thresholds, expressoes ou dados de runtime.
- `x-ui-field.schema.json` agora publica o contrato de atalhos de periodo para
  `dateRange` e `inlineDateRange`, incluindo `shortcuts[]`,
  `inlineQuickPresets`, `inlineOverlay`, fixtures valid/invalid e cobertura para
  impedir callbacks como `calculateRange` em metadata JSON.
- Base publica `AbstractCollectionCommandResourceController` para recursos que possuem somente
  actions no escopo da colecao: publica `/actions` e `/capabilities`, integra a execucao ao
  boundary governado e aos schemas filtrados da operacao real, sem expor CRUD, filtros ou
  persistencia ficticios.
- Guia canonico `docs/guides/ENTERPRISE-AVAILABILITY-ADOPTION.md`,
  checklist de readiness e fixture E2E neutra para orientar availability
  enterprise entre `ResourceOperationAvailabilityProvider`,
  `ActionAvailabilityRule`, `SurfaceAvailabilityRule`,
  `ResourceStateSnapshotProvider`, `_links`, `/capabilities`, `/actions` e
  `/surfaces` sem expor politicas privadas do host.
- API Java inicial de **Governed Resource Command Execution** em
  `org.praxisplatform.uischema.command`, com executor host-neutral, provider,
  request/result, response policies, outcomes publicos, error categories e
  sanitizacao de evidence privada, alem de adapter opt-in para converter
  outcomes governados em `RestApiResponse`/`CustomProblemDetail` canonicos e
  helpers protegidos em `AbstractResourceQueryController` para actions reais
  executarem comandos governados preservando `X-Data-Version` e links de
  schema sem criar dispatcher generico nem alterar endpoints/discovery
  existentes; o executor tambem converte `ResponseStatusException` publica de
  providers Spring em outcomes governados para reduzir adaptacao local nos
  hosts.
- Engine canonico `ExcelCollectionExportEngine` para exportacao XLSX real em
  `POST /{resource}/export`, registrado por auto-configuracao junto aos engines
  CSV/JSON e governado pela mesma allowlist de campos, `applyFormatting`,
  `localization`, headers, ordem tabular e protecao contra formula injection.
- `GET /{resource}/capabilities` agora publica `stats.fields` como discovery publico
  derivado de `StatsFieldRegistry`, incluindo campo, `propertyPath`, label sugerido,
  metricas e modos elegiveis para dashboards e cockpits metadata-driven.
- Base canonica `AbstractCreateUpdateResourceController` e portas `BaseCreateUpdateResourceService` / `BaseCreateUpdateResourceCommandService` para recursos `read + create/update` que nao publicam `delete`.
- Base canonica `AbstractUnitDeleteResourceController` e portas `BaseUnitDeleteResourceService` / `BaseUnitDeleteResourceCommandService` para recursos `read + create/update + delete unitario` que nao publicam `DELETE /batch`.
- SPI publica `ResourceOperationAvailabilityProvider` para availability host-neutral de operacoes canonicas de recurso, integrada a `/capabilities` e `_links`.
- Tipos publicos `ResourceOperationAvailabilityContext` e `NoOpResourceOperationAvailabilityProvider` para hosts corporativos plugar guards legados sem expor detalhes privados no contrato.
- Base canonica `AbstractLegacyBackedResourceController` e portas `LegacyBackedResourceService` / `LegacyBackedResourceCommandService` para recursos mutaveis resource-oriented com escrita delegada ao host legado.
- Portas opcionais `DuplicateDraftLegacyBackedResourceService` / `DuplicateDraftLegacyBackedResourceCommandService` para `duplicate-draft` nao mutante, retornando DTO de rascunho editavel separado do DTO de resposta persistida.
- Operacao canonica opcional `duplicate-draft` em `capabilities.operations` quando o recurso publica `POST /{resource}/{id}/duplicate-draft`.
- Builder publico `GovernedOptionSourceCatalog` para declarar lookups provider-backed com endpoints canonicos, dependency mapping, selected-value reload e politica de sort sem boilerplate por service.
- Contrato publico `OptionSourceRuntimeContract`, `OptionSourceSelectedReloadPolicy` e `OptionSourceInvalidSortPolicy` para projetar `filterEndpoint`, `byIdsEndpoint`, `selectedReloadPolicy` e `invalidSortPolicy` em `x-ui.optionSource`.
- Contrato publico `RelatedResourceSurface` e `RelatedResourceChildOperation` para que `@UiSurface` descreva colecoes filhas relacionadas, binding do item pai, selecao e affordances da colecao filha em `/schemas/surfaces`.
- `@UISchema.preset()` e `UISchemaPreset` para acelerar metadados repetitivos de apresentacao sem gerar texto de dominio; o resolver publica `x-ui.presentationPreset`.
- API publica `SemanticMetadataReviewer` para gerar relatorio de qualidade de autoria, apontando descricoes ausentes, copiadas de labels, derivadas de nomes de campos e vazamento de contexto privado sem governanca.
- Endpoint `POST /{resource}/option-sources/{sourceKey}/options/by-ids` com `OptionSourceByIdsRequest` para selected-value reload contextual sem quebrar o `GET .../by-ids` canonico.
- API publica `OptionSourceByIdsRequest` para extensoes de service provider-backed que precisam tratar selected-value reload por IDs sem criar contrato local no host.
- Propriedade `@UISchema.dependsOn()` como atalho canonico para publicar dependencias de LOV/options em `x-ui.optionSource.dependsOn`.
- Contrato canonico de filtro rico para `RESOURCE_ENTITY` em `x-ui.optionSource.filtering`, com `availableFilters`, `defaultFilters`, `sortOptions`, `defaultSort`, `quickFilterFields` e `searchPlaceholder`.
- Tipos publicos `LookupFilterDefinition`, `LookupFilteringDescriptor` e `LookupSortOption` para publicar o contrato de filtro rico no starter sem convencoes locais de frontend.
- Execucao JPA compartilhada para `LIGHT_LOOKUP`, com projeção leve `OptionDTO{id,label}`,
  busca textual e reidratacao por IDs quando o descriptor publica `propertyPath` ou
  `valuePropertyPath`/`labelPropertyPath`.

### Changed
- Availability de operacoes passa a respeitar o `scope` da propria operacao em
  snapshots de colecao e item; links HATEOAS `all`, `filter` e `filter-cursor`
  acompanham a mesma decisao publicada em capabilities.
- Regras default de surfaces avaliam `requiredAuthorities` antes de exigir
  contexto de item: principals inelegiveis recebem `missing-authority`, enquanto
  principals elegiveis sem `resourceId` recebem `resource-context-required`.
- `@UISchema.options` agora pode enriquecer labels/metadados de opcoes derivadas de `enum` em `x-ui.options`, preservando os valores canonicos do schema OpenAPI e ignorando valores extras que nao pertencem ao enum.
- `_links` de create/edit/delete/export passam a respeitar a availability canonica avaliada pelo `CapabilityService`, evitando divergencia entre HATEOAS e `/capabilities`.
- `/schemas/domain` agora preenche a descricao do no conceitual de recurso a partir da
  descricao OpenAPI do schema raiz, priorizando schemas de resposta para o Cockpit
  materializar contexto de negocio sem convencoes locais no host.
- `duplicate-draft` agora e opt-in via `AbstractDuplicateDraftLegacyBackedResourceController`; `AbstractLegacyBackedResourceController` publica apenas o baseline CRUD legado-backed, e o endpoint de rascunho retorna `200 OK` sem criar item persistido.
- `deleteBatch` passa a validar availability de colecao e de cada item antes de delegar exclusao em lote.
- `SemanticMetadataReviewer` passa a revisar campos herdados de DTOs, evitando que contexto privado em superclasses escape sem governanca.
- `OpenApiGroupResolver` agora respeita fronteira de segmento ao resolver grupos, evitando falso match entre recursos com prefixos comuns, como `/vinculos` e `/vinculos-funcionais`.
- A documentacao do starter agora explicita a forma canonica de publicar controllers customizados de recursos relacionados com `@ApiGroup` e `@RequestMapping` de classe.
- `EntityLookupDescriptor` agora pode publicar o bloco `filtering` como parte da semantica canonica de `entityLookup`.
- `x-ui-field.schema.json`, fixtures de exemplo e a RFC de `optionSource` passam a documentar o contrato de filtro rico para buscas corporativas.
- Requests com `sort` contendo direcao diferente de `asc` ou `desc` agora retornam erro de cliente em vez de serem normalizadas silenciosamente para `ASC`.
- `OptionSourceEligibility` preserva `OptionSourceExecutionMode.PROVIDER_REQUIRED` ao enriquecer descriptors derivados por stats, evitando fallback JPA indevido para fontes externas.
- A documentacao de `@UISchema` foi alinhada ao contrato atual de `type`, `controlType`, `numericFormat` e semantica textual para codigos, documentos e identificadores numericos de legado.
- `@UiSurface` agora pode publicar `relatedResource` para surfaces `ITEM` que projetam colecoes relacionadas; o schema continua resolvido por `/schemas/filtered` da operacao real e metadados parciais de colecao filha sao rejeitados.
- `x-ui-field.schema.json` passa a documentar `presentationPreset` como acelerador visual, explicitamente separado da descricao OpenAPI de dominio.
- `conditionalDisplay`, `conditionalRequired` e `conditionalValidation[].condition` agora sao validados no backend como Json Logic canonico contra a matriz de operadores do runtime Angular antes de serem publicados em `x-ui`.
- Mensagens de erro para condicionais Json Logic malformados agora distinguem JSON invalido de contrato Json Logic invalido, e a validacao bloqueia literais com shape basico incompatível com o runtime Angular.

### Fixed
- Links HATEOAS absolutos agora respeitam headers `Forwarded` e
  `X-Forwarded-*`, preservando host, porta e protocolo de proxies e dev servers
  ao publicar affordances como `capabilities`, `actions` e discovery contextual.
- `_links` operacionais resource-local (`self`, `all`, `filter`,
  `filter-cursor`, `create`, `update`, `delete`, `export` e
  `duplicate-draft`) agora publicam paths relativos com `contextPath`, mantendo
  o mesmo origin do consumidor atras de proxy Angular ou headers forwarded.
- Resolucao interna de documentos OpenAPI agora usa a origem local do backend
  ao rodar atras de proxy/forwarded headers, evitando que `/schemas/*`,
  `/capabilities`, actions e surfaces tentem consumir `/v3/api-docs` pela
  origem publica sem porta do proxy local.
- `/schemas/filtered` agora resolve paths OpenAPI template-equivalentes apenas
  quando a operacao HTTP solicitada tambem existe no candidato estrutural, mantendo
  match exato como prioridade e rejeitando ambiguidades em vez de escolher um schema
  incorreto para recursos relacionados nested.
- `POST /{resource}/option-sources/{sourceKey}/options/filter` agora aceita
  dependencias publicas declaradas em `dependsOn`/`dependencyFilterMap` para
  fontes `PROVIDER_REQUIRED` mesmo quando esses campos nao existem no
  `FilterDTO` do recurso host, preservando o payload publico governado antes da
  conversao do filtro estrutural e sem interpretar campos legados chamados
  `search`, `sort`, `filters` ou `includeIds` como envelope quando eles existem
  no `FilterDTO`.
- O mesmo endpoint provider-backed volta a publicar `OptionSourceFilterRequest`
  como schema OpenAPI de request, mantendo a documentacao publica estavel mesmo
  com parsing interno por JSON bruto para preservar dependencias governadas.
- `/schemas/filtered` agora preserva descricoes `@Schema` de campos `BigDecimal`
  ao manter o formato `decimal`, evitando que metricas monetarias ou agregadas
  percam semantica de negocio no Cockpit e em consumidores AI.
- O cockpit agora calcula formularios esperados e workflows acionaveis como
  cobertura contextual, evitando tratar recursos read-only ou analiticos como
  lacunas operacionais por nao publicarem formulario ou action.
- O cockpit agora verifica `/capabilities` apenas para recursos com `resourceKey`
  canonico publicado, evitando 404 falso-positivo em endpoints tecnicos isolados
  descobertos pelo catalogo OpenAPI.
- O cockpit agora materializa o mapa de dominio apenas a partir de endpoints com
  `resourceKey` canonico, mantendo endpoints tecnicos ou custom sem `@ApiResource`
  fora da contagem de recursos de negocio.
- O cockpit agora usa timeout maior ao ler catalogos por grupo, evitando falso
  "sem dominio materializavel" em hosts grandes durante inicializacao fria do OpenAPI.
- O cockpit e o catalogo de actions agora reconhecem `POST /{resource}/{id}/duplicate-draft`
  como workflow action canonica opt-in do starter, sem exigir aliases locais em `/actions/...`.
- `OptionSourceRuntimeContract.canonical(...)` rejeita `sourceKey` nao URL-safe antes de publicar endpoints de runtime.
- `CustomOpenApiResolver` agora preserva `x-ui.type=text` e nao publica `valuePresentation` numerico automatico quando um campo com transporte OpenAPI numerico e declarado como texto, controle textual ou mascara textual.
- `/schemas/filtered` agora pode derivar `x-ui.resource.idField` de um identificador natural escalar obrigatorio quando o DTO de resposta nao possui `id` ou `*Id`, cobrindo recursos como `EmpresaDTO.empresa`.
- O cockpit empacotado em `/praxis/cockpit` agora mescla o catalogo default com catalogos por grupo, evitando leitura parcial quando um grupo demora ou falha, e reorganiza endpoints em uma coluna no mobile para impedir linhas largas no painel do recurso.
- O cockpit agora prioriza o prefixo semantico de `resourceKey` antes de grupos tecnicos genericos como `application`, e reduz rotulos secundarios no modo limpo do grafo para melhorar a leitura da constelacao de relacoes.
- O cockpit agora inclui uma leitura rapida acionavel na lista de recursos e compacta o grafo semantico no mobile, reduzindo rolagem cega antes de escolher recursos, charts, formularios e workflows.
- O cockpit agora exibe um marcador de publicacao no topo, combinando `release`/`published`/`qa` da URL com `build.version` e `build.time` do host para reduzir ambiguidade durante validacao publica.
- O cockpit agora calcula workflows acionaveis a partir do cache canonico de
  `/schemas/actions`, evitando ressalva falsa quando a verificacao assíncrona ja
  carregou a action mas o objeto de recurso renderizado ainda esta desatualizado.

## [8.0.0-rc.14] - 2026-04-24

### Added
- Anotacoes publicas `@DomainGovernance` e `@AiUsagePolicy` para declarar
  classificacao semantica e politicas de uso por IA diretamente no codigo-fonte
  dos campos publicados pelo starter.
- Enums publicos `DomainGovernanceKind`, `DomainClassification`,
  `DomainDataCategory` e `AiUsageMode` para fixar os tokens canonicos emitidos em
  `x-domain-governance` e republicados por `/schemas/domain`.

### Changed
- `SemanticDomainCatalogService` agora prioriza governanca explicita publicada em
  `x-domain-governance` antes do fallback heuristico por nome ou descricao de
  campo.
- A anotacao `@DomainGovernance` usa vocabulario tipado no codigo Java e continua
  materializando os mesmos valores wire compativeis com o contrato semantico.

## [8.0.0-rc.80] - 2026-07-08

### Added
- Hooks protegidos de lifecycle em `AbstractBaseResourceService` para customizar
  create, update, delete individual e delete em lote sem sobrescrever o fluxo
  canonico de mapper, save, refresh e response.
- Helpers protegidos em `AbstractBaseResourceService` para resolver referencias
  JPA de entidades relacionadas por ID e substituir colecoes relacionais mutaveis,
  evitando boilerplate de `EntityManager#getReference` em updates de aggregates.
- RFC publica de suporte GraphQL, posicionando GraphQL como adapter derivado e
  nao como segunda fonte primaria da semantica metadata-driven.

## [8.0.0-rc.13] - 2026-04-22

### Changed
- `GET /schemas/domain` now emits `praxis.domain-catalog/v0.2` with explicit
  semantic ownership, lifecycle, business glossary, resolution metadata and
  source evidence keys on generated context/node items.
- Domain catalog aliases are now materialized from generated labels and stable
  runtime identifiers such as field names, workflow action IDs and UI surface
  IDs.
- Domain field governance now recognizes operational risk and regulatory
  compliance vocabulary, so AI context can classify mission, incident,
  jurisdiction, approval and blocking fields beyond privacy/financial signals.

### Fixed
- Domain catalog governance now emits config-compatible enum values for
  `annotationType`, `dataCategory` and `aiUsage.visibility`, including
  `security`, `operational`, `legal` and `summarize_only`.

### Validated
- `praxis-api-quickstart` consumes this release with `praxis-config-starter`
  `0.1.0-rc.6` and validates critical `/schemas/domain` payloads against the
  config-starter schema contract.

## [8.0.0-rc.7] - 2026-04-21

### Added
- `GET /schemas/domain` as the runtime semantic domain catalog surface.
- Domain catalog nodes for contexts, concepts, actions, surfaces, states, policy hints and DTO fields.
- Domain catalog edges, bindings and evidence derived from runtime annotations, option sources and OpenAPI schemas.
- Field extraction for canonical `/schemas/filtered` references, including wrapper and `$ref` resolution.

### Changed
- `OptionSourceRegistry` now contributes semantic option-source signals to the domain catalog.
- Auto-configuration registers the semantic domain catalog service and controller.

## [8.0.0-rc.6] - 2026-04-20

### Removed
- Superficies paralelas de CRUD removidas para consolidar o baseline `resource-oriented`.
- Suite de testes e fixtures ajustadas para manter uma unica hierarquia canonica.
- Fallback configuravel de payload escalar para filtros de range removido; ranges aceitam apenas lista ou objeto canonico.

### Changed
- `DynamicSwaggerConfig` passa a reconhecer controllers da hierarquia `AbstractResourceQueryController`.
- Guias publicos passam a apontar onboarding ativo apenas para o baseline resource-oriented.
- `README.md`, `docs/index.md` e `docs/spec/CONFORMANCE.md` passam a tratar `option-sources` como superficie publica canonicamente suportada quando o recurso publica `OptionSourceRegistry`.
- `OptionSourceDescriptor` passa a carregar e publicar `dependencyFilterMap` diretamente para qualquer tipo de option-source, preservando a cascata canonica em `x-ui.optionSource` quando o campo dependente difere da chave de filtro.
- Guia do consumidor piloto passa a ser guia de adocao canonica, sem narrativa de migracao entre modelos.
- `/capabilities` passa a publicar detalhes governados da operacao `export` apenas quando o service declara suporte real a exportacao de colecao.
- `POST /{resource}/export` passa a expor headers de limite, truncamento, linhas candidatas e warnings quando o resultado inline trouxer esses metadados.

### Added
- Rollout do baseline semantico `resource + surface + action + capability`, com `@UiSurface`, `@WorkflowAction`, `GET /schemas/surfaces`, `GET /schemas/actions` e snapshots agregados em `/capabilities`.
- Auto-configuracao canonica de `OptionSourceQueryExecutor`, `OptionSourceEligibility` e `OptionSourceRegistry` agregado para discovery e enrich de `/schemas/filtered`.
- Contrato rico de Entity Lookup para `x-ui.optionSource` com `RESOURCE_ENTITY`, incluindo `entityKey`, paths de display/status/busca, `dependencyFilterMap`, `selectionPolicy`, `capabilities` e `detail`.
- Execucao JPA de `RESOURCE_ENTITY` rico, com busca multi-campo, reidratacao por IDs e `OptionDTO.extra` governado para Entity Lookup.
- Superficie canonica `POST /{resource}/export` para exportacao de colecao, com request preservando escopo, selecao, filtros, ordenacao, campos e limites.
- Camada reutilizavel de exportacao de colecoes com executor canonico e engines CSV/JSON tabulares.
- Guia canonico `docs/guides/COLLECTION-EXPORT.md` para contrato, responsabilidades do recurso, capabilities, headers, limites e checklist de publicacao.

### Fixed
- Corrigida a lacuna que impedia `option-sources` reais de funcionar apenas com o starter: recursos que expoem `OptionSourceRegistry` agora publicam `x-ui.optionSource` em `/schemas/filtered` e executam `POST /{resource}/option-sources/{sourceKey}/options/filter` e `GET /{resource}/option-sources/{sourceKey}/options/by-ids` via auto-configuracao padrao.
- Exportacao CSV passa a proteger contra formula injection mesmo quando o valor perigoso vem depois de whitespace inicial.
- Requests de exportacao com campos informados, mas nenhum campo suportado pelo recurso, passam a falhar em vez de cair silenciosamente para os campos default.

### Documentation
- `README.md` e `docs/spec/CONFORMANCE.md` passam a citar explicitamente `/schemas/surfaces` e `/schemas/actions` como superficies publicas canonicas de discovery.
- `README.md`, `docs/index.md` e o guia `docs/guides/OPTIONS-ENDPOINT.md` passam a integrar a checklist minima de validacao de `option-sources` e o posicionamento canonico dessa superficie no starter.
- `README.md`, `docs/index.md`, `docs/spec/CONFORMANCE.md`, guias e checklist tecnica passam a documentar a politica de exportacao de colecoes, incluindo limites corporativos, truncamento, headers e allowlist de campos.

## [2.0.0-rc.7] - 2026-03-21

## [5.0.0-rc.2] - 2026-03-24

### Fixed

- Corrige a resolucao de `x-ui.resource.idField` em `/schemas/filtered` para que request schemas com campos relacionais `...Id` nao publiquem uma FK como identificador canonico do recurso quando chamados diretamente.
- Endurece a cobertura de regressao no starter e no quickstart para o cenario de request schema com relacoes.

### Added
- Novo endpoint `GET /schemas/catalog` como superficie canonica de discovery, exemplos operacionais e navegacao para `request`/`response` schema.
- Arquivo fisico `LICENSE` (Apache 2.0) adicionado ao root do modulo para alinhar repositorio, artefato e distribuicao publica.

### Changed
- `ApiDocsController` agora separa payload estrutural de payload documental no calculo de `ETag` e `X-Schema-Hash`, evitando invalidar cache por mudancas apenas em exemplos/documentacao.
- `x-ui.operationExamples` passou a respeitar `schemaType=request|response` no payload de `/schemas/filtered`.
- Exemplos derivados do OpenAPI podem ser complementados ou sobrescritos por `x-ui.operationExamples` explicito na propria operacao.
- Extracao de examples passou a preservar `externalValue` alem de `summary`, `description` e `value`.
- `DomainCatalogController` agora publica `schemaLinks.request` e `schemaLinks.response` apontando diretamente para `/schemas/filtered`.

### Fixed
- Corrigido o acoplamento indevido entre metadados documentais e hash estrutural do contrato retornado por `/schemas/filtered`.
- Melhorada a codificacao de links do catalogo para paths com `/`, espaco e outros caracteres reservados.
- Tornado mais robusto o merge de exemplos operacionais entre OpenAPI derivado e overrides explicitos por recurso.

### Documentation
- `SCHEMA-INTEGRATION-PLAN.md` atualizado para refletir a separacao formal entre contrato estrutural (`/schemas/filtered`) e catalogo/documentacao (`/schemas/catalog`).
- `CONFORMANCE.md` e a spec `x-ui-operation.schema.json` atualizadas para documentar `operationExamples`, incluindo `externalValue`.
- `README.md` e `docs/overview/VISAO-GERAL.md` alinhados para a nova RC.

## [1.0.0-rc.6] - 2025-11-06

### Added/Changed
- Resolver: serializacao completa de x-ui por propriedade, incluindo `tableHidden` e `formHidden` (visibilidade por contexto).
- Suporte a propriedades avancadas de `@UISchema` em x-ui (layout/icones, condicionais, triggers, numericos, validacoes e mensagens, arquivos).
- Fallbacks do schema OpenAPI: `name`, `label` derivado, `placeholder`, `helpText`, validacoes basicas, `enum -> options`.
- Decisao temporaria: `filterOptions` permanece `string`; registrada em `docs/spec/CONFORMANCE.md`. Follow-up detalhado em `docs/follow-ups/filter-options-array.md` para migrar para `array` conforme a spec.
- Operacao (`x-ui.operation`): chaves `displayColumns`/`displayFields` mantidas apenas na spec/exemplos (backend nao gera/consome).
- Testes: adicionados `VisibilityFlagsTest` e `ExplicitAdvancedPropsTest` cobrindo novas chaves/flags.

## [1.0.0-rc.1] - 2025-10-31

### Changed
- Migracao para repositorio standalone `praxis-metadata-starter` com metadados SCM corrigidos.
- Adicionado workflow de release para Maven Central com extracao de versao via tag `v*` e fallback de GPG key id.
- Adicionado workflow de documentacao (Javadoc + Markdown -> HTML) publicado em `gh-pages`.
- Heuristica de `controlType` (strings): threshold de `textarea` ajustado de `>100` para `>300` e deteccao por nome com maior precedencia para campos single-line (e.g., `nome`, `titulo`, `assunto` -> `input`).
- Enums: inferencia por cardinalidade (`<=5` -> `radio`, `6-25` -> `select`, `>25` -> `autoComplete`).
- Booleanos: padrao `checkbox` (ou `toggle`); `radio` quando enum textual binaria.
- Arrays de enums: pequeno -> `chipInput`; maiores -> `multiSelect` e dica `filterControlType = multiColumnComboBox`.
- Percent: aplica `numericStep=0.01`, `placeholder="0-100%"`, `numericMin=0`, `numericMax=100` (quando ausentes).
- Filtros: novas operacoes adicionadas - `NOT_EQUAL`, `GREATER_OR_EQUAL`, `LESS_OR_EQUAL`, `NOT_LIKE`, `STARTS_WITH`, `ENDS_WITH`, `NOT_IN`, `IS_NULL`, `IS_NOT_NULL`.
- Filtros (Lote 1 - Core): `BETWEEN_EXCLUSIVE`, `NOT_BETWEEN`, `OUTSIDE_RANGE`, `ON_DATE`, `IN_LAST_DAYS`, `IN_NEXT_DAYS`, `SIZE_EQ`, `SIZE_GT`, `SIZE_LT`, `IS_TRUE`, `IS_FALSE`.

### Documentation
- Endpoints Overview enriquecido (`doc-files/endpoints-overview.html`):
- Problemas que resolve, funcionamento interno, parametros/retornos, erros/limites.
- Notas de integracao frontend por endpoint (debounce, multi-sort, includeIds, infinite scroll, reset de cursores, jump-to-row, reidratacao de options, uso do `X-Data-Version`).
- Anti-patterns e exemplos praticos: cursor pagination (JS), jump-to-row (`/locate`) e reidratacao (React/Angular).
- Ancoras por endpoint e links cruzados a partir da pagina overview do Javadoc.
- Javadoc ampliado:
- Controllers resource-oriented: detalhes de `/filter`, `/filter/cursor`, `/locate`, `/options` (inclui blocos "Uso em DTOs (@UISchema)").
- `@UISchema`: secao "Referenciando endpoints de Options em DTOs" (OptionDTO vs DTO completo; combos dependentes com interpolacao; reidratacao).
- `OptionDTO`: exemplo de referencia em DTOs com `@UISchema`.

### Behavior
- Respostas de `GET /{id}`, `POST /` e `PUT /{id}` agora anexam o cabecalho `X-Data-Version` quando o service expoe `getDatasetVersion()` (padronizacao com os demais endpoints).

### Migration Notes
- Campos `string` que eram inferidos como `textarea` apenas por `maxLength` entre `101` e `300` agora serao `input` por padrao. Para manter `textarea`, use `@UISchema(controlType=TEXTAREA)` ou utilize nomes semanticos como `descricao`/`observacao`.

### Notes
- Este RC prepara a publicacao `1.0.0` final; sem mudancas de API em relacao ao beta.1.

## [1.0.0-beta.1] - YYYY-MM-DD

### Added
- New annotation `@OptionLabel` to declare the label source for OptionDTO on entity field or getter (supports inheritance).
- Default `OptionMapper` fallback in resource services: if `getOptionMapper()` is not overridden, entities are projected to `OptionDTO` using `extractId()` and `computeOptionLabel()`.

### Compatibility
- No breaking changes. Existing services and custom mappers continue to work unchanged.
