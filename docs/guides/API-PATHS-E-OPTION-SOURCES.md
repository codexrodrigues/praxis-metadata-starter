# Caminhos de API e Fontes de Opções no Host Java (`ApiPaths` e `OptionSource`)

Este guia ensina como organizar **caminhos de API compartilhados** em uma classe `final ApiPaths` no host Java e como conectá-los de forma determinística ao **`OptionSourceRegistry`** e ao **`OptionSourceRuntimeContract`** do `praxis-metadata-starter`, para que `@ApiResource`, `@UISchema(endpoint = ...)`, descritores e o runtime Angular falem exatamente o mesmo contrato — sem URLs hardcoded, sem erros de digitação silenciosos e sem quebrar as regras de expressões constantes do Java.

O foco aqui é **a convenção de autoria `ApiPaths`, o vínculo com `OptionSourceRegistry` e o gate de adoção/auditoria**. Para assuntos vizinhos, consulte os guias irmãos:

- [Options e Option-Sources](OPTIONS-ENDPOINT.md) — taxonomia completa de fontes de opções, `EntityLookupDescriptor`, filtros e recarga por IDs;
- [Implementando `OptionSourceProvider` externo](OPTION-SOURCE-PROVIDER-SPI.md) — fontes não-JPA e catálogos externos;
- [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md) — `PraxisUiOptionEnum` para opções estáticas, `UISchemaPreset.ENTITY_LOOKUP` e `SemanticMetadataReviewer`;
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md) — como `/options/filter` e `/options/by-ids` convivem com filtros e `ResourceFilterAccessScope`;
- [Adoção Corporativa de Disponibilidade](ENTERPRISE-AVAILABILITY-ADOPTION.md) — `PraxisMetadataRequestMatchers` para proteger rotas `POST` de opções no `SecurityFilterChain`.

### Como ler este guia

| Se você quer... | Vá direto para |
|---|---|
| Entender por que repetir strings de rotas em DTOs quebra `x-ui.optionSource` | [1. O problema: literais espalhados, URLs com domínio fixo e `optionSource` desconectado](#1-o-problema-literais-espalhados-urls-com-domínio-fixo-e-optionsource-desconectado) |
| Guardar os princípios antes de centralizar caminhos ou registrar fontes | [2. As quatro regras essenciais](#2-as-quatro-regras-essenciais) |
| Ver o contraste entre strings soltas e `final ApiPaths` + `OptionSourceDescriptor` validados | [3. Antes e depois: literais espalhados vs. `final ApiPaths` + contrato publicado](#3-antes-e-depois-literais-espalhados-vs-final-apipaths--contrato-publicado) |
| Entender as 3 responsabilidades, a resolução no `FilteredSchemaProjectionService` e os limites do Java | [4. Guia prático: responsabilidades, resolução de `x-ui.optionSource` e limites do Java](#4-guia-prático-responsabilidades-resolução-de-x-uioptionsource-e-limites-do-java) |
| Seguir o passo a passo de adoção e entender o auditor estático do workspace | [5. Gate de adoção e auditoria estática de constantes](#5-gate-de-adoção-e-auditoria-estática-de-constantes) |
| Decidir quando usar `ApiPaths`, enum estático, segmento local ou literal independente em teste | [6. Quando usar vs. quando não usar](#6-quando-usar-vs-quando-não-usar) |
| Revisar um PR que adiciona rotas, constantes ou fontes de opções | [7. Lista de verificação para revisão](#7-lista-de-verificação-para-revisão) |

Os termos em inglês usados neste guia estão explicados no [Glossário](#8-glossário).

---

## 1. O problema: literais espalhados, URLs com domínio fixo e `optionSource` desconectado

Imagine um sistema corporativo onde 8 DTOs diferentes (criação, atualização, resposta, filtro e comandos de transferência) precisam de um campo `departmentId` com lookup remoto para o recurso de Departamentos (`/api/organization/departments`).

Quando o host não adota uma convenção clara de caminhos e fontes de opções, quatro problemas aparecem rapidamente:

1. **Erro de digitação silencioso que desconecta `x-ui.optionSource`:** um DTO escreve `"/api/organization/department/option-sources/department/options/filter"` (no singular) enquanto o `OptionSourceDescriptor` está registrado em `"/api/organization/departments"`. O projeto compila normalmente, mas o `/schemas/filtered` não encontra o descritor no `OptionSourceRegistry` e publica o campo sem `byIdsEndpoint`, `entityLookup` nem políticas de seleção.
2. **Host, porta ou contexto vazando para dentro dos DTOs:** alguém cola `"https://api.empresa.com/api/organization/departments/..."` em `@UISchema(endpoint = ...)`, acoplando o bytecode ao ambiente de produção e quebrando homologação/preview.
3. **Tentativas que violam a JLS (Java Language Specification):** desenvolvedores tentam evitar duplicação usando `enum.getPath()`, `String.format(...)` ou builders dentro de `@UISchema(endpoint = ...)`, e esbarram no erro de compilação porque valores `String` de anotações Java exigem **expressões constantes de compilação** (JLS §9.7.1).
4. **Frontend reconstruindo rotas manualmente:** sem confiar em `x-ui.optionSource.filterEndpoint` e `byIdsEndpoint`, telas Angular começam a concatenar `"/options/by-ids"` por string — quebrando assim que uma fonte usa contrato ou prefixo customizado.

### O que muda com `final ApiPaths` + `OptionSourceRuntimeContract`

A plataforma combina uma **convenção limpa no host Java** com o **contrato publicado pelo starter**:

- No host, uma classe `final ApiPaths` (com construtor privado e constantes `public static final String` calculáveis em compilação) centraliza apenas os caminhos e chaves efetivamente reutilizados entre controllers, DTOs, filtros, comandos e registro de fontes.
- No starter, `ApiDocsController` (via `FilteredSchemaProjectionService`) resolve `@UISchema(endpoint = ...)` contra o `OptionSourceRegistry` e materializa `x-ui.optionSource` com `filterEndpoint`, `byIdsEndpoint`, `selectedReloadPolicy` e `invalidSortPolicy` diretamente a partir de `OptionSourceRuntimeContract`.
- O Angular consome `x-ui.optionSource` pronto — **jamais reconstrói caminhos no frontend**.

> Esta é uma convenção de autoria Praxis fundamentada nas restrições do Java e nos contratos existentes; Java e Spring não impõem uma classe chamada `ApiPaths`. Em hosts maiores, agrupe por domínio em classes finais aninhadas ou classes de caminhos por módulo — **nunca** crie um catálogo global de todos os produtos dentro do starter.

### De onde os caminhos saem e para onde vão

```text
final class ApiPaths (constantes de compilação no host Java)
   ├── @ApiResource(value = ApiPaths.Organization.DEPARTMENTS, resourceKey = "organization.departments")
   ├── OptionSourceDescriptor(key = DEPARTMENT_SOURCE, resourcePath = DEPARTMENTS, ...)
   │      └── OptionSourceRuntimeContract.canonical(...) → filterEndpoint + byIdsEndpoint
   └── @UISchema(preset = ENTITY_LOOKUP, endpoint = ApiPaths.Organization.DEPARTMENT_OPTIONS, ...)
          │
          ▼
ApiDocsController → FilteredSchemaProjectionService
   ├── 1º: resolve x-ui.endpoint (<resourcePath>/option-sources/<sourceKey>/options/...) no OptionSourceRegistry
   ├── 2º: fallback por campo registrado no próprio recurso (resolveByResourcePathAndField)
   └── Materializa x-ui.optionSource (filterEndpoint, byIdsEndpoint, selectedReloadPolicy, invalidSortPolicy, entityLookup)
          │
          ▼
Runtime Angular (@praxisui/dynamic-form, @praxisui/table) — consome filterEndpoint e byIdsEndpoint sem concatenar URLs
```

Por isso a regra central deste guia é:

> **Caminho compartilhado no host mora em constante de compilação (`final ApiPaths`); o transporte efetivo publicado para o frontend (`filterEndpoint` e `byIdsEndpoint`) pertence ao `OptionSourceRuntimeContract` no `/schemas/filtered`.**

---

## 2. As quatro regras essenciais

Antes de criar constantes ou vincular fontes de opções, guarde estes quatro princípios:

### Regra 1: separe implantação, caminhos do host e contrato publicado

Origem/porta/proxy pertencem à configuração de ambiente; caminhos e chaves reutilizados do host pertencem a `ApiPaths`; e `filterEndpoint`/`byIdsEndpoint`/políticas publicadas pertencem ao `OptionSourceDescriptor` / `OptionSourceRuntimeContract` do starter.

### Regra 2: use `final class` + construtor privado + expressões constantes de compilação

Para funcionar em `@ApiResource` e `@UISchema(endpoint = ...)`, cada constante precisa ser `public static final String` inicializada exclusivamente com literais, outras constantes de compilação e operador `+` (JLS §15.29). Jamais use interface de constantes, herança de controllers, `enum.getPath()`, `String.format(...)` ou `String.join(...)`.

### Regra 3: vincule fontes remotas por `@UISchema(endpoint = ...)` — e não crie endpoint para `SELECT` estático

Um `SELECT`, multi-select ou lista de valores fixos deve usar `enum implements PraxisUiOptionEnum` ou opções estáticas (veja [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md)), nunca um endpoint remoto só por causa do controle visual. Para opções remotas, use `@UISchema(endpoint = ...)` apontando para a fonte registrada no `OptionSourceRegistry` — nunca invente um atributo `@UISchema(optionSource = ...)`.

### Regra 4: valide igualdade com `runtimeContract().filterEndpoint()`, mas mantenha testes de contrato com literais independentes

No host, teste que as constantes de `ApiPaths` coincidem com `descriptor.runtimeContract().filterEndpoint()`, **mas preserve strings literais independentes nos testes de contrato HTTP**. Se um teste usar a própria constante de `ApiPaths`, uma alteração acidental na constante passará silenciosamente sem detectar quebra de compatibilidade HTTP.

---

## 3. Antes e depois: literais espalhados vs. `final ApiPaths` + contrato publicado

Compare literais repetidos em DTOs com o padrão canônico `final ApiPaths` conectado ao `OptionSourceDescriptor` e validado por `SemanticMetadataReviewer`.

### Antes (anti-padrão — URL acoplada ao ambiente, string duplicada e método inválido em anotação)

```java
// Anti-padrão ilustrativo — não acoplar host/porta em DTO nem usar chamadas de método em anotações
@UISchema(
    controlType = FieldControlType.ENTITY_LOOKUP,
    endpoint = "https://api.empresa.com/api/organization/departments/option-sources/department/options/filter"
)
private Long departmentId;

// Nem sequer compila (JLS §9.7.1 — chamada de método não é expressão constante):
// @UISchema(endpoint = OrganizationRouteEnum.DEPARTMENTS.getOptionsPath())
```

### Depois (compilável e validado contra `OptionSourceRuntimeContract` e `SemanticMetadataReviewer`)

#### 1. Centralização em `final ApiPaths`

```java
package com.example.organization.constants;

public final class ApiPaths {
    private ApiPaths() {}

    public static final String BASE = "/api";

    public static final class Organization {
        private Organization() {}

        public static final String DEPARTMENTS = BASE + "/organization/departments";
        public static final String DEPARTMENT_SOURCE = "department";
        public static final String DEPARTMENT_OPTIONS = DEPARTMENTS
                + "/option-sources/" + DEPARTMENT_SOURCE + "/options/filter";
    }
}
```

#### 2. Reuso no DTO (com semântica de negócio e governança completas)

```java
package com.example.organization.allocation;

import com.example.organization.constants.ApiPaths;
import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

public class EmployeeAllocationDTO {

    @Schema(description = "Identificador do departamento organizacional ao qual o colaborador está formalmente lotado para apuração de centro de custos e aprovações.")
    @UISchema(
            label = "Departamento",
            preset = UISchemaPreset.ENTITY_LOOKUP,
            endpoint = ApiPaths.Organization.DEPARTMENT_OPTIONS,
            order = 1
    )
    @DomainGovernance(
            preset = DomainGovernancePreset.INTERNAL_OPERATIONAL,
            reason = "Referência organizacional interna utilizada para roteamento e lotação."
    )
    private Long departmentId;

    public Long getDepartmentId() {
        return departmentId;
    }
}
```

> `UISchemaPreset.ENTITY_LOOKUP` já define `type = "number"`, `controlType = "entityLookup"`, `valueField = "id"`, `displayField = "label"` e `icon = "link"` — dispensando repetir esses atributos em cada DTO.

#### 3. Registro no `OptionSourceRegistry` com verificação de contrato

```java
package com.example.organization.allocation;

import com.example.organization.constants.ApiPaths;
import org.praxisplatform.uischema.options.EntityLookupDescriptor;
import org.praxisplatform.uischema.options.OptionSourceDescriptor;
import org.praxisplatform.uischema.options.OptionSourcePolicy;
import org.praxisplatform.uischema.options.OptionSourceRegistry;
import org.praxisplatform.uischema.options.OptionSourceType;

import java.util.List;

public final class OrganizationOptionSourceRegistration {

    public record DepartmentEntity(Long id, String code, String name) {}

    public OptionSourceDescriptor departmentDescriptor() {
        EntityLookupDescriptor lookup = EntityLookupDescriptor
                .directoryBuilder("organization.departments", "code", "name")
                .build();
        return new OptionSourceDescriptor(
                ApiPaths.Organization.DEPARTMENT_SOURCE,
                OptionSourceType.RESOURCE_ENTITY,
                ApiPaths.Organization.DEPARTMENTS,
                "departmentId",
                "department",
                "name",
                "id",
                List.of(),
                OptionSourcePolicy.defaults(),
                lookup
        );
    }

    public OptionSourceRegistry buildRegistry() {
        OptionSourceDescriptor descriptor = departmentDescriptor();
        if (!ApiPaths.Organization.DEPARTMENT_OPTIONS.equals(descriptor.runtimeContract().filterEndpoint())) {
            throw new IllegalStateException("Divergência entre ApiPaths e OptionSourceRuntimeContract.");
        }
        return OptionSourceRegistry.builder()
                .add(DepartmentEntity.class, descriptor)
                .build();
    }
}
```

### Recorte de transporte e políticas publicado em `x-ui.optionSource` (`descriptor.toMetadataMap()`)

Quando o `FilteredSchemaProjectionService` resolve `ApiPaths.Organization.DEPARTMENT_OPTIONS` contra o `OptionSourceRegistry`, ele publica o contrato abaixo em `x-ui.optionSource` (além dos subcontratos `selectionPolicy`, `capabilities`, `detail`, `display` e `filtering` produzidos por `EntityLookupDescriptor.directoryBuilder(...)`):

```json
{
  "key": "department",
  "type": "RESOURCE_ENTITY",
  "resourcePath": "/api/organization/departments",
  "filterField": "departmentId",
  "propertyPath": "department",
  "labelPropertyPath": "name",
  "valuePropertyPath": "id",
  "entityKey": "organization.departments",
  "excludeSelfField": false,
  "searchMode": "contains",
  "pageSize": 25,
  "includeIds": true,
  "cachePolicy": "none",
  "filterEndpoint": "/api/organization/departments/option-sources/department/options/filter",
  "byIdsEndpoint": "/api/organization/departments/option-sources/department/options/by-ids",
  "selectedReloadPolicy": "required",
  "invalidSortPolicy": "reject"
}
```

| Aspecto | Antes (literais espalhados / URL fixa) | Depois (`final ApiPaths` + `OptionSourceDescriptor`) |
|---|---|---|
| **Acoplamento ao ambiente** | Host/porta vazam para o bytecode do DTO | Caminho relativo puro; origem/proxy ficam na configuração de deploy |
| **Consistência entre controller, DTO e descritor** | Erro de digitação em um DTO desliga `x-ui.optionSource` silenciosamente | Mesmas constantes (`DEPARTMENTS`, `DEPARTMENT_SOURCE`, `DEPARTMENT_OPTIONS`) + prova contra `runtimeContract()` |
| **Compilação Java (JLS §9.7.1)** | Métodos/builders falham ao compilar em anotações | Constantes `public static final String` com `+` compilam em qualquer anotação |
| **Consumo pelo Angular** | Frontend tenta deduzir `/options/by-ids` por string | Runtime lê `filterEndpoint` e `byIdsEndpoint` publicados em `x-ui.optionSource` |

---

## 4. Guia prático: responsabilidades, resolução de `x-ui.optionSource` e limites do Java

### 4.1 Separe estritamente três responsabilidades

| Responsabilidade | Dono e regra |
|---|---|
| **Endereço de implantação** | Configuração de ambiente: origem, porta, proxy e context path. Nunca colocar `https://host:porta` em DTOs. |
| **Caminho e chave da fonte no host** | `ApiPaths`: base de recurso, chave de option-source e constantes de endpoints efetivamente reutilizados. `resourceKey` (ex.: `"organization.departments"`) é identidade semântica, **não** URL. |
| **Semântica e transporte publicados** | `OptionSourceDescriptor` / `OptionSourceRuntimeContract` no `praxis-metadata-starter`. O Angular consome `x-ui.optionSource.filterEndpoint` e `byIdsEndpoint` sem reconstruir caminhos. |

`ApiPaths` organiza constantes, mas **não substitui** o `OptionSourceDescriptor`, a política de seleção (`EntityLookupDescriptor`), a recarga por IDs (`/options/by-ids`), as dependências entre filtros (`dependsOn` / `dependencyFilterMap`) nem a autorização no backend.

### 4.2 Como `ApiDocsController` e `FilteredSchemaProjectionService` resolvem `x-ui.optionSource`

Ao gerar `/schemas/filtered`, o `ApiDocsController` delega ao `FilteredSchemaProjectionService` (`resolveFieldOptionSource`), que procura o `OptionSourceDescriptor` em duas etapas ordenadas:

1. **Vínculo explícito por `@UISchema.endpoint` (prioridade 1):** `parseOptionSourceEndpoint(...)` exige o padrão `<resourcePath>/option-sources/<sourceKey>/options/...` (ignorando query string e `#fragment`) e consulta `OptionSourceRegistry.resolveByResourcePathAndKey(resourcePath, sourceKey)`. Note que `OptionSourceRuntimeContract.canonical(...)` exige `sourceKey` *URL-safe* no padrão `[A-Za-z0-9][A-Za-z0-9._-]*`. Se um DTO apontar apenas para `/{resource}/options/filter` (sem `/option-sources/<sourceKey>/`), esse parser retorna `null` e cai no passo 2 — por isso lookups *cross-resource* devem sempre usar o caminho completo com `/option-sources/<sourceKey>/options/filter`.
2. **Fallback por campo no próprio recurso (prioridade 2):** se `x-ui.endpoint` não estiver presente ou não contiver `/option-sources/<sourceKey>/options/...`, consulta `OptionSourceRegistry.resolveByResourcePathAndField(basePath, fieldName)` no recurso atual.
3. **Precedência autoritativa e sanitização:** `descriptor.toMetadataMap()` prevalece como base autoritativa de `x-ui.optionSource` (eventuais metadados pré-existentes só preenchem chaves públicas ausentes via `mergeMissingPublicOptionSourceMetadata`), e toda a saída passa pela allowlist de `sanitizeOptionSourceMetadata(...)`.

Por isso:
- **Não invente `@UISchema(optionSource = ...)`** — o ponto de vinculação canônico no DTO é `@UISchema(endpoint = ...)`.
- **Não remova o `endpoint`** supondo que o nome da propriedade sempre basta para referências entre recursos diferentes; confirme a resolução efetiva em `/schemas/filtered` antes de migrar.
- **Lembre o contrato de `OptionDTO<ID>(ID id, String label, Map<String, Object> extra)`:** os endpoints `/options/filter` e `/options/by-ids` devolvem essa projeção leve (`id`/`label`/`extra`). Atributos adicionais de exibição pertencem ao contrato rico de `EntityLookupDescriptor` (veja [Options e Option-Sources](OPTIONS-ENDPOINT.md)), e não a uma suposição de que o endpoint retorna o `ResponseDTO` inteiro.

> **Atenção para `RESOURCE_ENTITY`:** em recursos reais de produção, registre o `EntityLookupDescriptor` completo no `OptionSourceDescriptor` (proibido deixar subcontratos obrigatórios `null` — o `SemanticMetadataReviewer.reviewOptionSourceRegistry(...)` audita esses subcontratos, como detalhado em [Options e Option-Sources](OPTIONS-ENDPOINT.md)).

### 4.3 Limites de compilação Java e boas práticas de manutenção

- **Somente expressões constantes de compilação:** não use interface de constantes (*constant interface anti-pattern*), herança de controllers, `enum.getPath()`, `String.format(...)`, `String.join(...)` ou builders em valores de anotações. Uma classe `final` sozinha não basta: o inicializador da `String` precisa ser uma expressão constante (JLS §15.29).
- **Placeholders de configuração (`${...}`):** embora suportados em mappings do Spring MVC, eles não provam interpolação em `@UISchema.endpoint` nem em descritores; não os adote como substituto geral de `ApiPaths` sem prova ponta a ponta de toda a cadeia.
- **HATEOAS em runtime vs. anotações em compilação:** métodos auxiliares de montagem de links HATEOAS continuam apropriados em runtime, mas nunca podem fornecer o valor de uma anotação Java.
- **Segmentos locais e matchers de segurança:** um segmento exclusivo de um único método (como `/{id}/summary`) pode ficar no controller quando não é repetido; se surgir referência externa ao mesmo path, promova-o para `ApiPaths`. Matchers de segurança (`PraxisMetadataRequestMatchers`) são **padrões de rota**, não endpoints — reutilize o prefixo base sem distorcer o padrão.
- **Não inflar `ApiPaths` com rotas herdadas sem uso:** não copie todos os endpoints herdados do starter em constantes ociosas; mantenha apenas as constantes efetivamente usadas em anotações e registros, validando igualdade contra `descriptor.runtimeContract().filterEndpoint()`.
- **Bytecode e compatibilidade HTTP:** constantes `static final String` são incorporadas (*inlined*) no bytecode dos consumidores em tempo de compilação (JLS §13.1). Alterar uma rota exige recompilar o host e avaliar impacto de compatibilidade HTTP, documentação, integrações e artefatos publicados — centralizar **não** torna renomear uma rota automaticamente retrocompatível. Nunca distribua um JAR compartilhado de constantes entre todos os hosts nem crie acoplamento do frontend a constantes Java.

---

## 5. Gate de adoção e auditoria estática de constantes

Ao extrair ou evoluir `ApiPaths` e fontes de opções em um host Java, siga estes 6 passos:

1. **Inventarie literais em `src/main/java`:** inclua DTOs herdados, filtros, comandos, controllers, registry de option-sources, surfaces, links HATEOAS e matchers de segurança.
2. **Extraia sem mudar o contrato HTTP:** em uma refatoração pura, preserve exatamente cada string e registre a correspondência *literal → constante*, sem renomear rotas no mesmo corte.
3. **Valide compilação, `runtimeContract()` e testes literais independentes:** comprove que cada `endpoint` de DTO corresponde exatamente a `descriptor.runtimeContract().filterEndpoint()` e ao mapping real do controller, mantendo strings literais independentes nos testes de contrato HTTP para pegar regressões de rota.
4. **Prove por HTTP quando alterar endereço ou comportamento:** valide `/schemas/filtered`, `POST .../options/filter` e `POST .../options/by-ids` com dependências (`dependsOn`), filtros e `ResourceFilterAccessScope` reais. Teste local de anotações não substitui prova HTTP nem validação visual.
5. **Atualize exemplos e testes de contrato do recurso:** constantes corretas sem cobertura de teste no host não evitam regressões de roteamento em novos recursos.
6. **Valide contra a coordenada real do starter consumida no projeto:** ao criar ou alterar fontes de opções no host, compile e valide os descritores contra a versão efetiva do starter, garantindo que `filterEndpoint` e `byIdsEndpoint` publicados em `/schemas/filtered` batem exatamente com as rotas expostas pelo controller.

### Limites e garantias do auditor estático do workspace

Quando o host passa pelo auditor estático do workspace (que analisa fontes com `--metadata-sources`, diretório ou `sources.jar`, registrando um SHA-256 do universo de fontes no relatório):

- **O que o auditor resolve automaticamente:** literais `String`, concatenação (`+`) e referências qualificadas como `ApiPaths.Domain.OPTIONS` com imports explícitos. Ele transporta o **tipo declarante exato** de cada campo, preserva seus imports e percorre superclasses/interfaces (incluindo interfaces vazias ou com membros, hierarquias genéricas, diamantes e classes aninhadas, sem lista hardcoded de projetos ou interfaces) para comprovar ausência de sombreamento de membro (referências em annotations ou corpos de métodos não contam como declarações de membros).
- **O que permanece não comprovado (sem aprovação por aproximação):** referências simples via `import static`, chamadas de método, fonte ausente, ciclos, tipos duplicados, *binding* ambíguo, possível sombreamento, membros herdados conflitantes (o resolvedor não arbitra acessibilidade/precedência entre eles), arquivos com múltiplos tipos quando o chamador não tem tipo exato, *unicode escapes* e *text blocks* fora da gramática suportada.
- **Diagnóstico rigoroso:** o auditor distingue **falta de comprovação** de **endpoint literal inválido**. Nenhum desses limites autoriza dispensar o gate — o teste Java do host continua obrigatório para comprovar os valores compilados.

---

## 6. Quando usar vs. quando não usar

| Cenário no host Java | O que usar | Por quê |
|---|---|---|
| Caminho ou chave de option-source reutilizado entre controller, DTOs, FilterDTO e registry | **`final ApiPaths` (`public static final String`)** | Expressão constante de compilação (JLS §9.7.1) que elimina erros de digitação sem acoplar host/porta |
| Campo de seleção com poucos valores fixos de domínio (`DRAFT`, `ACTIVE`, `SUSPENDED`) | **`enum implements PraxisUiOptionEnum`** | Evita criar endpoint remoto desnecessário apenas por causa do controle visual `SELECT` |
| Segmento local exclusivo de um único handler do controller (ex.: `/{id}/summary`) | **Literal local no método do controller** | Evita poluir `ApiPaths` com constantes de uso único (promova se surgir referência externa) |
| Descoberta de URLs de lookup pelo frontend Angular | **`x-ui.optionSource.filterEndpoint` e `byIdsEndpoint`** | O runtime Angular consome o `OptionSourceRuntimeContract` publicado em `/schemas/filtered` sem reconstruir paths |
| Asserção de rota em teste de contrato HTTP (`MockMvc` / `WebTestClient`) | **String literal independente no teste** | Detecta mudanças acidentais na constante `ApiPaths` que quebrariam clientes externos |

---

## 7. Lista de verificação para revisão

Antes de aprovar um PR que cria ou altera `ApiPaths` ou fontes de opções:

1. `ApiPaths` é uma classe `final` com construtor privado (e classes aninhadas `final` por domínio, quando aplicável), usando apenas constantes `public static final String` sem chamadas de método?
2. Nenhum DTO ou constante contém origem de implantação (`https://host:porta`)?
3. Todo `@UISchema(endpoint = ...)` de lookup remoto aponta para a constante exata correspondente a `descriptor.runtimeContract().filterEndpoint()`?
4. Nenhum `SELECT` estático criou endpoint remoto desnecessariamente (usando `PraxisUiOptionEnum` quando apropriado)?
5. Os testes de contrato HTTP mantêm caminhos literais independentes para detectar alterações acidentais de rota?
6. `SemanticMetadataReviewer.reviewOptionSourceRegistry(registry)` e a inspeção de `/schemas/filtered` confirmam `x-ui.optionSource` completo (`filterEndpoint`, `byIdsEndpoint`, `entityLookup`, `filtering`)?

### O que o compilador e o starter garantem automaticamente vs. o que depende de revisão humana

| Garantido automaticamente pelo compilador / starter | Depende de revisão humana |
|---|---|
| Rejeição em compilação de chamadas de método em anotações (JLS §9.7.1), validação de `sourceKey` *URL-safe* (`[A-Za-z0-9][A-Za-z0-9._-]*`), geração determinística de `filterEndpoint`/`byIdsEndpoint` em `OptionSourceRuntimeContract.canonical(...)`, resolução ordenada em `FilteredSchemaProjectionService` e auditoria de subcontratos em `SemanticMetadataReviewer.reviewOptionSourceRegistry(...)`. | Organizar `ApiPaths` sem criar JAR global nem inflar com rotas ociosas, manter testes de contrato HTTP com literais independentes, avaliar impacto de breaking change antes de renomear qualquer constante e provar `/schemas/filtered`, `filter` e `by-ids` por HTTP real no host. |

---

## 8. Glossário

| Termo | Significado neste guia |
|---|---|
| **`ApiPaths`** | Convenção de classe `final` no host Java com constantes `public static final String` calculáveis em compilação para caminhos e chaves compartilhados |
| **Expressão constante de compilação** | Expressão formada apenas por literais, constantes `static final` e `+` (JLS §15.29), exigida pelo Java em atributos `String` de anotações (JLS §9.7.1) |
| **`OptionSourceRegistry`** | Registro canônico no backend que associa recursos e chaves de option-source aos seus `OptionSourceDescriptor` |
| **`OptionSourceRuntimeContract`** | Subcontrato publicado em `x-ui.optionSource` com `filterEndpoint`, `byIdsEndpoint`, `selectedReloadPolicy` e `invalidSortPolicy` |
| **`OptionDTO<ID>`** | Projeção leve canônica (`id`, `label`, `extra`) retornada pelos endpoints `/options/filter` e `/options/by-ids` |
| **`resourceKey`** | Identidade semântica estável do recurso (ex.: `"organization.departments"`), distinta da URL HTTP (`resourcePath`) |

---

## Fundamentos consultados e fontes internas

- [Java Language Specification 21, §9.7.1](https://docs.oracle.com/javase/specs/jls/se21/html/jls-9.html#jls-9.7.1): valores de anotações `String` exigem expressões constantes de compilação.
- [JLS §15.29](https://docs.oracle.com/javase/specs/jls/se21/html/jls-15.html#jls-15.29): composição de expressões constantes com literais, referências constantes e `+`.
- [JLS §13.1](https://docs.oracle.com/javase/specs/jls/se21/html/jls-13.html#jls-13.1): referências a constantes *inlined* em tempo de compilação.
- [Spring MVC — Mapping Requests](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-controller/ann-requestmapping.html): composição entre mapping de classe e método, placeholders e expressões nos mappings.
- [OpenAPI — API Endpoints](https://learn.openapis.org/specification/paths.html): separação entre caminhos e endereço do servidor (a resolução de `x-ui.optionSource` permanece responsabilidade do runtime Praxis).

Fontes internas do starter (`src/main/java/org/praxisplatform/uischema/`): `annotation/ApiResource.java`, `extension/annotation/UISchema.java`, `controller/docs/ApiDocsController.java`, `schema/FilteredSchemaProjectionService.java`, `dto/OptionDTO.java`, `options/OptionSourceDescriptor.java`, `options/OptionSourceRuntimeContract.java` e `options/OptionSourceRegistry.java`. O `praxis-api-quickstart` demonstra `constants/ApiPaths.java` agrupado por domínio como referência de autoria (não uma dependência obrigatória de novos hosts).

---

## Relação com os demais guias

- [Options e Option-Sources](OPTIONS-ENDPOINT.md)
- [Implementando `OptionSourceProvider` externo](OPTION-SOURCE-PROVIDER-SPI.md)
- [Autoria de Metadados Semânticos](SEMANTIC-METADATA-AUTHORING.md)
- [Filtros e Paginação](FILTROS-E-PAGINACAO.md)
- [Adoção Corporativa de Disponibilidade](ENTERPRISE-AVAILABILITY-ADOPTION.md)
- [Conceito: Modelo Semântico de Recursos](../concepts/semantic-resource-model.md)
