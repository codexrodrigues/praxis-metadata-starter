# Metadata-driven & Backend-agnostic (Padrões Abertos e Zero Vendor Lock-in)

## Definição

Uma arquitetura **Metadata-driven & Backend-agnostic** desacopla a implementação interna do servidor (banco relacional, ORM, framework web ou linguagem) de seus consumidores visuais e automatizados por meio de contratos declarativos sobre padrões abertos. Na **Praxis Platform**, recursos, regras, ações, dados e políticas são descritos uma vez e operados uniformemente por **interfaces tradicionais, interfaces generativas, agentes de IA e integrações**, sem *vendor lock-in* de frontend, de provedor de nuvem ou de modelo de IA.

---

## Pilha de Padrões Abertos de Borda

Todo contrato publicado na borda HTTP da plataforma apoia-se em especificações abertas e auditáveis — nunca em protocolos binários proprietários nem DSLs fechadas:

| Camada | Padrão Aberto Utilizado | Como Garante Independência na Praxis |
| --- | --- | --- |
| **Estrutura & Contratos de UI** | **OpenAPI 3.0** + **JSON Schema Draft 2020-12** | `/schemas/filtered`, `/schemas/catalog` e os 6 schemas normativos empacotados (`x-ui-field`, `x-ui-resource`, `x-ui-operation`, `x-ui-chart`, `x-ui-analytics`, `bulk-protocol`) permitem validar e consumir contratos em qualquer linguagem. |
| **Regras & Condicionais** | **JSON Logic** | Um único dialeto serializável em JSON é validado e executado tanto em TypeScript (`@praxisui/core`) quanto em Java 21 puro (`praxis-rules-engine`). |
| **Transporte, Cache & Concorrência** | **HTTP RFC 9110** (`ETag`, `If-Match`, `If-None-Match`, `Vary`) + `Idempotency-Key` ([Internet-Draft do IETF](https://datatracker.ietf.org/doc/draft-ietf-httpapi-idempotency-key-header/)) + **RFC 9457** (`ProblemDetail`, sucessora da RFC 7807) + **HATEOAS** (`_links`) | Clientes HTTP genéricos, gateways, `@praxisui/*` e agentes tratam concorrência otimista, revalidação e erros estruturados por padrão web. |
| **Autorização & Políticas** | **OPA Rego v1** (`praxis-authz-opa`) | Políticas de acesso, escopo de dados e mascaramento compilam para *bundles* OPA abertos e verificáveis fora do código de negócio. |
| **Agentes & UI Generativa** | **MCP (Model Context Protocol)** + **A2UI v1.0** (`praxis-config-starter`) | Ferramentas e superfícies generativas são expostas via protocolos abertos, compatíveis com provedores de IA intercambiáveis. |
| **Inteligência Estatística Poliglota** | **`praxis.intelligence/v1`** (HTTP + `ndjson+gzip` + 11 JSON Schemas) | Integra o runtime JVM ao sidecar Python *stateless* (`Polars`/`NumPy`/`SciPy`/`Statsmodels`) sem dependência de Arrow, Netty ou protocolo proprietário. |

---

## Operações Canônicas Padronizadas (Independência de Consumidor e Provedor)

- **Independência no consumidor:** `@praxisui/*` (Angular), o `/praxis/cockpit` (JavaScript puro), `praxis-config-starter` (agentes MCP/A2UI), ou clientes React/Vue/mobile/CLI operam qualquer recurso novo sem acoplamento a classes Java através de convenções fixas:
  - Consulta, busca e localização: `GET /{id}`, `POST /filter`, `POST /filter/cursor`, `POST /locate`
  - Lookups governados: `POST /option-sources/{sourceKey}/options/filter`, `GET|POST .../options/by-ids`
  - Descoberta e capacidades: `/schemas/{filtered,catalog,domain,surfaces,actions}` e `/{resource}/capabilities`
  - Ciclo de vida, lote e exportação: `PATCH /{id}/{intent}`, `POST /{id}/actions/{actionKey}`, `POST /{id}/duplicate-draft`, protocolo Bulk em 9 rotas e `POST /export`
  - Analytics e inteligência: `POST /stats/{group-by,timeseries,distribution,comparison}`, `GET|POST /stats/recipes` e endpoints *opt-in* `/stats/{inference,anomalies,simulation,counterfactual}`
- **Independência no provedor:** embora `AbstractBaseResourceService` forneça implementação pronta sobre Spring Data JPA, o contrato de `BaseResourceService`, `DuplicateDraftResourceService` e `OptionSourceProvider` permite adaptar serviços não-JPA, legados ou externos mantendo exatamente a mesma borda HTTP/OpenAPI.

---

## Referências Cruzadas

- [Visão Geral do Ecossistema Praxis Platform](../overview/PRAXIS-PLATFORM-ECOSYSTEM.md)
- [Visão Arquitetural](../architecture-overview.md)
- [Ontologia de Domínio e Arquitetura AI-Native](ai-native-domain-ontology-and-grounding.md)
- [Conformidade da Especificação (`CONFORMANCE`)](../spec/CONFORMANCE.md)
- [Análise de Viabilidade: Backend Praxis em Node.js (Borda vs. Runtime Completo)](../technical/ANALISE-VIABILIDADE-BACKEND-NODE.md)
- [Referências públicas: OpenAPI Initiative](https://www.openapis.org/) · [Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html)
