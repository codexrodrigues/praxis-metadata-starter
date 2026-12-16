# Operações em Lote Governadas (Protocolo em 2 Fases e 3 Modos)

## Por Que Operações Coletivas Exigem Protocolo Próprio

Em sistemas corporativos convencionais, alterações em massa costumam ser implementadas de duas formas frágeis: laços de `PUT` disparados pelo frontend sem atomicidade nem prévia de impacto, ou scripts/endpoints opacos que gravam direto sem validar versão concorrente, escopo de linha ou autoridade por registro.

Na **Praxis Platform**, operações em lote seguem um **protocolo declarativo em 2 fases e 3 modos canônicos (`BulkMode`)**, publicado automaticamente para o runtime `@praxisui/*`, para `/praxis/cockpit` e para orquestradores, sem exigir código ad hoc por tela.

---

## 1. Os 3 Modos Canônicos (`BulkMode`)

| Modo (`BulkMode`) | Quando Usar | Como Funciona no Contrato |
| --- | --- | --- |
| **`UNIFORM_UPDATE`** | Padronizar o mesmo conjunto de valores em dezenas ou milhares de registros (ex.: alterar departamento, turno, centro de custo, gestor ou parâmetro operacional). | Os campos elegíveis são marcados com `@BulkEditable` no DTO. A coorte pode ser selecionada explicitamente (`EXPLICIT`) ou por critério de filtro (`QUERY` via `FilterDTO`). |
| **`PER_ITEM_UPDATE`** | Editar valores **distintos por registro** dentro de uma mesma revisão em grade/planilha (ex.: ajustar e-mails, telefones, limites individuais, códigos externos ou datas específicas de vários itens na mesma confirmação). | Cada item da proposta transporta seu próprio patch tipado (incluindo suporte a `allowClear` quando o campo declara `@Schema(nullable = true)`). |
| **`DOMAIN_COMMAND`** | Executar atos coletivos de negócio que mudam estado ou disparam efeitos transacionais de domínio (ex.: aprovar pedidos em lote, suspender itens, realocar unidades). | Combina `@WorkflowAction(scope = ActionScope.COLLECTION)` com `@BulkOperation(mode = BulkMode.DOMAIN_COMMAND, evaluationOperationId = ...)`, suportando execução por item ou atômica. |

Para proteger atributos sensíveis ou exclusivos de workflow contra mutação em lote, o controller declara `@BulkResourceOperations(protectedUpdateFields = {...})` — nunca listando um campo que já possua `@BulkEditable` (conflito bloqueado estaticamente).

---

## 2. O Protocolo em 2 Fases (`evaluation → proposal → confirm → execution / results`)

`AbstractBulkGovernedResourceController` publica **9 rotas canônicas** para cobrir avaliação não mutante, consulta paginada de propostas, confirmação idempotente, acompanhamento de execução e cancelamento:

```mermaid
sequenceDiagram
    participant UI as "UI / Cliente (@praxisui/*)"
    participant Ctrl as "AbstractBulkGovernedResourceController"
    participant Engine as "JpaResourceBulkEngine + BulkAuthorizationGuard"
    participant Store as "Proposal & Execution Store (Locks / Fencing)"

    UI->>Ctrl: "1. POST /bulk/update/evaluation (ou /bulk/update-items/evaluation)"
    Ctrl->>Engine: "Avalia sob REPEATABLE_READ + guarda de escopo pré-carga"
    Engine->>Store: "Congela coorte, calcula preview (mascarado) e intentionFingerprint"
    Ctrl-->>UI: "200 OK: proposalId + resumo (sem persistir domínio)"
    UI->>Ctrl: "1b. GET /bulk/proposals/{proposalId}[/results] (preview paginado)"
    UI->>Ctrl: "2. POST /bulk/update (ou /bulk/update-items) + Idempotency-Key"
    Ctrl->>Engine: "Revalida domínio, authorizeItemExecution, proposalGuardAttributes e If-Match"
    Engine->>Store: "Grava recibo durável e executa item a item (ou atômico) com lock"
    Ctrl-->>UI: "200 OK: BulkExecution (síncrona ou execução durável)"
    UI->>Ctrl: "3. GET /bulk/executions/{executionId}[/results] ou POST .../cancel"
```

| Etapa do Protocolo | Rota Canônica sob `/{resource}` | Papel |
| --- | --- | --- |
| **Avaliação Uniforme** | `POST /bulk/update/evaluation` | Avalia alterações uniformes (`EXPLICIT` ou `QUERY`) sem alterar o domínio. |
| **Confirmação Uniforme** | `POST /bulk/update` *(header `Idempotency-Key`)* | Confirma a proposta uniforme retida com revalidação item a item. |
| **Avaliação por Item** | `POST /bulk/update-items/evaluation` | Avalia patches individuais distintos por registro selecionado. |
| **Confirmação por Item** | `POST /bulk/update-items` *(header `Idempotency-Key`)* | Confirma a proposta por item com lock, versão e recibo durável. |
| **Leitura da Proposta** | `GET /bulk/proposals/{proposalId}` | Retorna o resumo autorizado da proposta gerada. |
| **Itens da Proposta** | `GET /bulk/proposals/{proposalId}/results` | Lista o preview paginado por cursor AEAD (`size`, `after`). |
| **Status da Execução** | `GET /bulk/executions/{executionId}` | Consulta o estado agregado de uma execução em lote. |
| **Recibos da Execução** | `GET /bulk/executions/{executionId}/results` | Lista recibos por item paginados por cursor AEAD sob autorização atual. |
| **Cancelamento** | `POST /bulk/executions/{executionId}/cancel` | Solicita cancelamento terminal governado após autorização do alvo. |

### Garantias Estruturais do Protocolo
- **Prévia não mutante em `REPEATABLE_READ`:** na Fase 1 (`evaluation → proposal`), `JpaResourceBulkEngine` aplica a guarda de escopo (`ResourceFilterAccessScope` / `BulkAuthorizationGuard`) antes de carregar versões correntes, descarta mutações acidentais de avaliação e gera um preview paginado respeitando mascaramento LGPD e `attributeId` canônico.
- **Coorte congelada (`QUERY`) e proteção multi-réplica:** seleções por filtro congelam a população exata na avaliação (inclusive para checagem de versões correntes e exclusões); `proposalGuardAttributes` e `authorizeItemExecution` validam integridade entre avaliação e confirmação mesmo entre múltiplas réplicas.
- **Idempotência e isolamento de falhas na confirmação:** a Fase 2 exige `Idempotency-Key`, lock pessimista/versão por item e *fencing* por unidade. Falhas funcionais (`CONFLICT`, `INVALID`, `DENIED`) revertem apenas o item afetado e registram o motivo sem abortar os itens válidos seguintes.
- **Read model seguro e cancelamento:** resultados paginados usam cursores autenticados (AEAD) e permanecem sujeitos à autorização atual do leitor; execuções em andamento suportam cancelamento terminal governado.

---

## 3. Lifecycle Governado de Publicação OpenAPI

Quando o host habilita o módulo opcional de lifecycle (`BulkOperationLifecycleAutoConfiguration`), propostas pendentes são protegidas por **fotografia imutável de OpenAPI** (`BulkOpenApiGuardMode.GLOBAL_STRICT` ou `BULK_SCOPED`, administrado via `BulkPublicationAdminController`), garantindo que alterações de contrato durante uma janela de lote não corrompam silenciosamente propostas já avaliadas.

---

## Referências Cruzadas

- [Motor Declarativo de Operações em Lote (Bulk SDK)](../guides/BULK-DECLARATIVE-RESOURCE-ENGINE.md)
- [Guia de Composição de Lote (`BULK-COMPOSITION-GUIDE`)](../technical/BULK-COMPOSITION-GUIDE.md)
- [Modelo Semântico de Recursos](semantic-resource-model.md)
- [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](domain-governance-lineage-and-authz.md)
- Especificações: [Protocolo de Entrada](../spec/BULK-PROTOCOL-INPUT.md) · [Propostas e Resultados](../spec/BULK-PROTOCOL-RESULTS.md) · [Lifecycle Governado](../spec/BULK-OPERATION-LIFECYCLE.md)
