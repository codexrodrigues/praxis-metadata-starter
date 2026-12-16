# Headless UI, Tokens Semânticos e Design Systems

## Definição

**Headless UI** separa a semântica comportamental, o estado, a acessibilidade e as restrições de dados da camada visual concreta (CSS, temas, espaçamentos e biblioteca de componentes). Dessa forma, o mesmo contrato publicado pelo servidor pode ser materializado em múltiplos Design Systems, canais e dispositivos sem reescrever lógica de domínio.

---

## Como o `praxis-metadata-starter` Aplica Headless UI com Tokens Semânticos

O `praxis-metadata-starter` é estritamente **agnóstico de CSS, frameworks visuais e seletores de toolkit**, publicando exclusivamente **intenção semântica e acessibilidade**:

- **Semântica pura em `x-ui`:** quando o contrato publica `controlType = "currency"`, `group = "remuneracao"`, `validation.required = true`, `presentation.presenter = "badge"` (via `@UiPresentation(presenter = PresentationPresenter.BADGE, ...)`), `tone = "warning"` ou `appearance = "soft"`, o backend descreve o significado visual e comportamental do dado — nunca classes Tailwind/CSS, cores hexadecimais rígidas nem HTML.
- **Vocabulário fechado de tokens semânticos:**
  - **Tons semânticos (`PresentationTone` / `QuickFilterTone`):** `neutral`, `muted` *(em `PresentationTone`)*, `primary`, `secondary`, `info`, `success`, `warning`, `danger`, `critical`, `positive`, `negative`.
  - **Aparências (`PresentationAppearance`):** `plain`, `soft`, `outlined`, `filled`.
  - **Papéis de ação em overlays (`OverlayActionColorRole`):** `primary`, `neutral`, `warning`, `danger`.
  - **Identidade visual de domínio e recurso (`groupVisual` / `resourceVisual`):** declarados em `@ApiGroup` e `@ApiResource` com título, descrição, ícone e tom visual.
  - **Ícones Material em `snake_case` minúsculo:** ex. `"assured_workload"`, `"account_balance"`, `"payments"` (validado estaticamente contra `PascalCase` para não quebrar ligaduras).
- **Acessibilidade embutida no contrato:** `label`, `helpText`, `emptyText` (valor nulo legítimo), `fallbackText` obrigatório em `@MicroVisualization` (texto acessível seguro que não vaza dados quando a célula está mascarada) e semântica estrutural consistente.

---

## Quatro Materializadores Sobre o Mesmo Contrato Headless

```mermaid
flowchart TB
    contract["Contrato Headless (OpenAPI + x-ui + /capabilities + /surfaces)"] --> m1["1. @praxisui/* (Angular Material + Design System Corporativo)\nTemas light/dark, responsividade @container e preferências do usuário"]
    contract --> m2["2. /praxis/cockpit (Cockpit Embarcado no Starter)\nInspeção e homologação em JS puro sem build de frontend"]
    contract --> m3["3. Interfaces Generativas (A2UI v1.0 via praxis-config-starter)\nComponentes gerados dinamicamente por agentes de IA"]
    contract --> m4["4. Mobile, CLIs e Integrações B2B\nConsumo direto de schemas, links HATEOAS e capabilities"]
```

---

## Referências Cruzadas

- [Conceito: `@UISchema`, Annotations Tipadas e Metadados `x-ui`](ui-schema.md)
- [Metadata-driven & Backend-agnostic](metadata-driven-backend-agnostic.md)
- [Dynamic Component Rendering](dynamic-component-rendering.md)
- [Schema-driven UI](schema-driven-ui.md)
- [Referências públicas: Martin Fowler — Headless Component](https://martinfowler.com/articles/modularizing-react-apps.html) · [WAI-ARIA Authoring Practices](https://www.w3.org/WAI/ARIA/apg/)
