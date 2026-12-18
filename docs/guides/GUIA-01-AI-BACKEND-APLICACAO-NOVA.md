# Guia 01 — IA Backend: Aplicação Nova com o Core Canônico Atual

> **Autoria de caminhos:** centralize todas as rotas reutilizadas em uma classe `final ApiPaths` do host e referencie apenas constantes de compilação em controllers, DTOs, `FilterDTO`s, comandos e registro de fontes de opções — nunca espalhe literais de URL. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).

> **Blueprint Completo (20 Pilares em 3 Fases):** antes de gerar recursos corporativos de negócio, consulte obrigatoriamente o [Guia 00 — Blueprint Completo de Recurso Praxis](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) (também embarcado no `.jar` do starter em `META-INF/praxis/AI-RESOURCE-BLUEPRINT.md`). Todo recurso corporativo deve contemplar os **20 Pilares** em **Fase 1** (100% das colunas da entidade nos DTOs, `@UISchema` editorial com labels ≤ 36 caracteres, `@MicroVisualization`, `@DomainGovernance`/`fieldAccess`, `@ResourceIdentity` rico, Quick View 360° com `@ResourceReference`, `EntityLookupDescriptor` completo e `FilterDTO` exaustivo com omnibox e `@QuickFilter`), **Fase 2** (`@UiSurface`, `@ResourceIntent`, `@WorkflowAction` com `If-Match`/`Idempotency-Key`, duplicação assistida não persistente, bulking governado nos 3 modos com `@BulkEditable`/`@BulkResourceOperation`/`@BulkOperation`, `@ResourceFact`, `@UiAnalytics` + `StatsFieldRegistry` e exportação de coleção via `CollectionExportExecutor`/`POST /export`) e **Fase 3** (invariantes transacionais `409`/`422`, `@ReactiveDetermination`, `praxis-rules-engine`, `/praxis/cockpit`, orçamento N+1 e Gate JUnit Nativo com `SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `ResourceSortRegistry` e `OptionSourcePublicationInventory`).

Este guia ensina como criar, do zero, uma **nova aplicação Spring Boot** sobre o baseline atual do `praxis-metadata-starter`, pronta para ser operada por interfaces tradicionais, UIs generativas, agentes de IA e integrações externas a partir de um único contrato semântico declarativo.

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Saber o que entregar à IA antes de gerar a aplicação | [Entrada mínima para a LLM](#entrada-mínima-para-a-llm) |
| Montar `pom.xml`, `application.yml` e classe principal sem armadilhas | [Bootstrap completo do projeto](#bootstrap-completo-do-projeto) |
| Entender estrutura de pacotes, ordem de geração e `resourcePath` vs `resourceKey` | [Estrutura, ordem e identidade](#estrutura-ordem-e-identidade) |
| Copiar um primeiro recurso mutável compilável e aprovado pelo `SemanticMetadataReviewer` | [Baseline mínimo compilável](#baseline-mínimo-compilável) |
| Criar um recurso estritamente somente leitura | [Variante somente leitura](#variante-somente-leitura) |
| Conferir a superfície de discovery e evitar erros clássicos de LLM | [Discovery e erros comuns](#discovery-que-a-aplicação-nova-deve-publicar) |
| Usar um prompt pronto e o checklist de validação final | [Prompt recomendado para IA](#prompt-recomendado-para-ia) |

---

## Objetivo

Na **Praxis Platform**, recursos, regras, ações, dados e políticas são descritos **uma única vez** no backend para que clientes Angular (`@praxisui/*`), UIs generativas e agentes de IA consumam a aplicação diretamente, dentro de limites determinísticos e *fail-closed* — sem construir uma camada paralela de IA fora do contrato real da API.

Toda aplicação nova nasce sobre a hierarquia canônica *resource-oriented*:

- `AbstractResourceController` (ou `AbstractCreateUpdateResourceController` / `AbstractUnitDeleteResourceController`, quando a exclusão for parcial ou ausente)
- `AbstractReadOnlyResourceController` (para recursos estritamente de consulta)
- `AbstractBaseResourceService` (para recursos mutáveis)
- `AbstractReadOnlyResourceService` (para recursos somente leitura)
- `ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`
- `BaseResourceRepository<E, ID>`
- `@ApiResource(value = ..., resourceKey = ...)` (meta-anotação que já inclui `@RestController` e `@RequestMapping`)

E publica, desde o primeiro recurso, a superfície de discovery da plataforma:

- `GET /schemas/filtered?path={path}&operation={method}&schemaType={request|response}` — fonte estrutural canônica consumida pelos runtimes (todo controller canônico também expõe `GET /{resource}/schemas` como atalho de redirecionamento para `path={resourcePath}/all&operation=get&schemaType=response`)
- `GET /schemas/catalog` — discovery documental dos grupos e operações (não substitui `/schemas/filtered`)
- `GET /schemas/domain?resource={resourceKey}` (ou `?group={grupo}`) — catálogo semântico de domínio e governança (`@DomainGovernance`)
- `GET /schemas/surfaces?resource={resourceKey}` — superfícies de UI declaradas e derivadas
- `GET /schemas/actions?resource={resourceKey}` — ações de workflow declaradas via `@WorkflowAction`
- `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` — capacidades operacionais da coleção e do item
- `GET /praxis/cockpit` — painel de inspeção de recursos, schemas, surfaces e ações

---

## Entrada mínima para a LLM

Para que uma IA gere um serviço novo compilável e sem adivinhações na primeira tentativa, forneça no mínimo estes 9 dados:

1. Pacote base da aplicação (ex.: `com.example.hr`)
2. Nome do módulo (ex.: `employee`)
3. Nome da entidade (ex.: `Employee`)
4. Tipo do identificador (`ID`, ex.: `Long` ou `UUID`)
5. `resourcePath` operacional (ex.: `/api/human-resources/employees`)
6. `resourceKey` semântico estável (ex.: `human-resources.employees`)
7. Grupo OpenAPI (`@ApiGroup`, ex.: `human-resources`)
8. Campos iniciais da entidade com tipos e regras básicas
9. Se o recurso é **mutável** ou **somente leitura**

Exemplo de entrada bem estruturada:

```text
Crie um serviço novo Spring Boot com praxis-metadata-starter.

Entrada canônica:
- Base package: com.example.hr
- Módulo: employee
- Entidade: Employee
- ID: Long (identidade gerada no banco)
- Resource path: /api/human-resources/employees
- Resource key: human-resources.employees
- Api group: human-resources
- Recurso mutável: sim
- Campos:
  - id: Long
  - name: String
  - email: String
  - salary: BigDecimal
  - hireDate: LocalDate
  - active: Boolean
```

Sem essa entrada mínima, LLMs costumam errar `resourceKey`, duplicar DTOs, inverter a ordem dos parâmetros genéricos ou inventar assinaturas de mapper e service fora do baseline.

### Resultado esperado do bootstrap

Ao concluir o bootstrap, a aplicação nova deve entregar:

- `pom.xml` alinhado a Java 21 e Spring Boot 3.5.x com `praxis-metadata-starter`
- `application.yml` com OAS 3.0 explícito (`OPENAPI_3_0`), grupos OpenAPI habilitados, PostgreSQL e chaves `praxis.*` coerentes
- classe principal Spring Boot limpa (deixando a auto-configuração oficial do starter trabalhar)
- `ApiPaths.java` com constantes de compilação
- um primeiro módulo completo com entidade, repository, DTOs separados (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`), `ResourceMapper`, service e controller compiláveis
- runtime metadata-driven, filtros, opções, analytics e discovery ativos

---

## Bootstrap completo do projeto

### 1. `pom.xml` (Java 21, `-parameters`, Spring Boot 3.5.x e PostgreSQL)

O `praxis-metadata-starter` já traz transitivamente o `springdoc-openapi-starter-webmvc-ui` compatível e a infraestrutura do core. No `pom.xml` abaixo, ajuste `<praxis.core.version>` para a versão publicada mais recente da linha `8.x`:

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.5.15</version>
        <relativePath/>
    </parent>

    <groupId>com.example.hr</groupId>
    <artifactId>hr-api</artifactId>
    <version>0.1.0-SNAPSHOT</version>

    <properties>
        <java.version>21</java.version>
        <praxis.core.version>8.0.0-rc.231</praxis.core.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>io.github.codexrodrigues</groupId>
            <artifactId>praxis-metadata-starter</artifactId>
            <version>${praxis.core.version}</version>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-data-jpa</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-validation</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-actuator</artifactId>
        </dependency>
        <dependency>
            <groupId>org.postgresql</groupId>
            <artifactId>postgresql</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <configuration>
                    <release>21</release>
                    <parameters>true</parameters>
                </configuration>
            </plugin>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
                <executions>
                    <execution>
                        <goals>
                            <goal>build-info</goal>
                        </goals>
                    </execution>
                </executions>
            </plugin>
        </plugins>
    </build>
</project>
```

> **Dependências opcionais comuns em hosts reais:**
> - **Segurança HTTP:** adicione `spring-boot-starter-security` quando o host expuser autenticação/autorização real (e configure o `SecurityFilterChain` conforme o perfil de acesso do projeto).
> - **MapStruct e Lombok:** os exemplos deste guia usam getters/setters explícitos e mapper manual para compilar sem processadores extras. Se o seu host adotar MapStruct + Lombok, alinhe as versões com o starter (ou configure `<annotationProcessorPaths>` com `lombok`, `lombok-mapstruct-binding` e `mapstruct-processor`, nessa ordem, e exclua `lombok` no `spring-boot-maven-plugin`).
> - **Banco em testes:** não substitua PostgreSQL por H2 para homologar SQL, tipos nativos (`CHAR`, `JSONB`) ou `ddl-auto: validate`; separe testes unitários/metadados sem banco de testes de integração contra um banco PostgreSQL real isolado.

### 2. `src/main/resources/application.yml`

```yaml
server:
  port: ${SERVER_PORT:8080}
  forward-headers-strategy: framework

spring:
  application:
    name: hr-api
  datasource:
    # Em desenvolvimento local, evite forçar sslmode=require se o PostgreSQL local não usar TLS.
    # Em homologação/produção (ou bancos gerenciados), informe ?sslmode=require via SPRING_DATASOURCE_URL.
    url: ${SPRING_DATASOURCE_URL:jdbc:postgresql://localhost:5432/praxisdb}
    username: ${SPRING_DATASOURCE_USERNAME:praxis_user}
    password: ${SPRING_DATASOURCE_PASSWORD:}
    driver-class-name: org.postgresql.Driver
  jpa:
    open-in-view: false
    hibernate:
      ddl-auto: ${SPRING_JPA_HIBERNATE_DDL_AUTO:validate}
    properties:
      hibernate:
        format_sql: false
        jdbc:
          time_zone: UTC

springdoc:
  api-docs:
    enabled: true
    path: /v3/api-docs
    # Explicite OAS 3.0: o Springdoc 2.8.x usa OAS 3.1 por padrão,
    # mas o baseline homologado do praxis-metadata-starter é OPENAPI_3_0.
    version: OPENAPI_3_0
    groups:
      enabled: true
  swagger-ui:
    path: /swagger-ui.html
  writer-with-order-by-keys: true

praxis:
  pagination:
    max-size: 200
  query:
    by-ids:
      max: 200
  stats:
    enabled: true
  resource-version:
    etag:
      secret: ${PRAXIS_RESOURCE_VERSION_ETAG_SECRET:praxis-dev-etag-secret-change-in-production-32bytes}
```

Pontos críticos desta configuração:

- **`springdoc.api-docs.version: OPENAPI_3_0` e `springdoc.api-docs.groups.enabled: true`:** obrigatórios no baseline atual. O Springdoc 2.8.x mudou o padrão para OpenAPI 3.1, enquanto a projeção `x-ui` e `/schemas/filtered` são homologados sobre **OpenAPI 3.0** com grupos dinâmicos habilitados.
- **`server.forward-headers-strategy: framework`:** evita que links HATEOAS e referências de schema vazem `http://localhost` ou portas internas quando a aplicação roda atrás de reverse proxy ou ingress.
- **Sem `hibernate.dialect` explícito:** no Hibernate 6 (Spring Boot 3.5), o dialeto PostgreSQL é detectado automaticamente; declarar `org.hibernate.dialect.PostgreSQLDialect` gera avisos de depreciação (`HHH90000025`).
- **`praxis.stats.enabled: true`:** o padrão do starter é `false`; sem essa propriedade, os endpoints `/stats/*` permanecem inativos mesmo quando `StatsFieldRegistry` está configurado no service.
- **`praxis.resource-version.etag.secret`:** ativa o `ResourceVersionEtagService` para emissão e validação de `ETag`/`If-Match` em recursos versionados. Em produção, injete um segredo forte via variável de ambiente.

### 3. Classe Principal (`HrApplication.java`)

```java
package com.example.hr;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class HrApplication {

    public static void main(String[] args) {
        SpringApplication.run(HrApplication.class, args);
    }
}
```

> **Por que NÃO adicionar `"org.praxisplatform.uischema"` em `scanBasePackages`?**
> O `praxis-metadata-starter` registra suas auto-configurações oficialmente via `META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`, respeitando a ordem entre `PraxisMetadataAutoConfiguration`, `SpringDocConfiguration` e as condições `@ConditionalOnProperty` / `@ConditionalOnMissingBean`. Incluir `"org.praxisplatform.uischema"` no `@SpringBootApplication` do host varre estereótipos internos de pacotes propositalmente excluídos (como `OrderedOpenApiJsonResponse` e controladores administrativos condicionais), podendo burlar `@ConditionalOnProperty` e alterar a ordem de registro de beans no Spring Boot 3.5.

---

## Estrutura, ordem e identidade

### Estrutura de pacotes recomendada

```text
src/main/java/{base-package}/
├── {App}Application.java
├── constants/
│   └── ApiPaths.java
└── {modulo}/
    ├── controller/
    │   └── {Resource}Controller.java
    ├── dto/
    │   ├── {Resource}ResponseDTO.java
    │   ├── Create{Resource}DTO.java
    │   ├── Update{Resource}DTO.java
    │   └── filter/
    │       └── {Resource}FilterDTO.java
    ├── entity/
    │   └── {Resource}.java
    ├── mapper/
    │   └── {Resource}Mapper.java
    ├── repository/
    │   └── {Resource}Repository.java
    └── service/
        └── {Resource}Service.java
```

### Ordem segura para a LLM gerar os arquivos

Quando a IA começa pelo controller, tende a inventar nomes de métodos e tipos incompatíveis com o restante das camadas. A ordem mais confiável é:

1. `ApiPaths.java`
2. Entidade JPA (com `@GeneratedValue`, `@Column`, `@OptionLabel` e `@DefaultSortColumn`)
3. Repository (`extends BaseResourceRepository<E, ID>`)
4. DTOs (`ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`)
5. Mapper (`implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`)
6. Service (`extends AbstractBaseResourceService` ou `AbstractReadOnlyResourceService`)
7. Controller (`extends AbstractResourceController` ou `AbstractReadOnlyResourceController`)
8. Superfícies e capacidades adicionais (`@UiSurface`, `@ResourceIntent`, `@WorkflowAction`, `CollectionExportExecutor` etc.)

### Como pensar `resourcePath` vs `resourceKey`

| Conceito | Papel | Exemplo |
|---|---|---|
| `resourcePath` | URL operacional HTTP onde o recurso responde | `/api/human-resources/employees` |
| `resourceKey` | Identidade semântica estável do recurso na plataforma | `human-resources.employees` |

O `resourceKey` alimenta diretamente:

- `GET /schemas/surfaces?resource={resourceKey}`
- `GET /schemas/actions?resource={resourceKey}`
- `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities`
- referências cruzadas em `@ResourceReference(resourceKey = ...)` e `@ResourceFact`

**Regra prática:** se a URL operacional mudar, preserve o mesmo `resourceKey`; só altere `resourceKey` se a identidade semântica do recurso no domínio mudar.

---

## Baseline mínimo compilável

O exemplo abaixo implementa o recurso `Employee` (`human-resources.employees`) de ponta a ponta, **compilável e aderente às regras do `SemanticMetadataReviewer`** (identidade no `ResponseDTO`, zero sobreposição entre `metadataFields` e `quickViewVisible`, autorreferência `@ResourceReference` no campo de título e `@UiSurface(id = "detail")` em `getById`).

### 1. `ApiPaths.java`

```java
package com.example.hr.constants;

public final class ApiPaths {

    private ApiPaths() {
    }

    public static final class HumanResources {
        public static final String EMPLOYEES = "/api/human-resources/employees";
        public static final String PAYROLL_VIEW = "/api/human-resources/payroll-view";

        private HumanResources() {
        }
    }
}
```

### 2. Entidade (`Employee.java`)

```java
package com.example.hr.employee.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import org.praxisplatform.uischema.annotation.OptionLabel;
import org.praxisplatform.uischema.service.base.annotation.DefaultSortColumn;

import java.math.BigDecimal;
import java.time.LocalDate;

@Entity
@Table(name = "employees")
public class Employee {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @DefaultSortColumn(priority = 1, ascending = true)
    @Column(name = "name", nullable = false, length = 200)
    private String name;

    @Column(name = "email", nullable = false, length = 200)
    private String email;

    @Column(name = "salary", nullable = false, precision = 15, scale = 2)
    private BigDecimal salary;

    @Column(name = "hire_date", nullable = false)
    private LocalDate hireDate;

    @Column(name = "active", nullable = false)
    private Boolean active = Boolean.TRUE;

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    @OptionLabel
    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = email;
    }

    public BigDecimal getSalary() {
        return salary;
    }

    public void setSalary(BigDecimal salary) {
        this.salary = salary;
    }

    public LocalDate getHireDate() {
        return hireDate;
    }

    public void setHireDate(LocalDate hireDate) {
        this.hireDate = hireDate;
    }

    public Boolean getActive() {
        return active;
    }

    public void setActive(Boolean active) {
        this.active = active;
    }
}
```

> **Atenção:** sempre declare `@GeneratedValue` (ou gere o identificador explicitamente no `Service`/`Mapper`) quando `CreateDTO` ignorar `id`. Uma entidade com `@Id` nu sem estratégia de geração falha em runtime com `IdentifierGenerationException` no primeiro `POST`.

### 3. Repository (`EmployeeRepository.java`)

```java
package com.example.hr.employee.repository;

import com.example.hr.employee.entity.Employee;
import org.praxisplatform.uischema.repository.base.BaseResourceRepository;

public interface EmployeeRepository extends BaseResourceRepository<Employee, Long> {
}
```

### 4. DTOs separados (`ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`)

#### `EmployeeResponseDTO.java`

Observe cinco detalhes essenciais para aprovação no `SemanticMetadataReviewer` e renderização limpa no Angular:

1. **`@ResourceIdentity` no `ResponseDTO`:** obrigatório com `keyField`, `titleField` e entre **2 e 3** campos em `metadataFields` (quando houver ao menos 2 campos escalares elegíveis).
2. **Sem duplicação no Quick View:** campos já listados em `@ResourceIdentity` (`keyField`, `titleField`, `subtitleField`, `avatarField`, `metadataFields`) **não** devem receber `quickViewVisible = true`; marque `quickViewVisible = true` apenas nos atributos complementares (aqui, `salary`).
3. **Autorreferência para Quick View 360°:** o campo declarado como `titleField` (`name`) declara `@ResourceReference` apontando para o próprio `resourceKey`, `surfaceId = "detail"` e **`previewSurfaceId = "detail"`** (obrigatório no `SemanticMetadataReviewer`; sem `previewSurfaceId`, a auditoria falha com `resource-reference-preview-surface-missing`).
4. **Ordenação globalmente crescente (`order`):** use valores crescentes ao longo de todo o DTO (`1, 10, 20, 30, 40, 50`) em vez de reiniciar em `10` a cada `group` — assim a ordem permanece previsível tanto em formulários agrupados quanto em tabelas planas (`@praxisui/table`) sem `@TableView`.
5. **Presets enxutos (`@DomainGovernance` e `@UISchema`):** `DomainGovernancePreset` reduz repetição mantendo 100% da semântica em `x-domain-governance` e `/schemas/domain`, enquanto `UISchemaPreset.MONETARY_AMOUNT` e `UISchemaPreset.BOOLEAN_FLAG` já preenchem `type`, `controlType`, `numericFormat`, `icon` e `toneTrue`/`toneFalse` automaticamente.

```java
package com.example.hr.employee.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.annotation.DomainGovernance;
import org.praxisplatform.uischema.annotation.DomainGovernancePreset;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.ResourceReference;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.math.BigDecimal;
import java.time.LocalDate;

@Schema(
    name = "EmployeeResponseDTO",
    description = "Visão cadastral e funcional do colaborador no domínio de RH, reunindo identificação, contato, remuneração base, data de admissão e situação operacional."
)
@ResourceIdentity(
    keyField = "id",
    titleField = "name",
    subtitleField = "email",
    metadataFields = {"hireDate", "active"},
    displayLabelField = "name"
)
public class EmployeeResponseDTO {

    @Schema(description = "Identificador único do registro do colaborador no cadastro de RH.", example = "101")
    @UISchema(
        preset = UISchemaPreset.ENTERPRISE_ID,
        label = "ID",
        type = FieldDataType.NUMBER,
        numericFormat = NumericFormat.INTEGER,
        readOnly = true,
        formHidden = true,
        group = "Identificação",
        order = 1,
        icon = "tag"
    )
    private Long id;

    @ResourceReference(
        resourceKey = "human-resources.employees",
        valueField = "id",
        surfaceId = "detail",
        previewSurfaceId = "detail",
        detailPresentation = "drawer"
    )
    @Schema(description = "Nome civil completo do colaborador utilizado em contratos, listagens operacionais e identificação funcional.", example = "Ana Beatriz Costa")
    @UISchema(
        preset = UISchemaPreset.ENTERPRISE_NAME,
        label = "Nome",
        group = "Identificação",
        order = 10,
        icon = "badge",
        helpText = "Nome civil completo do colaborador."
    )
    private String name;

    @DomainGovernance(
        preset = DomainGovernancePreset.LGPD_PERSONAL_CONTACT,
        reason = "Canal de contato corporativo e pessoal do colaborador."
    )
    @Schema(description = "Endereço de e-mail corporativo do colaborador utilizado para comunicações oficiais e notificações.", example = "ana.costa@empresa.com.br")
    @UISchema(
        label = "E-mail",
        type = FieldDataType.EMAIL,
        controlType = FieldControlType.EMAIL_INPUT,
        group = "Identificação",
        order = 20,
        icon = "email",
        helpText = "Endereço de e-mail corporativo ativo."
    )
    private String email;

    @DomainGovernance(
        preset = DomainGovernancePreset.CONFIDENTIAL_FINANCIAL,
        reason = "Remuneração contratual individual sujeita a sigilo salarial."
    )
    @Schema(description = "Remuneração mensal base vigente do colaborador em moeda corrente.", example = "12500.00")
    @UISchema(
        preset = UISchemaPreset.MONETARY_AMOUNT,
        label = "Salário Base",
        group = "Vínculo e Remuneração",
        order = 30,
        quickViewVisible = true,
        quickViewOrder = 10,
        helpText = "Valor bruto mensal contratado."
    )
    private BigDecimal salary;

    @Schema(description = "Data de início efetivo do vínculo do colaborador na organização.", example = "2024-03-15")
    @UISchema(
        label = "Data de Admissão",
        type = FieldDataType.DATE,
        controlType = FieldControlType.DATE_PICKER,
        numericFormat = NumericFormat.DATE,
        mask = "dd/MM/yyyy",
        group = "Vínculo e Remuneração",
        order = 40,
        icon = "event_available",
        helpText = "Data oficial de admissão."
    )
    private LocalDate hireDate;

    @Schema(description = "Indicador de vínculo ativo do colaborador; registros inativos permanecem disponíveis para histórico e auditoria.", example = "true")
    @UISchema(
        preset = UISchemaPreset.BOOLEAN_FLAG,
        label = "Ativo",
        labelTrue = "Ativo",
        labelFalse = "Inativo",
        group = "Situação Operacional",
        order = 50,
        helpText = "Indica se o colaborador está em exercício ativo."
    )
    private Boolean active;

    public Long getId() { return id; }
    public void setId(Long id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public BigDecimal getSalary() { return salary; }
    public void setSalary(BigDecimal salary) { this.salary = salary; }
    public LocalDate getHireDate() { return hireDate; }
    public void setHireDate(LocalDate hireDate) { this.hireDate = hireDate; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}
```

#### `CreateEmployeeDTO.java`

```java
package com.example.hr.employee.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.math.BigDecimal;
import java.time.LocalDate;

@JsonIgnoreProperties({"id"})
@Schema(
    name = "CreateEmployeeDTO",
    description = "Contrato de entrada para admissão e cadastro inicial de um novo colaborador no domínio de RH."
)
public class CreateEmployeeDTO {

    @NotBlank
    @Size(max = 200)
    @Schema(description = "Nome civil completo do colaborador para registro contratual.", example = "Ana Beatriz Costa")
    @UISchema(preset = UISchemaPreset.ENTERPRISE_NAME, label = "Nome", required = true, maxLength = 200, group = "Identificação", order = 10, icon = "badge", helpText = "Informe o nome civil completo.")
    private String name;

    @NotBlank
    @Email
    @Size(max = 200)
    @Schema(description = "Endereço de e-mail corporativo atribuído ao colaborador no processo de admissão.", example = "ana.costa@empresa.com.br")
    @UISchema(label = "E-mail", type = FieldDataType.EMAIL, controlType = FieldControlType.EMAIL_INPUT, required = true, maxLength = 200, group = "Identificação", order = 20, icon = "email", helpText = "Informe o e-mail corporativo.")
    private String email;

    @NotNull
    @DecimalMin("0.00")
    @Schema(description = "Salário mensal bruto inicial definido na contratação.", example = "12500.00")
    @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Salário Base", required = true, min = "0.00", group = "Vínculo e Remuneração", order = 30, helpText = "Informe a remuneração base mensal.")
    private BigDecimal salary;

    @NotNull
    @Schema(description = "Data oficial de início do vínculo contratual do colaborador.", example = "2024-03-15")
    @UISchema(label = "Data de Admissão", type = FieldDataType.DATE, controlType = FieldControlType.DATE_PICKER, numericFormat = NumericFormat.DATE, mask = "dd/MM/yyyy", required = true, group = "Vínculo e Remuneração", order = 40, icon = "event_available", helpText = "Selecione a data de admissão.")
    private LocalDate hireDate;

    @Schema(description = "Define se o registro já nasce ativo para operações imediatas.", example = "true")
    @UISchema(preset = UISchemaPreset.BOOLEAN_FLAG, label = "Ativo", labelTrue = "Ativo", labelFalse = "Inativo", group = "Situação Operacional", order = 50, helpText = "Marque para ativar o colaborador imediatamente.")
    private Boolean active = Boolean.TRUE;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public BigDecimal getSalary() { return salary; }
    public void setSalary(BigDecimal salary) { this.salary = salary; }
    public LocalDate getHireDate() { return hireDate; }
    public void setHireDate(LocalDate hireDate) { this.hireDate = hireDate; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}
```

#### `UpdateEmployeeDTO.java`

```java
package com.example.hr.employee.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.extension.annotation.UISchemaPreset;

import java.math.BigDecimal;
import java.time.LocalDate;

@JsonIgnoreProperties({"id"})
@Schema(
    name = "UpdateEmployeeDTO",
    description = "Contrato de atualização cadastral e contratual de um colaborador existente, preservando a identidade da rota."
)
public class UpdateEmployeeDTO {

    @NotBlank
    @Size(max = 200)
    @Schema(description = "Nome civil completo atualizado do colaborador.", example = "Ana Beatriz Costa")
    @UISchema(preset = UISchemaPreset.ENTERPRISE_NAME, label = "Nome", required = true, maxLength = 200, group = "Identificação", order = 10, icon = "badge", helpText = "Atualize o nome civil completo se necessário.")
    private String name;

    @NotBlank
    @Email
    @Size(max = 200)
    @Schema(description = "Endereço de e-mail corporativo atualizado do colaborador.", example = "ana.costa@empresa.com.br")
    @UISchema(label = "E-mail", type = FieldDataType.EMAIL, controlType = FieldControlType.EMAIL_INPUT, required = true, maxLength = 200, group = "Identificação", order = 20, icon = "email", helpText = "Atualize o e-mail corporativo.")
    private String email;

    @NotNull
    @DecimalMin("0.00")
    @Schema(description = "Salário mensal base vigente após revisão ou enquadramento.", example = "13200.00")
    @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Salário Base", required = true, min = "0.00", group = "Vínculo e Remuneração", order = 30, helpText = "Informe o salário base vigente.")
    private BigDecimal salary;

    @NotNull
    @Schema(description = "Data oficial de admissão registrada no vínculo.", example = "2024-03-15")
    @UISchema(label = "Data de Admissão", type = FieldDataType.DATE, controlType = FieldControlType.DATE_PICKER, numericFormat = NumericFormat.DATE, mask = "dd/MM/yyyy", required = true, group = "Vínculo e Remuneração", order = 40, icon = "event_available", helpText = "Data de início do vínculo.")
    private LocalDate hireDate;

    @NotNull
    @Schema(description = "Indicador de vínculo ativo do colaborador no cadastro.", example = "true")
    @UISchema(preset = UISchemaPreset.BOOLEAN_FLAG, label = "Ativo", labelTrue = "Ativo", labelFalse = "Inativo", group = "Situação Operacional", order = 50, helpText = "Indica se o vínculo permanece ativo.")
    private Boolean active;

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public BigDecimal getSalary() { return salary; }
    public void setSalary(BigDecimal salary) { this.salary = salary; }
    public LocalDate getHireDate() { return hireDate; }
    public void setHireDate(LocalDate hireDate) { this.hireDate = hireDate; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
}
```

#### `EmployeeFilterDTO.java`

Inclui busca ampla (*omnibox*) via `@Filterable(relations = {...}, primarySearch = true)` além de filtros dedicados por texto, booleano, faixa numérica, intervalo de datas e janela móvel de dias:

```java
package com.example.hr.employee.dto.filter;

import io.swagger.v3.oas.annotations.media.Schema;
import org.praxisplatform.uischema.FieldControlType;
import org.praxisplatform.uischema.FieldDataType;
import org.praxisplatform.uischema.NumericFormat;
import org.praxisplatform.uischema.extension.annotation.UISchema;
import org.praxisplatform.uischema.filter.annotation.Filterable;
import org.praxisplatform.uischema.filter.dto.GenericFilterDTO;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

@Schema(
    name = "EmployeeFilterDTO",
    description = "Critérios de busca avançada de colaboradores por busca ampla, identificação, situação cadastral, faixa salarial e janelas de admissão."
)
public class EmployeeFilterDTO implements GenericFilterDTO {

    @Schema(description = "Termo livre pesquisado simultaneamente no nome e no e-mail corporativo do colaborador.")
    @UISchema(label = "Busca Rápida", controlType = FieldControlType.SEARCH_INPUT, order = 5, icon = "search", helpText = "Pesquise por nome ou e-mail.")
    @Filterable(operation = Filterable.FilterOperation.LIKE, relations = {"name", "email"}, primarySearch = true)
    private String searchTerm;

    @Schema(description = "Trecho do nome civil do colaborador para busca textual parcial.")
    @UISchema(label = "Nome", controlType = FieldControlType.INPUT, order = 10, icon = "badge", helpText = "Digite parte do nome do colaborador.")
    @Filterable(operation = Filterable.FilterOperation.LIKE)
    private String name;

    @Schema(description = "Situação operacional do vínculo para restringir a listagem a ativos ou inativos.")
    @UISchema(label = "Ativo", type = FieldDataType.BOOLEAN, controlType = FieldControlType.CHECKBOX, order = 20, icon = "toggle_on", helpText = "Filtrar apenas colaboradores ativos ou inativos.")
    @Filterable(operation = Filterable.FilterOperation.EQUAL, inline = true)
    private Boolean active;

    @Schema(description = "Faixa de remuneração base mensal (mínimo e máximo) para recortes orçamentários.")
    @UISchema(label = "Faixa Salarial", type = FieldDataType.NUMBER, controlType = FieldControlType.PRICE_RANGE, numericFormat = NumericFormat.CURRENCY, numericStep = "0.01", order = 30, icon = "payments", helpText = "Informe o salário mínimo e máximo.")
    @Filterable(operation = Filterable.FilterOperation.BETWEEN, relation = "salary")
    private List<BigDecimal> salaryBetween;

    @Schema(description = "Intervalo de datas de admissão para análise de coortes de contratação.")
    @UISchema(label = "Período de Admissão", type = FieldDataType.DATE, controlType = FieldControlType.DATE_RANGE, order = 40, icon = "event", helpText = "Selecione a data inicial e final de admissão.")
    @Filterable(operation = Filterable.FilterOperation.BETWEEN, relation = "hireDate")
    private List<LocalDate> hireDateRange;

    @Schema(description = "Quantidade de dias recentes para localizar colaboradores admitidos na última janela móvel.")
    @UISchema(label = "Admitidos nos últimos (dias)", type = FieldDataType.NUMBER, controlType = FieldControlType.INPUT, order = 50, icon = "history", helpText = "Ex.: 30 para admitidos nos últimos 30 dias.")
    @Filterable(operation = Filterable.FilterOperation.IN_LAST_DAYS, relation = "hireDate")
    private Integer hireDateLastDays;

    public String getSearchTerm() { return searchTerm; }
    public void setSearchTerm(String searchTerm) { this.searchTerm = searchTerm; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public Boolean getActive() { return active; }
    public void setActive(Boolean active) { this.active = active; }
    public List<BigDecimal> getSalaryBetween() { return salaryBetween; }
    public void setSalaryBetween(List<BigDecimal> salaryBetween) { this.salaryBetween = salaryBetween; }
    public List<LocalDate> getHireDateRange() { return hireDateRange; }
    public void setHireDateRange(List<LocalDate> hireDateRange) { this.hireDateRange = hireDateRange; }
    public Integer getHireDateLastDays() { return hireDateLastDays; }
    public void setHireDateLastDays(Integer hireDateLastDays) { this.hireDateLastDays = hireDateLastDays; }
}
```

### 5. Resource Mapper (`EmployeeMapper.java`)

```java
package com.example.hr.employee.mapper;

import com.example.hr.employee.dto.CreateEmployeeDTO;
import com.example.hr.employee.dto.EmployeeResponseDTO;
import com.example.hr.employee.dto.UpdateEmployeeDTO;
import com.example.hr.employee.entity.Employee;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.springframework.stereotype.Component;

@Component
public class EmployeeMapper implements ResourceMapper<
        Employee,
        EmployeeResponseDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO,
        Long> {

    @Override
    public EmployeeResponseDTO toResponse(Employee entity) {
        EmployeeResponseDTO dto = new EmployeeResponseDTO();
        dto.setId(entity.getId());
        dto.setName(entity.getName());
        dto.setEmail(entity.getEmail());
        dto.setSalary(entity.getSalary());
        dto.setHireDate(entity.getHireDate());
        dto.setActive(entity.getActive());
        return dto;
    }

    @Override
    public Employee newEntity(CreateEmployeeDTO dto) {
        Employee entity = new Employee();
        entity.setName(dto.getName());
        entity.setEmail(dto.getEmail());
        entity.setSalary(dto.getSalary());
        entity.setHireDate(dto.getHireDate());
        entity.setActive(dto.getActive() != null ? dto.getActive() : Boolean.TRUE);
        return entity;
    }

    @Override
    public void applyUpdate(Employee entity, UpdateEmployeeDTO dto) {
        // Nunca sobrescreva entity.setId(...) nem chaves técnicas pertencentes à rota.
        entity.setName(dto.getName());
        entity.setEmail(dto.getEmail());
        entity.setSalary(dto.getSalary());
        entity.setHireDate(dto.getHireDate());
        entity.setActive(dto.getActive());
    }

    @Override
    public Long extractId(Employee entity) {
        return entity.getId();
    }
}
```

### 6. Service canônico (`EmployeeService.java`)

```java
package com.example.hr.employee.service;

import com.example.hr.employee.dto.CreateEmployeeDTO;
import com.example.hr.employee.dto.EmployeeResponseDTO;
import com.example.hr.employee.dto.UpdateEmployeeDTO;
import com.example.hr.employee.dto.filter.EmployeeFilterDTO;
import com.example.hr.employee.entity.Employee;
import com.example.hr.employee.mapper.EmployeeMapper;
import com.example.hr.employee.repository.EmployeeRepository;
import org.praxisplatform.uischema.mapper.base.ResourceMapper;
import org.praxisplatform.uischema.service.base.AbstractBaseResourceService;
import org.praxisplatform.uischema.stats.StatsFieldRegistry;
import org.praxisplatform.uischema.stats.StatsSupportConfig;
import org.praxisplatform.uischema.stats.StatsSupportMode;
import org.springframework.stereotype.Service;

import java.util.Optional;

@Service
public class EmployeeService extends AbstractBaseResourceService<
        Employee,
        EmployeeResponseDTO,
        Long,
        EmployeeFilterDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO> {

    private static final StatsFieldRegistry STATS_FIELDS = StatsFieldRegistry.builder()
            .categoricalGroupByBucket("active", "active")
            .temporalTimeSeriesField("hireDate", "hireDate")
            .numericHistogramMeasureField("salary", "salary")
            .build();

    private final EmployeeMapper mapper;

    public EmployeeService(EmployeeRepository repository, EmployeeMapper mapper) {
        super(repository, Employee.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<Employee, EmployeeResponseDTO, CreateEmployeeDTO, UpdateEmployeeDTO, Long> getResourceMapper() {
        return mapper;
    }

    @Override
    public Optional<String> getDatasetVersion() {
        return Optional.of("Employee:" + getRepository().count());
    }

    @Override
    public StatsFieldRegistry getStatsFieldRegistry() {
        return STATS_FIELDS;
    }

    @Override
    public StatsSupportConfig getStatsSupportConfig() {
        return StatsSupportConfig.builder()
                .groupBy(StatsSupportMode.AUTO)
                .timeSeries(StatsSupportMode.AUTO)
                .distribution(StatsSupportMode.AUTO)
                .comparison(StatsSupportMode.AUTO)
                .build();
    }
}
```

> **Dicas sobre o Service:**
> - **`StatsSupportConfig`:** `StatsSupportConfig.builder()` (e `StatsSupportConfig.defaults()`) já inicializa `groupBy`, `timeSeries`, `distribution` e `comparison` como `StatsSupportMode.AUTO`. Prefira sempre `getStatsSupportConfig()` em vez dos antigos métodos individuais `get*StatsSupportMode()`, que estão depreciados no baseline atual.
> - **`getDatasetVersion()`:** o uso de `getRepository().count()` acima é apenas uma ilustração enxuta de bootstrap (emite `X-Data-Version`). Em produção, prefira compor a versão com um marcador de mutação (como `MAX(updatedAt)` ou contador de revisão) para que atualizações `PUT` in-place também invalidem o cache de opções sem adicionar `COUNT(*)` redundantes — ou mantenha o padrão herdado `Optional.empty()` quando não precisar de versionamento de dataset.

### 7. Controller canônico (`EmployeeController.java`)

```java
package com.example.hr.employee.controller;

import com.example.hr.constants.ApiPaths;
import com.example.hr.employee.dto.CreateEmployeeDTO;
import com.example.hr.employee.dto.EmployeeResponseDTO;
import com.example.hr.employee.dto.UpdateEmployeeDTO;
import com.example.hr.employee.dto.filter.EmployeeFilterDTO;
import com.example.hr.employee.service.EmployeeService;
import io.swagger.v3.oas.annotations.Operation;
import org.praxisplatform.uischema.annotation.ApiGroup;
import org.praxisplatform.uischema.annotation.ApiResource;
import org.praxisplatform.uischema.annotation.FilterCriterion;
import org.praxisplatform.uischema.annotation.QuickFilter;
import org.praxisplatform.uischema.annotation.QuickFilterTone;
import org.praxisplatform.uischema.annotation.ResourceIdentity;
import org.praxisplatform.uischema.annotation.UiSurface;
import org.praxisplatform.uischema.controller.base.AbstractResourceController;
import org.praxisplatform.uischema.rest.response.RestApiResponse;
import org.praxisplatform.uischema.surface.SurfaceKind;
import org.praxisplatform.uischema.surface.SurfaceScope;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@ApiResource(
    value = ApiPaths.HumanResources.EMPLOYEES,
    resourceKey = "human-resources.employees",
    title = "Colaboradores",
    description = "Gestão cadastral, remuneração base e situação operacional de colaboradores.",
    icon = "groups",
    visualTone = "human-resources",
    identity = @ResourceIdentity(
        keyField = "id",
        titleField = "name",
        subtitleField = "email",
        metadataFields = {"hireDate", "active"},
        displayLabelField = "name"
    ),
    quickFilters = {
        @QuickFilter(
            id = "active",
            label = "Ativos",
            icon = "check_circle",
            tone = QuickFilterTone.SUCCESS,
            description = "Colaboradores com vínculo ativo.",
            criteria = @FilterCriterion(field = "active", bool = true)
        ),
        @QuickFilter(
            id = "inactive",
            label = "Inativos",
            icon = "remove_circle_outline",
            tone = QuickFilterTone.NEUTRAL,
            description = "Colaboradores desligados ou com vínculo encerrado.",
            criteria = @FilterCriterion(field = "active", bool = false)
        )
    }
)
@ApiGroup("human-resources")
public class EmployeeController extends AbstractResourceController<
        EmployeeResponseDTO,
        Long,
        EmployeeFilterDTO,
        CreateEmployeeDTO,
        UpdateEmployeeDTO> {

    private final EmployeeService service;

    public EmployeeController(EmployeeService service) {
        this.service = service;
    }

    @Override
    protected EmployeeService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(EmployeeResponseDTO dto) {
        return dto.getId();
    }

    @Override
    @GetMapping("/{id}")
    @Operation(
        summary = "Detalhes do colaborador",
        description = "Retorna os dados cadastrais, remuneração base e situação operacional do colaborador."
    )
    @UiSurface(
        id = "detail",
        kind = SurfaceKind.VIEW,
        scope = SurfaceScope.ITEM,
        title = "Detalhes do Colaborador",
        description = "Visualização completa dos dados cadastrais, remuneração e situação operacional do colaborador.",
        intent = "detail",
        icon = "badge",
        order = 10
    )
    public ResponseEntity<RestApiResponse<EmployeeResponseDTO>> getById(@PathVariable Long id) {
        return super.getById(id);
    }
}
```

> **Consistência de `@ResourceIdentity` e `@UiSurface`:**
> - No `SemanticMetadataReviewer`, `@ResourceIdentity` no `ResponseDTO` é obrigatório. Você pode deixá-lo como fonte única no `ResponseDTO` ou espelhá-lo em `@ApiResource(identity = ...)` como acima; se declarar em ambos, os dois blocos precisam coincidir exatamente (`resource-identity-controller-dto-mismatch`).
> - Quando `@UiSurface(id = "detail", ...)` é declarado explicitamente em `getById`, o starter substitui a surface automática `detail` sem duplicação. Em superfícies de produção que projetam dados pessoais ou sensíveis (LGPD), recomenda-se também declarar o par `legalPurpose` + `legalBasisRef` em `@UiSurface`.

---

## Variante somente leitura

Quando o recurso representa uma consulta, projeção ou view de banco sem mutação:

- estenda `AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>` no controller
- estenda `AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>` no service
- implemente `ResourceMapper<E, ResponseDTO, Void, Void, ID>` no mapper (lançando `UnsupportedOperationException` em `newEntity` e `applyUpdate`, já que não existe interface separada de mapper somente leitura)
- **não gere** `CreateDTO`, `UpdateDTO` nem rotas `POST`, `PUT` ou `DELETE`
- mantenha no `ResponseDTO` e no controller os mesmos requisitos do `SemanticMetadataReviewer` (`@ResourceIdentity`, `@ResourceReference` com `previewSurfaceId`, mínimo de 2 `@QuickFilter`s e `@UiSurface(id = "detail")` em `getById`)

### Service somente leitura

```java
@Service
public class PayrollViewService extends AbstractReadOnlyResourceService<
        PayrollView,
        PayrollViewResponseDTO,
        Long,
        PayrollViewFilterDTO> {

    private final PayrollViewMapper mapper;

    public PayrollViewService(PayrollViewRepository repository, PayrollViewMapper mapper) {
        super(repository, PayrollView.class);
        this.mapper = mapper;
    }

    @Override
    protected ResourceMapper<PayrollView, PayrollViewResponseDTO, ?, ?, Long> getResourceMapper() {
        return mapper;
    }
}
```

### Controller somente leitura

```java
@ApiResource(
    value = ApiPaths.HumanResources.PAYROLL_VIEW,
    resourceKey = "human-resources.payroll-view",
    title = "Espelho de Folha",
    description = "Consulta consolidada de proventos, descontos e líquido de folha por competência.",
    icon = "receipt_long",
    quickFilters = {
        @QuickFilter(
            id = "closed",
            label = "Fechadas",
            icon = "lock",
            tone = QuickFilterTone.SUCCESS,
            description = "Competências já homologadas e fechadas.",
            criteria = @FilterCriterion(field = "closed", bool = true)
        ),
        @QuickFilter(
            id = "open",
            label = "Em Aberto",
            icon = "pending",
            tone = QuickFilterTone.WARNING,
            description = "Competências ainda em apuração.",
            criteria = @FilterCriterion(field = "closed", bool = false)
        )
    }
)
@ApiGroup("human-resources")
public class PayrollViewController extends AbstractReadOnlyResourceController<
        PayrollViewResponseDTO,
        Long,
        PayrollViewFilterDTO> {

    private final PayrollViewService service;

    public PayrollViewController(PayrollViewService service) {
        this.service = service;
    }

    @Override
    protected PayrollViewService getService() {
        return service;
    }

    @Override
    protected Long getResponseId(PayrollViewResponseDTO dto) {
        return dto.getId();
    }

    @Override
    @GetMapping("/{id}")
    @Operation(summary = "Detalhes do espelho de folha")
    @UiSurface(
        id = "detail",
        kind = SurfaceKind.VIEW,
        scope = SurfaceScope.ITEM,
        title = "Detalhes do Espelho de Folha",
        description = "Visualização consolidada da competência selecionada.",
        intent = "detail",
        icon = "receipt_long",
        order = 10
    )
    public ResponseEntity<RestApiResponse<PayrollViewResponseDTO>> getById(@PathVariable Long id) {
        return super.getById(id);
    }
}
```

---

## Discovery que a aplicação nova deve publicar

No baseline atual, um host novo expõe automaticamente a superfície completa de discovery:

| Endpoint | Papel na plataforma |
|---|---|
| `GET /schemas/filtered?path={path}&operation={method}&schemaType={request\|response}` | Fonte estrutural canônica consumida por formulários, tabelas, CRUD e IA (use caminhos de operação reais, como `{resourcePath}/all`, `{resourcePath}/filter` ou `{resourcePath}/{id}`; o atalho `GET /{resource}/schemas` redireciona para `path={resourcePath}/all&operation=get&schemaType=response`) |
| `GET /schemas/catalog` | Índice documental de grupos e operações (não substitui `/schemas/filtered`) |
| `GET /schemas/domain?resource={resourceKey}` (ou `?group={grupo}`) | Catálogo semântico de domínio e governança (`@DomainGovernance`) — exige exatamente um entre `resource`/`resourceKey` ou `group` (chamar sem parâmetro retorna `400`) |
| `GET /schemas/surfaces?resource={resourceKey}` | Superfícies de UI do recurso (`list` e `detail` em todo controller canônico; `create` e `edit` apenas em recursos mutáveis; mais surfaces explícitas via `@UiSurface`) |
| `GET /schemas/actions?resource={resourceKey}` | Comandos explícitos via `@WorkflowAction` — retorna **`404`** quando o recurso não declara nenhuma ação de workflow |
| `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` | Capacidades operacionais efetivas de coleção e item, sem virar uma segunda fonte de verdade do schema |
| `GET /praxis/cockpit` | Cockpit técnico embutido para inspeção de recursos, schemas e discovery |

---

## Erros mais comuns de LLM ao criar uma aplicação nova

- **Declarar `@RestController` junto com `@ApiResource`** — `@ApiResource` já é meta-anotada com `@RestController` e `@RequestMapping`.
- **Incluir `"org.praxisplatform.uischema"` em `@SpringBootApplication(scanBasePackages = ...)`** — quebra a fronteira de auto-configuração do starter no Spring Boot 3.5 e ativa estereótipos condicionais indevidamente.
- **Esquecer `springdoc.api-docs.version: OPENAPI_3_0` e `springdoc.api-docs.groups.enabled: true`** — o Springdoc 2.8.x publica OAS 3.1 por padrão, fora do baseline homologado.
- **Esquecer `@GeneratedValue` na entidade** quando `CreateDTO` ignora `id` — provoca `IdentifierGenerationException` no primeiro `POST`.
- **Inverter a ordem dos parâmetros genéricos** entre:
  - `ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>` (5 tipos, `ID` em 5º)
  - `AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>` (6 tipos, `ID` em 3º)
  - `AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO>` (5 tipos, sem `E`, `ID` em 2º)
- **Usar DTO único para tudo** ou omitir `@Schema(description = ...)`, grupos, ícones em `snake_case`, `@UISchema(preset = ...)`, `@DomainGovernance` e `@ResourceIdentity`.
- **Reiniciar `@UISchema(order = 10, 20)` em cada grupo do `ResponseDTO`** — sem `@TableView`, a tabela Angular ordena colunas pelo `order` plano e embaralha campos de grupos diferentes.
- **Repetir campos de `@ResourceIdentity` com `quickViewVisible = true`**, declarar menos de 2 `metadataFields`, omitir `@ResourceReference(..., previewSurfaceId = "detail")` no `titleField` ou omitir `@UiSurface(id = "detail")` em `getById` — todos falham no `SemanticMetadataReviewer`.
- **Esquecer `implements GenericFilterDTO`** ou criar `FilterDTO` sem omnibox (`relations = {...}, primarySearch = true`), `@Filterable` e `@UISchema`.
- **Esquecer `@OptionLabel` na entidade** (degradando `/options/filter` e `/options/by-ids`) ou `extends BaseResourceRepository<E, ID>` no repository.
- **Implementar `ResourceMapper` sem `extractId`**, inverter `applyUpdate(E entity, UpdateDTO dto)` ou sobrescrever `entity.setId(...)` no update.
- **Esquecer `praxis.stats.enabled: true` no `application.yml`** ou omitir `getResourceMapper()`, `getStatsFieldRegistry()` e `getStatsSupportConfig()` no service.
- **Chamar `/schemas/filtered?path={resourcePath}&operation=get` (sem `/all`) ou `/schemas/domain` (sem `?resource=` ou `?group=`)** — o primeiro retorna `404` (não existe `GET` na raiz da coleção) e o segundo retorna `400`.
- **Mapear colunas `CHAR(n)` no PostgreSQL** (`character(1)` / `bpchar`) com `ddl-auto: validate` como `String` sem `@JdbcTypeCode(SqlTypes.CHAR)`.
- **Confundir o modo de resolução de `/schemas/filtered` em testes `@SpringBootTest`:** por padrão (`praxis.openapi.in-process.enabled=true` e `app.openapi.internal-base-url` vazio), `/schemas/filtered` resolve o documento OpenAPI **in-process** quando os beans WebMVC do Springdoc estão carregados. O loopback HTTP (`RANDOM_PORT` + `request.setServerPort(port)` + permissão de `/v3/api-docs/**` no `SecurityFilterChain`) só é exigido quando `app.openapi.internal-base-url` estiver configurado, quando `praxis.openapi.in-process.enabled=false` ou em fluxos que disparam captura HTTP externa.
- **Tratar `resourceKey` como cópia cega da URL** ou criar endpoints genéricos de workflow sem `@WorkflowAction`.

---

## Prompt recomendado para IA

```text
Você está criando uma nova aplicação Spring Boot sobre o baseline atual do praxis-metadata-starter.

Gere uma aplicação compilável, completa e rica em metadados de negócio na primeira tentativa.

Configuração obrigatória de bootstrap:
- pom.xml com Spring Boot 3.5.x, Java 21, -parameters, praxis-metadata-starter (linha 8.x) e driver PostgreSQL
- application.yml com springdoc.api-docs.version=OPENAPI_3_0, springdoc.api-docs.groups.enabled=true, server.forward-headers-strategy=framework, praxis.stats.enabled=true, praxis.pagination.max-size=200 e praxis.query.by-ids.max=200
- Classe principal apenas com @SpringBootApplication (NÃO inclua "org.praxisplatform.uischema" em scanBasePackages)

Contratos obrigatórios por recurso:
- @ApiResource(value=ApiPaths..., resourceKey=..., title=..., description=..., icon=..., identity=@ResourceIdentity(...), quickFilters={@QuickFilter(...)}) SEM @RestController
- @ApiGroup
- Entidade JPA com @Id + @GeneratedValue, @Column, @OptionLabel e @DefaultSortColumn
- BaseResourceRepository<E, ID>
- ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID> (ou ResourceMapper<E, ResponseDTO, Void, Void, ID> em recursos somente leitura)
- AbstractBaseResourceService<E, ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO> ou AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>
- AbstractResourceController<ResponseDTO, ID, FilterDTO, CreateDTO, UpdateDTO> ou AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>
- DTOs separados: ResponseDTO, CreateDTO, UpdateDTO e FilterDTO
  - @Schema em PT-BR de domínio em todas as classes e propriedades
  - @ResourceIdentity no ResponseDTO com 2 a 3 metadataFields (e idêntico ao de @ApiResource, se repetido)
  - @ResourceReference no campo titleField apontando para o próprio resourceKey, surfaceId="detail" e previewSurfaceId="detail"
  - quickViewVisible=true apenas em campos fora de @ResourceIdentity (zero sobreposição)
  - @UISchema com order globalmente crescente, grupos, ícones em snake_case minúsculo, presets, optionItems={@UiOption(...)} ou optionEnum (nunca options JSON legado)
  - @DomainGovernance (preferencialmente via DomainGovernancePreset + reason)
  - FilterDTO implementando GenericFilterDTO com busca ampla (primarySearch=true + relations) e @Filterable (LIKE, EQUAL, IN, BETWEEN, IN_LAST_DAYS)

Para recurso mutável, gere nesta ordem:
1. ApiPaths
2. Entidade (com @GeneratedValue, @OptionLabel e @DefaultSortColumn)
3. Repository (extends BaseResourceRepository<E, ID>)
4. DTOs (ResponseDTO, CreateDTO, UpdateDTO, FilterDTO)
5. Mapper (implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>)
6. Service (com getResourceMapper(), getStatsFieldRegistry() e getStatsSupportConfig())
7. Controller (com getService(), getResponseId() e override de getById anotado com @GetMapping("/{id}"), @Operation(...) e @UiSurface(id="detail", kind=SurfaceKind.VIEW, scope=SurfaceScope.ITEM, ...))

Entrega esperada:
- arquivos completos, imports corretos (org.praxisplatform.uischema.*) e código compilável na primeira tentativa
- primeiro recurso metadata-driven pronto para aprovação no SemanticMetadataReviewer
```

---

## Checklist mínimo

Antes de concluir a aplicação nova, valide cada item:

- [ ] Testes unitários e de metadados passando sem banco (`mvn test` com `SemanticMetadataReviewer` e `PraxisExpressionStaticValidator` reportando zero erros no controller, `ResponseDTO` e `FilterDTO`)
- [ ] Testes de integração validados contra PostgreSQL real com `ddl-auto: validate` (sem substituir por H2)
- [ ] `GET /v3/api-docs/{grupo}` publicando OpenAPI 3.0 válido
- [ ] `GET /schemas/filtered?path={resourcePath}/all&operation=get&schemaType=response` (e `path={resourcePath}/filter&operation=post&schemaType=request` para o `FilterDTO`) retornando `x-ui` completo
- [ ] `GET /schemas/catalog` e `GET /schemas/domain?resource={resourceKey}` respondendo com o recurso registrado
- [ ] `GET /schemas/surfaces?resource={resourceKey}` publicando `list`, `detail` (e `create`/`edit` quando mutável)
- [ ] `GET /schemas/actions?resource={resourceKey}` retornando ações declaradas (ou `404` quando não houver `@WorkflowAction`)
- [ ] `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` coerentes com o contrato do controller
- [ ] `GET /praxis/cockpit` acessível no ambiente de desenvolvimento
- [ ] `@Valid` rejeitando payloads inválidos com erro estruturado `400` e `POST` persistindo registro com geração automática de `id`
- [ ] Controller, service, mapper e repository compilando sem stubs nem classes legadas fora do baseline

---

## Referências

- [Guia 00 — Blueprint Completo de Recurso Praxis](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 02 — IA Backend: CRUD Metadata](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando Usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Checklist de Validação IA](CHECKLIST-VALIDACAO-IA.md)
- [Caminhos de API e Fontes de Opções](API-PATHS-E-OPTION-SOURCES.md)
- [Endpoint de Opções (`OPTIONS-ENDPOINT.md`)](OPTIONS-ENDPOINT.md)
- [Visão Geral da Arquitetura](../architecture-overview.md)
