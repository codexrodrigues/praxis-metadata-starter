# Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário

> **Relação com os demais guias:** o [Guia 01](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md) e o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md) ensinam a construir recursos canônicos com formulários metadata-driven. O [Guia 07](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md) ensina a sobrescrever `create` e `update` com `operationId` estável. Este **Guia 08** ensina, na prática e com código compilável, como usar **Determinações Reativas (`@ReactiveDetermination`)** para consultas de CEP, preenchimento automático de campos relacionados, prévias de cálculo e fórmulas encadeadas executadas no servidor — **sem escrever JavaScript ou TypeScript ad hoc no frontend**.

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Entender o que são Determinações Reativas e quando NÃO usá-las | [O que são Determinações Reativas (e o que NÃO são)](#o-que-são-determinações-reativas-e-o-que-não-são) |
| Ver o fluxo completo do backend até o `x-ui.reactiveDeterminations` | [Como o contrato funciona ponta a ponta](#como-o-contrato-funciona-ponta-a-ponta) |
| Implementar uma consulta de CEP com preenchimento automático (modo *zero-boilerplate*) | [Exemplo 1 — Consulta de CEP (zero-boilerplate)](#exemplo-1--consulta-de-cep-zero-boilerplate) |
| Implementar fórmulas com bindings explícitos, prévia somente leitura, `PATCH` e encadeamento DAG | [Exemplo 2 — Fórmula salarial, encadeamento DAG e escopo `PATCH`/`EDIT`](#exemplo-2--fórmula-salarial-encadeamento-dag-e-escopo-patchedit) |
| Compartilhar um único endpoint entre `CREATE` (sem `/id`) e `EDIT` (com `/id`) ou registrar via SPI | [Modo programático com `ReactiveDeterminationDefinitionProvider`](#modo-programático-com-reactivedeterminationdefinitionprovider) |
| Entender como `@praxisui/dynamic-form`, `@praxisui/crud` e `@praxisui/stepper` consomem automaticamente | [Execução automática no frontend Angular (`@praxisui/*`)](#execução-automática-no-frontend-angular-praxisui) |
| Evitar rejeições do `ReactiveDeterminationMetadataCompiler` e do `SemanticMetadataReviewer` | [Regras fail-closed e armadilhas reais](#regras-fail-closed-e-armadilhas-reais) |
| Copiar o prompt pronto para IA e o checklist de verificação | [Prompt recomendado para IA e checklist](#prompt-recomendado-para-ia-e-checklist) |

---

## O que são Determinações Reativas (e o que NÃO são)

Em aplicações corporativas, é muito comum que o preenchimento de um campo do formulário precise derivar outros campos **antes do usuário clicar em Salvar** — por exemplo:

- digitar um **CEP** e preencher automaticamente **logradouro, bairro, cidade e UF** a partir de um diretório postal oficial;
- escolher um **cargo** ou informar **salário bruto e descontos** e exibir imediatamente o **salário líquido previsto**, a **alíquota efetiva** e a **data prevista de pagamento**;
- alterar a **competência** ou o **colaborador** e projetar valores derivados conforme regras fiscais, tabelas vigentes ou snapshots governados no backend.

Na Praxis Platform, esse comportamento é modelado como uma **Determinação Reativa** (*Reactive Determination*): uma operação **`POST` determinística, idempotente e não persistente** exposta pelo próprio backend, declarada via **`@ReactiveDetermination`** (ou `ReactiveDeterminationDefinitionProvider`), compilada pelo `praxis-metadata-starter` em `x-ui.reactiveDeterminations` e executada automaticamente pelo runtime Angular (`@praxisui/dynamic-form`, `@praxisui/crud` e `@praxisui/stepper`).

A arquitetura apoia-se diretamente em padrões abertos da indústria:
- **[RFC 6901 — JSON Pointer](https://datatracker.ietf.org/doc/html/rfc6901):** endereçamento exato de campos dentro dos DTOs de formulário e determinação (`"/cep"`, `"/grossSalary"`, `"/netSalary"`).
- **[OpenAPI 3.0 (`operationId`)](https://spec.openapis.org/oas/v3.0.3) e [JSON Schema](https://json-schema.org/):** cada determinação vincula-se de forma estática e verificável às operações de criação/edição e ao endpoint avaliador via `operationId`, `requestSchemaUrl` e `responseSchemaUrl`.
- **Isolamento SQL `REPEATABLE_READ` (ACID) e ordenação topológica em DAG (*Directed Acyclic Graph*):** leituras bancárias durante a simulação ocorrem em *snapshot* consistente somente leitura, e determinações encadeadas formam um grafo acíclico dirigido ordenado automaticamente sem ciclos.

### O que ela É

- **Fórmula ou derivação autoritativa no servidor:** toda a lógica de cálculo, consulta a tabelas oficiais, aplicação de regras governadas e autorização de leitura permanece no backend Java.
- **Prévia não persistente:** o endpoint avaliador **nunca grava no banco** (use `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` quando consultar o banco) e não exige `If-Match` ([RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)).
- **Contrato fechado e verificável:** inputs, outputs, `operationId`, `href`, `requestSchemaUrl` e `responseSchemaUrl` são validados em tempo de compilação de metadados contra o OpenAPI real.
- **Substituto oficial do legado `formEffects`:** o compilador remove qualquer `x-ui.formEffects` ou `x-ui.reactiveDeterminations` escrito à mão em anotações ou schemas.

### O que ela NÃO é

| Necessidade | Por que NÃO usar `@ReactiveDetermination` | Use em vez disso |
|---|---|---|
| **Garantia final de integridade** | A determinação é uma **prévia de rascunho**. O cliente ainda pode enviar um payload alterado no `POST`/`PUT`/`PATCH` final. | Revalide e recalcule os mesmos valores autoritativos dentro do `create` / `update` / `patch` no servidor. |
| **Visibilidade condicional ou obrigatoriedade de campo** | Determinações derivam **valores de saída**, não regras de visibilidade/exibição. | `@UiWhen` / `@UiCondition` em `x-ui` (veja [Annotations Tipadas `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)). |
| **Carregar opções de um select/autocomplete** | Listas de seleção têm contrato próprio de paginação, busca e hidratação por IDs. | `OptionSourceDescriptor`, `POST /options/filter` e `GET /options/by-ids` (veja [Options e Option-Sources](OPTIONS-ENDPOINT.md)). |
| **Comandos com efeito colateral** (aprovar, cancelar, pagar) | Determinações são estritamente sem escrita. | `@WorkflowAction` com `If-Match` e `Idempotency-Key` (veja [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md)). |
| **Pré-preencher um campo que o usuário ainda precisa editar livremente** | **Ponto crucial:** todo campo declarado em `outputs` é **travado como somente leitura** pelo runtime Angular (`claimTargets`) enquanto a determinação estiver ativa, pois o contrato tem semântica fechada de valor derivado pelo servidor (não existe política `ONLY_IF_EMPTY`). | Coloque em `outputs` apenas campos efetivamente derivados pelo servidor (ex.: `city`, `state`, `ibgeCode`, `netSalary`). Deixe campos manuais (ex.: `streetNumber`, `complement`) fora de `outputs`. |

---

## Como o contrato funciona ponta a ponta

O fluxo canônico tem cinco etapas — e **nenhuma URL, header ou expressão é escrita manualmente pelo desenvolvedor**:

```text
1. Controller Java (@PostMapping + @Operation(operationId) + @ReactiveDetermination)
        │
        ▼
2. AnnotationDrivenReactiveDeterminationDefinitionProvider (descoberta automática no bootstrap)
   + quaisquer @Bean ReactiveDeterminationDefinitionProvider programáticos
        │
        ▼
3. ReactiveDeterminationMetadataCompiler (validação fail-closed contra o OpenAPI + ordenação DAG)
        │
        ▼
4. GET /schemas/filtered?path={path}&operation={post|put|patch}&schemaType=request
   publica x-ui.reactiveDeterminations (também projetado em GET /schemas/domain)
        │
        ▼
5. @praxisui/dynamic-form (ReactiveDeterminationRuntimeService)
   observa os inputs, dispara POST automaticamente com debounce e grava os outputs no formulário
```

```mermaid
sequenceDiagram
    autonumber
    participant USR as "Usuário (Formulário Angular)"
    participant RT as "ReactiveDeterminationRuntimeService"
    participant API as "Backend (@PostMapping /determinations/...)"

    Note over RT: No connect(), claimTargets() já trava os outputs (disable) para evitar edição concorrente
    USR->>RT: Digita ou altera campo gatilho (ex.: /postalCode)
    Note over RT: Aguarda debounce (300 ms), aguarda upstreams e valida sourcePaths
    RT->>API: POST /determinations/... (sem If-Match, com X-Correlation-Id)
    Note over API: @Transactional(readOnly = true, REPEATABLE_READ) — nunca grava no banco
    API-->>RT: 200 OK | DTO plano JSON
    RT-->>USR: commit() preenche atomicamente os outputs (que seguem travados até o submit)
```

### Exemplo real do JSON publicado em `/schemas/filtered?...&schemaType=request`

Quando o frontend solicita o schema de requisição de `createEmployeeAddress` (`GET /schemas/filtered?path=/api/human-resources/employee-addresses&operation=post&schemaType=request`), o starter anexa automaticamente `x-ui.reactiveDeterminations` na raiz do schema:

```json
{
  "type": "object",
  "properties": {
    "postalCode": { "type": "string" },
    "street": { "type": "string" },
    "neighborhood": { "type": "string" },
    "city": { "type": "string" },
    "stateCode": { "type": "string" },
    "streetNumber": { "type": "string" }
  },
  "x-ui": {
    "reactiveDeterminations": [
      {
        "id": "human-resources.employee-addresses.postal-code-lookup",
        "trigger": {
          "mode": "on-change",
          "sourcePaths": ["/postalCode"]
        },
        "scope": {
          "schemaOperationId": "createEmployeeAddress",
          "formMode": "create"
        },
        "capability": {
          "operationId": "determineEmployeeAddressByPostalCode",
          "method": "POST",
          "href": "/api/human-resources/employee-addresses/determinations/postal-code",
          "requestSchemaUrl": "/schemas/filtered?path=%2Fapi%2Fhuman-resources%2Femployee-addresses%2Fdeterminations%2Fpostal-code&operation=post&schemaType=request",
          "responseSchemaUrl": "/schemas/filtered?path=%2Fapi%2Fhuman-resources%2Femployee-addresses%2Fdeterminations%2Fpostal-code&operation=post&schemaType=response"
        },
        "inputs": [
          { "fieldPath": "/postalCode", "requestPath": "/postalCode" }
        ],
        "outputs": [
          { "responsePath": "/street", "fieldPath": "/street" },
          { "responsePath": "/neighborhood", "fieldPath": "/neighborhood" },
          { "responsePath": "/city", "fieldPath": "/city" },
          { "responsePath": "/stateCode", "fieldPath": "/stateCode" }
        ],
        "provenance": {
          "kind": "host",
          "source": "annotated-determination",
          "version": "1"
        }
      }
    ]
  }
}
```

> **Repare nos detalhes de segurança e governança:**
> - `x-ui.reactiveDeterminations` aparece **somente** em `schemaType=request` — nunca em `schemaType=response`.
> - `capability.href`, `capability.method`, `requestSchemaUrl` e `responseSchemaUrl` são sempre derivados do `CanonicalOperationResolver` a partir do OpenAPI real.
> - `provenance` identifica apenas a origem estrutural estável (`platform` ou `host`, `source`, `version`), sem dados sensíveis de tenant ou usuário, mantendo o schema perfeitamente cacheável por `ETag` e `X-Schema-Hash`.

---

## Exemplo 1 — Consulta de CEP (zero-boilerplate)

O modo **zero-boilerplate** é o caminho padrão recomendado sempre que:

1. O endpoint avaliador é um `@PostMapping` **sem variáveis de caminho (`{...}`)** dentro do próprio controller do recurso;
2. Os nomes das propriedades de `RequestDTO` e `ResponseDTO` da determinação coincidem **1:1** com os campos de `CreateDTO` e `UpdateDTO`;
3. O controller sobrescreve `create` (`@PostMapping` na raiz) e `update` (`@PutMapping("/{id}")`) com `@Operation(operationId = "...")` explícitos.

Quando essas três condições são atendidas, o `AnnotationDrivenReactiveDeterminationDefinitionProvider` **infere automaticamente**:

- `scopes` (descobrindo o `POST` raiz como `CREATE` e o `PUT /{id}` como `EDIT` no mesmo controller, ignorando métodos anotados com `@ReactiveDetermination`, `@WorkflowAction` ou `@UiSurface`);
- `inputs` (todas as propriedades do `@RequestBody` com `triggerSource = true`);
- `outputs` (todas as propriedades do DTO retornado em `ResponseEntity<ResponseDTO>` — **sem embrulhar em `RestApiResponse<T>`**, pois o `ReactiveDeterminationMetadataCompiler` valida `output.responsePath` diretamente contra a raiz do schema OpenAPI `200`).

### 1. DTOs de entrada e saída da determinação de CEP

```java
package com.example.hr.address.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

@Schema(
    name = "PostalCodeLookupRequestDTO",
    description = "Código postal enviado para consulta determinística e não persistente de endereço oficial."
)
public record PostalCodeLookupRequestDTO(
    @NotBlank
    @Pattern(regexp = "^\\d{5}-?\\d{3}$")
    @Schema(description = "CEP brasileiro com 8 dígitos, com ou sem hífen.", example = "01310-100")
    String postalCode
) {
}
```

```java
package com.example.hr.address.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(
    name = "PostalCodeLookupResponseDTO",
    description = "Campos postais derivados pelo servidor a partir do CEP informado no formulário."
)
public record PostalCodeLookupResponseDTO(
    @Schema(description = "Logradouro oficial associado ao CEP consultado.", example = "Avenida Paulista")
    String street,

    @Schema(description = "Bairro oficial associado ao CEP consultado.", example = "Bela Vista")
    String neighborhood,

    @Schema(description = "Município oficial associado ao CEP consultado.", example = "São Paulo")
    String city,

    @Schema(description = "Sigla da unidade federativa (UF) em duas letras.", example = "SP")
    String stateCode
) {
}
```

### 2. DTO de formulário (`CreateEmployeeAddressDTO` e `UpdateEmployeeAddressDTO`)

Todos os campos declarados em `inputs` e `outputs` **devem existir** nos DTOs de criação/edição (`UpdateEmployeeAddressDTO` replica os mesmos campos editáveis/derivados de `CreateEmployeeAddressDTO`). Repare que `streetNumber` e `complement` ficam **fora** de `outputs` para que o usuário continue preenchendo-os livremente:

```java
package com.example.hr.address.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.extension.annotation.UISchema;

@Schema(
    name = "CreateEmployeeAddressDTO",
    description = "Dados para cadastro de endereço residencial de um colaborador com preenchimento automático pelo CEP."
)
public class CreateEmployeeAddressDTO {

    @NotBlank
    @Pattern(regexp = "^\\d{5}-?\\d{3}$")
    @Schema(description = "CEP utilizado para preencher automaticamente os dados postais oficiais.", example = "01310-100")
    @UISchema(label = "CEP", controlType = FieldControlType.INPUT, mask = "00000-000", required = true, group = "Localização", order = 10, icon = "markunread_mailbox", helpText = "Informe o CEP para preencher logradouro, bairro, cidade e UF automaticamente.")
    private String postalCode;

    @NotBlank
    @Size(max = 200)
    @Schema(description = "Logradouro oficial derivado pelo servidor a partir do CEP.", example = "Avenida Paulista")
    @UISchema(label = "Logradouro", controlType = FieldControlType.INPUT, required = true, maxLength = 200, group = "Localização", order = 20, icon = "signpost", helpText = "Preenchido automaticamente pelo CEP e revalidado no servidor ao salvar.")
    private String street;

    @NotBlank
    @Size(max = 20)
    @Schema(description = "Número predial informado manualmente pelo usuário.", example = "1578")
    @UISchema(label = "Número", controlType = FieldControlType.INPUT, required = true, maxLength = 20, group = "Localização", order = 30, icon = "pin", helpText = "Informe o número do imóvel ou 'S/N'.")
    private String streetNumber;

    @Size(max = 120)
    @Schema(description = "Complemento opcional informado manualmente (bloco, sala ou apartamento).", example = "Conjunto 42")
    @UISchema(label = "Complemento", controlType = FieldControlType.INPUT, maxLength = 120, group = "Localização", order = 40, icon = "apartment", helpText = "Opcional: bloco, andar ou apartamento.")
    private String complement;

    @NotBlank
    @Size(max = 120)
    @Schema(description = "Bairro oficial derivado pelo servidor a partir do CEP.", example = "Bela Vista")
    @UISchema(label = "Bairro", controlType = FieldControlType.INPUT, required = true, maxLength = 120, group = "Localização", order = 50, icon = "location_city", helpText = "Preenchido automaticamente pelo CEP.")
    private String neighborhood;

    @NotBlank
    @Size(max = 120)
    @Schema(description = "Município oficial derivado pelo servidor a partir do CEP.", example = "São Paulo")
    @UISchema(label = "Cidade", controlType = FieldControlType.INPUT, required = true, maxLength = 120, group = "Localização", order = 60, icon = "location_on", helpText = "Preenchido automaticamente pelo CEP.")
    private String city;

    @NotBlank
    @Size(min = 2, max = 2)
    @Schema(description = "Sigla da UF oficial derivada pelo servidor a partir do CEP.", example = "SP")
    @UISchema(label = "UF", controlType = FieldControlType.INPUT, required = true, minLength = 2, maxLength = 2, group = "Localização", order = 70, icon = "map", helpText = "Preenchida automaticamente pelo CEP.")
    private String stateCode;

    public String getPostalCode() { return postalCode; }
    public void setPostalCode(String postalCode) { this.postalCode = postalCode; }
    public String getStreet() { return street; }
    public void setStreet(String street) { this.street = street; }
    public String getStreetNumber() { return streetNumber; }
    public void setStreetNumber(String streetNumber) { this.streetNumber = streetNumber; }
    public String getComplement() { return complement; }
    public void setComplement(String complement) { this.complement = complement; }
    public String getNeighborhood() { return neighborhood; }
    public void setNeighborhood(String neighborhood) { this.neighborhood = neighborhood; }
    public String getCity() { return city; }
    public void setCity(String city) { this.city = city; }
    public String getStateCode() { return stateCode; }
    public void setStateCode(String stateCode) { this.stateCode = stateCode; }
}
```

### 3. Controller com `@ReactiveDetermination` zero-boilerplate

Repare que `triggerMode = ReactiveDeterminationTriggerMode.ON_CHANGE` é ideal para CEP (não dispara com CEP vazio ao abrir um formulário novo; dispara automaticamente assim que o CEP válido for preenchido ou alterado). Se o `triggerMode` for omitido na anotação `@ReactiveDetermination`, o padrão é `ON_INIT_AND_CHANGE`.

```java
package com.example.hr.address.controller;

import com.example.hr.address.dto.CreateEmployeeAddressDTO;
import com.example.hr.address.dto.EmployeeAddressResponseDTO;
import com.example.hr.address.dto.PostalCodeLookupRequestDTO;
import com.example.hr.address.dto.PostalCodeLookupResponseDTO;
import com.example.hr.address.dto.UpdateEmployeeAddressDTO;
import com.example.hr.address.dto.filter.EmployeeAddressFilterDTO;
import com.example.hr.address.service.EmployeeAddressService;
import com.example.hr.address.service.PostalCodeDirectoryService;
import com.example.hr.constants.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import jakarta.validation.Valid;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ReactiveDetermination;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.bulk.BulkResourceOperation;
import org.praxisplatform.uischema.controller.base.AbstractResourceController;
import org.praxisplatform.uischema.determination.ReactiveDeterminationTriggerMode;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;

@ApiResource(
    value = ApiPaths.HumanResources.EMPLOYEE_ADDRESSES,
    resourceKey = "human-resources.employee-addresses",
    title = "Endereços de Colaboradores",
    description = "Cadastro de endereços residenciais com preenchimento postal determinístico pelo CEP.",
    icon = "home_pin",
    identity = @ResourceIdentity(
        keyField = "id",
        titleField = "street",
        subtitleField = "postalCode",
        metadataFields = {"city", "stateCode"},
        displayLabelField = "street"
    ),
    quickFilters = {
        @QuickFilter(
            id = "state-sp",
            label = "São Paulo (SP)",
            icon = "location_on",
            tone = QuickFilterTone.INFO,
            description = "Endereços residenciais localizados no estado de São Paulo.",
            criteria = @FilterCriterion(field = "stateCode", values = "SP")
        ),
        @QuickFilter(
            id = "state-rj",
            label = "Rio de Janeiro (RJ)",
            icon = "location_on",
            tone = QuickFilterTone.NEUTRAL,
            description = "Endereços residenciais localizados no estado do Rio de Janeiro.",
            criteria = @FilterCriterion(field = "stateCode", values = "RJ")
        )
    }
)
@ApiGroup("human-resources")
public class EmployeeAddressController extends AbstractResourceController<
        EmployeeAddressResponseDTO,
        Long,
        EmployeeAddressFilterDTO,
        CreateEmployeeAddressDTO,
        UpdateEmployeeAddressDTO> {

    private final EmployeeAddressService service;
    private final PostalCodeDirectoryService postalCodeDirectoryService;

    public EmployeeAddressController(
            EmployeeAddressService service,
            PostalCodeDirectoryService postalCodeDirectoryService) {
        this.service = service;
        this.postalCodeDirectoryService = postalCodeDirectoryService;
    }

    @Override
    protected EmployeeAddressService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(EmployeeAddressResponseDTO dto) {
        return dto.getId();
    }

    @Override
    @GetMapping("/{id}")
    @Operation(operationId = "getEmployeeAddressById", summary = "Consultar endereço de colaborador")
    @UiSurface(
        id = "detail",
        kind = SurfaceKind.VIEW,
        scope = SurfaceScope.ITEM,
        title = "Detalhes do Endereço",
        description = "Visualização consolidada do endereço residencial do colaborador.",
        intent = "detail",
        icon = "home_pin",
        order = 10
    )
    public ResponseEntity<RestApiResponse<EmployeeAddressResponseDTO>> getById(@PathVariable Long id) {
        return super.getById(id);
    }

    @Override
    @PostMapping
    @Operation(
        operationId = "createEmployeeAddress",
        summary = "Cadastrar endereço de colaborador",
        description = "Cria um novo endereço após revalidar os dados postais oficiais correspondentes ao CEP."
    )
    public ResponseEntity<RestApiResponse<EmployeeAddressResponseDTO>> create(
            @Valid @RequestBody CreateEmployeeAddressDTO dto) {
        return super.create(dto);
    }

    @Override
    @PutMapping("/{id}")
    @BulkResourceOperation(BulkResourceOperation.Role.UPDATE_SOURCE)
    @Operation(
        operationId = "updateEmployeeAddress",
        summary = "Atualizar endereço de colaborador",
        description = "Atualiza o endereço existente após revalidar os dados postais oficiais do CEP."
    )
    public ResponseEntity<RestApiResponse<EmployeeAddressResponseDTO>> update(
            @PathVariable Long id,
            @Valid @RequestBody UpdateEmployeeAddressDTO dto) {
        return super.update(id, dto);
    }

    @PostMapping("/determinations/postal-code")
    @Operation(
        operationId = "determineEmployeeAddressByPostalCode",
        summary = "Determinar endereço oficial a partir do CEP",
        description = "Consulta determinística e não persistente do diretório postal para preencher logradouro, bairro, cidade e UF durante a edição."
    )
    @ApiResponses({
        @ApiResponse(responseCode = "200", description = "Dados postais determinados com sucesso."),
        @ApiResponse(responseCode = "400", description = "CEP ausente ou com formato inválido."),
        @ApiResponse(responseCode = "422", description = "CEP não encontrado no diretório postal oficial.")
    })
    @ReactiveDetermination(
        id = "human-resources.employee-addresses.postal-code-lookup",
        triggerMode = ReactiveDeterminationTriggerMode.ON_CHANGE
    )
    public ResponseEntity<PostalCodeLookupResponseDTO> determineByPostalCode(
            @Valid @RequestBody PostalCodeLookupRequestDTO request) {
        PostalCodeLookupResponseDTO resolved = postalCodeDirectoryService.resolve(request.postalCode());
        return ResponseEntity.ok(resolved);
    }
}
```

> **Atenção ao comportamento de CEP único de cidade (CEP geral):** em cidades com CEP geral sem logradouro específico, se o usuário precisar digitar `street` e `neighborhood` manualmente, **não inclua `street` nem `neighborhood` em `outputs`** — restrinja os outputs aos campos sempre derivados pelo servidor (`city` e `stateCode`), pois qualquer campo em `outputs` é travado (`disabled`) no formulário enquanto a determinação estiver ativa.

> **Nota sobre revalidação no submit:** no `EmployeeAddressService`, use os hooks `beforeCreate` / `beforeUpdate` (ou `validateCreate` / `validateUpdate`) para reconsultar `postalCodeDirectoryService.resolve(dto.getPostalCode())` e garantir que `city`/`stateCode` (e demais campos derivados) correspondem ao CEP enviado — nunca confie apenas no valor preenchido em tempo de formulário.

---

## Exemplo 2 — Fórmula salarial, encadeamento DAG e escopo `PATCH`/`EDIT`

Nem toda determinação tem nomes 1:1 com o DTO do formulário. Além disso, formulários corporativos frequentemente precisam de:

1. **Renomeação explícita** entre campo do formulário e campo da determinação (`@DeterminationInput(field = ..., request = ...)` e `@DeterminationOutput(response = ..., field = ...)`);
2. **Entradas contextuais que NÃO disparam recálculo** (`@DeterminationInput(..., triggerSource = false)` — por exemplo, a moeda ou a identidade do registro em edição);
3. **Campos puramente informativos no formulário** (prévias calculadas exibidas ao usuário, mas não persistidas a partir do cliente);
4. **Encadeamento determinístico em grafo (DAG):** a Determinação B consome um campo calculado pela Determinação A (o compilador ordena automaticamente `A -> B` e rejeita ciclos ou conflitos de escrita);
5. **Determinação restrita a um formulário parcial (`PATCH`) ou exclusivo de `EDIT`** usando `scopes = { @DeterminationScope(schemaOperationId = ..., formMode = ReactiveDeterminationFormMode.EDIT) }`.

### 1. Como declarar campos derivados no `CreateDTO` / `UpdateDTO`

Existem dois perfis de campos de saída em um DTO de formulário:

| Perfil do campo de saída | Exemplo | Como anotar no `CreateDTO` / `UpdateDTO` | Comportamento no submit |
|---|---|---|---|
| **Derivado e persistido com `@NotNull`** | `totalDeductions`, `netSalary`, `estimatedPaymentDate` | `@NotNull` + `@Schema` + `@UISchema(required = true, ...)` **sem `readOnly = true`**. O `claimTargets()` já desabilita o controle na UI para impedir edição manual, enquanto `prepareSubmitPayload` continua enviando o valor no JSON de `POST`/`PUT`. | O Angular envia o valor derivado via `getRawValue()` (preservado por `prepareSubmitPayload`); o serviço **recalcula/confere** no `create`/`update` e grava o valor autoritativo. |
| **Puramente informativo (prévia) ou derivado recalculado sem `@NotNull`** | `effectiveTaxRate` (alíquota efetiva apenas para visualização) | `@Schema(accessMode = Schema.AccessMode.READ_ONLY)` + `@UISchema(readOnly = true)` + **`@JsonProperty(access = JsonProperty.Access.READ_ONLY)`** — **sem `@NotNull` e sem `@Null`**. | O Angular renderiza em modo `readonly-presentation` e **omite** o campo do payload de `POST`/`PUT`/`PATCH` (`submitPolicy: 'omit'`). Para clientes HTTP não-Angular que ainda enviem o campo, o Jackson ignora silenciosamente o valor na desserialização (enquanto `@Null` causaria `400 Bad Request` caso algum cliente reenvie a prévia). |

```java
package com.example.hr.payroll.dto;

import com.fasterxml.jackson.annotation.JsonProperty;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(
    name = "CreatePayrollEntryDTO",
    description = "Lançamento de competência de folha com cálculo reativo de descontos, salário líquido, alíquota efetiva e data prevista de pagamento."
)
public class CreatePayrollEntryDTO {

    @NotNull
    @Min(2000)
    @Max(2100)
    @Schema(description = "Ano civil da competência da folha.", example = "2026")
    @UISchema(label = "Ano", preset = UISchemaPreset.INTEGER_COUNTER, numericFormat = NumericFormat.YEAR, required = true, group = "Competência", order = 10, icon = "calendar_today")
    private Integer referenceYear;

    @NotNull
    @Min(1)
    @Max(12)
    @Schema(description = "Mês da competência da folha (1 a 12).", example = "4")
    @UISchema(label = "Mês", preset = UISchemaPreset.INTEGER_COUNTER, required = true, group = "Competência", order = 20, icon = "date_range")
    private Integer referenceMonth;

    @NotNull
    @DecimalMin("0.00")
    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL, reason = "Salário bruto base da competência.")
    @Schema(description = "Salário bruto base em BRL antes de descontos.", example = "12500.00")
    @UISchema(label = "Salário Bruto", preset = UISchemaPreset.MONETARY_AMOUNT, required = true, group = "Valores", order = 30, icon = "payments")
    private BigDecimal grossSalary;

    @NotNull
    @DecimalMin("0.00")
    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL, reason = "Descontos fixos declarados na competência.")
    @Schema(description = "Descontos fixos informados manualmente em BRL.", example = "1200.00")
    @UISchema(label = "Descontos Base", preset = UISchemaPreset.MONETARY_AMOUNT, required = true, group = "Valores", order = 40, icon = "remove_circle_outline")
    private BigDecimal baseDeductions;

    @NotNull
    @DecimalMin("0.00")
    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL, reason = "Total de descontos calculado pelo servidor.")
    @Schema(description = "Total consolidado de descontos determinado pelo servidor (descontos base + retenções legais).", example = "2650.00")
    @UISchema(label = "Total de Descontos", preset = UISchemaPreset.MONETARY_AMOUNT, required = true, group = "Valores", order = 50, icon = "calculate")
    private BigDecimal totalDeductions;

    @NotNull
    @DecimalMin("0.00")
    @DomainGovernance(preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL, reason = "Salário líquido calculado pelo servidor.")
    @Schema(description = "Salário líquido previsto em BRL (salário bruto menos total de descontos), revalidado no submit.", example = "9850.00")
    @UISchema(label = "Salário Líquido", preset = UISchemaPreset.MONETARY_AMOUNT, required = true, group = "Valores", order = 60, icon = "account_balance_wallet")
    private BigDecimal netSalary;

    @Schema(
        accessMode = Schema.AccessMode.READ_ONLY,
        description = "Alíquota efetiva de desconto apenas para prévia informativa no formulário (ignorada na desserialização).",
        example = "21.20"
    )
    @UISchema(
        label = "Alíquota Efetiva (%)",
        type = FieldDataType.NUMBER,
        controlType = FieldControlType.NUMERIC_TEXT_BOX,
        numericFormat = NumericFormat.PERCENT,
        readOnly = true,
        group = "Valores",
        order = 70,
        icon = "analytics"
    )
    @JsonProperty(access = JsonProperty.Access.READ_ONLY)
    private BigDecimal effectiveTaxRate;

    @NotNull
    @Schema(description = "Data prevista de crédito bancário derivada pelo calendário de tesouraria conforme competência e faixa líquida.", example = "2026-05-05")
    @UISchema(label = "Data Prevista de Pagamento", preset = UISchemaPreset.LOCAL_DATE, required = true, group = "Competência", order = 80, icon = "event_available")
    private LocalDate estimatedPaymentDate;

    public Integer getReferenceYear() { return referenceYear; }
    public void setReferenceYear(Integer referenceYear) { this.referenceYear = referenceYear; }
    public Integer getReferenceMonth() { return referenceMonth; }
    public void setReferenceMonth(Integer referenceMonth) { this.referenceMonth = referenceMonth; }
    public BigDecimal getGrossSalary() { return grossSalary; }
    public void setGrossSalary(BigDecimal grossSalary) { this.grossSalary = grossSalary; }
    public BigDecimal getBaseDeductions() { return baseDeductions; }
    public void setBaseDeductions(BigDecimal baseDeductions) { this.baseDeductions = baseDeductions; }
    public BigDecimal getTotalDeductions() { return totalDeductions; }
    public void setTotalDeductions(BigDecimal totalDeductions) { this.totalDeductions = totalDeductions; }
    public BigDecimal getNetSalary() { return netSalary; }
    public void setNetSalary(BigDecimal netSalary) { this.netSalary = netSalary; }
    public BigDecimal getEffectiveTaxRate() { return effectiveTaxRate; }
    public void setEffectiveTaxRate(BigDecimal effectiveTaxRate) { this.effectiveTaxRate = effectiveTaxRate; }
    public LocalDate getEstimatedPaymentDate() { return estimatedPaymentDate; }
    public void setEstimatedPaymentDate(LocalDate estimatedPaymentDate) { this.estimatedPaymentDate = estimatedPaymentDate; }
}
```

### 2. Encadeamento DAG no Controller (Determinação A alimenta Determinação B) + escopo `PATCH`

Observe como as duas determinações se encadeiam **sem qualquer configuração manual de ordem**:

- **Determinação A (`human-resources.payroll.net-salary`)** lê `/grossSalary` e `/baseDeductions` e escreve `/totalDeductions`, `/netSalary` e `/effectiveTaxRate`.
- **Determinação B (`human-resources.payroll.payment-date`)** lê `/referenceYear`, `/referenceMonth` e **`/netSalary`** (saída de A!) e escreve `/estimatedPaymentDate`.
- O `ReactiveDeterminationMetadataCompiler` detecta a dependência `A -> B`, publica **A sempre antes de B** em `x-ui.reactiveDeterminations` e o runtime Angular só dispara B quando A estiver satisfeita e comprometida!
- Já a **Determinação C (`human-resources.payroll.compensation-patch-preview`)** demonstra `scopes = { @DeterminationScope(schemaOperationId = "patchPayrollCompensation", formMode = ReactiveDeterminationFormMode.EDIT) }` vinculada a um endpoint `PATCH /{id}/compensation` com `@ResourceIntent` + `@UiSurface(kind = SurfaceKind.PARTIAL_FORM)`, passando `/id` apenas como contexto (`triggerSource = false`) e usando um `PatchPayrollCompensationDTO` enxuto com os campos canônicos `{ id, grossSalary, baseDeductions, totalDeductions, netSalary }`.

```mermaid
flowchart LR
    IN1["/grossSalary + /baseDeductions"] --> DA["Determinação A (net-salary)"]
    DA --> OUTA["/totalDeductions, /netSalary, /effectiveTaxRate"]
    OUTA -->|"/netSalary"| DB["Determinação B (payment-date)"]
    IN2["/referenceYear + /referenceMonth"] --> DB
    DB --> OUTB["/estimatedPaymentDate"]
```

```java
    @PostMapping("/determinations/net-salary")
    @Operation(
        operationId = "determinePayrollNetSalary",
        summary = "Calcular prévia de descontos, salário líquido e alíquota efetiva",
        description = "Calcula de forma determinística e não persistente o total de descontos, o salário líquido e a alíquota efetiva durante o preenchimento da folha."
    )
    @ReactiveDetermination(
        id = "human-resources.payroll.net-salary",
        createOperationId = "createPayrollEntry",
        updateOperationId = "updatePayrollEntry",
        triggerMode = ReactiveDeterminationTriggerMode.ON_INIT_AND_CHANGE,
        provenanceSource = "hr-payroll-determinations",
        provenanceVersion = "1",
        inputs = {
            @DeterminationInput(field = "/grossSalary", request = "/grossAmount"),
            @DeterminationInput("/baseDeductions")
        },
        outputs = {
            @DeterminationOutput("/totalDeductions"),
            @DeterminationOutput(response = "/netAmount", field = "/netSalary"),
            @DeterminationOutput("/effectiveTaxRate")
        }
    )
    public ResponseEntity<NetSalaryDeterminationResponseDTO> determineNetSalary(
            @Valid @RequestBody NetSalaryDeterminationRequestDTO request) {
        return ResponseEntity.ok(payrollCalculationService.previewNetSalary(request));
    }

    @PostMapping("/determinations/payment-date")
    @Operation(
        operationId = "determinePayrollPaymentDate",
        summary = "Determinar data prevista de pagamento da folha",
        description = "Deriva a data prevista de crédito bancário usando competência e salário líquido já calculado pela determinação anterior."
    )
    @ReactiveDetermination(
        id = "human-resources.payroll.payment-date",
        createOperationId = "createPayrollEntry",
        updateOperationId = "updatePayrollEntry",
        triggerMode = ReactiveDeterminationTriggerMode.ON_CHANGE,
        provenanceSource = "hr-payroll-determinations",
        provenanceVersion = "1",
        inputs = {
            @DeterminationInput("/referenceYear"),
            @DeterminationInput("/referenceMonth"),
            @DeterminationInput("/netSalary")
        },
        outputs = {
            @DeterminationOutput("/estimatedPaymentDate")
        }
    )
    public ResponseEntity<PaymentDateDeterminationResponseDTO> determinePaymentDate(
            @Valid @RequestBody PaymentDateDeterminationRequestDTO request) {
        return ResponseEntity.ok(payrollCalculationService.previewPaymentDate(request));
    }

    @PatchMapping("/{id}/compensation")
    @Operation(
        operationId = "patchPayrollCompensation",
        summary = "Reajustar remuneração da folha",
        description = "Atualiza apenas salário bruto e descontos base da folha selecionada, recalculando descontos totais e salário líquido."
    )
    @ResourceIntent(id = "compensation", title = "Reajustar remuneração", description = "Ajusta apenas os valores remuneratórios sem alterar competência ou demais dados da folha.")
    @UiSurface(
        id = "compensation",
        kind = SurfaceKind.PARTIAL_FORM,
        scope = SurfaceScope.ITEM,
        title = "Reajustar Remuneração",
        description = "Formulário parcial para revisão de salário bruto e descontos com prévia automática do salário líquido.",
        intent = "compensation",
        icon = "payments",
        order = 30
    )
    public ResponseEntity<RestApiResponse<PayrollEntryResponseDTO>> patchCompensation(
            @PathVariable Long id,
            @Valid @RequestBody PatchPayrollCompensationDTO dto) {
        return ResponseEntity.ok(RestApiResponse.success(service.patchCompensation(id, dto), null));
    }

    @PostMapping("/determinations/compensation-patch-preview")
    @Operation(
        operationId = "determinePayrollCompensationPatchPreview",
        summary = "Simular reajuste remuneratório em edição parcial",
        description = "Simula o impacto do reajuste no formulário parcial usando a identidade do registro em edição apenas como contexto autorizado."
    )
    @ReactiveDetermination(
        id = "human-resources.payroll.compensation-patch-preview",
        scopes = {
            @DeterminationScope(
                schemaOperationId = "patchPayrollCompensation",
                formMode = ReactiveDeterminationFormMode.EDIT
            )
        },
        triggerMode = ReactiveDeterminationTriggerMode.ON_CHANGE,
        inputs = {
            @DeterminationInput(field = "/id", request = "/payrollEntryId", triggerSource = false),
            @DeterminationInput(field = "/grossSalary", request = "/grossAmount"),
            @DeterminationInput("/baseDeductions")
        },
        outputs = {
            @DeterminationOutput("/totalDeductions"),
            @DeterminationOutput(response = "/netAmount", field = "/netSalary")
        }
    )
    public ResponseEntity<CompensationPatchPreviewResponseDTO> determineCompensationPatchPreview(
            @Valid @RequestBody CompensationPatchPreviewRequestDTO request) {
        return ResponseEntity.ok(payrollCalculationService.previewCompensationPatch(request));
    }
```

> **Atenção ao contexto `/id` em `EDIT` (ou `PATCH`):**
> - Como o compilador valida **todo** `input.fieldPath` contra o schema de requisição da operação alvo, quando um escopo `EDIT` envia `field = "/id"`, a propriedade `id` **precisa existir** no `UpdateDTO` / `PatchDTO` para que o Angular a hidrate a partir do `GET /{id}` e o compilador aceite o ponteiro `/id`.
> - **Atenção à combinação com `@NotNull`:** se você anotar `id` com `@Schema(accessMode = Schema.AccessMode.READ_ONLY)` + `@UISchema(hidden = true, readOnly = true)` + `@JsonProperty(access = JsonProperty.Access.READ_ONLY)`, **não coloque `@NotNull`** (pois o `<praxis-dynamic-form>` omite campos `readOnly = true` do payload de `PUT`/`PATCH` e a identidade autoritativa vem de `@PathVariable Long id`). Se o seu contrato exigir `id` explícito no corpo (`@NotNull`), omita `readOnly = true` (por exemplo, `@UISchema(hidden = true)`) e valide no backend que `dto.getId().equals(id)`.
> - Marque `triggerSource = false` no `/id`: assim ele acompanha o payload da determinação como contexto de leitura autorizada no servidor, sem disparar recálculos desnecessários.

---

## Modo programático com `ReactiveDeterminationDefinitionProvider`

Na maioria dos recursos, `@ReactiveDetermination` no controller é suficiente e mais legível. Recorra ao SPI programático (`@Bean ReactiveDeterminationDefinitionProvider`) em dois cenários bem objetivos:

1. **Um mesmo endpoint avaliador precisa de bindings diferentes para `CREATE` e `EDIT`** — por exemplo, `CREATE` não possui `/id`, enquanto `EDIT` envia `/id -> /payrollEntryId` como entrada contextual. Como `@ReactiveDetermination` **não é `@Repeatable`**, o provider programático registra as duas `ReactiveDeterminationDefinition` apontando para o mesmo `operationId` avaliador (alternativamente, você pode expor dois métodos `@PostMapping` finos, um para `CREATE` e outro para `EDIT`).
2. **Montagem dinâmica no bootstrap** — por exemplo, quando uma plataforma/módulo registra determinações em lote a partir de um catálogo estrutural no startup da aplicação.

### Usando `ReactiveDeterminationDefinition.forResource(...)` (mesmos bindings em `CREATE` e `EDIT`)

> **Alternativa mutuamente exclusiva à anotação:** ao registrar a definição via `@Bean ReactiveDeterminationDefinitionProvider`, **remova `@ReactiveDetermination`** do método correspondente no controller — manter ambos ativos para o mesmo `id` ou para os mesmos campos de saída falha no bootstrap (`Duplicate reactive determination id`) ou na compilação do schema (`write overlapping targets`).

```java
package com.example.hr.config;

import org.praxisplatform.uischema.determination.ReactiveDeterminationDefinition;
import org.praxisplatform.uischema.determination.ReactiveDeterminationDefinitionProvider;
import org.praxisplatform.uischema.determination.ReactiveDeterminationProvenance;
import org.praxisplatform.uischema.determination.ReactiveDeterminationProvenanceKind;
import org.praxisplatform.uischema.determination.ReactiveDeterminationTriggerMode;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
public class EmployeeAddressDeterminationConfiguration {

    @Bean
    ReactiveDeterminationDefinitionProvider postalCodeDeterminationProvider() {
        return () -> List.of(
            ReactiveDeterminationDefinition.forResource(
                    "human-resources.employee-addresses.postal-code-lookup",
                    "createEmployeeAddress",
                    "updateEmployeeAddress",
                    "determineEmployeeAddressByPostalCode")
                .triggerMode(ReactiveDeterminationTriggerMode.ON_CHANGE)
                .source("/postalCode")
                .input("/postalCode", "/postalCode")
                .output("/street", "/street")
                .output("/neighborhood", "/neighborhood")
                .output("/city", "/city")
                .output("/stateCode", "/stateCode")
                .provenance(new ReactiveDeterminationProvenance(
                    ReactiveDeterminationProvenanceKind.HOST,
                    "hr-service",
                    "1"))
                .build()
        );
    }
}
```

### Compartilhando um único endpoint entre `CREATE` (sem `/id`) e `EDIT` (com `/id`)

Neste padrão (que **substitui** `@ReactiveDetermination` em `determineNetSalary`, aqui usando `ON_CHANGE`), `NetSalaryDeterminationRequestDTO` deve declarar uma propriedade `Long payrollEntryId` opcional (nula em `CREATE`, preenchida em `EDIT`) e `UpdatePayrollEntryDTO` deve expor a propriedade `id`:

```java
    @Bean
    ReactiveDeterminationDefinitionProvider payrollNetSalaryScopedProvider() {
        return () -> List.of(
            buildNetSalaryDefinition(
                "human-resources.payroll.net-salary.create",
                "createPayrollEntry",
                ReactiveDeterminationFormMode.CREATE,
                false),
            buildNetSalaryDefinition(
                "human-resources.payroll.net-salary.edit",
                "updatePayrollEntry",
                ReactiveDeterminationFormMode.EDIT,
                true)
        );
    }

    private static ReactiveDeterminationDefinition buildNetSalaryDefinition(
            String id,
            String schemaOperationId,
            ReactiveDeterminationFormMode mode,
            boolean includeEntityId) {
        var inputs = new java.util.ArrayList<>(List.of(
            new ReactiveDeterminationInputBinding("/grossSalary", "/grossAmount"),
            new ReactiveDeterminationInputBinding("/baseDeductions", "/baseDeductions")
        ));
        if (includeEntityId) {
            inputs.add(new ReactiveDeterminationInputBinding("/id", "/payrollEntryId"));
        }
        return new ReactiveDeterminationDefinition(
            id,
            List.of(new ReactiveDeterminationScope(schemaOperationId, mode)),
            "determinePayrollNetSalary",
            ReactiveDeterminationTriggerMode.ON_CHANGE,
            List.of("/grossSalary", "/baseDeductions"),
            List.copyOf(inputs),
            List.of(
                new ReactiveDeterminationOutputBinding("/totalDeductions", "/totalDeductions"),
                new ReactiveDeterminationOutputBinding("/netAmount", "/netSalary"),
                new ReactiveDeterminationOutputBinding("/effectiveTaxRate", "/effectiveTaxRate")
            ),
            new ReactiveDeterminationProvenance(
                ReactiveDeterminationProvenanceKind.HOST,
                "hr-service",
                "1")
        );
    }
```

> **Diferenças sutis entre `@ReactiveDetermination` e `CrudBuilder`:**
> - Na anotação `@ReactiveDetermination`, o `triggerMode` padrão é **`ON_INIT_AND_CHANGE`** e os caminhos aceitam nome simples (`"postalCode"`) ou JSON Pointer (`"/postalCode"`).
> - No `ReactiveDeterminationDefinition.forResource(...)` (`CrudBuilder`), o `triggerMode` padrão é **`ON_CHANGE`** e **todo caminho exige barra inicial `/` obrigatória** (JSON Pointer estrito).
> - `ReactiveDeterminationDefinitionProvider.definitions()` é lido **uma única vez no bootstrap** — ele precisa ser 100% determinístico e independente de request, usuário ou tenant.

---

## Execução automática no frontend Angular (`@praxisui/*`)

Se o host Angular consome o recurso com `<praxis-dynamic-form>`, `<praxis-crud>` ou `<praxis-stepper>` apontando para `resourcePath` ou `schemaUrl`, **não é necessário escrever nenhum TypeScript para executar determinações reativas**. O `ReactiveDeterminationRuntimeService` do `@praxisui/dynamic-form` assume todo o ciclo de vida:

| Aspecto no runtime Angular | Comportamento oficial garantido |
|---|---|
| **Quando ativa** | Apenas em modos `'create'` e `'edit'` (após a hidratação completa da entidade vinda do `GET /{id}`); nunca executa em `'view'`, `'presentation'` ou `'dossier'`. |
| **Gatilhos (`trigger.mode`)** | `'on-init'` executa ao conectar; `'on-change'` executa ao conectar somente se algum `sourcePath` já tiver valor inicial preenchido, e depois a cada alteração dos gatilhos; `'on-init-and-change'` executa na conexão e a cada alteração. |
| **Debounce e timeout** | Debounce padrão de **`300 ms`** (`DEFAULT_DEBOUNCE_MS`) e timeout de **`30 s`** (`DEFAULT_OPERATION_TIMEOUT_MS`) por execução. |
| **Guarda de entrada inválida ou pendente** | Se algum controle de `sourcePaths` estiver `pending` (validador assíncrono em curso), o runtime aguarda silenciosamente sem disparar HTTP; se estiver `invalid` (ex.: CEP incompleto falhando na regex), pula a chamada emitindo motivo `'invalid-source'`. |
| **Deduplicação e proteção contra resposta atrasada** | Compara *fingerprint* de inputs+outputs (`'unchanged-inputs'`), cancela chamadas anteriores via RxJS `switchMap` e descarta respostas obsoletas por contador monotônico `generation` (`'superseded'`). |
| **Travamento de saída e atomicidade** | `claimTargets()` desabilita todos os controles declarados em `outputs` (`control.disable({ emitEvent: false })`) para evitar edição concorrente; se o `commit()` falhar em qualquer campo, faz rollback atômico de todos os alvos. |
| **Encadeamento DAG** | Se uma determinação upstream falhar ou ainda não estiver satisfeita, as downstream aguardam sem disparar HTTP (`'upstream-input-unavailable'`). Assim que a upstream faz commit, os valores são propagados em lote (`committedControls$`) e a downstream executa na sequência. |
| **Requisição HTTP** | Envia `POST` para o `href` relativo *same-origin*, remove `If-Match`, define `X-Correlation-Id` e lê o DTO JSON retornado (mantendo compatibilidade com `unwrapRestApiResponse` no cliente, embora o backend deva publicar o DTO plano sem `RestApiResponse<T>` para satisfazer o compilador de schema). |
| **Bloqueio de submit (`waitForReactiveDeterminationsBeforeSubmit`)** | Antes de enviar `POST`/`PUT`/`PATCH`, o formulário aguarda até 30s a estabilização das determinações pendentes e **bloqueia o submit** se alguma determinação estiver insatisfeita ou em erro. |
| **Fluxos em etapas (layout *stepper* e `<praxis-stepper>`)** | No modo de layout *stepper* do próprio `<praxis-dynamic-form>` (`DynamicFormStepperController`), determinações cujos campos pertencem a etapas ainda não visitadas são diferidas (`unvisitedFieldNames`). Já no componente `<praxis-stepper>` (`@praxisui/stepper`), cada etapa hospeda seu `<praxis-dynamic-form>` filho e a navegação entre etapas é bloqueada via `hasPendingReactiveDeterminations()`, `hasUnsatisfiedReactiveDeterminations()` e `waitForReactiveDeterminations()`. |
| **Diagnóstico e observabilidade** | O `<praxis-dynamic-form>` emite os eventos metadata-only `(reactiveDeterminationExecuted)` e `(reactiveDeterminationPendingChange)`. O estado agregado `(reactiveDeterminationStabilityChange)` é emitido por `<praxis-stepper>` (`@praxisui/stepper`) e `<praxis-crud>` (`@praxisui/crud`, além do callback `onReactiveDeterminationStabilityChange` no `CrudLauncherService`). Para visualização somente leitura dos metadados e eventos em telas de suporte ou desenvolvimento, use `<praxis-reactive-determination-diagnostics>` exportado por **`@praxisui/metadata-editor`**. |

---

## Regras fail-closed e armadilhas reais

Tanto o **`ReactiveDeterminationMetadataCompiler`** (em tempo de resolução de `/schemas/filtered`) quanto o **`SemanticMetadataReviewer`** (em testes unitários sem banco) aplicam validação **fail-closed**. Qualquer violação abaixo falha o build de teste ou a compilação do schema:

| Regra / Armadilha | Por que falha | Como corrigir |
|---|---|---|
| **Embrulhar o retorno da determinação em `RestApiResponse<T>`** | `ReactiveDeterminationMetadataCompiler` valida cada `output.responsePath` diretamente sobre a raiz do schema OpenAPI `200` **sem desembrulhar `RestApiResponse.data`** (o que falha *fail-closed* com `response path '/...' does not exist`); e mapear `/data/...` quebraria o Angular, que remove o envelope em runtime. | Retorne **`ResponseEntity<MeuResponseDTO>` diretamente** (DTO plano, sem `RestApiResponse<T>`). |
| **Combinar `@NotNull` com `@UISchema(readOnly = true)` em output persistido** | O `<praxis-dynamic-form>` coleta `getRawValue()`, mas `prepareCurrentSubmitPayload` **omite** do payload de `POST`/`PUT`/`PATCH` todo campo marcado com `readOnly: true` (`submitPolicy: 'omit'`), causando **`400 Bad Request`** no `@Valid` do Spring. | Para outputs persistidos `@NotNull`, **não** marque `readOnly = true` (`claimTargets()` já trava o campo na UI). Para prévias puramente informativas, use `@Schema(accessMode = READ_ONLY)` + `@UISchema(readOnly = true)` + `@JsonProperty(access = JsonProperty.Access.READ_ONLY)` **sem `@NotNull` e sem `@Null`**. |
| **Usar `@GetMapping` ou path com `{id}` no avaliador** | O compilador exige estritamente **`POST`** sem variáveis de caminho (`{...}`). | Exponha `@PostMapping("/determinations/...")` recebendo os dados no `@RequestBody` JSON. |
| **Esquecer `@Operation(operationId = "...")` ou anotar `create`/`update` com `@UiSurface`** | `SemanticMetadataReviewer` bloqueia `operationId` ausente no avaliador; sem `operationId` explícito em `create`/`update`, o Springdoc gera nomes instáveis (`create_1`, `update_2`); e `AnnotationDrivenReactiveDeterminationDefinitionProvider` ignora métodos anotados com `@UiSurface` na auto-inferência de escopos. | Declare `@Operation(operationId = "...")` estável e único em `create`, `update` e em cada avaliador (veja [Guia 07](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)); se `create`/`update` tiverem `@UiSurface`, informe `createOperationId`/`updateOperationId` explicitamente. |
| **Usar `operationId` dentro de `@DeterminationScope`** | O atributo da anotação é **`schemaOperationId`**, não `operationId`. | Escreva `@DeterminationScope(schemaOperationId = "patchPayrollCompensation", formMode = ReactiveDeterminationFormMode.EDIT)`. |
| **Misturar `scopes` com `createOperationId` / `updateOperationId`** | A anotação proíbe combinar os dois modos no mesmo `@ReactiveDetermination`. | Use **ou** `createOperationId`/`updateOperationId` **ou** `scopes = { @DeterminationScope(...) }`. |
| **Tentar repetir `@ReactiveDetermination` no mesmo método** | `@ReactiveDetermination` **não é `@Repeatable`**. | Crie dois endpoints `@PostMapping` finos ou use um `@Bean ReactiveDeterminationDefinitionProvider`. |
| **Usar `ON_BLUR`, `MANUAL` ou `overwritePolicy`** | Não existem no contrato: `ReactiveDeterminationTriggerMode` só possui `ON_INIT`, `ON_CHANGE` e `ON_INIT_AND_CHANGE`, e não existe política de sobrescrita configurável. | Use os três valores canônicos de `ReactiveDeterminationTriggerMode` e deixe fora de `outputs` qualquer campo que o usuário deva editar manualmente. |
| **Ultrapassar 64 bindings ou navegar dentro de arrays (`*` / índices)** | O limite estrutural é `inputs.size() + outputs.size() <= 64`, e o compilador bloqueia wildcards `*` e navegação por índice em elementos de arrays (use ponteiros para propriedades escalares ou objetos aninhados como `/address/city`). | Mantenha determinações coesas e divida fluxos extensos em etapas encadeadas no DAG. |
| **Sobrepor caminhos ou criar ciclos** | Um campo não pode aparecer como input e output da mesma determinação; duas determinações no mesmo `schemaOperationId` não podem escrever no mesmo campo (ou ancestrais/filhos); ciclos `A -> B -> A` são rejeitados. | Defina um único escritor por campo de saída e mantenha o grafo estritamente acíclico. |
| **Anotar campo de prévia com `@Null`** | Se um cliente HTTP ou teste de contrato reenviar o campo preenchido pela prévia no corpo JSON, `@Null` dispara `400 Bad Request` no `@Valid`. | Use `@Schema(accessMode = Schema.AccessMode.READ_ONLY)` + `@UISchema(readOnly = true)` + `@JsonProperty(access = JsonProperty.Access.READ_ONLY)` (sem `@NotNull` e sem `@Null`). |
| **Inverter sinal aritmético ou divergir da fórmula do submit** | Se a determinação calcula `bruto - descontos` e o `create`/`update` calcula outra fórmula (ou aceita o valor do cliente sem conferir), o usuário vê uma prévia falsa ou a integridade quebra. | Extraia a regra de cálculo para um serviço de domínio puro reutilizado **tanto** pelo endpoint de determinação **quanto** pelo `create`/`update`/`patch`. |
| **Campos exclusivos de um `PatchDTO` não presentes nos DTOs principais** | O `SemanticMetadataReviewer` valida os ponteiros de `@ReactiveDetermination` contra a união de `CreateDTO`, `UpdateDTO` e `ResponseDTO`. | Mantenha os campos de formulários parciais `PATCH` alinhados às propriedades canônicas do recurso (como subconjunto de `CreateDTO`/`UpdateDTO`/`ResponseDTO`), ou registre via `ReactiveDeterminationDefinitionProvider` se o `PatchDTO` exigir um campo transitório exclusivo daquela operação. |
| **Esquecer `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`** | Quando o avaliador consulta múltiplas tabelas (ex.: colaborador + eventos aprovados + tabela fiscal), leituras sem snapshot consistente podem misturar estados concorrentes. | Anote o método de serviço avaliador com `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)` e valide existência (`404`) e escopo de tenant (`403`). |

### Validando determinações em teste unitário sem banco

Você pode validar tanto as anotações quanto a resolução estrutural em segundos, sem subir Spring Boot nem banco de dados:

```java
SemanticMetadataReviewer reviewer = new SemanticMetadataReviewer();
SemanticMetadataReviewReport report = reviewer.reviewResourceController(
        EmployeeAddressController.class,
        EmployeeAddressResponseDTO.class,
        EmployeeAddressFilterDTO.class);
// report.issues() deve conter 0 erros!

var provider = AnnotationDrivenReactiveDeterminationDefinitionProvider
        .fromControllerClasses(EmployeeAddressController.class);
List<ReactiveDeterminationDefinition> definitions = List.copyOf(provider.definitions());
// Confirma scopes, triggerMode, sourcePaths, inputs, outputs e provenance inferidos.
```

---

## Prompt recomendado para IA e checklist

### Prompt recomendado para adicionar uma determinação reativa

```text
Adicione uma Determinação Reativa canônica do praxis-metadata-starter ao recurso existente.

Regras obrigatórias:
1. Sobrescreva create (@PostMapping) e update (@PutMapping("/{id}")) no controller com @Operation(operationId = "...") estável e único (se ainda não estiverem sobrescritos).
2. Exponha um endpoint não persistente @PostMapping("/determinations/<nome>") SEM variáveis de caminho ({id}), com @Operation(operationId = "...", summary = "...", description = "..."), @ApiResponses (200/400/422), retorno ResponseEntity<MeuResponseDTO> (DTO plano, SEM embrulhar em RestApiResponse<T>) e @ReactiveDetermination(...).
3. Use o modo zero-boilerplate (@ReactiveDetermination(id = "...", triggerMode = ...)) sempre que os nomes do RequestDTO/ResponseDTO da determinação coincidirem 1:1 com CreateDTO/UpdateDTO. Quando houver renomeação, entrada contextual (triggerSource = false) ou escopo PATCH/EDIT específico, declare inputs/outputs/scopes explicitamente (lembrando que o atributo de @DeterminationScope é schemaOperationId).
4. Garanta que todos os inputs e outputs existam nos DTOs de formulário:
   - para outputs persistidos com @NotNull, NÃO marque @UISchema(readOnly = true) (claimTargets já trava o campo no Angular e prepareSubmitPayload continua enviando o valor);
   - para campos puramente informativos de prévia, use @Schema(accessMode = Schema.AccessMode.READ_ONLY) + @UISchema(readOnly = true) + @JsonProperty(access = JsonProperty.Access.READ_ONLY) (SEM @NotNull e SEM @Null).
5. Deixe fora de outputs qualquer campo que o usuário precise digitar livremente, pois outputs são travados como server-derived no formulário Angular.
6. Reutilize a mesma regra de domínio pura no serviço avaliador (com @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ), validando 404/403) e nos hooks de escrita (create/update/patch) para revalidar autoritativamente no submit.
7. Não escreva JavaScript/TypeScript manual no frontend nem x-ui.formEffects legado.
8. Valide com SemanticMetadataReviewer e AnnotationDrivenReactiveDeterminationDefinitionProvider.fromControllerClasses(...).
```

### Checklist de validação

- [ ] `create`, `update` (e eventual `patch`) possuem `@Operation(operationId = "...")` explícito e estável.
- [ ] Endpoint avaliador usa `@PostMapping` sem variáveis de caminho (`{...}`), recebe `@Valid @RequestBody` e retorna **`ResponseEntity<ResponseDTO>`** (`200 OK`, sem `RestApiResponse<T>`) e sem persistir dados.
- [ ] Serviço avaliador executa em `@Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)`, valida existência (`404`) e tenant/autorização (`403`), e compartilha a mesma regra determinística reexecutada no submit final.
- [ ] Nenhum campo editável pelo usuário foi colocado por engano em `outputs`; outputs persistidos `@NotNull` não marcam `readOnly = true`; e campos puramente informativos usam `@Schema(accessMode = READ_ONLY)` + `@UISchema(readOnly = true)` + `@JsonProperty(access = JsonProperty.Access.READ_ONLY)` (sem `@NotNull` e sem `@Null`).
- [ ] Em escopos `EDIT` com contexto `/id`, a propriedade `id` existe no `UpdateDTO`/`PatchDTO` (sem combinar `@NotNull` com `readOnly = true`) e usa `triggerSource = false`.
- [ ] `SemanticMetadataReviewer.reviewResourceController(...)` retorna zero erros e `AnnotationDrivenReactiveDeterminationDefinitionProvider.fromControllerClasses(...)` resolve todos os escopos e bindings esperados.
- [ ] `GET /schemas/filtered?path={resourcePath}&operation=post&schemaType=request` (e `put`/`patch`) publica `x-ui.reactiveDeterminations` na ordem topológica esperada, e `schemaType=response` **não** publica determinações.
- [ ] No Angular (`<praxis-dynamic-form>` / `<praxis-crud>` / `<praxis-stepper>`), preencher o campo gatilho preenche e trava os outputs sem código TypeScript customizado, e o submit bloqueia se a determinação falhar.

---

## Referências

### Documentação Interna da Praxis Platform

- [Especificação Canônica de Reactive Determinations](../spec/reactive-determinations.md)
- [Guia 01 — Backend: Aplicação Nova](GUIA-01-AI-BACKEND-APLICACAO-NOVA.md)
- [Guia 02 — Backend: Recurso Semântico Metadata-Driven](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Guia 04 — Quando usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Options e Option-Sources](OPTIONS-ENDPOINT.md)
- [Annotations Tipadas de Metadados `x-ui`](TYPED-XUI-ANNOTATIONS-GUIDE.md)
- [Ponte de Regras Governadas (`decisionKind = BUSINESS`)](GOVERNED-RULE-BRIDGE.md)
- [Conceito: Motores de Regras, Especificações e Determinações](../concepts/rules-engines-and-specifications.md) · [Hub de Conceitos Fundamentais](../concepts/index.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos, Schemas e Endereçamento:** [OpenAPI Specification 3.0 (`operationId`)](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/) · [RFC 6901 — JSON Pointer](https://datatracker.ietf.org/doc/html/rfc6901)
- **HTTP e Rastreabilidade:** [RFC 9110 — HTTP Semantics](https://datatracker.ietf.org/doc/html/rfc9110) · [W3C Trace Context](https://www.w3.org/TR/trace-context/) (rastreabilidade distribuída; header `X-Correlation-Id`) · [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/)
