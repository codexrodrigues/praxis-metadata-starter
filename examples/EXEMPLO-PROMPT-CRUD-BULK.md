# Exemplo de Prompt para Solicitar Recurso Metadata-Driven

Este arquivo apresenta templates de prompt para agentes de IA gerarem um recurso alinhado ao [Guia 02](../guides/GUIA-02-AI-BACKEND-CRUD-METADATA.md) e ao [Blueprint Completo](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md).

## Template recomendado

```text
Crie um recurso metadata-driven alinhado ao baseline atual do praxis-metadata-starter.

Siga os guias GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md e GUIA-02-AI-BACKEND-CRUD-METADATA.md.
Garanta alinhamento de consumo com praxis-ui-angular (@praxisui/*).

Entrada:
- Entidade: [caminho-da-entidade]
- Resource path: [path-do-recurso]
- Resource key: [chave-semantica-do-recurso]
- Api group: [grupo-openapi]
- Pacote base: [pacote-java]

Saída esperada:
- 4 DTOs separados (ResponseDTO, CreateDTO, UpdateDTO, FilterDTO) com @Schema, @UISchema, @DomainGovernance, @ResourceIdentity e @Filterable
- Repository (extends BaseResourceRepository)
- Mapper (implements ResourceMapper com CorporateMapperConfig)
- Service (extends AbstractBaseResourceService ou AbstractReadOnlyResourceService)
- Controller (extends AbstractResourceController ou AbstractReadOnlyResourceController com @ApiResource, @ApiGroup e @QuickFilter)

Não adicione endpoints de operações em lote (Bulk SDK) a menos que eu solicite explicitamente.
```

## Exemplo autocontido

```text
Crie um recurso metadata-driven alinhado ao baseline atual do praxis-metadata-starter.

Siga os guias GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md e GUIA-02-AI-BACKEND-CRUD-METADATA.md.
Garanta alinhamento de consumo com praxis-ui-angular (@praxisui/*).

Entrada:
- Entidade: src/main/java/com/example/demo/hr/entity/Funcionario.java
- Resource path: /api/human-resources/funcionarios
- Resource key: human-resources.funcionarios
- Api group: human-resources
- Pacote base: com.example.demo.hr

Saída esperada:
- DTOs separados: FuncionarioResponseDTO, CreateFuncionarioDTO, UpdateFuncionarioDTO e FuncionarioFilterDTO
  com @Schema, @UISchema, @DomainGovernance, @ResourceIdentity e @Filterable
- FuncionarioRepository extends BaseResourceRepository<Funcionario, Long>
- FuncionarioMapper implements ResourceMapper<Funcionario, FuncionarioResponseDTO, CreateFuncionarioDTO, UpdateFuncionarioDTO, Long>
- FuncionarioService extends AbstractBaseResourceService<Funcionario, FuncionarioResponseDTO, Long, FuncionarioFilterDTO, CreateFuncionarioDTO, UpdateFuncionarioDTO>
- FuncionarioController extends AbstractResourceController<FuncionarioResponseDTO, Long, FuncionarioFilterDTO, CreateFuncionarioDTO, UpdateFuncionarioDTO>
  com @ApiResource(value = ApiPaths.HumanResources.FUNCIONARIOS, resourceKey = "human-resources.funcionarios"), @ApiGroup("human-resources") e @QuickFilter

Não adicione endpoints de operações em lote (Bulk SDK) a menos que eu solicite explicitamente.
```

## Variante para entidade de catálogo simples

```text
Crie um recurso metadata-driven somente leitura alinhado ao baseline atual do praxis-metadata-starter.

Entrada:
- Entidade: src/main/java/com/example/demo/catalog/entity/Categoria.java
- Resource path: /api/catalog/categorias
- Resource key: catalog.categorias
- Api group: catalog
- Pacote base: com.example.demo.catalog

Regras adicionais:
- use AbstractReadOnlyResourceController e AbstractReadOnlyResourceService
- anote o título exibível da entidade com @OptionLabel e defina @DefaultSortColumn
- seletor remoto deve usar /options/filter com displayField=label quando consumir OptionDTO
- se usar MapStruct, adote CorporateMapperConfig e implemente ResourceMapper
- o recurso deve ser consumível por GenericCrudService sem adaptação local
```

## O que o prompt deve evitar

Não instrua o agente a gerar ou inventar automaticamente:

- bases de operações em lote (`AbstractBulkGovernedResourceController` / `JpaResourceBulkEngine`) sem necessidade explícita de atualização coletiva governada
- DTO único para leitura e escrita ou geração mecânica de DTO público a partir da entidade JPA
- wrappers paralelos ou rotas fora dos contratos canônicos (`/schemas/filtered`, `/schemas/domain`, `/capabilities`)
- exemplos ou pacotes provenientes de stacks externas

## Resposta esperada do agente

Uma resposta aderente tende a:

1. classificar a entidade, chaves e relacionamentos semânticos
2. gerar os arquivos do recurso na hierarquia *resource-oriented* (`ResponseDTO`, `CreateDTO`, `UpdateDTO`, `FilterDTO`, `Repository`, `Mapper`, `Service`, `Controller`)
3. configurar lookups remotos com `/options/filter` ou `OptionSourceRegistry`
4. usar `displayField=label` ao consumir `OptionDTO`
5. garantir compatibilidade com `/schemas/filtered`, `/capabilities` e `GenericCrudService`

## Referências públicas

- [Guia 00 — Blueprint Completo](../guides/GUIA-00-BLUEPRINT-COMPLETO-RECURSO-PRAXIS.md)
- [Guia 02 — Recurso Semântico Metadata-Driven](../guides/GUIA-02-AI-BACKEND-CRUD-METADATA.md)
- Repositório público do runtime Angular: [`praxis-ui-angular`](https://github.com/codexrodrigues/praxis-ui-angular)
- Pacote publicado de consumo de contrato: `@praxisui/core`
