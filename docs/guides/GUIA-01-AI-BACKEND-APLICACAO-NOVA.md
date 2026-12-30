# Guia 01 — IA Backend: Aplicação Nova com o Core Canônico Atual

> **Autoria de caminhos:** centralize todas as rotas reutilizadas em uma classe `final ApiPaths` do host e referencie apenas constantes de compilação em controllers, DTOs, `FilterDTO`s, comandos e registro de fontes de opções — nunca espalhe literais de URL. Consulte [Caminhos de API e fontes de opções](API-PATHS-E-OPTION-SOURCES.md).

> **Blueprint Completo (20 Pilares em 3 Fases):** antes de gerar recursos corporativos de negócio, consulte obrigatoriamente o [Guia 00 — Blueprint Completo de Recurso Praxis](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md) (também embarcado no `.jar` do starter em `META-INF/praxis/AI-RESOURCE-BLUEPRINT.md`) e o [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md). Todo recurso corporativo deve evoluir em **3 fases verticais completas**:
> - **Fase 1 (Fundação e UX rica):** 100% das colunas de negócio nos DTOs, `@UISchema` editorial (`label` ≤ 36 caracteres), `@MicroVisualization`, `@DomainGovernance`/`fieldAccess`, `@ResourceIdentity` rico, Quick View 360° (`@ResourceReference`), `EntityLookupDescriptor` completo e `FilterDTO` exaustivo (`omnibox` + `@QuickFilter`).
> - **Fase 2 (Fluxos, Lote, Fatos e Analytics):** `@UiSurface`, `@ResourceIntent`, `@WorkflowAction` com `If-Match`/`Idempotency-Key`, duplicação assistida (`duplicate-draft`), bulking governado nos 3 modos (`@BulkEditable`/`@BulkResourceOperations`/`@BulkOperation`), `@ResourceFact`, `@UiAnalytics` + `StatsFieldRegistry` e exportação (`POST /export`).
> - **Fase 3 (Regras, Reatividade e Prova Estática):** invariantes transacionais `409`/`422`, `@ReactiveDetermination`, `praxis-rules-engine`, `/praxis/cockpit`, orçamento N+1 e Gate JUnit Nativo (`SemanticMetadataReviewer`, `PraxisExpressionStaticValidator`, `XUiFieldSchemaRegistry`, `ResourceSortRegistry` e `OptionSourcePublicationInventory`).

Este guia ensina como criar, do zero, uma **nova aplicação Spring Boot** sobre o baseline atual do `praxis-metadata-starter`, pronta para ser operada por interfaces tradicionais, UIs generativas, agentes de IA e integrações externas a partir de um único contrato semântico declarativo.

## Como ler este guia

| Se você precisa... | Vá direto para |
|---|---|
| Saber o que entregar à IA antes de gerar a aplicação | [Entrada mínima para a LLM](#entrada-mínima-para-a-llm) |
| Montar `pom.xml`, `application.yml` e classe principal sem armadilhas | [Bootstrap completo do projeto](#bootstrap-completo-do-projeto) |
| Entender estrutura de pacotes, ordem de geração e `resourcePath` vs `resourceKey` | [Estrutura, ordem e identidade](#estrutura-ordem-e-identidade) |
| Copiar um primeiro recurso mutável compilável e entender cada camada | [Baseline mínimo compilável](#baseline-mínimo-compilável) |
| Ver todos os endpoints REST, envelopes e hooks herdados automaticamente | [O que `AbstractResourceController` publica automaticamente](#o-que-abstractresourcecontroller-publica-automaticamente) |
| Escolher entre recurso somente leitura, escrita parcial ou ciclo de vida completo | [Variante somente leitura e escada de herança](#variante-somente-leitura-e-escada-de-herança) |
| Conferir a superfície de discovery e evitar erros clássicos de LLM | [Discovery que a aplicação nova deve publicar](#discovery-que-a-aplicação-nova-deve-publicar) |
| Usar um prompt pronto e o checklist de validação final | [Prompt recomendado para IA](#prompt-recomendado-para-ia) |
| Descobrir os recursos avançados da plataforma após o bootstrap (`PATCH`, CEP/fórmulas, bulk, etc.) | [Para onde ir depois do bootstrap](#para-onde-ir-depois-do-bootstrap) |

---

## Objetivo

Na **Praxis Platform**, recursos, regras, ações, dados e políticas são descritos **uma única vez** no backend sobre padrões abertos ([OpenAPI 3.0](https://spec.openapis.org/oas/v3.0.3) e [JSON Schema](https://json-schema.org/)) para que clientes Angular (`@praxisui/*`), UIs generativas e agentes de IA consumam a aplicação diretamente, dentro de limites determinísticos e ***fail-closed*** (ou seja: na dúvida, ausência de dado ou falha de política, o sistema bloqueia de forma segura em vez de liberar silenciosamente) — sem construir uma camada paralela de IA fora do contrato real da API.

| Dimensão | Aplicação Spring Boot tradicional | Aplicação nova com `praxis-metadata-starter` |
| --- | --- | --- |
| **Fonte da verdade** | Backend expõe JSON básico; frontend reescreve labels, máscaras, validações e filtros | Backend publica **OpenAPI + `x-ui` + catálogos** como fonte única da verdade |
| **Descoberta de UI e ações** | Telas e permissões ficam chumbadas (*hardcoded*) no cliente | `/schemas/filtered`, `/schemas/surfaces`, `/schemas/actions` e `/capabilities` guiam o runtime |
| **Tratamento de erros e escrita** | Cada controller cria exceções e envelopes diferentes | `GlobalExceptionHandler` padroniza `400/403/404/409/412/422/428/500` em `RestApiResponse` |
| **Prontidão para IA e Agentes** | IA precisa ler código-fonte ou adivinhar payloads | Agentes e `/praxis/cockpit` leem contratos autodescritivos desde o 1º recurso |

```mermaid
flowchart LR
    A["pom.xml + application.yml"] --> B["AutoConfiguration.imports (Spring Boot)"]
    B --> C["ApiPaths + Entidade + 4 DTOs + Mapper + Service + Controller"]
    C --> D["OpenAPI 3.0 + x-ui + /schemas/* + /capabilities + /praxis/cockpit"]
    D --> E["Frontend Angular (@praxisui/*)"]
    D --> F["Agentes de IA e LLMs (MCP / A2UI)"]
    D --> G["Integrações HTTP Corporativas"]
```

Para entender a filosofia arquitetural de ponta a ponta antes ou depois do bootstrap, consulte [Metadata-driven e Backend-agnostic](../concepts/metadata-driven-backend-agnostic.md) e [Self-describing APIs](../concepts/self-describing-apis.md).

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
        <praxis.core.version>8.0.0-rc.233</praxis.core.version>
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

> **Por que cada detalhe deste `pom.xml` importa?**
> - **`<parameters>true</parameters>` (`javac -parameters` / [JEP 118](https://openjdk.org/jeps/118)):** obrigatório no Spring Framework 6 / Spring Boot 3.2+; sem essa flag, o bytecode descarta os nomes dos parâmetros de método e quebra a resolução automática de `@PathVariable` e `@RequestParam` sem nomes explícitos repetidos.
> - **`<goal>build-info</goal>` no `spring-boot-maven-plugin`:** gera `META-INF/build-info.properties` durante o build, permitindo que o Spring Boot Actuator (`/actuator/info`) e ferramentas de diagnóstico exibam versão e timestamp exatos do artefato em execução.
> - **`spring-boot-starter-validation` ([Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/)) e `spring-boot-starter-actuator`:** ativam validação declarativa de DTOs (`@Valid`) e endpoints padrão de saúde/observabilidade desde o primeiro deploy.
>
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

Pontos críticos desta configuração (e o padrão de mercado por trás de cada chave):

- **`springdoc.api-docs.version: OPENAPI_3_0`, `groups.enabled: true` e `writer-with-order-by-keys: true`:** obrigatórios no baseline atual sobre [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3). O Springdoc 2.8.x mudou o padrão para OpenAPI 3.1, enquanto a projeção `x-ui` e `/schemas/filtered` são homologados sobre **OpenAPI 3.0** com grupos dinâmicos habilitados; ordenar chaves garante JSON determinístico para diffs limpos e estabilidade de `X-Schema-Hash`/`ETag`.
- **`server.forward-headers-strategy: framework`:** implementa leitura dos cabeçalhos `X-Forwarded-*` e do padrão **[RFC 7239 (`Forwarded`)](https://datatracker.ietf.org/doc/html/rfc7239)** atrás de proxies reversos (Nginx, Ingress Kubernetes, Render), evitando que links HATEOAS e URLs de schema vazem `http://localhost` ou portas internas.
- **`spring.jpa.open-in-view: false`:** desliga o anti-padrão **Open Session in View (OSIV)** (que mantém a sessão Hibernate e a conexão JDBC presas até o fim da serialização HTTP), evitando esgotamento do pool de conexões sob carga e expondo consultas N+1 silenciosas ainda no desenvolvimento.
- **`spring.jpa.hibernate.ddl-auto: validate`:** padrão seguro de produção; o Hibernate apenas verifica se o schema do banco bate com as entidades JPA sem alterar tabelas silenciosamente (delegando evolução controlada para migrações SQL versionadas, como Flyway ou Liquibase).
- **`hibernate.jdbc.time_zone: UTC`:** padroniza a persistência de timestamps em **UTC** ([RFC 3339](https://datatracker.ietf.org/doc/html/rfc3339)), eliminando bugs de horário de verão e divergências entre servidores em fusos distintos.
- **Sem `hibernate.dialect` explícito:** no Hibernate 6 (Spring Boot 3.5), o dialeto PostgreSQL é detectado automaticamente; declarar `org.hibernate.dialect.PostgreSQLDialect` gera avisos de depreciação (`HHH90000025`).
- **`praxis.stats.enabled: true`:** o padrão do starter é `false`; sem essa propriedade, os endpoints `/stats/*` permanecem inativos mesmo quando `StatsFieldRegistry` está configurado no service.
- **`praxis.resource-version.etag.secret`:** ativa o `ResourceVersionEtagService` para **concorrência otimista** (prevenção de atualizações perdidas / *Lost Updates* via `ETag` assinado com `HmacSHA256` e precondição `If-Match` conforme **[RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)**, **[RFC 9111 §5.2.2.6](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6)** e **[RFC 6585 §3](https://datatracker.ietf.org/doc/html/rfc6585#section-3)** — veja o fluxo completo no [Guia 02 — Item 8](GUIA-02-AI-BACKEND-CRUD-METADATA.md#8-concorrência-otimista-version-e-versionedcreateupdateresourceservice)). Em produção, injete um segredo forte via variável de ambiente.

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
> O `praxis-metadata-starter` registra suas auto-configurações pelo mecanismo oficial de [Spring Boot Auto-Configuration](https://docs.spring.io/spring-boot/reference/features/developing-auto-configuration.html) (`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports`), respeitando a ordem entre `PraxisMetadataAutoConfiguration`, `SpringDocConfiguration` e as condições `@ConditionalOnProperty` / `@ConditionalOnMissingBean`. Incluir `"org.praxisplatform.uischema"` no `@SpringBootApplication` do host varre estereótipos internos de pacotes propositalmente excluídos (como `OrderedOpenApiJsonResponse` e controladores administrativos condicionais), podendo burlar `@ConditionalOnProperty` e alterar a ordem de registro de beans no Spring Boot 3.5.

**O que o starter liga automaticamente ao subir a aplicação** (sem você escrever nenhum controller ou configuração de infraestrutura):

- **Endpoints globais de discovery e metadados:** `/schemas/filtered`, `/schemas/catalog`, `/schemas/domain`, `/schemas/surfaces`, `/schemas/actions` e o painel embutido `/praxis/cockpit`.
- **Enriquecimento OpenAPI e grupos dinâmicos:** leitura automática de `@UISchema`, `@DomainGovernance`, `@ResourceIdentity`, `@ResourceReference` e `@QuickFilter` no documento OpenAPI (`x-ui` e `x-domain-governance`), com criação de grupos Springdoc por `@ApiGroup`.
- **Tratamento global de erros (`GlobalExceptionHandler`):** conversão padronizada de exceções de validação (`@Valid`), recurso não encontrado, conflitos e precondições (`400`, `403`, `404`, `409`, `412`, `422`, `428`, `500`) em `RestApiResponse` de falha (`status: "failure"`, `errors: [...]`, documentado no OpenAPI como `RestApiErrorResponse`).
- **Infraestrutura de consulta e versionamento:** `GenericSpecificationsBuilder` (tradutor de `FilterDTO` para JPA Criteria) e `ResourceVersionEtagService` (quando `praxis.resource-version.etag.secret` está configurado).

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

Quando a IA começa pelo controller, tende a inventar nomes de métodos e tipos incompatíveis com o restante das camadas. Seguir o grafo natural de dependências abaixo (*Layered Architecture*) evita erros de compilação:

```mermaid
flowchart LR
    A["1. ApiPaths"] --> B["2. Entidade JPA"]
    B --> C["3. Repository"]
    B --> D["4. DTOs (Response/Create/Update/Filter)"]
    D --> E["5. ResourceMapper"]
    E --> F["6. Service"]
    F --> G["7. Controller"]
    G --> H["8. @UiSurface / @ResourceIntent / @WorkflowAction"]
```

1. `ApiPaths.java`
2. Entidade JPA (com `@GeneratedValue`, `@Column`, `@OptionLabel` e `@DefaultSortColumn`)
3. Repository (`extends BaseResourceRepository<E, ID>`)
4. DTOs (`ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`)
5. Mapper (`implements ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>`)
6. Service (`extends AbstractBaseResourceService` ou `AbstractReadOnlyResourceService`)
7. Controller (`extends AbstractResourceController` ou `AbstractReadOnlyResourceController`)
8. Superfícies e capacidades adicionais (`@UiSurface`, `@ResourceIntent`, `@WorkflowAction`, `CollectionExportExecutor` etc.)

### Como pensar `resourcePath` vs `resourceKey`

Na arquitetura web ([RFC 3986 — URI](https://datatracker.ietf.org/doc/html/rfc3986)), separar o **endereço de transporte** da **identidade lógica** evita que uma simples padronização de URL quebre regras, permissões, preferências salvas de tela do usuário (`ui_user_config` no `praxis-config-starter`) e ferramentas de agentes de IA (por exemplo, ao evoluir `/api/v1/funcionarios` para `/api/human-resources/employees` mantendo `human-resources.employees`):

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

> **Notas essenciais desta entidade:**
> - **Geração de ID (`@GeneratedValue`):** sempre declare `@GeneratedValue` (ou gere o identificador explicitamente no `Service`/`Mapper`) quando `CreateDTO` ignorar `id`. Uma entidade com `@Id` nu sem estratégia de geração falha em runtime com `IdentifierGenerationException` no primeiro `POST`.
> - **Rótulo humano em lookups (`@OptionLabel`):** define automaticamente o texto amigável exibido por `/options/filter` e `/options/by-ids`, garantindo que selects e autocompletes mostrem `"Ana Beatriz Costa"` em vez de `"101"`.
> - **Ordenação determinística (`@DefaultSortColumn`):** garante uma cláusula `ORDER BY` estável quando o cliente não envia `?sort=`, evitando paginação imprevisível no PostgreSQL.

### 3. Repository (`EmployeeRepository.java`)

```java
package com.example.hr.employee.repository;

import com.example.hr.employee.entity.Employee;
import org.praxisplatform.uischema.repository.base.BaseResourceRepository;

public interface EmployeeRepository extends BaseResourceRepository<Employee, Long> {
}
```

**Por que a interface fica vazia e ainda assim funciona?**
`BaseResourceRepository<E, ID>` estende `JpaRepository<E, ID>` e `JpaSpecificationExecutor<E>`. Só com essa linha, o service já herda persistência JPA, paginação, ordenação dinâmica e execução de `Specification<Employee>` geradas automaticamente a partir do `EmployeeFilterDTO`. Você só adiciona métodos aqui quando precisar de consultas de regra de negócio específicas (por exemplo, `boolean existsByEmailIgnoreCase(String email)`).

### 4. DTOs separados (`ResponseDTO`, `CreateDTO`, `UpdateDTO` e `FilterDTO`)

**Por que separar 4 DTOs desde o primeiro recurso?** Seguindo o padrão [DTO (Martin Fowler, PoEAA)](https://martinfowler.com/eaaCatalog/dataTransferObject.html) e a separação comando/consulta ([CQRS](https://martinfowler.com/bliki/CQRS.html)), isolar leitura, criação, edição e filtro previne ataques de *Mass Assignment* / BOPLA ([OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/)), permite regras distintas de [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/) em `POST` vs. `PUT` e protege a evolução da tabela JPA.

#### `EmployeeResponseDTO.java`

Observe cinco detalhes essenciais para aprovação no `SemanticMetadataReviewer` (auditor estático JUnit do starter que valida os metadados antes do deploy) e renderização limpa no Angular:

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
        label = "Salário base",
        group = "Vínculo e remuneração",
        order = 30,
        quickViewVisible = true,
        quickViewOrder = 10,
        helpText = "Valor bruto mensal contratado."
    )
    private BigDecimal salary;

    @Schema(description = "Data de início efetivo do vínculo do colaborador na organização.", example = "2024-03-15")
    @UISchema(
        label = "Data de admissão",
        type = FieldDataType.DATE,
        controlType = FieldControlType.DATE_PICKER,
        numericFormat = NumericFormat.DATE,
        mask = "dd/MM/yyyy",
        group = "Vínculo e remuneração",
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
        group = "Situação operacional",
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
    @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Salário base", required = true, min = "0.00", group = "Vínculo e remuneração", order = 30, helpText = "Informe a remuneração base mensal.")
    private BigDecimal salary;

    @NotNull
    @Schema(description = "Data oficial de início do vínculo contratual do colaborador.", example = "2024-03-15")
    @UISchema(label = "Data de admissão", type = FieldDataType.DATE, controlType = FieldControlType.DATE_PICKER, numericFormat = NumericFormat.DATE, mask = "dd/MM/yyyy", required = true, group = "Vínculo e remuneração", order = 40, icon = "event_available", helpText = "Selecione a data de admissão.")
    private LocalDate hireDate;

    @Schema(description = "Define se o registro já nasce ativo para operações imediatas.", example = "true")
    @UISchema(preset = UISchemaPreset.BOOLEAN_FLAG, label = "Ativo", labelTrue = "Ativo", labelFalse = "Inativo", group = "Situação operacional", order = 50, helpText = "Marque para ativar o colaborador imediatamente.")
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
    @UISchema(preset = UISchemaPreset.MONETARY_AMOUNT, label = "Salário base", required = true, min = "0.00", group = "Vínculo e remuneração", order = 30, helpText = "Informe o salário base vigente.")
    private BigDecimal salary;

    @NotNull
    @Schema(description = "Data oficial de admissão registrada no vínculo.", example = "2024-03-15")
    @UISchema(label = "Data de admissão", type = FieldDataType.DATE, controlType = FieldControlType.DATE_PICKER, numericFormat = NumericFormat.DATE, mask = "dd/MM/yyyy", required = true, group = "Vínculo e remuneração", order = 40, icon = "event_available", helpText = "Data de início do vínculo.")
    private LocalDate hireDate;

    @NotNull
    @Schema(description = "Indicador de vínculo ativo do colaborador no cadastro.", example = "true")
    @UISchema(preset = UISchemaPreset.BOOLEAN_FLAG, label = "Ativo", labelTrue = "Ativo", labelFalse = "Inativo", group = "Situação operacional", order = 50, helpText = "Indica se o vínculo permanece ativo.")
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

Inclui busca ampla (*omnibox*) via `@Filterable(relations = {...}, primarySearch = true)` além de filtros dedicados por texto, booleano, faixa numérica, intervalo de datas e janela móvel de dias. Você **não precisa escrever nenhuma `Specification` nem query JPQL manual**: ao receber `POST /api/human-resources/employees/filter`, o `GenericSpecificationsBuilder` do starter lê cada `@Filterable` em tempo de execução e compõe os predicados JPA `Criteria` automaticamente (combinando `relations = {"name", "email"}` em `OR` para a busca ampla e respeitando `relation` nos campos derivados como `salaryBetween` e `hireDateRange`):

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
    @UISchema(label = "Busca rápida", controlType = FieldControlType.SEARCH_INPUT, order = 5, icon = "search", helpText = "Pesquise por nome ou e-mail.")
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
    @UISchema(label = "Faixa salarial", type = FieldDataType.NUMBER, controlType = FieldControlType.PRICE_RANGE, numericFormat = NumericFormat.CURRENCY, numericStep = "0.01", order = 30, icon = "payments", helpText = "Informe o salário mínimo e máximo.")
    @Filterable(operation = Filterable.FilterOperation.BETWEEN, relation = "salary")
    private List<BigDecimal> salaryBetween;

    @Schema(description = "Intervalo de datas de admissão para análise de coortes de contratação.")
    @UISchema(label = "Período de admissão", type = FieldDataType.DATE, controlType = FieldControlType.DATE_RANGE, order = 40, icon = "event", helpText = "Selecione a data inicial e final de admissão.")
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

O `ResourceMapper<E, ResponseDTO, CreateDTO, UpdateDTO, ID>` é o ponto de tradução chamado automaticamente pelo `AbstractBaseResourceService` em todo o ciclo de vida do recurso: `toResponse` serializa leituras e respostas de escrita, `newEntity` constrói a entidade no `POST`, `applyUpdate` aplica alterações sobre a entidade gerenciada no `PUT` (sem jamais sobrescrever o `id` da rota) e `extractId` devolve o identificador persistido para cabeçalhos `Location`, links HATEOAS e `ETag`.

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

#### O que `AbstractBaseResourceService` entrega sem você escrever código — e como estender

Quem vem do Spring Boot tradicional costuma estranhar um `EmployeeService` sem métodos `create`, `update`, `delete`, `findById` ou `filter`. No Praxis, `AbstractBaseResourceService` (que estende `AbstractBaseQueryResourceService`) **já implementa toda essa camada transacional automaticamente**:

- **Consultas prontas:** `findAll()`, `findById(id)`, `findAllById(ids)`, `filter(filterDto, pageable, includeIds)`, `filterByCursor(...)`, `locate(...)`, `filterOptions(...)` (usando `@OptionLabel`), `exportCollection(...)` e execução das estatísticas declaradas em `StatsFieldRegistry` — respeitando `@DefaultSortColumn` e limites de paginação configurados.
- **Escritas transacionais prontas:** `create(createDto)`, `update(id, updateDto)` (com suporte a precondições otimistas `If-Match` quando o recurso for versionado), `deleteById(id)` e `deleteAllById(ids)` — orquestrando automaticamente o `ResourceMapper`, validações de campos customizados e tratamento de `EntityNotFoundException`.

Quando o domínio exigir regras de negócio próprias, **não reescreva as operações herdadas**: sobrescreva apenas os *hooks* específicos da classe base:

| Necessidade no domínio | Hooks disponíveis para sobrescrever no Service |
|---|---|
| Validar invariantes de negócio (`409`/`422`) antes de persistir | `validateCreate(...)`, `validateUpdate(...)`, `validateDelete(...)` |
| Executar lógica antes ou depois de criar, atualizar ou excluir | `beforeCreate` / `afterCreate`, `beforeUpdate` / `afterUpdate`, `beforeDelete` / `afterDelete`, `beforeDeleteAllById` / `afterDeleteAllById` |
| Enriquecer DTOs de resposta após o mapeamento (campos derivados/agregados) | `enrichResponses(List<ResponseDTO>)` e `enrichSingleResponse(ResponseDTO)` |
| Restringir registros por tenant, unidade ou perfil no servidor (escopo de dados) | `resolveResourceFilterAccessScope()` |
| Ajustar ordenação padrão ou mapear aliases de ordenação | `getDefaultSort()` e `getSortPropertyAliases()` |
| Registrar fontes de opções adicionais, analytics ou colunas de exportação | `getOptionSourceRegistry()`, `getStatsFieldRegistry()`, `getStatsSupportConfig()`, `exportFields()`, `getDatasetVersion()` |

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
        title = "Detalhes do colaborador",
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

#### O que `AbstractResourceController` publica automaticamente

À primeira vista, o `EmployeeController` acima parece "vazio" para quem está acostumado com controllers Spring Boot tradicionais — ele só declara `getService()`, `getResponseId()` e um override curto de `getById` delegando para `super.getById(id)`.

**Por que isso acontece?** Porque `AbstractResourceController` e `AbstractBaseResourceService` aplicam o clássico **Template Method Pattern** (GoF): ao estender `AbstractResourceController` sob `@ApiResource(value = ApiPaths.HumanResources.EMPLOYEES, ...)`, **toda a API REST canônica do recurso já nasce publicada automaticamente** em `/api/human-resources/employees`, com validação `@Valid`, códigos HTTP padronizados, envelope `RestApiResponse<T>` com links HATEOAS (`_links`, Nível 3 do [Richardson Maturity Model](https://martinfowler.com/articles/richardsonMaturityModel.html) sobre [RFC 9110](https://datatracker.ietf.org/doc/html/rfc9110)), cabeçalho `X-Data-Version` (quando `getDatasetVersion()` retorna valor), checagem de disponibilidade (`availability`) e documentação OpenAPI/`x-ui`.

> **Por que existem `POST /filter` e `POST /filter/cursor`?** Enviar filtros estruturados no corpo JSON via `POST` evita limites de tamanho de URL e impede vazamento de dados pessoais (LGPD) em logs de acesso HTTP (mesma motivação do [IETF HTTP `QUERY` Method Draft](https://datatracker.ietf.org/doc/draft-ietf-httpbis-safe-method-w-body/)), enquanto `/filter/cursor` implementa **paginação por cursor (*keyset pagination*)** ([Use The Index, Luke — No Offset](https://use-the-index-luke.com/no-offset)) para manter performance constante em páginas profundas sem pular ou duplicar registros.

> **Por que sobrescrevemos apenas `getById`?** Não para reescrever a consulta (a implementação apenas delega para `super.getById(id)`), mas para anexar `@UiSurface(id = "detail", ...)` e `@Operation(...)` com título e descrição específicos do domínio — alimentando o Quick View 360° e atendendo à regra `item-detail-surface-missing` do `SemanticMetadataReviewer`. Todas as demais rotas abaixo continuam herdadas sem uma linha extra de código.

**Endpoints publicados automaticamente em `{resourcePath}` (`/api/human-resources/employees`):**

| Categoria | Método e rota relativa | Retorno principal / status | Classe base que publica |
|---|---|---|---|
| **Leitura** | `GET /all` | `200 OK` — `RestApiResponse<List<EntityModel<ResponseDTO>>>` | `AbstractResourceQueryController` |
| **Leitura** | `GET /{id}` | `200 OK` — `RestApiResponse<ResponseDTO>` (ou `404`) | `AbstractResourceQueryController` |
| **Leitura** | `GET /by-ids?ids=1,2` | `200 OK` — `List<ResponseDTO>` (respeita `praxis.query.by-ids.max`) | `AbstractResourceQueryController` |
| **Filtros e paginação** | `POST /filter` | `200 OK` — `RestApiResponse<Page<EntityModel<ResponseDTO>>>` usando `FilterDTO` + `page`/`size`/`sort` | `AbstractResourceQueryController` |
| **Filtros e paginação** | `POST /filter/cursor` | `200 OK` — `RestApiResponse<CursorPage<EntityModel<ResponseDTO>>>` (paginação por cursor) | `AbstractResourceQueryController` |
| **Filtros e paginação** | `POST /locate` | `200 OK` — `LocateResponse` (posição de um registro dentro do filtro/ordenação) | `AbstractResourceQueryController` |
| **Opções e lookups** | `POST /options/filter` e `GET /options/by-ids` | `200 OK` — `Page<OptionDTO<ID>>` / `List<OptionDTO<ID>>` usando `@OptionLabel` | `AbstractResourceQueryController` |
| **Opções e lookups** | `POST /option-sources/{sourceKey}/options/filter` e `GET\|POST .../options/by-ids` | `200 OK` — opções de fontes secundárias registradas no `OptionSourceRegistry` | `AbstractResourceQueryController` |
| **Analytics** | `GET /stats/capabilities` | `200 OK` — `StatsCapability` (campos e eixos habilitados) | `AbstractResourceQueryController` |
| **Analytics** | `POST /stats/group-by`, `/stats/timeseries`, `/stats/distribution`, `/stats/comparison` | `200 OK` — `RestApiResponse<*StatsResponse>` (ativos com `praxis.stats.enabled: true` + `StatsFieldRegistry`) | `AbstractResourceQueryController` |
| **Analytics** | `GET /stats/recipes`, `POST /stats/recipes/{recipeId}` e eixos avançados (`/stats/inference`, `/stats/anomalies`, `/stats/simulation`, `/stats/counterfactual`) | `200 OK` / `202 Accepted` — receitas verificadas e inteligência estatística quando configurados | `AbstractResourceQueryController` |
| **Exportação** | `POST /export` | Arquivo (`CSV`/`JSON`/`EXCEL`) ou recibo assíncrono conforme `CollectionExportRequest` (deriva colunas do `ResponseDTO` e exclui automaticamente campos com `exportable = false` em `@DomainGovernance`, como `salary`) | `AbstractResourceQueryController` |
| **Discovery do recurso** | `GET /schemas` | `302 Found` → redireciona para `/schemas/filtered?path={resourcePath}/all&operation=get&schemaType=response` | `AbstractResourceQueryController` |
| **Discovery do recurso** | `GET /capabilities` e `GET /{id}/capabilities` | `200 OK` — `CapabilitySnapshot` unificado da coleção e do item | `AbstractResourceQueryController` |
| **Discovery do recurso** | `GET /{id}/surfaces`, `GET /{id}/surfaces/{surfaceId}/summary`, `GET /actions` e `GET /{id}/actions` | `200 OK` — surfaces contextuais, resumo compacto do Quick View 360° (`ContextualSurfaceRead`) e ações (ou `404` em actions se não houver `@WorkflowAction`) | `AbstractResourceQueryController` |
| **Escrita (criação/edição)** | `POST` (raiz do recurso) | `201 Created` + header `Location` + `RestApiResponse<ResponseDTO>` (`@Valid` → `400` se inválido) | `AbstractCreateUpdateResourceController` |
| **Escrita (criação/edição)** | `PUT /{id}` | `200 OK` — `RestApiResponse<ResponseDTO>` (valida `If-Match` com `428`/`412` em recursos versionados) | `AbstractCreateUpdateResourceController` |
| **Exclusão unitária** | `DELETE /{id}` | `204 No Content` (ou `404`/`409`) | `AbstractUnitDeleteResourceController` |
| **Exclusão em lote** | `DELETE /batch` | `204 No Content` recebendo `List<ID>` no corpo | `AbstractResourceController` |

**Exemplo do envelope retornado em `GET /api/human-resources/employees/101`:**

```json
{
  "status": "success",
  "message": "Request processed successfully.",
  "data": {
    "id": 101,
    "name": "Ana Beatriz Costa",
    "email": "ana.costa@empresa.com.br",
    "salary": 12500.00,
    "hireDate": "2024-03-15",
    "active": true
  },
  "_links": {
    "self": { "href": "/api/human-resources/employees/101" },
    "all": { "href": "/api/human-resources/employees/all" },
    "filter": { "href": "/api/human-resources/employees/filter" },
    "filter-cursor": { "href": "/api/human-resources/employees/filter/cursor" },
    "update": { "href": "/api/human-resources/employees/101" },
    "delete": { "href": "/api/human-resources/employees/101" },
    "surfaces": { "href": "/api/human-resources/employees/101/surfaces" },
    "capabilities": { "href": "/api/human-resources/employees/101/capabilities" },
    "schema": { "href": "/schemas/filtered?path=/api/human-resources/employees/{id}&operation=get&schemaType=response&idField=id&readOnly=false" }
  },
  "timestamp": "2026-03-15T10:30:00"
}
```

> **O que mais pode acompanhar a resposta?**
> - `_fieldAccess`: aparece automaticamente no JSON apenas quando houver restrições condicionais ou *row-level* de visibilidade/edição por campo (omitido quando vazio).
> - Cabeçalhos HTTP: `X-Data-Version` (quando `getDatasetVersion()` retorna valor) e `ETag` forte (em recursos versionados com `praxis.resource-version.etag.secret`).
> - **Regra de ouro ao customizar o Controller:** nunca recrie `@PostMapping`, `@PutMapping("/{id}")`, `@DeleteMapping("/{id}")` ou `@PostMapping("/filter")` com métodos paralelos no controller — isso gera ambiguidade de rota ou contorna HATEOAS, `availability` e `x-ui`. Quando precisar enriquecer documentação (`@Operation`, `@ApiResponses`) ou metadados (`@UiSurface`), sobrescreva o método herdado delegando ao `super.*`. Adicione métodos novos no controller apenas para **projeções especializadas** (`@UiSurface`) ou **comandos explícitos de negócio** (`@WorkflowAction`).
> - **Do bootstrap minimalista à produção AI-native:** manter o controller enxuto como acima é ideal para o bootstrap do Dia 1, mas os endpoints herdados sem sobrescrita publicam `@Operation` genéricos (`"Listar itens"`, `"Filtrar registros"`, `"Criar item"`, `"Editar item"`, `"Excluir item"`) e surfaces automáticas sem contexto de negócio em OpenAPI, `/schemas/catalog`, `/schemas/surfaces` e `/schemas/domain`. Antes de levar um recurso à produção, siga o [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) e o [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md) para saber **quais** métodos sobrescrever e **como** fazer isso preservando `@Valid`, `RestApiErrorResponse`, `@BulkResourceOperation` e a regex de `DELETE`.

---

## Variante somente leitura e escada de herança

O Praxis separa explicitamente o nível de mutação do recurso na própria hierarquia de classes base. Escolha sempre a classe mais restrita que represente o contrato real do domínio:

| Classe base do Controller | Classe base do Service | Endpoints herdados automaticamente |
|---|---|---|
| `AbstractReadOnlyResourceController` | `AbstractReadOnlyResourceService` | **Somente leitura:** `GET /all`, `GET /{id}`, `GET /by-ids`, `POST /filter`, `POST /filter/cursor`, `POST /locate`, `/options/*`, `/stats/*`, `POST /export`, `/schemas`, `/capabilities`, `/surfaces`, `/actions`. **Não publica** `POST`, `PUT`, `DELETE`, `DELETE /batch` nem surfaces/links `create`/`edit`. |
| `AbstractCreateUpdateResourceController` | `AbstractBaseResourceService` | Tudo do nível anterior **+** `POST` (criar) e `PUT /{id}` (atualizar). Sem endpoints nem links de exclusão. |
| `AbstractUnitDeleteResourceController` | `AbstractBaseResourceService` | Tudo do nível anterior **+** `DELETE /{id}` (exclusão unitária). Sem exclusão em lote. |
| `AbstractResourceController` | `AbstractBaseResourceService` | Ciclo de vida completo: tudo do nível anterior **+** `DELETE /batch` (exclusão em lote). |

Para um recurso estritamente somente leitura (como uma consulta consolidada ou view de banco):

- estenda `AbstractReadOnlyResourceController<ResponseDTO, ID, FilterDTO>` no controller
- estenda `AbstractReadOnlyResourceService<E, ResponseDTO, ID, FilterDTO>` no service (ele herda apenas `AbstractBaseQueryResourceService`: entrega todas as consultas, paginação, opções, stats e exportação, sem expor `create`, `update` ou `delete`)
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
    title = "Espelho de folha",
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
            label = "Em aberto",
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
        title = "Detalhes do espelho de folha",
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
| `GET /schemas/filtered?path={path}&operation={method}&schemaType={request\|response}` | Fonte estrutural canônica consumida por formulários, tabelas, fluxos de recurso e IA (use caminhos de operação reais, como `{resourcePath}/all`, `{resourcePath}/filter` ou `{resourcePath}/{id}`; o atalho `GET /{resource}/schemas` redireciona para `path={resourcePath}/all&operation=get&schemaType=response`) |
| `GET /schemas/catalog` | Índice documental de grupos e operações (não substitui `/schemas/filtered`) |
| `GET /schemas/domain?resource={resourceKey}` (ou `?group={grupo}`) | Catálogo semântico de domínio e governança (`@DomainGovernance`) — exige exatamente um entre `resource`/`resourceKey` ou `group` (chamar sem parâmetro retorna `400`) |
| `GET /schemas/surfaces?resource={resourceKey}` | Superfícies de UI do recurso (`list` e `detail` em todo controller canônico; `create` e `edit` apenas em recursos mutáveis; mais surfaces explícitas via `@UiSurface`) |
| `GET /schemas/actions?resource={resourceKey}` | Comandos explícitos via `@WorkflowAction` — retorna **`404`** quando o recurso não declara nenhuma ação de workflow |
| `GET /{resource}/capabilities` e `GET /{resource}/{id}/capabilities` | Capacidades operacionais efetivas de coleção e item, sem virar uma segunda fonte de verdade do schema |
| `GET /praxis/cockpit` | Cockpit técnico embutido para inspeção de recursos, schemas e discovery |

> **Por que esses códigos de retorno em discovery?**
> - `GET /schemas/actions?resource=...` devolve **`404`** (em vez de uma lista vazia `200 []`) quando não há nenhuma `@WorkflowAction` declarada: é uma escolha *fail-closed* para distinguir claramente "recurso não possui comandos de workflow declarados" de "o usuário não tem ações disponíveis agora".
> - `GET /schemas/domain` exige `?resource=` ou `?group=` (`400` sem filtro) para evitar serializar toda a ontologia da aplicação sem recorte.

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

## Para onde ir depois do bootstrap

Este guia cobre apenas a **fundação mínima compilável** de uma aplicação nova. Assim que o primeiro recurso estiver de pé, a plataforma Praxis já entrega prontas diversas capacidades corporativas avançadas — consulte o guia correspondente conforme a necessidade do seu domínio:

| Quando você precisar de... | Recurso da plataforma | Onde aprofundar |
|---|---|---|
| **Enriquecer OpenAPI, RAG e `@UiSurface` no controller** | Sobrescrita segura de endpoints herdados + redação semântica | [Guia 06](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md) e [Guia 07](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md) |
| **Atualização parcial do recurso (`PATCH`)** (ex.: alterar só endereço ou dados bancários com DTO focado) | `@ResourceIntent` + `@UiSurface(kind = PARTIAL_FORM)` | [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md), [Guia 04](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md) e [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) |
| **Fórmulas e preenchimento reativo no formulário** (ex.: digitar CEP e buscar endereço automaticamente ou calcular campos derivados) | `@ReactiveDetermination` + endpoint declarativo de determinação | [Guia 08 — Determinações Reativas e Fórmulas](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md) e [Especificação de Reactive Determinations](../spec/reactive-determinations.md) |
| **Operações em lote nos 3 modos** (edição em massa, ações em lote e confirmação governada) | `@BulkEditable`, `@BulkResourceOperations` e `@BulkOperation` | [Motor Declarativo de Operações em Lote](BULK-DECLARATIVE-RESOURCE-ENGINE.md) |
| **Duplicação assistida não persistente** ("copiar para novo rascunho" antes de salvar) | `AbstractDuplicateDraftResourceController` + `POST /{id}/duplicate-draft` | [Adoção de Duplicate-Draft](DUPLICATE-DRAFT-ADOPTION.md) |
| **Comandos de negócio com transição de estado e concorrência otimista** | `@WorkflowAction`, `@Version`, `If-Match` e `Idempotency-Key` | [Guia 02](GUIA-02-AI-BACKEND-CRUD-METADATA.md), [Guia 05](GUIA-05-DO-CRUD-AO-CONTRATO-SEMANTICO.md) e [Core Resource Service](CORE-RESOURCE-SERVICE.md) |
| **Disponibilidade contextual por estado, permissão ou política** | `ResourceOperationAvailabilityProvider`, `ActionAvailabilityRule` e `SurfaceAvailabilityRule` | [Enterprise Availability Adoption](ENTERPRISE-AVAILABILITY-ADOPTION.md) |
| **Regras de negócio governadas e validação de admissão de escrita** | `praxis-rules-engine`, `ResourceMutationContext` e hooks `validateCreate`/`validateUpdate`/`validateDelete` | [Ponte de Regras Governadas](GOVERNED-RULE-BRIDGE.md) e [Admissão de Mutações](RESOURCE-MUTATION-ADMISSION.md) |
| **Quick View 360° e projeções executivas de leitura** | `@ResourceReference`, `previewSurfaceId` e `/{id}/surfaces/{surfaceId}/summary` | [Quick View 360° e Curadoria Executiva](QUICK-VIEW-360-E-CURADORIA-EXECUTIVA.md) |
| **Opções, lookups ricos e catálogos externos não JPA** | `OptionSourceDescriptor`, `EntityLookupDescriptor` e `OptionSourceProvider` | [Endpoint de Opções](OPTIONS-ENDPOINT.md) e [OptionSourceProvider SPI](OPTION-SOURCE-PROVIDER-SPI.md) |
| **Exportação governada de coleções (`CSV`, `JSON`, `Excel`)** | `POST /export` + `CollectionExportExecutor` | [Exportação de Coleções](COLLECTION-EXPORT.md) |
| **Analytics, receitas verificadas e inteligência estatística** | `@UiAnalytics`, `StatsFieldRegistry` e `@VerifiedAnalyticalRecipe` | [Receitas Analíticas e Inteligência Estatística](VERIFIED-ANALYTICAL-RECIPES-AND-STATISTICAL-INTELLIGENCE.md) |
| **Campos customizados multi-tenant (JSONB) e fatos de domínio** | `@CustomFields` e `@ResourceFact` | [Campos Customizados e Fatos de Domínio](../spec/custom-fields-and-resource-facts.md) |

---

## Referências

### Documentação Interna da Praxis Platform

- [Guia 00 — Blueprint Completo de Recurso Praxis](GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 02 — IA Backend: Recurso Semântico Metadata-Driven no Core Atual](GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- [Guia 04 — Quando Usar Resource, Surface, Action e Capability](GUIA-04-QUANDO-USAR-RESOURCE-SURFACE-ACTION-CAPABILITY.md)
- [Guia 06 — Redação Semântica de Annotations para IA](GUIA-06-REDACAO-SEMANTICA-DE-ANNOTATIONS-PARA-IA.md)
- [Guia 07 — Sobrescrita e Enriquecimento de Endpoints Herdados no Controller](GUIA-07-SOBRESCRITA-E-DOCUMENTACAO-DE-ENDPOINTS-HERDADOS.md)
- [Guia 08 — Determinações Reativas, Fórmulas e Preenchimento Automático no Formulário](GUIA-08-DETERMINACOES-REATIVAS-E-FORMULAS.md)
- [Checklist de Validação IA](CHECKLIST-VALIDACAO-IA.md)
- [Caminhos de API e Fontes de Opções](API-PATHS-E-OPTION-SOURCES.md)
- [Endpoint de Opções (`OPTIONS-ENDPOINT.md`)](OPTIONS-ENDPOINT.md)
- [Hub de Conceitos Fundamentais](../concepts/index.md) · [Metadata-driven e Backend-agnostic](../concepts/metadata-driven-backend-agnostic.md) · [Self-describing APIs](../concepts/self-describing-apis.md) · [Data vs Domain vs UI Schema](../concepts/ui-schema-vs-data-schema.md)
- [Visão Geral da Arquitetura](../architecture-overview.md)

### Padrões Abertos e Referências de Mercado Adotados neste Guia

- **Contratos e Schemas:** [OpenAPI Specification 3.0](https://spec.openapis.org/oas/v3.0.3) · [JSON Schema](https://json-schema.org/)
- **HTTP, Caching, Concorrência e Tempo:** [RFC 9110 — HTTP Semantics (`ETag`, `If-Match`, `412`, `302`)](https://datatracker.ietf.org/doc/html/rfc9110) · [RFC 9111 — HTTP Caching (`Cache-Control: no-transform`)](https://datatracker.ietf.org/doc/html/rfc9111#section-5.2.2.6) · [RFC 6585 — `428 Precondition Required`](https://datatracker.ietf.org/doc/html/rfc6585#section-3) · [RFC 7239 — `Forwarded` HTTP Extension](https://datatracker.ietf.org/doc/html/rfc7239) · [RFC 3986 — URI](https://datatracker.ietf.org/doc/html/rfc3986) · [RFC 3339 — Date and Time (UTC)](https://datatracker.ietf.org/doc/html/rfc3339) · [IETF Draft — HTTP `QUERY` Method](https://datatracker.ietf.org/doc/draft-ietf-httpbis-safe-method-w-body/)
- **Java, Spring, Segurança e Arquitetura:** [JEP 118 — Access to Parameter Names at Runtime](https://openjdk.org/jeps/118) · [Spring Boot Auto-Configuration](https://docs.spring.io/spring-boot/reference/features/developing-auto-configuration.html) · [Spring Data JPA](https://docs.spring.io/spring-data/jpa/reference/) · [Jakarta Persistence](https://jakarta.ee/specifications/persistence/) · [Jakarta Bean Validation](https://jakarta.ee/specifications/bean-validation/) · [OWASP API Security Top 10 — API3:2023](https://owasp.org/API-Security/editions/2023/en/0xa3-broken-object-property-level-authorization/) · [Richardson Maturity Model / HATEOAS](https://martinfowler.com/articles/richardsonMaturityModel.html) · [DTO — PoEAA](https://martinfowler.com/eaaCatalog/dataTransferObject.html) · [CQRS](https://martinfowler.com/bliki/CQRS.html) · [Keyset Pagination (Use The Index, Luke)](https://use-the-index-luke.com/no-offset)
