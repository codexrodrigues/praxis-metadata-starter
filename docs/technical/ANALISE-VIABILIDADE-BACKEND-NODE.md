# Praxis em Node.js: Análise de Viabilidade para Aplicações Corporativas de Grande Porte

> **Resumo:** Estudo técnico-arquitetural sobre a viabilidade de um backend Praxis em Node.js para aplicações corporativas reguladas, separando conformidade de contrato de borda (OpenAPI/`x-ui`) de paridade nos 7 planos de runtime.

**Data-base:** 31/12/2026 | **Classificação:** `docs-apenas` (estudo técnico-arquitetural) | **Referências:** `praxis-metadata-starter 8.0.0-rc.*`, `praxis-rules-engine 0.1.0-beta.*`, `@praxisui/core 10.0.0-rc.*`, Java 21, Node.js 24 LTS e Node.js 26 LTS.

- Visão do ecossistema (7 planos): [Ecossistema Praxis Platform](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- Contratos abertos de borda: [Metadata-driven & Backend-agnostic](../concepts/metadata-driven-backend-agnostic.md)
- Guia normativo de conformidade: [Conformidade da Especificação (`CONFORMANCE`)](../spec/CONFORMANCE.md)
- Contexto competitivo e certificação multi-backend: [Estudo de Mercado e Roadmap Competitivo](ESTUDO-MERCADO-ROADMAP-METADATA-STARTER.md)

**Pergunta:** se a Praxis Platform oferecesse um backend completo em Node.js, uma aplicação corporativa regulada de grande porte conseguiria adotá-lo hoje sem limitações estruturais?

---

## 1. Resposta Executiva e Fronteira Arquitetural (Borda vs. Runtime Completo)

**Hoje, não — para o núcleo transacional completo de uma aplicação corporativa regulada.** É viável implementar um produtor Node.js para a borda HTTP/OpenAPI da Praxis, mas um backend completo em Node encontraria lacunas críticas em precisão monetária, isolamento multi-tenant, autorização transacional em 15 etapas, execução atômica de regras e operações em lote duráveis.

O exemplo mais objetivo foi reproduzido com os dois avaliadores JSON Logic atuais da plataforma. A regra "valor líquido = total bruto − total de descontos" foi avaliada sobre 20.000 contracheques sintéticos, todos exatos ao centavo:

| Avaliador da Praxis | Papel atual | Contracheques corretos rejeitados |
| --- | --- | ---: |
| Java (`praxis-rules-engine`) | Motor de regras de servidor | 0 |
| TypeScript (`@praxisui/core`) | Condicionais de UI no navegador | **7.851 (39%)** |

A causa é conhecida e tem solução técnica. O percentual exato varia conforme a faixa de valores amostrada; a seção 10 traz um caso determinístico reproduzível. O resultado ilustra por que "ser possível escrever em Node" não equivale a "ter paridade corporativa": o problema surge quando contratos declarativos e regras exatas operam em volume real.

### Conciliação com a arquitetura *backend-agnostic*

A tese [Metadata-driven & Backend-agnostic](../concepts/metadata-driven-backend-agnostic.md) permanece integralmente válida, desde que se separem duas camadas distintas:

1. **Conformidade de Contrato de Borda (100% agnóstica de linguagem):** publicar OpenAPI 3.0, `x-ui`, JSON Schema Draft 2020-12 e semântica HTTP RFC 9110 / RFC 9457. Um backend em Node.js/NestJS, .NET ou Python já pode implementar essa borda hoje para BFFs, portais, integrações, gateways de agentes de IA e cadastros leves.
2. **Paridade de Runtime Corporativo Completo (7 planos da plataforma):** garantir aritmética decimal exata ponta a ponta, escopo de dados em SQL (e RLS no PostgreSQL), motor determinístico de regras na transação, pipeline PEP de 15 etapas com mascaramento LGPD desanexado, protocolo Bulk durável em duas fases e verificação estática *shift-left*.

### Precedente poliglota da própria Praxis

Esta recomendação reflete **pragmatismo de fronteira de runtime, não dogmatismo de stack**. A própria Praxis Platform já adota arquitetura poliglota no **Plano 2 (`praxis.intelligence/v1`)**: cálculos vetoriais, inferência estatística, detecção de anomalias, simulação QMC Sobol e busca contrafactual rodam em um sidecar Python 3.12 *stateless* (`Polars`/`NumPy`/`SciPy`/`Statsmodels`), enquanto a JVM preserva a pseudonimização efêmera (`HMAC-SHA256`), o *k*-anonimato e a revalidação exata de cenários-âncora em `BigDecimal` (com disjuntor `DRIFT_CIRCUIT_OPEN`). Cada runtime assume o papel em que suas garantias são mais fortes.

**Nenhuma limitação encontrada em Node.js é definitiva.** Todas podem ser resolvidas, mas as garantias precisam residir na plataforma. Se ficarem a cargo de cada aplicação consumidora, cada equipe precisará reconstruir salvaguardas que a Praxis existe para fornecer.

| Decisão | Recomendação hoje |
| --- | --- |
| Grande aplicação com folha, finanças, regras, LGPD ou vários tenants | Manter o backend Java |
| Integração, BFF, portal ou gateway de agentes sobre APIs Praxis | Node.js é adequado |
| Backend Praxis completo (7 planos) em Node.js | Oferecer apenas após cumprir os critérios da seção 6 |

---

## 2. Perfil de Carga Corporativa Usado como Referência

A análise parte do perfil anonimizado de carga real de uma grande aplicação corporativa de gestão de pessoas e folha de pagamento construída sobre a Praxis Platform. Os números abaixo indicam **ordens de grandeza** do que um sistema desse porte exige da plataforma:

| Uso da plataforma | Ordem de grandeza |
| --- | ---: |
| Código de produção | `> 2.000` arquivos, `> 500 mil` linhas |
| Recursos publicados | `> 120` |
| Campos descritos com `@UISchema` | `~7.000` |
| Filtros declarados com `@Filterable` | `~1.900` |
| Declarações de governança e linhagem (`@DomainGovernance` / `@DomainLineage`) | `~6.800` |
| Conjuntos de regras (`RuleSet`) | `~90` (acionados em `> 100` arquivos) |
| Controllers com operações em lote (`Bulk`) | `> 60` |
| Arquivos com aritmética decimal exata (`BigDecimal`) | `> 350` |
| Consultas JPQL e SQL nativas | `> 600` chamadas (`> 50` arquivos com JDBC ou SQL nativo) |
| Bloqueios pessimistas | `~60` ocorrências em `~25` arquivos |
| Herança em DTOs | `> 350` arquivos |
| Serviços com base genérica de 6 parâmetros (`AbstractBaseResourceService`) | `~70` |
| Arquivos com datas de calendário sem hora (`LocalDate`) | `> 500` |

O modelo de isolamento combina schema PostgreSQL dedicado por tenant (padrão de host) com múltiplas empresas/unidades e escopos de acesso distintos dentro do mesmo schema.

---

## 3. Mapa das Limitações

- **Impeditiva:** uma aplicação corporativa regulada não deve entrar em produção nesse runtime enquanto a plataforma não resolver a lacuna.
- **Alta:** há solução técnica viável, mas ela exige construir uma camada estrutural relevante da plataforma.
- **Moderada:** há solução conhecida, apoiada em disciplina de contrato, *workers* ou versão mínima do runtime.

| # | Quando a aplicação precisa... | O que encontra em Node.js hoje | Gravidade |
| :---: | --- | --- | :---: |
| 1 | Calcular e comparar valores monetários | O avaliador TS atual usa ponto flutuante IEEE 754 | **Impeditiva** |
| 2 | Isolar clientes, empresas e SQL nativo | O contexto pode se perder em callbacks/workers, e SQL direto ignora filtros de ORM | **Impeditiva** |
| 3 | Aplicar regras de negócio e gravar de forma atômica | O motor determinístico Java não roda no mesmo processo/transação | **Impeditiva** |
| 4 | Impor autorização *fail-closed* (PEP 15 etapas, escopo SQL e mascaramento LGPD) | Não há equivalente transacional ao `praxis-authz-*` em Node | **Impeditiva** |
| 5 | Alterar milhares de registros em lote governado | Não existe implementação Node do protocolo Bulk em duas fases | **Impeditiva** |
| 6 | Declarar recursos com tipos, herança e verificação estática *shift-left* | Parte dos tipos genéricos e uniões some em execução | Alta |
| 7 | Governar regras, versões, aprovações 4-olhos e runtime local | Hosts Java consomem parte dessas funções como biblioteca em processo | Alta |
| 8 | Processar cálculo pesado e exportações grandes sem atrasar usuários | Tarefa síncrona de CPU bloqueia o *event loop* do processo | Moderada |
| 9 | Trabalhar com vigências e competências (datas sem hora) | Exige Node 26 LTS (`Temporal`) e bloqueio estrito de `Date` nos drivers/contratos | Moderada |

---

## 4. As Limitações em Detalhe

### 4.1 Dinheiro e precisão decimal

As mesmas expressões foram executadas nos dois avaliadores reais da Praxis (`praxis-rules-engine` em Java 21 e `@praxisui/core` em Node.js 24.22.1):

| Expressão | Java (`BigDecimal`) | TypeScript (`number` IEEE 754) |
| --- | --- | --- |
| `0.1 + 0.2` | `0.3` | `0.30000000000000004` |
| `0.1 + 0.2 === 0.3` | verdadeiro | **falso** |
| `1.1 * 3 <= 3.3` | verdadeiro | **falso** |
| `8157.41 * 0.14` | `1142.0374` | `1142.0374000000002` |

A segunda e a terceira linhas alteram a **decisão de negócio**: a mesma operação é aceita em um runtime e recusada no outro. Em sistemas de folha e finanças, invariantes desse tipo aparecem com frequência — como validar que o valor líquido é exatamente o bruto menos os descontos, ou que um repasse corresponde à soma da cota do servidor com a cota patronal.

O papel histórico explica a divergência: `@praxisui/core` (`PraxisJsonLogicService`) foi projetado para condicionais reativas de UI no navegador, não para execução autoritativa de regras financeiras no servidor. Os dois avaliadores já compartilham um **corpus normativo de 54 operadores**, porém esse corpus ainda não impõe casos monetários decimais exatos no runtime TypeScript.

O problema também ocorre na borda de serialização JSON. A leitura padrão via `JSON.parse` em Node altera valores longos e descarta zeros à direita:

| Valor recebido no JSON | Resultado após `JSON.parse` |
| --- | --- |
| `12345678901234567.89` | `12345678901234568` |
| Identificador `9007199254740993` | `9007199254740992` |
| `1.10` | `1.1` |

Duas nuances técnicas merecem registro para comparação rigorosa:

- **Desserialização no lado Java:** inteiros de 64 bits como `9007199254740993` são preservados nativamente como `Long` no Jackson (enquanto em JavaScript excedem `Number.MAX_SAFE_INTEGER`). Já para números de ponto flutuante extensos como `12345678901234567.89`, um `ObjectMapper` padrão lendo JSON sem tipo (`JsonNode`) também os converte para `Double`; a preservação exata em Java depende de DTOs tipados com `BigDecimal` ou da configuração explícita `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS`.
- **Escala decimal (`1.10` vs. `1.1`):** em `PraxisJsonLogicEngine.equalsStrict`, `1.10 === 1.1` avalia como verdadeiro (valores numéricos são normalizados via `stripTrailingZeros()`). A perda de escala em `JSON.parse` afeta **hashes canônicos, `factsDigest` e assinaturas**, nos quais o texto numérico original integra o resumo criptográfico.

**Como resolver:** adotar aritmética decimal exata ponta a ponta — do driver do banco ao JSON e ao avaliador. No Node.js testado, o *reviver* de `JSON.parse` já expõe `context.source` e `JSON.rawJSON` está disponível para preservar o literal original. O avaliador TypeScript precisaria migrar para decimal exato e o corpus compartilhado teria de incluir uma bateria monetária obrigatória para os dois runtimes.

**Referência de mercado:** o SAP CAP devolve `Decimal` e `Int64` como texto em Node.js e recomenda [delegar a aritmética ao banco de dados](https://cap.cloud.sap/docs/node.js/best-practices). Essa orientação não basta isoladamente para a Praxis, pois suas regras governadas são avaliadas em memória sobre snapshots de domínio.

### 4.2 Isolamento multi-tenant e escopo de dados

É importante distinguir dois níveis de isolamento:

- **Padrão de host:** schema PostgreSQL dedicado por tenant, definido na aquisição da conexão para que qualquer consulta (inclusive SQL nativo) opere dentro daquele schema, recusando acesso quando não há contexto ativo.
- **Contrato nativo da plataforma Praxis:** `ResourceFilterAccessScope` no `praxis-metadata-starter`, combinado com pushdown de `DataScopePlan` em lógica Kleene 3VL no `praxis-authz-*` (além da *Row-Level Security* do PostgreSQL como camada separada de sessão com limpeza garantida em `finally`).

Em Node.js, a propagação de contexto por requisição costuma apoiar-se em `AsyncLocalStorage`. Em uma simulação de fila de espera por conexão com 1.000 requisições distribuídas entre quatro tenants:

| Forma de usar o pool | Requisições com tenant errado |
| --- | ---: |
| *Callback* sem proteção | **750** |
| *Callback* com `AsyncResource` | 0 |
| `async`/`await` | 0 |

Bibliotecas modernas baseadas em `Promise` e `async`/`await` preservam o contexto corretamente. O risco residual concentra-se em *callbacks* legados, bindings nativos sem amarração assíncrona — caso documentado pela [API `async_context` do Node.js](https://nodejs.org/api/async_context.html), que recomenda `AsyncResource` para pools desse tipo — e na travessia para `worker_threads`, pois `AsyncLocalStorage` **não cruza automaticamente a fronteira de thread**.

Além disso, filtros globais de ORM não garantem cobertura universal. No MikroORM, usado como referência, [filtros não são aplicados a `upsert`, exigem aplicação explícita no *query builder* e podem ser desabilitados por consulta](https://mikro-orm.io/docs/filters), além de não interceptarem SQL nativo. No perfil de referência existem **`> 50` arquivos** com JDBC ou SQL nativo.

**Como resolver:** encapsular a aquisição de conexões e transações em um ponto único controlado pela plataforma, recusar execução sem contexto de tenant, proibir acesso direto ao pool fora desse caminho e usar Row-Level Security (RLS) do PostgreSQL como segunda barreira de defesa.

### 4.3 Regra de negócio e gravação atômica (`decisionKind = BUSINESS`)

Um lançamento de folha segue uma sequência transacional estrita:

1. Lê folha, rubrica, vínculo e lançamentos existentes.
2. Verifica sobreposição de vigência ou duplicidade no mesmo período.
3. Avalia o conjunto de regras de negócio sobre o estado real não mascarado.
4. Grava apenas se a versão do registro permanecer inalterada (`If-Match` / bloqueio otimista ou pessimista).

Em Java, tudo ocorre no mesmo processo e na mesma transação. Um backend Node teria duas alternativas:

- **Chamar o motor Java por HTTP:** mantém a transação do banco aberta durante a chamada de rede e introduz acoplamento síncrono com outro serviço em cada escrita.
- **Portar o motor completo para TypeScript:** preserva a atomicidade transacional, mas exige reproduzir composição de *slots*, grafo acíclico direcionado (DAG), decisões em 5 estados (`ALLOW`, `DENY`, `NOT_APPLICABLE`, `INCONCLUSIVE`, `TECHNICAL_ERROR`), tabelas paramétricas com vigência e explicabilidade das negações com paridade exata.

Para uma carga com `~90` conjuntos de regras, **a segunda opção é a tecnicamente adequada** — e o avaliador TypeScript atual é apenas um subconjunto inicial para condicionais de interface, não um substituto do motor completo (ver [Motores de Regras, Especificações JPA e Determinações Reativas](../concepts/rules-engines-and-specifications.md)).

Também há risco transacional no driver PostgreSQL de Node: no `node-postgres`, [todos os comandos de uma transação precisam usar o mesmo cliente dedicado](https://node-postgres.com/features/transactions). Uma consulta acidentalmente disparada direto no pool escapa da transação sem erro explícito. A plataforma teria de impedir esse padrão por construção.

### 4.4 Autorização Zero-Blueprint, PEP de 15 Etapas e Mascaramento LGPD (`decisionKind = AUTHORIZATION`)

Em aplicações corporativas reguladas, a Praxis separa rigidamente regras de negócio (`BUSINESS`) de autorização e privacidade (`AUTHORIZATION`), implementada no Plano 4 (`praxis-authz-*` — ver [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](../concepts/domain-governance-lineage-and-authz.md)).

Um backend Node com paridade corporativa precisaria reproduzir todas as garantias do pipeline PEP de 15 etapas:

- **Introspecção Zero-Blueprint:** derivar descritores de decisão e contratos de fatos diretamente das anotações do recurso (`@ApiResource`, `@Filterable`, `@DomainGovernance`, `@DomainLineage`, `@UiSurface`, `@WorkflowAction`).
- **Bloqueio pré-hidratação (`FIELD_USE` e `FIELD_WRITE`):** impedir inferência indireta por filtros, ordenação ou agrupamentos em `/stats/*` sobre campos restritos, e bloquear alteração não autorizada antes da escrita.
- **Pushdown do escopo de dados em SQL (Kleene 3VL):** compilar `DataScopePlan` em predicados SQL combinados com o escopo rígido do serviço (mantendo a *Row-Level Security* do PostgreSQL como camada separada de sessão com limpeza em `finally`).
- **Ordem estrita entre regras e mascaramento:** executar o motor de regras (Passo 12) sobre estado real **não mascarado**; gravar auditoria transacional (`BEFORE_COMMIT_OUTBOX`) antes do *commit*; e aplicar mascaramento LGPD em 7 estratégias (`DetachedDtoMaskingProcessor`) sobre cópias desanexadas, sem corromper o *Unit of Work* do ORM nem vazar valores em `OptionSource`, `Export`, `Stats` ou `Bulk`.
- **Projeção `_fieldAccess` e guarda de lote (`BulkAuthorizationGuard`):** informar à UI e aos agentes exatamente quais atributos foram mascarados ou restritos no registro e revalidar permissões por item em execuções em lote.

**Nuance equilibrada:** a avaliação pura das políticas **OPA Rego v1** é portável (pode rodar via sidecar OPA ou compilação WASM em Node). O esforço estrutural não está no motor Rego, e sim em reconstruir o *enforcement* transacional de 15 etapas integrado ao ORM, às rotas de leitura/escrita e aos vetores laterais.

### 4.5 Operações em lote governadas (`Bulk SDK`)

O perfil de referência utiliza operações em lote em **`> 60` controllers**, cobrindo os três modos canônicos da plataforma: alteração uniforme (`UNIFORM_UPDATE`), revisão individualizada (`PER_ITEM_UPDATE`) e comandos coletivos de domínio (`DOMAIN_COMMAND`).

Bibliotecas de fila em Node executam tarefas assíncronas, mas não entregam o protocolo governado em duas fases da Praxis — detalhado em [Operações em Lote Governadas](../concepts/governed-bulk-operations.md), [Motor Declarativo de Operações em Lote](../guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md), [Execução Durável](../spec/BULK-DURABLE-EXECUTION.md) e [Armazenamento de Propostas](../spec/BULK-PROPOSAL-STORAGE.md):

- garantir que o lote executado corresponde exatamente ao snapshot/coorte congelada e confirmada (`Idempotency-Key` + digest);
- revalidar permissões e escopo do ator no momento da execução efetiva;
- sobreviver a interrupções sem perder nem duplicar itens;
- registrar motivos estruturados de aceite/recusa por item;
- propagar o tenant correto ao *worker* de execução em segundo plano.

O PostgreSQL e os mecanismos de bloqueio necessários já existem no ecossistema Node. **O que falta é implementar o protocolo completo**, não a infraestrutura de banco.

### 4.6 Declaração de recursos, tipos e verificação estática *shift-left*

A Praxis deriva contratos OpenAPI, telas, filtros e superfícies de descoberta a partir de metadados declarados nos recursos. O perfil de referência concentra `> 350` arquivos com herança em DTOs e `~70` serviços herdando `AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>` (seis parâmetros genéricos).

Em TypeScript com emissão padrão de metadados (`emitDecoratorMetadata`), informações essenciais desaparecem em tempo de execução:

| Declarado em TypeScript | Disponível em execução (`reflect-metadata`) |
| --- | --- |
| `Item[]` | `Array` (sem o tipo `Item`) |
| `T` em classe genérica | `Object` |
| `Decimal \| null` | `Decimal` (sem nulabilidade) |
| `'A' \| 'B'` | `String` (sem o conjunto de opções) |

Para `~7.000` campos, duplicar essas definições manualmente em decorators introduziria divergência contínua. Além disso, o ecossistema Java já embarca **cinco validadores estáticos *shift-left*** usados como *gates* JUnit nos hosts: `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `OptionSourcePublicationDiagnostics` e `FilterableIndexAdvisor`.

**Como resolver:** adotar uma estratégia de autoria nativa para TypeScript — como schemas executáveis em runtime (**Zod** ou **TypeBox**), geração de metadados em tempo de compilação via **AST / TypeScript Compiler API**, ou uma IDL dedicada (análoga ao CDS no SAP CAP) — acompanhada dos validadores estáticos equivalentes. Plugins de compilação de frameworks (como o CLI plugin do `@nestjs/swagger`) resolvem apenas o schema OpenAPI estrutural, sem gerar semântica tipada de governança, linhagem, `optionSource`, capacidades contextuais nem os cinco validadores estáticos *shift-left*. Trata-se de projetar um novo modelo de autoria, não de traduzir annotations Java literalmente.

### 4.7 Governança, ciclo de vida 4-olhos e runtime local

A estação visual **Praxis Policy Studio** (`praxis-policy-studio`) interage com o plano de controle (`praxis-config-starter`) via HTTP. Porém, hosts corporativos em produção vão além da chamada REST: integram em processo o carregamento de versões aprovadas, a resolução de overlays por tenant (*Clean Core*), ambientes de simulação e hooks do agente operacional.

Um host Node poderia continuar consumindo o serviço de configuração via HTTP/MCP/A2UI, mas ainda exigiria um SDK TypeScript resiliente para sincronizar snapshots aprovados, manter cache local verificado, detectar invalidações e operar de modo *fail-closed* quando o plano de controle estiver indisponível.

### 4.8 Cálculo pesado e isolamento do *event loop*

Em um benchmark local de tarefa síncrona intensiva de CPU (três execuções de cada forma em Node.js 24.22.1), mediu-se o impacto sobre a latência das demais requisições do mesmo processo:

| Onde a tarefa executa | Duração da tarefa | Maior atraso para as demais operações |
| --- | ---: | ---: |
| Processo principal (*event loop*) | 256–258 ms | **251–253 ms** |
| *Worker thread* | 285–334 ms | 14–15 ms |

Escalar horizontalmente com múltiplos processos ou pods aumenta a vazão agregada, mas não impede que requisições concorrentes atendidas pelo mesmo processo fiquem bloqueadas durante cálculos em lote ou exportações grandes (`XLSX`/`CSV`). Em Java, outras threads seguem atendendo enquanto houver CPU disponível.

**Como resolver:** isolar avaliação de lotes, exportações volumosas e cálculos longos em *workers* dedicados, propagando explicitamente o contexto de tenant, autorização e correlação (dado que `AsyncLocalStorage` não atravessa `worker_threads` automaticamente).

### 4.9 Datas de calendário, vigências e competências

O perfil de referência utiliza `LocalDate` em **`> 500` arquivos** para vigências, competências e afastamentos. O `Date` nativo do JavaScript representa um instante com fuso horário e realiza rolagem silenciosa de datas inválidas — no teste, `new Date(2026, 1, 31)` converteu 31 de fevereiro em 3 de março (`2026-03-03`).

**Situação atual do `Temporal`:** a API padrão `Temporal` (`Temporal.PlainDate`, `Temporal.ZonedDateTime`) **não estava disponível** no Node.js 24.22.1 (*Maintenance LTS*) usado nos testes, mas **já vem habilitada por padrão sem *flags* no Node.js 26 (*Active LTS* desde outubro de 2026)**.

Ainda assim, exigir Node.js 26 LTS não elimina o risco por completo: a plataforma precisaria impor um tipo único de data de calendário nos contratos, proibir `Date` para vigências/competências e configurar *type parsers* de drivers (como `pg`, que converte colunas `DATE` em instantes `Date` por padrão), mapeamentos de ORM e serialização OpenAPI ISO-8601 (`YYYY-MM-DD`).

---

## 5. O que Não é Limitação (e Custos Reais de Ambas as Stacks)

| Suspeita comum | Evidência verificada |
| --- | --- |
| "TypeScript não escala para uma base desse tamanho." | Um projeto sintético de 904 mil linhas foi verificado pelo compilador em 15 segundos com ~1,2 GB de memória. Código real tem mais complexidade de tipos, mas o volume bruto não é barreira. |
| "Node não tem transações nem bloqueios." | O MikroORM documenta [níveis de isolamento e bloqueios pessimistas](https://mikro-orm.io/docs/transactions) compatíveis com PostgreSQL. |
| "O ORM não atende ao modelo relacional." | Fórmulas SQL, JSON e schema por cliente são documentados no MikroORM; chaves compostas e SQL direto por schema ainda demandariam prova dedicada. |
| "O frontend teria de ser reescrito." | Não, desde que o contrato HTTP/OpenAPI/`x-ui` permaneça idêntico. |
| "O banco PostgreSQL teria de mudar." | Restrições de vigência, índices e *triggers* continuam no PostgreSQL. |
| "Não existem antecedentes enterprise em Node." | O SAP CAP mantém runtimes em Node e Java; sua [matriz oficial de funcionalidades](https://cap.cloud.sap/docs/get-started/feature-matrix) ainda evidencia diferenças relevantes entre ambos. |

O ecossistema Node.js também oferece vantagens legítimas: linguagem unificada com o frontend Angular/TypeScript, verificação estrita de nulabilidade no compilador e integração direta com SDKs de agentes de IA.

**Custos do ecossistema Java/Spring também existem e devem ser geridos:** o `praxis-metadata-starter` atual apoia-se na linha Spring Boot 3.5, cujo suporte aberto (*OSS*) encerrou em **junho de 2026** (último patch aberto: [Spring Boot 3.5.16](https://spring.io/blog/2026/06/25/spring-boot-3-5-16-available-now/), restando apenas suporte comercial), demandando planejamento de migração para a linha Spring Boot 4, além de cuidado contínuo com dimensionamento de memória da JVM. Esses custos de ciclo de vida são reais, mas ortogonais às garantias transacionais, monetárias e de autorização analisadas aqui.

---

## 6. Critérios de Aceite para uma Praxis Node Corporativa

Uma implementação Praxis completa em Node.js só deve ser recomendada para aplicações corporativas reguladas quando a **plataforma** cumprir os nove critérios abaixo:

| # | Capacidade | Critério objetivo de aceite |
| :---: | --- | --- |
| 1 | Cálculo monetário | Bateria compartilhada em Java e TypeScript com zero divergência de valor, escala e decisão |
| 2 | Isolamento | Zero vazamento entre tenants/empresas em consulta, contagem, estatística, exportação, lote, SQL nativo e *workers* |
| 3 | Regra e gravação | Regra recusada não persiste nada; duas edições simultâneas da mesma versão resultam em uma aceita e uma recusada (`409`/`412`) |
| 4 | Autorização e LGPD | PEP de 15 etapas equivalente: bloqueio `FIELD_USE`/`FIELD_WRITE`, pushdown SQL, regra sobre estado não mascarado, outbox transacional e mascaramento sem corromper o ORM |
| 5 | Lote governado | Interrupção em qualquer fase do protocolo sem perda nem duplicidade de itens, com revalidação de permissão |
| 6 | Autoria e gates | Contrato publicado idêntico ao de referência Java (herança, listas, nulos, enums) com validadores estáticos *shift-left* |
| 7 | Governança | Somente versões aprovadas em 4-olhos são executadas, inclusive após reinício ou indisponibilidade do plano de controle |
| 8 | Carga e latência | Lote e exportação concorrentes com limite de atraso definido no *event loop* para requisições interativas |
| 9 | Interface | O runtime `@praxisui/*` opera apenas trocando o endereço base do backend |

O [guia de conformidade (`CONFORMANCE.md`)](../spec/CONFORMANCE.md) atual valida contratos estruturais (`x-ui`, `/schemas/*`, `@CustomFields`, `@ReactiveDetermination`, `x-ui.chart`, `x-ui.analytics`, `x-ui.optionSource`, exportação) e referencia testes Java do kernel declarativo de lote, mas **ainda não oferece uma suíte executável agnóstica de linguagem** para comprovar os critérios 1 a 5. Um backend poderia cumprir a conformidade estrutural de borda e ainda falhar em uma operação de folha de pagamento.

### Piloto recomendado

Um cadastro simples ou uma projeção de leitura não exporia as limitações críticas. O piloto deve implementar **um lançamento de folha completo**, reunindo:

- filtros, telas e contrato OpenAPI/`x-ui` gerados pela plataforma;
- valores decimais exatos, regra monetária e validação de sobreposição de período;
- dois tenants e duas empresas com escopos distintos;
- campo sensível mascarado por política LGPD e avaliado não mascarado pela regra;
- edição concorrente com `If-Match`;
- lote interrompido e retomado;
- comparação automatizada de resultados contra o mesmo recurso em Java.

A ordem recomendada é validar primeiro os critérios **1 a 5**. Se algum deles não puder ser atendido com custo e simplicidade aceitáveis, o investimento deve ser interrompido antes de expandir para autoria completa.

---

## 7. Qual Opção Usar Hoje (Matriz de Decisão)

| Perfil da aplicação | Backend recomendado hoje |
| --- | --- |
| Folha, finanças, benefícios ou cálculo com valor legal | Java |
| Múltiplos tenants com isolamento rigoroso e LGPD | Java |
| Muitas regras governadas ou operações em lote duráveis | Java |
| Portal, aplicativo, BFF ou integração que consome a Praxis | Node.js |
| Gateway para agentes de IA sobre APIs Praxis existentes | Node.js |
| Cadastro simples, sem dinheiro, lote ou multi-tenancy estrito | Node.js apenas como piloto de borda |

Quando um serviço Node.js operar ao lado de um backend Java, ele deve consumir exclusivamente as APIs publicadas. Gravar diretamente nas mesmas tabelas contorna regras de negócio, autorização, mascaramento e trilha de auditoria.

---

## 8. Custo de Construir e Manter um Segundo Backend (Mapeado aos 7 Planos)

Avaliando pelo mapa oficial de [7 planos da Praxis Platform](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md), o esforço divide-se de forma clara:

| Plano da Plataforma | Reaproveitável via protocolo aberto? | O que exigiria construção em Node.js |
| --- | --- | --- |
| **Plano 1 — Semântica de Recursos** (`praxis-metadata-starter`) | Especificações JSON Schema / OpenAPI `x-ui` | Produtor de contratos/autoria TS, filtros, sort *fail-closed*, exportação, Bulk SDK em 2 fases e 5 validadores estáticos |
| **Plano 2 — Inteligência Estatística** (`praxis.intelligence/v1`) | **Sim** (sidecar Python 3.12 *stateless* + protocolo HTTP `ndjson+gzip`) | Camada JVM/host equivalente: pseudonimização efêmera, *k*-anonimato e revalidação decimal exata (`BigDecimal`) |
| **Plano 3 — Motor de Regras** (`praxis-rules-engine`) | Corpus JSON Logic (54 operadores) | Motor completo em memória com decimal exato, DAG, 5 estados, vigência e explicabilidade |
| **Plano 4 — Autorização & Privacidade** (`praxis-authz-*`) | Motor **OPA Rego v1** (via sidecar ou WASM) | Pipeline PEP transacional de 15 etapas, pushdown SQL Kleene 3VL, mascaramento desanexado e `BulkAuthorizationGuard` |
| **Plano 5 — Control Plane & Agente IA** (`praxis-config-starter`) | **Sim** (APIs HTTP, MCP e A2UI v1.0) | SDK local para sincronização/cache de snapshots aprovados e operação *fail-closed* |
| **Plano 6 — Estúdio de Políticas** (`praxis-policy-studio`) | **Sim** | — |
| **Plano 7 — Runtime Angular** (`@praxisui/*` + `/praxis/cockpit`) | **Sim** (se contrato HTTP for idêntico) | — |

Além do custo inicial de implementação, dois fatores pesam na decisão:

- **Hosts Java existentes:** aplicações já construídas sobre os starters Java acoplam diretamente a contratos, anotações e serviços em processo; migrá-las para Node exigiria reescrever o host.
- **Custo permanente de manutenção:** manter dois backends completos implica implementar, auditar e certificar cada evolução contratual e correção de segurança duas vezes.

Não há estimativa confiável de prazo sem executar o piloto da seção 6.

---

## 9. Perguntas Frequentes de Arquitetura (FAQ)

| Pergunta | Resposta |
| --- | --- |
| "Isso contradiz o posicionamento *backend-agnostic* da Praxis?" | Não. A conformidade de borda (OpenAPI + `x-ui` + JSON Schema) é agnóstica de linguagem e já pode ser produzida em Node.js, .NET ou Python. O estudo analisa o que falta para um runtime Node entregar paridade nos 7 planos corporativos completos. |
| "Dá para construir um backend Praxis em Node.js?" | Sim. O que ainda não é possível garantir hoje é que uma grande aplicação regulada opere nele sem lacunas em dinheiro, isolamento, autorização, regras e lote. |
| "Qual é a evidência mais direta?" | A regra de fechamento de líquido rejeitou 39% dos contracheques corretos no avaliador TypeScript de UI atual e nenhum no motor Java `BigDecimal`. |
| "Por que recomendar Java para o núcleo transacional?" | Porque as garantias de cálculo decimal, isolamento, regras em 5 estados, PEP de 15 etapas e lote durável já estão implementadas e verificadas nele. |
| "Por que a Praxis usa Python no Plano 2 e não recomenda Node no núcleo?" | No Plano 2 o sidecar Python é *stateless* e focado em estatística vetorial, enquanto a transação, o acesso ao banco e a revalidação decimal permanecem na JVM. |
| "Uma equipe que usa Node pode adotar a Praxis hoje?" | Sim: para portais, BFFs, integrações, gateways de agentes de IA sobre APIs Praxis ou produtores leves conformes ao contrato de borda. |
| "O que mudaria a recomendação para o núcleo corporativo?" | Um piloto completo de lançamento de folha em Node.js aprovado nos nove critérios objetivos da seção 6. |

---

## 10. Método, Limites e Reprodutibilidade

**O que foi executado**

- Análise estática e levantamento por ordem de grandeza do perfil de carga corporativa de referência (contagens obtidas por busca textual, podendo incluir comentários, usadas apenas como ordem de grandeza).
- Execução dos avaliadores reais da plataforma: `@praxisui/core` (`PraxisJsonLogicService`) em Node.js 24.22.1 e `praxis-rules-engine` (`PraxisJsonLogicEngine`) em Java 21.
- Teste monetário sintético com 20.000 combinações de bruto e desconto calculadas em centavos inteiros e enviadas como números JSON com duas casas decimais. A expressão avaliada foi a comparação central da regra, não um `RuleSet` completo.
- Simulações isoladas em Node.js de propagação de contexto em pool mínimo, latência de *event loop* vs. *worker thread*, apagamento de tipos com `emitDecoratorMetadata` e tempo de checagem de tipos do compilador TypeScript em projeto sintético.
- Consulta à documentação oficial de Node.js, `node-postgres`, MikroORM, SAP CAP e Spring Boot na data-base.

**Limites do estudo**

- Não foi construído um backend Praxis completo em Node.js.
- Não houve benchmark de carga concorrente real com PostgreSQL entre runtimes.
- A taxa exata de rejeição (`39%` na amostra testada) depende da faixa numérica e da distribuição dos valores; em faixas mais amplas de centavos, a taxa de divergência em ponto flutuante IEEE 754 pode ultrapassar `50%`.
- O suporte nativo a `Temporal` foi verificado em Node.js 24.22.1 (*Maintenance LTS*); em Node.js 26 (*Active LTS*), `Temporal` já está disponível por padrão.

**Como reproduzir o teste monetário determinístico**

Avaliar a expressão abaixo nos dois runtimes:

```json
{
  "===": [
    { "var": "draft.valorLiquido" },
    { "-": [{ "var": "draft.totalBruto" }, { "var": "draft.totalDescontos" }] }
  ]
}
```

Um caso determinístico que falha em IEEE 754 (`18895.960000000003 !== 18895.96`) e passa em `BigDecimal` é:

```json
{
  "draft": {
    "totalBruto": 20714.08,
    "totalDescontos": 1818.12,
    "valorLiquido": 18895.96
  }
}
```

Em Java, a leitura do payload JSON deve usar DTOs tipados com `BigDecimal` ou `ObjectMapper` configurado com `DeserializationFeature.USE_BIG_DECIMAL_FOR_FLOATS`.

---

## Referências Cruzadas

- [Ecossistema Praxis Platform (7 Planos)](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Metadata-driven & Backend-agnostic](../concepts/metadata-driven-backend-agnostic.md)
- [Motores de Regras, Especificações JPA e Determinações Reativas](../concepts/rules-engines-and-specifications.md)
- [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](../concepts/domain-governance-lineage-and-authz.md)
- [Operações em Lote Governadas](../concepts/governed-bulk-operations.md)
- [Conformidade da Especificação (`CONFORMANCE`)](../spec/CONFORMANCE.md)
- [Estudo de Mercado e Roadmap Competitivo](ESTUDO-MERCADO-ROADMAP-METADATA-STARTER.md)
