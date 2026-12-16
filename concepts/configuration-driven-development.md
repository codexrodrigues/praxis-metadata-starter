# Configuration-driven Development & Clean Core

## Definição

**Configuration-driven Development** permite adaptar comportamento, formulários, layouts, extensões de schema e regras operacionais por ambiente, tenant ou usuário através de configurações governadas e versionadas, **sem fork de código-fonte nem recompilação do domínio base**.

Na **Praxis Platform**, esse princípio sustenta o modelo ***Clean Core***: o código Java publica uma base semântica universal e estável, enquanto variações por cliente, tenant, unidade organizacional ou preferência individual se sobrepõem em camadas auditáveis com concorrência otimista (`ETag`) e aprovação humana.

---

## Modelo em 5 Camadas: Código Canônico vs Configuração Governada

```mermaid
flowchart TB
    L1["1. Contrato Canônico em Código (praxis-metadata-starter)\n@ApiResource, DTOs, @UISchema, @DomainGovernance, propriedades praxis.*"] --> L2["2. Extensibilidade de Esquema por Tenant (@CustomFields)\nCampos JSONB dinâmicos + validação JSON Logic + filtro e exportação"]
    L2 --> L3["3. Baseline Clean Core + Overlay de Tenant (praxis-config-starter + praxis-policy-studio)\nRegras BUSINESS (praxis-rules-engine) e políticas AUTHORIZATION (OPA Rego v1)\nSnapshots imutáveis com fluxo maker-checker 4-olhos"]
    L3 --> L4["4. Personalização de UI e Preferências Pessoais (ui_user_config + Page Builder)\nLayouts por tenant/ambiente/usuário com ETag forte e lock de widgets"]
    L4 --> L5["5. Contexto Corporativo e Multi-Realm (/api/praxis/runtime/**)\nTenantRealmContext, @ContextScopeBinding, ai_registry e api_metadata"]
```

| Camada | Módulo Canônico | O Que Governa | Garantia Arquitetural |
| --- | --- | --- | --- |
| **1. Contrato Base do Recurso** | `praxis-metadata-starter` | Recursos (`@ApiResource`), DTOs, `x-ui`, `/schemas/filtered`, `/schemas/domain`, `@UiSurface`, `@WorkflowAction`, `capabilities` e `praxis.*`. | O host Spring Boot funciona imediatamente sem banco de configuração obrigatório. |
| **2. Campos Dinâmicos por Tenant** | `praxis-metadata-starter` (`@CustomFields`) | Propriedades JSONB definidas por tenant (`CustomFieldDefinitionProvider`), projetadas no container `customFields` em `/schemas/filtered` e filtráveis em consulta. | Zero alteração de DDL a cada novo atributo específico de cliente. |
| **3. Regras & Políticas *Clean Core*** | `praxis-config-starter` + `praxis-policy-studio` | Baseline oficial de produto preservado + overlays por tenant/unidade para regras (`decisionKind = BUSINESS`) e autorização (`decisionKind = AUTHORIZATION`), aprovados em **4-olhos** e reconciliados para `praxis-rules-engine` e OPA. | Customizações normativas sem ramificar código Java ou Rego no repositório principal. |
| **4. Layout & Preferências de UI** | `praxis-config-starter` (`ui_user_config`) + `@praxisui/page-builder` | Configurações JSON por tenant/ambiente/usuário com `ETag` forte, precedência de layout (`[layoutMode]` > `[formLayout]` > `FormConfig.layout` > `x-ui.formLayout`) e preferências pessoais isoladas do usuário. | Sobrepõe apresentação sem corromper o contrato estrutural nem permitir escalação de escopo. |
| **5. Contexto Corporativo & Catálogo de IA** | `praxis-config-starter` + `multitenancy` | `/api/praxis/runtime/{context,tenants,navigation}`, `@ContextScopeBinding`, `ai_registry` (manifestos de autoria) e `api_metadata` (RAG). | Mantém `resourceKey` semântico desacoplado de `resourcePath` e isola sessões multi-tenant/multi-realm. |

---

## Fronteira Estrita entre os Starters

1. **Autonomia de partida:** qualquer serviço Spring Boot com `praxis-metadata-starter` sobe e publica todos os contratos sem exigir `praxis-config-starter`.
2. **Fonte única da verdade por responsabilidade:** `praxis-metadata-starter` é autoritativo para estrutura de recurso, `x-ui`, `/schemas/filtered` e `capabilities`; `praxis-config-starter` é autoritativo para persistência de configuração, PAP 4-olhos, `ai_registry`, `api_metadata` e orquestração de autoria.
3. **Sem estado implícito:** overrides de layout ou regra aprovada no PAP nunca alteram silenciosamente o `X-Schema-Hash` estrutural sem trilha explícita de revisão.

---

## Referências Cruzadas

- [Visão Arquitetural](../architecture-overview.md)
- [Governança de Domínio, Linhagem e Autorização Zero-Blueprint](domain-governance-lineage-and-authz.md)
- [Motores de Regras, Especificações JPA e Determinações Reativas](rules-engines-and-specifications.md)
- [Campos Customizados por Tenant e Fatos de Domínio](../spec/custom-fields-and-resource-facts.md)
- [Referências públicas: The Twelve-Factor App — Config](https://12factor.net/config) · [Spring Boot Externalized Configuration](https://docs.spring.io/spring-boot/reference/features/external-config.html)
